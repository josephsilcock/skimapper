import { existsSync } from "node:fs";
import { cp, mkdir, mkdtemp, readdir, readFile, rename, rm, writeFile } from "node:fs/promises";
import { basename, dirname, join, resolve } from "node:path";
import { parseArgs } from "node:util";
import { formatProblems } from "./formats.ts";
import {
  FILE_COUNT_LIMIT, filesIn, HEADERS_FILE, LIST_PATH, type ListedResort, type Manifest, manifestProblems, parse, quote,
  type ResortList, SiteError,
} from "./site.ts";

/** Cloudflare's limit for one of a Worker's static assets. */
const FILE_SIZE_LIMIT = 26_214_400;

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

export interface CheckedPackage {
  listed: ListedResort;
  fileCount: number;
  isNew: boolean;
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

  await addToSite(folders, checked, { formatVersion: 1, resorts: checked.map((resort) => resort.listed) }, print);
}

/** Adds the new packages in [checked] to the site and writes [list]. If there would be too many files, it throws before that. */
export async function addToSite(folders: Folders, checked: CheckedPackage[], list: ResortList, print: (line: string) => void): Promise<void> {
  const added = checked.filter((resort) => resort.isNew);
  const siteFiles = existsSync(folders.site) ? await filesIn(folders.site) : new Map<string, number>();
  siteFiles.delete(HEADERS_FILE);
  siteFiles.delete(LIST_PATH);
  const fileCount = siteFiles.size + 1 + added.reduce((sum, resort) => sum + resort.fileCount, 0);
  if (fileCount > FILE_COUNT_LIMIT) {
    throw new SiteError([`The site would have ${fileCount} files. Cloudflare's limit is ${FILE_COUNT_LIMIT}`]);
  }

  await writeSite(folders, added, `${JSON.stringify(list, null, 2)}\n`);
  for (const { listed, isNew } of checked) {
    print(`${listed.id}: version ${listed.version}, ${listed.size} bytes, ${isNew ? "new" : "already in the site"}`);
  }
  print(`The site in ${folders.site} has ${fileCount} files`);
}

function packageCommand(id?: string): string {
  return `./gradlew :resortJob:run --args="package${id === undefined ? "" : ` ${id}`}"`;
}

export async function resortIds(data: string): Promise<string[]> {
  if (!existsSync(data)) return [];
  return (await readdir(data)).filter((name) => existsSync(join(data, name, "settings.json"))).sort();
}

export async function checkPackage(folders: Folders, id: string): Promise<CheckedPackage> {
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

  const built = join(folders.data, id, "resort.json");
  if (!existsSync(built)) throw new SiteError([`there is no ${built}. Build it, or get the published one with "npm run get-data"`]);
  const resortBytes = await readFile(join(folder, "resort.json"));
  if (!resortBytes.equals(await readFile(built))) {
    throw new SiteError([`resort.json isn't the same as ${built}. ${again}`]);
  }

  const manifest = parse("manifest.json", "manifest", await readFile(join(folder, "manifest.json"))) as Manifest;
  const resort = parse("resort.json", "resort", resortBytes) as { name: string; country: string };
  const area = manifest.baseMapArea;
  if (area === undefined) throw new SiteError([`manifest.json has no baseMapArea. ${again}`]);

  const problems = await manifestProblems(manifest, new Set(sizes.keys()), (path) => readFile(join(folder, path)));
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
    const differences = await differentFiles(folder, published);
    if (differences.length > 0) {
      throw new SiteError(
        differences.map((path) => `${quote(path)} isn't the same as in version ${listed.version} in the site. A version can't change`),
      );
    }
  }
  return { listed, fileCount: sizes.size, isNew };
}

/** Returns the paths of the files that aren't the same in both packages. */
export async function differentFiles(folder: string, published: string): Promise<string[]> {
  const sizes = await filesIn(folder);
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
async function writeSite(folders: Folders, added: CheckedPackage[], list: string): Promise<void> {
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
    await replace(LIST_PATH, list);
  } finally {
    await rm(partial, { recursive: true, force: true });
  }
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
