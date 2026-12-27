import { existsSync } from "node:fs";
import { mkdir, mkdtemp, readFile, rename, rm, writeFile } from "node:fs/promises";
import { basename, dirname, join, resolve } from "node:path";
import { setTimeout } from "node:timers/promises";
import { parseArgs } from "node:util";
import { ADDRESS, liveResorts } from "./live-site.ts";
import { request } from "./request.ts";
import { filesIn, LIST_PATH, type Manifest, manifestProblems, parse, SiteError } from "./site.ts";

/** The resort that the apps include. */
const RESORT = "verbier";
const ATTEMPTS = 5;

/**
 * Puts the live package of the resort that the apps include in [folder], replacing the one that is there only once the
 * new one is complete. After a problem it starts again from the list, because a publish may be under way. [wait] is how
 * long to leave between attempts, in milliseconds.
 */
export async function getPackage(folder: string, address: string, wait: number, print: (line: string) => void): Promise<void> {
  for (let attempt = 1; ; attempt++) {
    try {
      return await getOnce(folder, address, print);
    } catch (error) {
      if (!(error instanceof SiteError)) throw error;
      if (attempt === ATTEMPTS) {
        throw new SiteError([
          ...error.problems,
          `The package of ${RESORT} couldn't be downloaded in ${ATTEMPTS} attempts. Check your connection, and try again in a few minutes`,
        ]);
      }
      print(`${error.message}\nTrying again in ${wait / 1000} seconds`);
      await setTimeout(wait);
    }
  }
}

async function getOnce(folder: string, address: string, print: (line: string) => void): Promise<void> {
  const listed = (await liveResorts(address)).find(({ id }) => id === RESORT);
  if (listed === undefined) throw new SiteError([`${RESORT} isn't in the live resort list`]);
  if (await isComplete(folder, listed.version)) {
    print(`${RESORT}: version ${listed.version} is live, and already in ${folder}`);
    return;
  }

  const live = new URL(listed.package, new URL(LIST_PATH, address));
  async function download(path: string): Promise<Buffer> {
    const url = new URL(path, live);
    const { status, body } = await request(`${url}`, url);
    if (status !== 200) throw new SiteError([`${url} can't be read: status ${status}`]);
    return body;
  }
  const manifestBytes = await download("manifest.json");
  const manifest = parse(`${new URL("manifest.json", live)}`, "manifest", manifestBytes) as Manifest;
  if (manifest.version !== listed.version) {
    throw new SiteError([`${live} has version ${manifest.version}, but the list says ${listed.version}`]);
  }
  const files = new Map([["manifest.json", manifestBytes]]);
  for (const path of Object.keys(manifest.files)) files.set(path, await download(path));
  const problems = await manifestProblems(manifest, new Set(files.keys()), async (path) => files.get(path)!);
  if (problems.length > 0) throw new SiteError(problems.map((problem) => `${live}: ${problem}`));

  await mkdir(dirname(folder), { recursive: true });
  const partial = await mkdtemp(join(dirname(folder), `.${basename(folder)}-`));
  try {
    for (const [path, bytes] of files) {
      await mkdir(dirname(join(partial, path)), { recursive: true });
      await writeFile(join(partial, path), bytes);
    }
    await rm(folder, { recursive: true, force: true });
    await rename(partial, folder);
  } finally {
    await rm(partial, { recursive: true, force: true });
  }
  print(`${RESORT}: downloaded version ${listed.version} to ${folder}`);
}

/** Whether [folder] has every file of this version, undamaged. */
async function isComplete(folder: string, version: string): Promise<boolean> {
  if (!existsSync(join(folder, "manifest.json"))) return false;
  try {
    const manifest = parse("manifest.json", "manifest", await readFile(join(folder, "manifest.json"))) as Manifest;
    if (manifest.version !== version) return false;
    const paths = new Set((await filesIn(folder)).keys());
    return (await manifestProblems(manifest, paths, (path) => readFile(join(folder, path)))).length === 0;
  } catch (error) {
    if (!(error instanceof SiteError)) throw error;
    return false;
  }
}

if (import.meta.main) {
  const { values } = parseArgs({
    options: {
      folder: { type: "string", default: join(import.meta.dirname, "../../resort-data/.published", RESORT) },
      address: { type: "string", default: ADDRESS },
      /** Between attempts, in seconds. */
      wait: { type: "string", default: "15" },
    },
  });
  try {
    await getPackage(resolve(values.folder), values.address, Number(values.wait) * 1000, console.log);
  } catch (error) {
    if (!(error instanceof SiteError)) throw error;
    console.error(error.message);
    process.exitCode = 1;
  }
}
