import { existsSync } from "node:fs";
import { mkdir, readFile, rename, rm, writeFile } from "node:fs/promises";
import { join } from "node:path";
import { pack, unpack } from "./archive.ts";
import { type IdList, mergeIdLists, missingIds, parseIdList } from "./id-list.ts";
import type { Release } from "./release.ts";
import { type ListedResort, quote, sha256, SiteError } from "./site.ts";

/** What a data archive holds for one version of a resort's package. */
export const DATA_FILES = ["ids.json", "report.txt", "settings.json"] as const;

export const REPAIR = "https://github.com/josephsilcock/skimapper/blob/main/docs/development.md#repair-a-data-archive";

/** One published version's ID list and report, and the settings that they were built with. */
export interface DataArchive {
  name: string;
  resort: string;
  version: string;
  files: Map<string, Buffer>;
  ids: IdList;
}

export function packData(resort: string, version: string, files: Map<string, Buffer>): { name: string; bytes: Buffer } {
  const inside = new Map(DATA_FILES.map((name) => [`${resort}/${version}/${name}`, files.get(name)!]));
  return { name: `${resort}-${version}-${checksum(inside)}.tar.gz`, bytes: pack(inside) };
}

/**
 * The first 16 digits of the SHA-256 of the lines that `shasum -a 256` prints for the files, in order of their paths.
 * It doesn't depend on how they are compressed.
 */
function checksum(files: Map<string, Buffer>): string {
  const lines = [...files].sort(([a], [b]) => (a < b ? -1 : 1)).map(([path, bytes]) => `${sha256(bytes)}  ${path}\n`);
  return sha256(Buffer.from(lines.join(""))).slice(0, 16);
}

/** Checks everything about an archive that its name and contents can show. */
export function readData(name: string, bytes: Uint8Array): DataArchive {
  const [, resort, version, digits] = /^([a-z0-9]+(?:-[a-z0-9]+)*)-([0-9a-f]{16})-([0-9a-f]{16})\.tar\.gz$/.exec(name) ?? [];
  if (resort === undefined || version === undefined) throw new SiteError(["its name isn't a resort, a version and a checksum"]);
  const inside = unpack(bytes);
  const expected = DATA_FILES.map((file) => `${resort}/${version}/${file}`);
  if (inside.size !== expected.length || !expected.every((path) => inside.has(path))) {
    throw new SiteError([`it doesn't have exactly ${expected.join(", ")}`]);
  }
  if (checksum(inside) !== digits) throw new SiteError(["its contents don't match the checksum in its name"]);
  const files = new Map(DATA_FILES.map((file) => [file as string, inside.get(`${resort}/${version}/${file}`)!]));
  return { name, resort, version, files, ids: parseIdList(files.get("ids.json")!) };
}

/** Downloads and checks archives, oldest first. [keep] gets each one's bytes. */
export async function downloadData(
  release: Release,
  isWanted: (name: string) => boolean = () => true,
  keep: (name: string, bytes: Buffer) => Promise<void> = async () => {},
): Promise<DataArchive[]> {
  const found: DataArchive[] = [];
  const problems: string[] = [];
  for (const archive of release.archives.filter(({ name }) => isWanted(name))) {
    try {
      const bytes = await release.download(archive);
      found.push(readData(archive.name, bytes));
      await keep(archive.name, bytes);
    } catch (error) {
      if (!(error instanceof SiteError)) throw error;
      problems.push(...error.problems.map((problem) => `${quote(archive.name)} in the ${release.kind.tag} release: ${problem}`));
    }
  }
  if (problems.length > 0) throw new SiteError([...problems, `To repair it: ${REPAIR}`]);
  return found;
}

/** Stops unless every version in the live list has a data archive. */
export function checkLiveData(listed: ListedResort[], kept: DataArchive[], release: Release): void {
  const missing = listed.filter(({ id, version }) => !kept.some((archive) => archive.resort === id && archive.version === version));
  if (missing.length === 0) return;
  throw new SiteError([
    ...(release.exists ? [] : [`There is no ${release.kind.tag} release`]),
    ...missing.map(({ id, version }) => `${id}-${version}-….tar.gz is needed in the ${release.kind.tag} release, because that version is online`),
    `To repair it: ${REPAIR}`,
  ]);
}

interface StartingPoint {
  /** The version whose files these are. */
  version: string;
  ids: string;
  report: Buffer;
  settings: Buffer;
}

/**
 * Returns what the next build of a resort starts from, or null if it is a new resort. That is the live version's data, or
 * the newest if the resort isn't live, with every other ID that has been kept for the resort added. [kept] has the oldest
 * first, and [isPackaged] says whether any version of the resort has been kept.
 */
function startingPoint(id: string, listed: ListedResort[], kept: DataArchive[], isPackaged: boolean): StartingPoint | null {
  const newestFirst = kept.filter((archive) => archive.resort === id).reverse();
  const live = listed.find((resort) => resort.id === id);
  const start = live === undefined ? newestFirst[0] : newestFirst.find((archive) => archive.version === live.version);
  if (start === undefined) {
    if (live === undefined && !isPackaged) return null;
    throw new SiteError([`${id} has been published, but it has no data archive to start from`, `To repair it: ${REPAIR}`]);
  }
  return {
    version: start.version,
    ids: mergeIdLists(start.ids, newestFirst.filter((archive) => archive !== start).map((archive) => archive.ids)),
    report: start.files.get("report.txt")!,
    settings: start.files.get("settings.json")!,
  };
}

/** Puts a resort's files where the resort job expects them. [resort] is null if its `resort.json` wasn't kept. */
async function writeStart(data: string, id: string, start: StartingPoint, resort: Buffer | null): Promise<void> {
  const folder = join(data, id);
  await mkdir(folder, { recursive: true });
  // The list first, so that every ID in the resort file is in it even if this is stopped here.
  for (const [name, bytes] of [["ids.json", start.ids], ["resort.json", resort], ["report.txt", start.report]] as const) {
    if (bytes === null) {
      await rm(join(folder, name), { force: true });
      continue;
    }
    await writeFile(join(folder, `${name}.part`), bytes);
    await rename(join(folder, `${name}.part`), join(folder, name));
  }
}

/** Reads a built resort's data from its folder, and stops if any of it is missing. */
export async function filesToKeep(folder: string): Promise<Map<string, Buffer>> {
  const missing = DATA_FILES.filter((name) => !existsSync(join(folder, name)));
  if (missing.length > 0) throw new SiteError(missing.map((name) => `there is no ${join(folder, name)}`));
  return new Map(await Promise.all(DATA_FILES.map(async (name) => [name, await readFile(join(folder, name))] as [string, Buffer])));
}

/** Stops if an ID could be lost: every ID in [resort], and in every list that was kept for it, must be in [added]. */
export function checkNothingIsLost(added: Pick<DataArchive, "resort" | "ids">, resort: Uint8Array, kept: DataArchive[]): void {
  const missing = missingIds(added.ids, resort, kept.filter((archive) => archive.resort === added.resort).map((archive) => archive.ids));
  if (missing.length === 0) return;
  throw new SiteError([
    `the new ID list for ${added.resort} lacks ${missing.join(", ")}. This is a fault in the code, so don't work around it. ` +
      "An ID that isn't in the list could be given to a different run or lift",
  ]);
}

export interface Build {
  id: string;
  /** In plain text. */
  reason: string;
}

export interface PrepareOptions {
  /** Has a folder for each resort, with its settings. */
  data: string;
  ids: string[];
  listed: ListedResort[];
  /** Oldest first. */
  kept: DataArchive[];
  /** The resorts that have had a package kept. */
  packaged: Set<string>;
  /** Returns the `resort.json` of a version, or null if its package wasn't kept. */
  resortFile: (id: string, version: string) => Promise<Buffer | null>;
  buildAll?: boolean;
  /** Resorts to build even if nothing about them has changed. */
  chosen?: string[];
}

/**
 * Writes the files that each resort starts from, and returns the resorts to build and why. A new resort's folder is left
 * alone. If any resort can't be started, it throws before it writes anything.
 */
export async function prepareData({ data, ids, listed, kept, packaged, resortFile, buildAll, chosen }: PrepareOptions): Promise<Build[]> {
  const builds: Build[] = [];
  const ready: { id: string; start: StartingPoint; resort: Buffer | null }[] = [];
  const problems: string[] = [];
  for (const id of ids) {
    let start;
    try {
      start = startingPoint(id, listed, kept, packaged.has(id));
    } catch (error) {
      if (!(error instanceof SiteError)) throw error;
      problems.push(...error.problems);
      continue;
    }
    if (start === null) {
      builds.push({ id, reason: "It is a new resort" });
      continue;
    }
    const resort = await resortFile(id, start.version);
    ready.push({ id, start, resort });
    if (buildAll) builds.push({ id, reason: "Every resort was to be built" });
    else if (!start.settings.equals(await readFile(join(data, id, "settings.json")))) builds.push({ id, reason: "Its settings have changed" });
    else if (chosen?.includes(id)) builds.push({ id, reason: "It was named in resorts" });
    else if (resort === null) builds.push({ id, reason: "An earlier publish stopped before it kept the package" });
  }
  if (problems.length > 0) throw new SiteError([...new Set(problems)]);
  for (const { id, start, resort } of ready) await writeStart(data, id, start, resort);
  return builds;
}
