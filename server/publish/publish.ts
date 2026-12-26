import { existsSync } from "node:fs";
import { appendFile, copyFile, mkdir, readFile, rename, rm, writeFile } from "node:fs/promises";
import { dirname, join, resolve } from "node:path";
import { parseArgs, stripVTControlCharacters } from "node:util";
import { pack, unpack } from "./archive.ts";
import { describeHeldBack, type HeldBack } from "./held-back.ts";
import { type BuiltResort, describeBuilt, describeChanges } from "./built-summary.ts";
import {
  type Build, checkLiveData, checkNothingIsLost, type DataArchive, downloadData, filesToKeep, packData, prepareData,
  readData, REPAIR,
} from "./data-archives.ts";
import { idsNotIn, type NamedItem, parseIdList, readResort } from "./id-list.ts";
import { parseList, readLiveList } from "./live-list.ts";
import { chooseDeletions, type Deletions } from "./old-versions.ts";
import { type Outcome, readOutcomes } from "./outcomes.ts";
import { addToSite, prepareSite, resortIds } from "./prepare-site.ts";
import { ARCHIVE_LIMIT, DATA, PACKAGES, Release, type Repository } from "./release.ts";
import {
  FILE_COUNT_LIMIT, filesIn, HEADERS_FILE, LIST_PATH, type ListedResort, type Manifest, manifestProblems, parse, quote,
  SiteError,
} from "./site.ts";
import { sortResorts } from "./sort-resorts.ts";
import { describePair, pairsIn, uncertainPairs } from "./uncertain-ids.ts";

/** The steps of .github/workflows/publish.yml that need more than one command. */

/** GitHub's limit is 1,048,576 bytes for the summary of a step. */
const SUMMARY_LIMIT = 1_000_000;

const RESORT_ID = /^[a-z0-9]+(?:-[a-z0-9]+)*$/;

type Print = (line: string) => void;

/** What one job of the workflow gives the next. */
export class Publish {
  /** The files to deploy first. Its list is the one that is online now, or missing if there is none. */
  readonly site: string;
  /** The list to deploy second. */
  readonly newList: string;
  /** Every data archive that was in the release. */
  readonly keptData: string;
  /** The data archives to add to it. */
  readonly newData: string;
  /** The reports of the resorts that were built, and what changed in them. */
  readonly reports: string;
  /** The resorts to build, and why. */
  readonly builds: string;
  /** What the resort job said when it built and packaged them. */
  readonly buildOutcomes: string;
  readonly packageOutcomes: string;
  /** The names of everything that was in each release, oldest first. */
  readonly order: string;
  /** What to delete once the new list is live. */
  readonly deletions: string;

  constructor(folder: string) {
    this.keptData = join(folder, "data/kept");
    this.newData = join(folder, "data/new");
    this.reports = join(folder, "data/reports");
    this.builds = join(folder, "builds.json");
    this.buildOutcomes = join(folder, "build-outcomes.json");
    this.packageOutcomes = join(folder, "package-outcomes.json");
    this.order = join(folder, "order.json");
    this.deletions = join(folder, "deletions.json");
    this.site = join(folder, "site");
    this.newList = join(folder, "resorts.json");
  }

  get oldList(): string {
    return join(this.site, LIST_PATH);
  }
}

/** Stops if a resort has IDs that the maintainer hasn't settled. The message is in Markdown. */
export async function checkIds(data: string): Promise<void> {
  const problems: string[] = [];
  for (const id of await resortIds(data)) {
    const pairs = await uncertainPairs(data, id);
    if (pairs === null) {
      problems.push(`${id}: report.txt is missing, or its list of uncertain IDs can't be read. Build the resort again`);
    } else if (pairs.length > 0) {
      problems.push([
        `${id}: ${pairs.length} uncertain. Each new run or lift may be an old one redrawn. Compare the two places. Then add ` +
          `each entry to \`sameAs\` in \`resort-data/${id}/settings.json\`, with \`true\` if they are the same or \`false\` ` +
          "if not, and why. Merge that, then start a new run",
        ...pairs.map(describePair),
      ].join("\n\n"));
    }
  }
  if (problems.length > 0) throw new SiteError(problems);
}

export interface RestoreOptions {
  data: string;
  baseMaps: string;
  address: string;
  /** Nothing has been published yet, so there should be no list online. */
  firstPublish: boolean;
  /** Don't use the published base maps again. */
  recutAll: boolean;
  /** Build every resort, even if its settings are the same. */
  buildAll: boolean;
  /** Resorts to build even if nothing about them has changed, with spaces between them. */
  resorts?: string;
  /** Build every resort that is live and has settings, and no others. */
  automatic?: boolean;
}

/** Returns the IDs in the workflow's `resorts` input, and stops if any isn't a resort's. */
function chosenIn(input: string, known: string[]): string[] {
  const chosen = input.split(" ").filter((id) => id !== "");
  const unknown = chosen.filter((id) => !known.includes(id));
  if (unknown.length === 0) return chosen;
  throw new SiteError([`There is no resort called ${unknown.map(quote).join(", ")}. In \`resorts\`, give IDs with spaces between them, from: ${known.join(", ")}`]);
}

/**
 * Puts every kept version and the list that is online into an empty site, the base maps that are online in their folder,
 * and the files that each resort starts from in its own. Returns the resorts to build.
 */
export async function restore(
  publish: Publish, packages: Release, data: Release, options: RestoreOptions, print: Print,
): Promise<Build[]> {
  if (existsSync(publish.site)) throw new SiteError([`${publish.site} is already there. Delete it, or choose another folder`]);
  const ids = await resortIds(options.data);
  const badNames = ids.filter((id) => !RESORT_ID.test(id));
  if (badNames.length > 0) throw new SiteError(badNames.map((id) => `The folder ${quote(id)} isn't named with a resort's ID`));
  const chosen = chosenIn(options.resorts ?? "", ids);
  const live = await readLiveList(options.address);
  if (options.firstPublish && live.bytes !== null) {
    throw new SiteError([`There is already a resort list at ${options.address}, so this isn't the first publish. Start again without first_publish`]);
  }
  if (!options.firstPublish && live.bytes === null) {
    throw new SiteError([`The live resort list can't be used. ${live.problem}`, "If nothing has been published yet, start again with first_publish"]);
  }

  const problems: string[] = [];
  for (const archive of packages.archives) {
    try {
      const { resort, version } = readName(archive.name);
      const files = await checkArchive(resort, version, await packages.download(archive));
      for (const [path, bytes] of files) await writeNew(join(publish.site, "v1/packages", resort, version, path), bytes);
      print(`${archive.name}: restored`);
    } catch (error) {
      if (!(error instanceof SiteError)) throw error;
      problems.push(...error.problems.map((problem) => `${quote(archive.name)} in the release: ${problem}`));
    }
  }
  const listed = live.bytes === null ? [] : parseList(live.bytes).resorts;
  for (const { id, version } of listed) {
    if (!existsSync(join(publish.site, "v1/packages", id, version))) {
      problems.push(`${archiveName(id, version)} is online but isn't in the release`);
    }
  }
  if (problems.length > 0) throw new SiteError(problems);

  const kept = await downloadData(data, undefined, async (name, bytes) => {
    await writeNew(join(publish.keptData, name), bytes);
    print(`${name}: restored`);
  });
  checkLiveData(listed, kept, data);
  const allBuilds = await prepareData({
    data: options.data,
    ids,
    listed,
    kept,
    packaged: new Set(packages.archives.map(({ name }) => readName(name).resort)),
    resortFile: async (id, version) => {
      const file = join(publish.site, "v1/packages", id, version, "resort.json");
      return existsSync(file) ? readFile(file) : null;
    },
    buildAll: options.buildAll || options.automatic,
    chosen,
  });
  const builds = options.automatic ? allBuilds.filter(({ id }) => listed.some((resort) => resort.id === id)) : allBuilds;
  await writeNew(publish.builds, Buffer.from(JSON.stringify(builds)));
  const order: Order = { packages: packages.archives.map(({ name }) => name), data: kept.map(({ name }) => name) };
  await writeNew(publish.order, Buffer.from(JSON.stringify(order)));

  if (live.bytes !== null) await writeNew(publish.oldList, live.bytes);
  if (options.recutAll) return builds;
  for (const { id, version } of listed.filter((resort) => ids.includes(resort.id))) {
    await mkdir(options.baseMaps, { recursive: true });
    await copyFile(join(publish.site, "v1/packages", id, version, "basemap.pmtiles"), join(options.baseMaps, `${id}.pmtiles`));
  }
  return builds;
}

interface Order {
  packages: string[];
  data: string[];
}

/** Reads the data archives in a folder, which may be missing if there are none. */
async function readDataIn(folder: string): Promise<DataArchive[]> {
  if (!existsSync(folder)) return [];
  return Promise.all([...(await filesIn(folder)).keys()].map(async (name) => readData(name, await readFile(join(folder, name)))));
}

function archiveName(resort: string, version: string): string {
  return `${resort}-${version}.tar.gz`;
}

function readName(name: string): { resort: string; version: string } {
  // The resort job's versions are always 16 hexadecimal digits.
  const [, resort, version] = /^([a-z0-9]+(?:-[a-z0-9]+)*)-([0-9a-f]{16})\.tar\.gz$/.exec(name) ?? [];
  if (resort === undefined || version === undefined) throw new SiteError(["its name isn't a resort and a version"]);
  return { resort, version };
}

/** Returns the package's files by their paths in it, all of which are safe because the manifest's schema checks them. */
async function checkArchive(resort: string, version: string, archive: Buffer): Promise<Map<string, Buffer>> {
  const folder = `${resort}/${version}/`;
  const files = new Map<string, Buffer>();
  for (const [path, bytes] of unpack(archive)) {
    if (!path.startsWith(folder)) throw new SiteError([`${quote(path)} isn't in ${folder}`]);
    files.set(path.slice(folder.length), bytes);
  }
  const manifestBytes = files.get("manifest.json");
  if (manifestBytes === undefined) throw new SiteError(["manifest.json is missing"]);
  const manifest = parse("manifest.json", "manifest", manifestBytes) as Manifest;
  const problems = await manifestProblems(manifest, new Set(files.keys()), async (path) => files.get(path)!);
  if (manifest.version !== version) problems.push(`manifest.json has version ${manifest.version}`);
  if (problems.length > 0) throw new SiteError(problems);
  return files;
}

async function writeNew(file: string, bytes: Uint8Array): Promise<void> {
  await mkdir(dirname(file), { recursive: true });
  await writeFile(file, bytes, { flag: "wx" });
}

export interface FinishOptions {
  data: string;
  packages: string;
  /** Hold back any resort whose new build isn't clearly right. */
  automatic?: boolean;
}

export interface Finished {
  /** In Markdown. */
  summary: string;
  /** Whether there is anything to publish. */
  changed: boolean;
  /** The resorts that an automatic run held back. */
  heldBack: string[];
}

/** Adds the packages to the site, makes the data archives, and says what the run would do. */
export async function finish(publish: Publish, options: FinishOptions, print: Print): Promise<Finished> {
  const oldBytes = existsSync(publish.oldList) ? await readFile(publish.oldList) : null;
  const kept = await readKept(publish);
  const builds: Build[] = JSON.parse(await readFile(publish.builds, "utf8"));
  const outcomes = await readOutcomes(publish.buildOutcomes, builds.map(({ id }) => id));
  const folders = { data: options.data, packages: options.packages, site: publish.site };
  let heldBack: HeldBack[] = [];
  if (options.automatic) heldBack = await addSafeResorts(publish, folders, oldBytes, kept, outcomes, print);
  else await prepareSite(folders, print);
  const newBytes = await readFile(publish.oldList);
  const files = await filesIn(publish.site);
  files.delete(HEADERS_FILE);
  await rename(publish.oldList, publish.newList);
  if (oldBytes !== null) await writeFile(publish.oldList, oldBytes);

  const changed = oldBytes === null || !oldBytes.equals(newBytes);
  const versions = new Set([...files.keys()].filter((path) => path !== LIST_PATH).map((path) => path.split("/").slice(0, 4).join("/")));
  if (versions.size > ARCHIVE_LIMIT) {
    throw new SiteError([`There would be ${versions.size} versions. A GitHub release can keep ${ARCHIVE_LIMIT}`]);
  }
  const old = new Map((oldBytes === null ? [] : parseList(oldBytes).resorts).map((resort) => [resort.id, resort]));
  const next = parseList(newBytes).resorts;
  const newData = await makeData(publish, next.filter(({ id, version }) => old.get(id)?.version !== version), kept, options.data);
  if (kept.length + newData.length > ARCHIVE_LIMIT) {
    throw new SiteError([`There would be ${kept.length + newData.length} data archives. A GitHub release can keep ${ARCHIVE_LIMIT}`]);
  }
  const { deletions, onlyCopies } = changed
    ? await dropOldVersions(publish, kept, newData, [...old.values()], next)
    : { deletions: { previous: [], packages: [], data: [] }, onlyCopies: [] };
  await writeNew(publish.deletions, Buffer.from(JSON.stringify(deletions)));
  const dropped = deletions.packages.map(({ resort, version }) => `v1/packages/${resort}/${version}/`);
  const fileCount = [...files.keys()].filter((path) => !dropped.some((folder) => path.startsWith(folder))).length;
  const leaving = [...old.keys()].filter((id) => !next.some((resort) => resort.id === id));
  const rows = await Promise.all(next.map((resort) => summaryRow(resort, old.get(resort.id), options.data, heldBack, outcomes.get(resort.id)?.report ?? null)));
  const reasons = options.automatic ? heldBack : suspicious(outcomes, old);
  const start = [
    ...(options.automatic && heldBack.length > 0 ? [
      `## Held back: ${heldBack.map(({ id }) => id).join(", ")}\n\nNothing about these has changed online. They are held back again each week until this is dealt with.`,
      describeHeldBack(heldBack, SUMMARY_LIMIT / 2),
    ] : []),
    headline(changed, options.automatic ?? false),
    "| Resort | Live version | New version | Change | Size | Uncertain IDs |\n|---|---|---|---|---|---|\n" + rows.join("\n"),
    ...(leaving.length > 0 ? [`**No longer offered:** ${leaving.join(", ")}. The versions of them that are kept stay online.`] : []),
    describeDeletions(deletions, onlyCopies),
    `- Versions kept, with any new ones: ${versions.size - dropped.length} of at most ${ARCHIVE_LIMIT}\n` +
      `- Data archives kept, with any new ones: ${kept.length + newData.length - deletions.data.length} of at most ${ARCHIVE_LIMIT}\n` +
      `- Files in the site: ${fileCount} of at most ${FILE_COUNT_LIMIT}`,
    ...(options.automatic || outcomes.size === 0 ? [] : [describeSuspicious(reasons)]),
  ].join("\n\n");
  const built = await readBuilt(publish, builds, outcomes, old, options.data);
  if (reasons.length > 0) await writeNew(join(publish.reports, "held-back.md"), Buffer.from(`${describeHeldBack(reasons, Infinity)}\n`));
  for (const resort of built) {
    await writeNew(join(publish.reports, `${resort.id}.txt`), Buffer.from(resort.report));
    if (!resort.failed) await writeNew(join(publish.reports, `${resort.id}-changes.txt`), Buffer.from(describeChanges(resort)));
  }
  return { summary: `${start}\n\n${describeBuilt(built, SUMMARY_LIMIT - Buffer.byteLength(start))}`, changed, heldBack: heldBack.map(({ id }) => id) };
}

/**
 * Adds only the resorts that pass every check to the site and its list. The others keep exactly the entries that they have.
 * Returns those that were held back.
 */
async function addSafeResorts(
  publish: Publish, folders: { data: string; packages: string; site: string }, oldBytes: Buffer | null, kept: DataArchive[],
  built: Map<string, Outcome>, print: Print,
): Promise<HeldBack[]> {
  if (oldBytes === null) throw new SiteError(["An automatic run needs a live list"]);
  for (const id of built.keys()) {
    const ids = parseIdList(await readFile(join(folders.data, id, "ids.json")));
    checkNothingIsLost({ resort: id, ids }, await readFile(join(folders.data, id, "resort.json")), kept);
  }
  const list = parseList(oldBytes);
  const packaged = await readOutcomes(publish.packageOutcomes, [...built.keys()]);
  const { toPublish, heldBack } = await sortResorts({ folders, live: list.resorts, kept, built, packaged });
  for (const { id } of heldBack) print(`${id}: held back`);
  if (toPublish.length > 0) {
    const added = new Map(toPublish.map(({ listed }) => [listed.id, listed]));
    await addToSite(folders, toPublish, { ...list, resorts: list.resorts.map((resort) => added.get(resort.id) ?? resort) }, print);
  }
  return heldBack;
}

function headline(changed: boolean, automatic: boolean): string {
  if (automatic) {
    return changed
      ? "## Ready to publish\n\nThe changed resorts passed every check, so they go live without approval."
      : "## Nothing to publish\n\nNo resort has a change that can go live, so nothing is deployed, kept or deleted.";
  }
  return changed ? "## Ready to publish" : "## Nothing to publish\n\nWhat is online already matches this commit, so this run doesn't ask for approval.";
}

/** What an automatic run would have held back for its data. A resort that isn't live has nothing to be compared with. */
function suspicious(outcomes: Map<string, Outcome>, live: Map<string, ListedResort>): HeldBack[] {
  return [...outcomes].filter(([id, { findings }]) => live.has(id) && findings.length > 0)
    .map(([id, { findings }]) => ({ id, reasons: findings.map((finding) => ({ kind: "data", ...finding })) }));
}

function describeSuspicious(resorts: HeldBack[]): string {
  if (resorts.length === 0) return "**An automatic run would not have held back the data of any resort that was built.**";
  return "## An automatic run would have held these back\n\nTheir data changed in ways that can be wrong. Approving this run lets them through.\n\n" +
    describeHeldBack(resorts, SUMMARY_LIMIT / 2, false);
}

/** Reads the data archives that were in the release, oldest first. */
async function readKept(publish: Publish): Promise<DataArchive[]> {
  const order: Order = JSON.parse(await readFile(publish.order, "utf8"));
  const found = await readDataIn(publish.keptData);
  return found.sort((a, b) => order.data.indexOf(a.name) - order.data.indexOf(b.name));
}

/** Chooses what to delete after publishing, and takes the packages out of the site. */
async function dropOldVersions(
  publish: Publish, kept: DataArchive[], newData: DataArchive[], old: ListedResort[], next: ListedResort[],
): Promise<ReturnType<typeof chooseDeletions>> {
  const order: Order = JSON.parse(await readFile(publish.order, "utf8"));
  const added = next.map(({ id, version }) => ({ resort: id, version }))
    .filter(({ resort, version }) => !order.packages.includes(archiveName(resort, version)));
  const data = order.data.map((name) => kept.find((archive) => archive.name === name)!);
  const chosen = chooseDeletions([...order.packages.map(readName), ...added], [...data, ...newData], old, next);
  for (const { resort, version } of chosen.deletions.packages) {
    await rm(join(publish.site, "v1/packages", resort, version), { recursive: true });
  }
  return chosen;
}

/** In Markdown. Every name has been checked, so none can have any in it. */
function describeDeletions({ packages, data }: Deletions, onlyCopies: string[]): string {
  const names = new Map<string, string[]>();
  const add = (resort: string, line: string) => names.set(resort, [...(names.get(resort) ?? []), line]);
  for (const { resort, version } of packages) add(resort, `  - Package \`${archiveName(resort, version)}\``);
  for (const { resort, name } of data) add(resort, `  - Data archive \`${name}\``);
  const lines = [...names].sort(([a], [b]) => (a < b ? -1 : 1)).map(([resort, items]) => [`- ${resort}`, ...items].join("\n"));
  return [
    "### Will be deleted after publishing",
    lines.length === 0 ? "Nothing" : lines.join("\n"),
    ...(onlyCopies.length === 0 ? [] : [
      `**Kept only because no newer data archive has all their IDs:** ${onlyCopies.map((name) => `\`${name}\``).join(", ")}`,
    ]),
  ].join("\n\n");
}

/** Makes a data archive for each of these versions, unless the same one has been kept, and returns the new ones. */
async function makeData(publish: Publish, resorts: ListedResort[], kept: DataArchive[], data: string): Promise<DataArchive[]> {
  const made: { archive: DataArchive; bytes: Buffer }[] = [];
  const problems: string[] = [];
  for (const { id, version } of resorts) {
    try {
      const { name, bytes } = packData(id, version, await filesToKeep(join(data, id)));
      const archive = readData(name, bytes);
      checkNothingIsLost(archive, await readFile(join(data, id, "resort.json")), kept);
      if (!kept.some((other) => other.name === name)) made.push({ archive, bytes });
    } catch (error) {
      if (!(error instanceof SiteError)) throw error;
      problems.push(...error.problems.map((problem) => `${id}: ${problem}`));
    }
  }
  if (problems.length > 0) throw new SiteError(problems);
  for (const { archive, bytes } of made) await writeNew(join(publish.newData, archive.name), bytes);
  return made.map(({ archive }) => archive);
}

/** Describes each resort that was built, and each whose build failed after it had made a report. */
async function readBuilt(
  publish: Publish, builds: Build[], outcomes: Map<string, Outcome>, old: Map<string, ListedResort>, data: string,
): Promise<BuiltResort[]> {
  const withReports = builds.filter(({ id }) => outcomes.get(id)!.failure === null || outcomes.get(id)!.report !== null);
  return Promise.all(withReports.map(async ({ id, reason }) => {
    const { failure, report } = outcomes.get(id)!;
    if (failure !== null) return { id, reason, runs: [], lifts: [], live: null, report: report!, failed: true };
    const { runs, lifts } = readResort(await readFile(join(data, id, "resort.json")));
    let live: NamedItem[] | null = null;
    if (old.has(id)) {
      const before = readResort(await readFile(join(publish.site, "v1/packages", id, old.get(id)!.version, "resort.json")));
      live = [...before.runs, ...before.lifts];
    }
    return { id, reason, runs, lifts, live, report: await readFile(join(data, id, "report.txt"), "utf8") };
  }));
}

/** [report] is from this run's build. A build that fails its checks leaves the live version's report on disk. */
async function summaryRow(
  resort: ListedResort, old: ListedResort | undefined, data: string, heldBack: HeldBack[], report: string | null,
): Promise<string> {
  const change = heldBack.some(({ id }) => id === resort.id) ? "Held back" : old === undefined ? "New" : old.version === resort.version ? "None" : "Changed";
  const uncertain = (report === null ? await uncertainPairs(data, resort.id) : pairsIn(report))?.length ?? "Unknown";
  const size = `${(resort.size / 1_000_000).toFixed(1)} MB`;
  return `| ${resort.id} | ${old?.version ?? "None"} | ${resort.version} | ${change} | ${size} | ${uncertain} |`;
}

/** Says whether the old or the new list is online, and stops if it is neither, because the site has changed since. */
export async function whichListIsLive(publish: Publish, address: string): Promise<"old" | "new"> {
  const { bytes } = await readLiveList(address);
  if (bytes?.equals(await readFile(publish.newList))) return "new";
  const old = existsSync(publish.oldList) ? await readFile(publish.oldList) : null;
  if (bytes === null ? old === null : old !== null && bytes.equals(old)) return "old";
  throw new SiteError([`The list at ${address} isn't the one that this run was prepared for. Start a new run`]);
}

/**
 * Keeps the new data archives, then each version in the new list. One that is already in its release must be the same, and
 * is left alone. Stops if a release has something that this run didn't see when it was prepared. For a package, deploying
 * the site would take it offline. For a data archive, IDs could be lost. If this job has run before, some of what it deletes
 * may have gone already.
 */
export async function keep(publish: Publish, packages: Release, data: Release, print: Print): Promise<void> {
  const prepared = new Set([...(await filesIn(join(publish.site, "v1/packages"))).keys()].map((path) => {
    const [resort, version] = path.split("/");
    return archiveName(resort!, version!);
  }));
  const deletions = await readDeletions(publish);
  for (const { resort, version } of deletions.packages) prepared.add(archiveName(resort, version));
  const missing = packages.archives.map(({ name }) => name).filter((name) => !prepared.has(name));
  if (missing.length > 0) {
    throw new SiteError([`The release has versions that this run was prepared without: ${missing.join(", ")}. Start a new run`]);
  }
  const listed = parseList(await readFile(publish.newList)).resorts;
  await keepData(publish, data, listed, new Set(deletions.data.map(({ name }) => name)), print);
  for (const { id, version } of listed) {
    const name = archiveName(id, version);
    const folder = join(publish.site, "v1/packages", id, version);
    const files = new Map<string, Buffer>();
    for (const path of [...(await filesIn(folder)).keys()].sort()) files.set(path, await readFile(join(folder, path)));
    const kept = packages.archives.find((archive) => archive.name === name);
    if (kept === undefined) {
      await packages.add(name, pack(new Map([...files].map(([path, bytes]) => [`${id}/${version}/${path}`, bytes]))));
      print(`${name}: added to the release`);
      continue;
    }
    const keptFiles = await checkArchive(id, version, await packages.download(kept));
    const isSame = keptFiles.size === files.size && [...files].every(([path, bytes]) => keptFiles.get(path)?.equals(bytes));
    if (!isSame) throw new SiteError([`${name} in the release has different contents. A version can't change`]);
    print(`${name}: already in the release`);
  }
}

/** Adds the new data archives to their release, and checks each one there. Everything is checked before anything is added. */
async function keepData(publish: Publish, release: Release, listed: ListedResort[], toDelete: Set<string>, print: Print): Promise<void> {
  const kept = await readDataIn(publish.keptData);
  const added = await readDataIn(publish.newData);
  const seen = new Set([...kept, ...added].map(({ name }) => name));
  const online = release.archives.map(({ name }) => name);
  const unseen = online.filter((name) => !seen.has(name));
  if (unseen.length > 0) {
    throw new SiteError([`The ${DATA.tag} release has archives that this run was prepared without: ${unseen.join(", ")}. Start a new run`]);
  }
  const lost = kept.filter(({ name }) => !online.includes(name) && !toDelete.has(name));
  if (lost.length > 0) {
    throw new SiteError([
      `The ${DATA.tag} release no longer has ${lost.map(({ name }) => name).join(", ")}. Put it back, then start a new run`,
      `To repair it: ${REPAIR}`,
    ]);
  }
  for (const { id, version } of listed) {
    if (![...kept, ...added].some((archive) => archive.resort === id && archive.version === version)) {
      throw new SiteError([`${id}-${version} has no data archive. Start a new run`]);
    }
  }
  for (const archive of added) {
    const resort = await readFile(join(publish.site, "v1/packages", archive.resort, archive.version, "resort.json"));
    const names = new Set(kept.filter((other) => other.resort === archive.resort).map(({ name }) => name).concat(archive.name));
    checkNothingIsLost(archive, resort, await downloadData(release, (name) => names.has(name)));
  }
  for (const { name } of added) {
    if (online.includes(name)) {
      print(`${name}: already in the release`);
      continue;
    }
    const bytes = await readFile(join(publish.newData, name));
    if (!(await release.download(await release.add(name, bytes))).equals(bytes)) {
      throw new SiteError([`${name} isn't the same in the ${DATA.tag} release as what was uploaded. To repair it: ${REPAIR}`]);
    }
    print(`${name}: added to the release`);
  }
}

async function readDeletions(publish: Publish): Promise<Deletions> {
  return JSON.parse(await readFile(publish.deletions, "utf8"));
}

/** Deletes the old versions that the summary named. Everything is checked before anything is deleted. */
export async function deleteOld(publish: Publish, packages: Release, data: Release, address: string, print: Print): Promise<void> {
  const deletions = await readDeletions(publish);
  const newList = await readFile(publish.newList);
  if (!(await readLiveList(address)).bytes?.equals(newList)) {
    throw new SiteError([
      `The list at ${address} isn't this run's new list, so no old versions were deleted. If the publish has been undone, ` +
        "start a new run. Running this one again would publish it again",
    ]);
  }

  const oldPackages = deletions.packages.map(({ resort, version }) => archiveName(resort, version));
  const oldData = deletions.data.map(({ name }) => name);
  const isIn = (release: Release, name: string) => release.archives.some((archive) => archive.name === name);
  const problems: string[] = [];
  const needed = [...parseList(newList).resorts.map(({ id, version }) => ({ resort: id, version })), ...deletions.previous];
  for (const { resort, version } of needed) {
    const name = archiveName(resort, version);
    const isItsData = (other: string) => other.startsWith(`${resort}-${version}-`);
    if (!isIn(packages, name)) problems.push(`${name} isn't in the ${PACKAGES.tag} release, but it is needed`);
    if (!data.archives.some((archive) => isItsData(archive.name))) {
      problems.push(`${resort}-${version} has no data archive in the ${DATA.tag} release, but it is needed`);
    }
    for (const old of [...oldPackages.filter((other) => other === name), ...oldData.filter(isItsData)]) {
      problems.push(`${old} was to be deleted, but it is needed. This is a fault in the code`);
    }
  }
  for (const { name, coveredBy } of deletions.data.filter((archive) => isIn(data, archive.name))) {
    try {
      if (oldData.includes(coveredBy)) throw new SiteError(["it was to be deleted too. This is a fault in the code"]);
      const [newer] = await downloadData(data, (other) => other === coveredBy);
      if (newer === undefined) throw new SiteError([`it isn't in the ${DATA.tag} release`]);
      const lost = idsNotIn(newer.ids, readData(name, await readFile(join(publish.keptData, name))).ids);
      if (lost.length > 0) throw new SiteError([`it lacks ${lost.join(", ")}`]);
    } catch (error) {
      if (!(error instanceof SiteError)) throw error;
      problems.push(`${name} can't be deleted, because ${coveredBy} should have all its IDs: ${error.problems.join(". ")}`);
    }
  }
  if (problems.length > 0) throw new SiteError([...new Set(problems), "No old versions were deleted"]);

  for (const [release, names] of [[packages, oldPackages], [data, oldData]] as const) {
    for (const name of names) {
      if (isIn(release, name)) {
        await release.delete(name);
        print(`${name}: deleted from the ${release.kind.tag} release`);
      } else {
        print(`${name}: had already gone from the ${release.kind.tag} release`);
      }
    }
  }
  if (oldPackages.length + oldData.length === 0) print("There is nothing to delete");
}

/**
 * Returns the lines that say why Wrangler failed. It can also print the account's name, which often has an email address
 * in it, and the workflow's log is public.
 */
export function deployErrors(output: string): string[] {
  return stripVTControlCharacters(output).split("\n").map((line) => line.trim())
    .filter((line) => line.includes("[ERROR]") || /\[code: \d+\]$/.test(line));
}

/** The steps of the publish job that can fail, in order, by their IDs in the workflow. */
export const STEPS: Record<string, string> = {
  setup: "Check the Cloudflare settings",
  live: "Read the live list again",
  keep: "Keep the new versions in the releases",
  files: "Deploy the files with the old list",
  "check-files": "Check the files at the real address",
  list: "Deploy the new list",
  "check-list": "Check the whole site at the real address",
  delete: "Delete old versions",
};

const RETRY = "To carry on, fix the cause and choose **Re-run failed jobs**, unless the error says to start a new run.";

/** Says in Markdown which step failed and what is online. [steps] is the workflow's `steps` context. */
export function explainFailure(steps: Record<string, { outcome: string; outputs?: Record<string, string> }>): string {
  const outcome = (id: string) => steps[id]?.outcome;
  const isBad = (id: string) => ["failure", "cancelled"].includes(outcome(id) ?? "");
  const failed = Object.keys(STEPS).find(isBad);
  let live: string;
  if (outcome("check-list") === "success") {
    live = "**The new list is live and passed its checks.** Some old versions may be left in the releases, and they do no harm. " +
      "Choose **Re-run failed jobs** to finish deleting them, or leave them for the next publish. **If the publish has been " +
      "undone, start a new run instead**, because running this one again would publish it again.";
  } else if (outcome("list") === "success" || steps.live?.outputs?.list === "new") {
    live = "**The new list is live.** If the site is wrong, undo it. If automatic updates are on, first set the variable " +
      "`AUTOMATIC_UPDATES` to `off`, or the next one could publish the same data again. Then, in Cloudflare, go to **Workers & Pages > skimapper > " +
      "Deployments**, and roll back to the last version whose message ends with \"files, old list\". " +
      `If Cloudflare was only slow to update, choose **Re-run failed jobs** to check again.`;
  } else if (isBad("list")) {
    live = `**The new files are live. The new list may be too**, so look at the address. ${RETRY}`;
  } else if (outcome("files") === "success") {
    live = `**The new files are live, but the list hasn't changed**, so phones don't use them yet. ${RETRY}`;
  } else if (isBad("files")) {
    live = `**The list hasn't changed.** The old site should still be live. ${RETRY}`;
  } else if (isBad("live")) {
    live = "**This attempt changed nothing online**, but an earlier one may have, and what is live couldn't be confirmed. " +
      "The error above says why. If the site couldn't be reached, choose **Re-run failed jobs**. If the list has changed, start a new run.";
  } else {
    live = `**This attempt changed nothing online.** ${RETRY}`;
  }
  return `## Not finished\n\nThe step that failed: ${failed === undefined ? "see the log" : STEPS[failed]}.\n\n${live}`;
}

function environment(name: string): string {
  const value = process.env[name];
  if (value === undefined || value === "") throw new SiteError([`${name} isn't set`]);
  return value;
}

function repository(): Repository {
  return { api: process.env.GITHUB_API_URL ?? "https://api.github.com", name: environment("GITHUB_REPOSITORY"), token: environment("GITHUB_TOKEN") };
}

/** Writes to a file that GitHub Actions reads, or prints if this isn't running there. */
async function give(name: "GITHUB_STEP_SUMMARY" | "GITHUB_OUTPUT", text: string): Promise<void> {
  const file = process.env[name];
  if (file === undefined || file === "") console.log(text);
  else await appendFile(file, `${text}\n`);
}

async function main(): Promise<void> {
  const root = join(import.meta.dirname, "../..");
  const { positionals: [step], values } = parseArgs({
    allowPositionals: true,
    options: {
      folder: { type: "string" },
      data: { type: "string", default: join(root, "resort-data") },
      packages: { type: "string" },
      "base-maps": { type: "string" },
      address: { type: "string", default: "http://127.0.0.1:8787" },
      "first-publish": { type: "string", default: "false" },
      "recut-all": { type: "string", default: "false" },
      "build-all": { type: "string", default: "false" },
      resorts: { type: "string", default: "" },
      automatic: { type: "string", default: "false" },
      "deploy-output": { type: "string" },
    },
  });
  const data = resolve(values.data);
  if (step === "check-ids") {
    await checkIds(data);
    return console.log("No resort has uncertain IDs");
  }
  if (step === "explain-failure") return give("GITHUB_STEP_SUMMARY", explainFailure(JSON.parse(environment("STEPS"))));
  if (step === "deploy-errors") {
    if (values["deploy-output"] === undefined) throw new SiteError(["Give the file with Wrangler's output with --deploy-output"]);
    const lines = deployErrors(await readFile(values["deploy-output"], "utf8"));
    return console.log([...lines, "Wrangler couldn't deploy. The rest of its output is left out, because this log is public"].join("\n"));
  }
  if (values.folder === undefined) throw new SiteError(["Give the folder to work in with --folder"]);
  const publish = new Publish(resolve(values.folder));
  switch (step) {
    case "restore": {
      const builds = await restore(publish, await Release.read(PACKAGES, repository()), await Release.read(DATA, repository()), {
        data,
        baseMaps: resolve(values["base-maps"] ?? join(data, ".base-maps")),
        address: values.address,
        firstPublish: values["first-publish"] === "true",
        recutAll: values["recut-all"] === "true",
        buildAll: values["build-all"] === "true",
        resorts: values.resorts,
        automatic: values.automatic === "true",
      }, console.log);
      for (const { id, reason } of builds) console.log(`${id} has to be built. ${reason}`);
      if (builds.length === 0) console.log("No resort has to be built");
      return give("GITHUB_OUTPUT", `build=${builds.map(({ id }) => id).join(" ")}`);
    }
    case "finish": {
      const automatic = values.automatic === "true";
      const { summary, changed, heldBack } = await finish(publish, {
        data,
        packages: resolve(values.packages ?? join(data, ".packages")),
        automatic,
      }, console.log);
      await give("GITHUB_STEP_SUMMARY", summary);
      if (automatic) await give("GITHUB_OUTPUT", `held_back=${heldBack.join(" ")}`);
      return give("GITHUB_OUTPUT", `changed=${changed}`);
    }
    case "check-live":
      return give("GITHUB_OUTPUT", `list=${await whichListIsLive(publish, values.address)}`);
    case "keep":
      return keep(publish, await Release.read(PACKAGES, repository()), await Release.read(DATA, repository()), console.log);
    case "delete-old":
      return deleteOld(publish, await Release.read(PACKAGES, repository()), await Release.read(DATA, repository()), values.address, console.log);
    default:
      throw new SiteError(["Give a step: check-ids, restore, finish, check-live, keep, delete-old, deploy-errors or explain-failure"]);
  }
}

if (import.meta.main) {
  try {
    await main();
  } catch (error) {
    if (!(error instanceof SiteError)) throw error;
    console.error(error.message);
    process.exitCode = 1;
    if (process.env.GITHUB_STEP_SUMMARY) await give("GITHUB_STEP_SUMMARY", `## Stopped\n\n${error.problems.join("\n\n")}`);
  }
}
