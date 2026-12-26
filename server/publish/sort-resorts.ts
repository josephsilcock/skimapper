import { existsSync } from "node:fs";
import { readFile } from "node:fs/promises";
import { join } from "node:path";
import { type DataArchive } from "./data-archives.ts";
import type { HeldBack, Reason } from "./held-back.ts";
import type { Outcome } from "./outcomes.ts";
import { type CheckedPackage, checkPackage, differentFiles, type Folders, resortIds } from "./prepare-site.ts";
import { type ListedResort, SiteError } from "./site.ts";
import { pairsIn } from "./uncertain-ids.ts";

export interface SortOptions {
  folders: Folders;
  live: ListedResort[];
  /** Oldest first. */
  kept: DataArchive[];
  /** What happened when each live resort that has settings was built, and when it was packaged. */
  built: Map<string, Outcome>;
  packaged: Map<string, Outcome>;
}

/** Decides what an automatic run does with each resort. Those that are in neither list haven't changed. */
export async function sortResorts(options: SortOptions): Promise<{ toPublish: CheckedPackage[]; heldBack: HeldBack[] }> {
  const { folders, live } = options;
  const ids = await resortIds(folders.data);
  const toPublish: CheckedPackage[] = [];
  const heldBack: HeldBack[] = [];
  for (const resort of live) {
    if (!ids.includes(resort.id)) {
      heldBack.push({ id: resort.id, reasons: [{ kind: "removed", problem: "It is live, but it has no settings in `resort-data/` any more", items: [] }] });
      continue;
    }
    const { checked, reasons } = await look(resort, options);
    if (reasons.length > 0) heldBack.push({ id: resort.id, reasons });
    else if (checked !== null) toPublish.push(checked);
  }
  for (const id of ids.filter((id) => !live.some((resort) => resort.id === id))) {
    heldBack.push({ id, reasons: [{ kind: "new", problem: "It is a new resort, so it isn't live", items: [] }] });
  }
  return { toPublish, heldBack };
}

/** Returns every reason to hold a resort back. If it hasn't changed, there are none and [checked] is null. */
async function look(live: ListedResort, { folders, kept, built, packaged }: SortOptions): Promise<{ checked: CheckedPackage | null; reasons: Reason[] }> {
  const { id } = live;
  const { failure, findings, report } = built.get(id)!;
  const reasons: Reason[] = [];
  let checked: CheckedPackage | null = null;
  const packageProblem = (text: string) => reasons.push({ kind: "package", problem: "Its package couldn't be made", items: linesOf(text) });
  const packageFailure = packaged.get(id)!.failure;
  if (packageFailure !== null) packageProblem(packageFailure.message);
  else {
    try {
      checked = await checkPackage(folders, id);
    } catch (error) {
      if (!(error instanceof SiteError)) throw error;
      packageProblem(error.message);
    }
  }

  const oldSettings = kept.findLast((archive) => archive.resort === id && archive.version === live.version)!.files.get("settings.json")!;
  const settings = await readFile(join(folders.data, id, "settings.json"));
  const isUnchanged = failure === null && checked?.listed.version === live.version && areaIn(settings) === areaIn(oldSettings);
  if (isUnchanged) return { checked: null, reasons: [] };

  if (report !== null) {
    const pairs = pairsIn(report);
    if (pairs === null) throw new SiteError([`${id}: the list of uncertain IDs in its report can't be read. This is a fault in the code`]);
    if (pairs.length > 0) reasons.unshift({ kind: "ids", problem: `It has uncertain IDs: ${pairs.length}`, items: pairs });
  }
  if (failure !== null) reasons.unshift({ kind: "build", problem: "It couldn't be built", items: linesOf(failure.message) });
  reasons.push(...findings.map((finding) => ({ kind: "data" as const, ...finding })));
  if (!settings.equals(oldSettings)) {
    reasons.push({ kind: "settings", problem: "Its settings aren't those that the live version was built with", items: [] });
  }
  const folder = join(folders.packages, id);
  if (packageFailure === null && existsSync(folder)) {
    const different = (await differentFiles(folder, join(folders.site, "v1", live.package)))
      .filter((path) => path !== "resort.json" && path !== "manifest.json");
    if (different.length > 0) reasons.push({ kind: "files", problem: "Other files in its package aren't the same as the live ones", items: different.sort() });
  }
  return { checked, reasons };
}

function linesOf(text: string): string[] {
  return text.split("\n").map((line) => line.trim()).filter((line) => line !== "");
}

/** Returns the area in some settings as text that can be compared, or null if they can't be read. */
function areaIn(settings: Buffer): string | null {
  try {
    const { south, west, north, east } = JSON.parse(settings.toString()).area;
    return JSON.stringify([south, west, north, east]);
  } catch {
    return null;
  }
}
