import type { DataArchive } from "./data-archives.ts";
import { idsNotIn } from "./id-list.ts";
import type { ListedResort } from "./site.ts";

/** How many versions of each resort's package are kept. */
const VERSIONS = 2;
/** How many of each resort's data archives are kept, whichever versions they are for. */
const DATA_ARCHIVES = 5;

export interface Version {
  resort: string;
  version: string;
}

/** What a run deletes once its new list is live, and what it needs to check that first. */
export interface Deletions {
  /** The versions that were live when the run was prepared. */
  previous: Version[];
  packages: Version[];
  /** Each data archive to delete, and a newer one that is kept and has all its IDs. */
  data: { resort: string; name: string; coveredBy: string }[];
}

/**
 * Chooses the old versions to delete. [packages] and [data] have the oldest first, with any that the run is about to add at
 * the end. Also returns the data archives that are kept only because no newer one has all their IDs.
 */
export function chooseDeletions(
  packages: Version[], data: DataArchive[], old: ListedResort[], next: ListedResort[],
): { deletions: Deletions; onlyCopies: string[] } {
  const previous = old.map(({ id, version }) => ({ resort: id, version }));
  const deletions: Deletions = { previous, packages: [], data: [] };
  const onlyCopies: string[] = [];
  for (const id of new Set([...packages, ...data].map(({ resort }) => resort).sort())) {
    const isFor = ({ resort }: Version) => resort === id;
    const versions = new Set([...next, ...old].filter((resort) => resort.id === id).map(({ version }) => version));
    const newestFirst = packages.filter(isFor).reverse();
    for (const { version } of newestFirst) if (versions.size < VERSIONS) versions.add(version);
    deletions.packages.push(...newestFirst.filter(({ version }) => !versions.has(version)));

    const kept: DataArchive[] = [];
    for (const [index, archive] of data.filter(isFor).reverse().entries()) {
      if (index < DATA_ARCHIVES || versions.has(archive.version)) {
        kept.push(archive);
        continue;
      }
      const newer = kept.find(({ ids }) => idsNotIn(ids, archive.ids).length === 0);
      if (newer !== undefined) {
        deletions.data.push({ resort: id, name: archive.name, coveredBy: newer.name });
      } else {
        kept.push(archive);
        onlyCopies.push(archive.name);
      }
    }
  }
  return { deletions, onlyCopies };
}
