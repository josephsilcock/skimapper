import { createHash } from "node:crypto";
import type { Dirent } from "node:fs";
import { lstat, readdir } from "node:fs/promises";
import { join } from "node:path";
import { type Format, formatProblems } from "./formats.ts";

/** Cloudflare reads this file and doesn't publish it. */
export const HEADERS_FILE = "_headers";
export const LIST_PATH = "v1/resorts.json";

/** Cloudflare's limit for the free plan. */
export const FILE_COUNT_LIMIT = 20_000;

export interface Area {
  west: number;
  south: number;
  east: number;
  north: number;
}

export interface Manifest {
  version: string;
  files: Record<string, string>;
  baseMapArea?: Area;
}

export interface ListedResort {
  id: string;
  name: string;
  country: string;
  area: Area;
  version: string;
  size: number;
  package: string;
}

export interface ResortList {
  formatVersion: 1;
  resorts: ListedResort[];
}

/** Problems to explain to the person running the command, without a stack trace. */
export class SiteError extends Error {
  readonly problems: string[];

  constructor(problems: string[]) {
    super(problems.join("\n"));
    this.problems = problems;
  }
}

/** Returns the size of each file by its path. Links are refused, because they can lead outside the folder. */
export async function filesIn(folder: string): Promise<Map<string, number>> {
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

export function parse(path: string, format: Format, bytes: Uint8Array): unknown {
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

/** Checks a package's files against its manifest. [paths] has every file in the package. */
export async function manifestProblems(
  manifest: Manifest,
  paths: Set<string>,
  read: (path: string) => Promise<Uint8Array>,
): Promise<string[]> {
  const problems: string[] = [];
  const expected = new Map(Object.entries(manifest.files));
  for (const path of paths) {
    if (path !== "manifest.json" && !expected.has(path)) problems.push(`${quote(path)} isn't in manifest.json`);
  }
  for (const [path, checksum] of expected) {
    if (!paths.has(path)) problems.push(`${quote(path)} is in manifest.json, but there is no such file`);
    else if (sha256(await read(path)) !== checksum) {
      problems.push(`${quote(path)} doesn't match its checksum in manifest.json`);
    }
  }
  return problems;
}

export function sha256(bytes: Uint8Array): string {
  return createHash("sha256").update(bytes).digest("hex");
}

/** Keeps characters that could change the terminal out of the output. */
export function quote(path: string): string {
  return JSON.stringify(path);
}
