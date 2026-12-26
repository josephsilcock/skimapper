import { readFile } from "node:fs/promises";
import { join, resolve } from "node:path";
import { setTimeout } from "node:timers/promises";
import { parseArgs } from "node:util";
import { request } from "./request.ts";
import { filesIn, HEADERS_FILE, LIST_PATH, sha256, SiteError } from "./site.ts";

const LIST_CACHING = "public, max-age=0, must-revalidate";
const PACKAGE_CACHING = "public, max-age=31536000, immutable";
const AT_ONCE = 8;

interface Expected {
  path: string;
  /** Null if the address must give 404. */
  file: { checksum: string; caching: string } | null;
}

/**
 * Compares the site in [folder] with the one at [address], and throws with every difference.
 * What is wrong is tried again until [wait] milliseconds have passed, because Cloudflare doesn't update everywhere at once.
 */
export async function checkSite(folder: string, address: string, wait: number, print: (line: string) => void): Promise<void> {
  let remaining = await expectedFrom(folder);
  const total = remaining.length;
  const deadline = Date.now() + wait;
  for (;;) {
    const differences = await differencesIn(remaining, address);
    if (differences.size === 0) break;
    const left = deadline - Date.now();
    if (left <= 0) throw new SiteError([...differences.values()]);
    print(`${differences.size} of ${total} checks don't pass yet. Trying them again for up to ${Math.ceil(left / 1000)} seconds`);
    await setTimeout(Math.min(left, 10_000));
    remaining = [...differences.keys()];
  }
  print(`${address} matches ${folder}: ${total} addresses checked`);
}

async function expectedFrom(folder: string): Promise<Expected[]> {
  const paths = [...(await filesIn(folder)).keys()].filter((path) => path !== HEADERS_FILE);
  const packages = paths.filter((path) => path !== LIST_PATH);
  if (packages.length === 0) throw new SiteError([`There are no packages in ${folder}`]);
  const expected: Expected[] = [];
  for (const path of paths) {
    const caching = path === LIST_PATH ? LIST_CACHING : PACKAGE_CACHING;
    expected.push({ path, file: { checksum: sha256(await readFile(join(folder, path))), caching } });
  }
  const unknown = ["v1/nothing-here.json", `${packages[0]!.split("/").slice(0, 4).join("/")}/nothing-here.json`];
  if (!paths.includes(LIST_PATH)) unknown.push(LIST_PATH);
  return [...expected, ...unknown.map((path) => ({ path, file: null }))];
}

async function differencesIn(expected: Expected[], address: string): Promise<Map<Expected, string>> {
  const differences = new Map<Expected, string>();
  const waiting = expected.values();
  // The workers share one iterator, so each takes the next thing that none has taken.
  await Promise.all(Array.from({ length: AT_ONCE }, async () => {
    for (const item of waiting) {
      const difference = await differenceIn(item, address);
      if (difference !== null) differences.set(item, difference);
    }
  }));
  return differences;
}

async function differenceIn({ path, file }: Expected, address: string): Promise<string | null> {
  const url = new URL(path, address);
  let answer;
  try {
    answer = await request(`${url}`, url);
  } catch (error) {
    if (!(error instanceof SiteError)) throw error;
    return error.message;
  }
  const status = file === null ? 404 : 200;
  if (answer.status !== status) return `${url} gives status ${answer.status}, not ${status}`;
  if (file === null) return null;
  if (sha256(answer.body) !== file.checksum) return `${url} has different contents`;
  const caching = answer.headers.get("Cache-Control");
  return caching === file.caching ? null : `${url} has the caching header ${JSON.stringify(caching)}, not "${file.caching}"`;
}

if (import.meta.main) {
  const { values } = parseArgs({
    options: {
      site: { type: "string", default: join(import.meta.dirname, "../site") },
      address: { type: "string", default: "http://127.0.0.1:8787" },
      /** In seconds. */
      wait: { type: "string", default: "300" },
    },
  });
  try {
    await checkSite(resolve(values.site), values.address, Number(values.wait) * 1000, console.log);
  } catch (error) {
    if (!(error instanceof SiteError)) throw error;
    console.error(`${error.message}\n${values.address} doesn't match the site`);
    process.exitCode = 1;
  }
}
