import { createHash } from "node:crypto";
import { type Dirent, existsSync } from "node:fs";
import { cp, lstat, mkdir, mkdtemp, readdir, readFile, rename, rm, writeFile } from "node:fs/promises";
import { basename, dirname, join, resolve } from "node:path";
import { parseArgs } from "node:util";
import { type Format, formatProblems } from "./formats.ts";

/** Cloudflare's limits for a Worker's static assets. The second is the free plan's. */
const FILE_SIZE_LIMIT = 26_214_400;
const FILE_COUNT_LIMIT = 20_000;

const HEADERS_FILE = "_headers";
const HEADERS = `/*
  X-Content-Type-Options: nosniff
/v1/packages/*
  Cache-Control: public, max-age=31536000, immutable
`;

export interface Folders {
  /** Has a folder for each resort, with its settings and resort file. */
  data: string;
  packages: string;
  site: string;
}

interface Area {
  west: number;
  south: number;
  east: number;
  north: number;
}

interface Manifest {
  version: string;
  files: Record<string, string>;
  baseMapArea?: Area;
}

interface ListedResort {
  id: string;
  name: string;
  country: string;
  area: Area;
  version: string;
  size: number;
  package: string;
}

interface CheckedPackage {
  listed: ListedResort;
  fileCount: number;
  isNew: boolean;
}

/** Problems to explain to the person running the command, without a stack trace. */
class SiteError extends Error {
  readonly problems: string[];

  constructor(problems: string[]) {
    super(problems.join("\n"));
    this.problems = problems;
  }
}

/** Adds the packages to the site and writes its list. If anything is wrong, it throws before it changes the site. */
export async function prepareSite(folders: Folders, print: (line: string) => void): Promise<void> {
  const ids = await resortIds(folders.data);
  if (ids.length === 0) throw new SiteError([`There are no resorts in ${folders.data}`]);
  if (!ids.some((id) => existsSync(join(folders.packages, id)))) {
    throw new SiteError([`There are no packages in ${folders.packages}. Make them with:\n${packageCommand()}`]);
  }

  const checked: CheckedPackage[] = [];
  const problems: string[] = [];
  for (const id of ids) {
    try {
      checked.push(await checkPackage(folders, id));
    } catch (error) {
      if (!(error instanceof SiteError)) throw error;
      problems.push(...error.problems.map((problem) => `${id}: ${problem}`));
    }
  }
  if (problems.length > 0) throw new SiteError(problems);

  const list = { formatVersion: 1, resorts: checked.map((resort) => resort.listed) };
  const added = checked.filter((resort) => resort.isNew);
  const siteFiles = existsSync(folders.site) ? await filesIn(folders.site) : new Map<string, number>();
  // Cloudflare reads the headers file and doesn't publish it.
  siteFiles.delete(HEADERS_FILE);
  const listPath = "v1/resorts.json";
  siteFiles.delete(listPath);
  const fileCount = siteFiles.size + 1 + added.reduce((sum, resort) => sum + resort.fileCount, 0);
  if (fileCount > FILE_COUNT_LIMIT) {
    throw new SiteError([`The site would have ${fileCount} files. Cloudflare's limit is ${FILE_COUNT_LIMIT}`]);
  }

  await writeSite(folders, added, listPath, `${JSON.stringify(list, null, 2)}\n`);
  for (const { listed, isNew } of checked) {
    print(`${listed.id}: version ${listed.version}, ${listed.size} bytes, ${isNew ? "new" : "already in the site"}`);
  }
  print(`The site in ${folders.site} has ${fileCount} files`);
}

function packageCommand(id?: string): string {
  return `./gradlew :resortJob:run --args="package${id === undefined ? "" : ` ${id}`}"`;
}

async function resortIds(data: string): Promise<string[]> {
  if (!existsSync(data)) return [];
  return (await readdir(data)).filter((name) => existsSync(join(data, name, "settings.json"))).sort();
}

async function checkPackage(folders: Folders, id: string): Promise<CheckedPackage> {
  const folder = join(folders.packages, id);
  const again = `Make the package again with:\n${packageCommand(id)}`;
  if (!existsSync(folder)) throw new SiteError([`there is no package. ${again}`]);

  const sizes = await filesIn(folder);
  const tooLarge = [...sizes].filter(([, size]) => size > FILE_SIZE_LIMIT);
  if (tooLarge.length > 0) {
    throw new SiteError(
      tooLarge.map(([path, size]) => `${quote(path)} is ${size} bytes. Cloudflare's limit is ${FILE_SIZE_LIMIT}`),
    );
  }
  for (const path of ["manifest.json", "resort.json"]) {
    if (!sizes.has(path)) throw new SiteError([`${path} is missing. ${again}`]);
  }

  const committed = join(folders.data, id, "resort.json");
  if (!existsSync(committed)) throw new SiteError([`there is no ${committed}. Build it, or restore it from Git`]);
  const resortBytes = await readFile(join(folder, "resort.json"));
  if (!resortBytes.equals(await readFile(committed))) {
    throw new SiteError([`resort.json isn't the same as ${committed}. ${again}`]);
  }

  const manifest = parse("manifest.json", "manifest", await readFile(join(folder, "manifest.json"))) as Manifest;
  const resort = parse("resort.json", "resort", resortBytes) as { name: string; country: string };
  const area = manifest.baseMapArea;
  if (area === undefined) throw new SiteError([`manifest.json has no baseMapArea. ${again}`]);

  const problems: string[] = [];
  const expected = new Map(Object.entries(manifest.files));
  for (const path of sizes.keys()) {
    if (path !== "manifest.json" && !expected.has(path)) problems.push(`${quote(path)} isn't in manifest.json`);
  }
  for (const [path, checksum] of expected) {
    if (!sizes.has(path)) problems.push(`${quote(path)} is in manifest.json, but there is no such file`);
    else if (sha256(await readFile(join(folder, path))) !== checksum) {
      problems.push(`${quote(path)} doesn't match its checksum in manifest.json`);
    }
  }
  if (problems.length > 0) throw new SiteError(problems);

  const listed: ListedResort = {
    id,
    name: resort.name,
    country: resort.country,
    area: { west: area.west, south: area.south, east: area.east, north: area.north },
    version: manifest.version,
    size: sizes.values().reduce((sum, size) => sum + size, 0),
    package: `packages/${id}/${manifest.version}/`,
  };
  const listProblems = formatProblems("resort-list", { formatVersion: 1, resorts: [listed] });
  if (listProblems.length > 0) throw new SiteError(listProblems.map((problem) => `the resort list: ${problem}`));

  const published = join(folders.site, "v1", listed.package);
  const isNew = !existsSync(published);
  if (!isNew) {
    const differences = await differentFiles(folder, sizes, published);
    if (differences.length > 0) {
      throw new SiteError(
        differences.map((path) => `${quote(path)} isn't the same as in version ${listed.version} in the site. A version can't change`),
      );
    }
  }
  return { listed, fileCount: sizes.size, isNew };
}

/** Returns the size of each file by its path. Links are refused, because they can lead outside the folder. */
async function filesIn(folder: string): Promise<Map<string, number>> {
  const found = new Map<string, number>();
  const problems: string[] = [];
  async function look(entries: Dirent[], parent: string): Promise<void> {
    for (const entry of entries) {
      const path = `${parent}${entry.name}`;
      if (entry.isDirectory()) await look(await readdir(join(folder, path), { withFileTypes: true }), `${path}/`);
      else if (entry.isFile()) found.set(path, (await lstat(join(folder, path))).size);
      else problems.push(`${quote(path)} is a link or a special file`);
    }
  }
  if (!(await lstat(folder)).isDirectory()) throw new SiteError([`${folder} isn't a folder`]);
  await look(await readdir(folder, { withFileTypes: true }), "");
  if (problems.length > 0) throw new SiteError(problems);
  return found;
}

function parse(path: string, format: Format, bytes: Buffer): unknown {
  let contents: unknown;
  try {
    contents = JSON.parse(new TextDecoder("utf-8", { fatal: true, ignoreBOM: true }).decode(bytes));
  } catch {
    throw new SiteError([`${path} isn't valid JSON`]);
  }
  const problems = formatProblems(format, contents);
  if (problems.length > 0) throw new SiteError(problems.map((problem) => `${path}: ${problem}`));
  return contents;
}

async function differentFiles(folder: string, sizes: Map<string, number>, published: string): Promise<string[]> {
  const publishedSizes = await filesIn(published);
  const different: string[] = [];
  for (const path of new Set([...sizes.keys(), ...publishedSizes.keys()])) {
    const isSame = sizes.get(path) === publishedSizes.get(path) &&
      (await readFile(join(folder, path))).equals(await readFile(join(published, path)));
    if (!isSame) different.push(path);
  }
  return different;
}

/** Moves each new thing into place when it is complete, and the list last, so that stopping never breaks the site. */
async function writeSite(folders: Folders, added: CheckedPackage[], listPath: string, list: string): Promise<void> {
  await mkdir(dirname(folders.site), { recursive: true });
  // Beside the site and not in it, because everything in the site is published.
  const partial = await mkdtemp(join(dirname(folders.site), `${basename(folders.site)}.partial-`));
  try {
    async function replace(path: string, contents: string): Promise<void> {
      const file = join(folders.site, path);
      if (existsSync(file) && (await readFile(file, "utf8")) === contents) return;
      await mkdir(dirname(file), { recursive: true });
      await writeFile(join(partial, "file"), contents);
      await rename(join(partial, "file"), file);
    }

    await replace(HEADERS_FILE, HEADERS);
    for (const { listed } of added) {
      const finished = join(folders.site, "v1", listed.package);
      await cp(join(folders.packages, listed.id), join(partial, listed.id), { recursive: true });
      await mkdir(dirname(finished), { recursive: true });
      await rename(join(partial, listed.id), finished);
    }
    await replace(listPath, list);
  } finally {
    await rm(partial, { recursive: true, force: true });
  }
}

function sha256(bytes: Buffer): string {
  return createHash("sha256").update(bytes).digest("hex");
}

/** Keeps characters that could change the terminal out of the output. */
function quote(path: string): string {
  return JSON.stringify(path);
}

if (import.meta.main) {
  const root = join(import.meta.dirname, "../..");
  const { values } = parseArgs({
    options: { data: { type: "string" }, packages: { type: "string" }, site: { type: "string" } },
  });
  const data = resolve(values.data ?? join(root, "resort-data"));
  try {
    await prepareSite(
      {
        data,
        packages: resolve(values.packages ?? join(data, ".packages")),
        site: resolve(values.site ?? join(root, "server/site")),
      },
      console.log,
    );
  } catch (error) {
    if (!(error instanceof SiteError)) throw error;
    console.error(`${error.message}\nThe site hasn't changed`);
    process.exitCode = 1;
  }
}
