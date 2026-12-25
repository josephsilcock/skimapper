import { existsSync } from "node:fs";
import { appendFile, copyFile, mkdir, readFile, rename, writeFile } from "node:fs/promises";
import { dirname, join, resolve } from "node:path";
import { parseArgs, stripVTControlCharacters } from "node:util";
import { pack, unpack } from "./archive.ts";
import { parseList, readLiveList } from "./live-list.ts";
import { prepareSite, resortIds } from "./prepare-site.ts";
import { ARCHIVE_LIMIT, Release, type Repository } from "./release.ts";
import {
  FILE_COUNT_LIMIT, filesIn, HEADERS_FILE, LIST_PATH, type ListedResort, type Manifest, manifestProblems, parse, quote,
  SiteError,
} from "./site.ts";
import { describePair, uncertainPairs } from "./uncertain-ids.ts";

/** The steps of .github/workflows/publish.yml that need more than one command. */

type Print = (line: string) => void;

/** What one job of the workflow gives the next. */
export class Publish {
  /** The files to deploy first. Its list is the one that is online now, or missing if there is none. */
  readonly site: string;
  /** The list to deploy second. */
  readonly newList: string;

  constructor(folder: string) {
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
          "if not, and why. Then build the resort again",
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
}

/** Puts every kept version and the list that is online into an empty site, and the base maps that are online in their folder. */
export async function restore(publish: Publish, release: Release, options: RestoreOptions, print: Print): Promise<void> {
  if (existsSync(publish.site)) throw new SiteError([`${publish.site} is already there. Delete it, or choose another folder`]);
  const live = await readLiveList(options.address);
  if (options.firstPublish && live.bytes !== null) {
    throw new SiteError([`There is already a resort list at ${options.address}, so this isn't the first publish. Start again without first_publish`]);
  }
  if (!options.firstPublish && live.bytes === null) {
    throw new SiteError([`The live resort list can't be used. ${live.problem}`, "If nothing has been published yet, start again with first_publish"]);
  }

  const problems: string[] = [];
  for (const archive of release.archives) {
    try {
      const { resort, version } = readName(archive.name);
      const files = await checkArchive(resort, version, await release.download(archive));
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

  if (live.bytes !== null) await writeNew(publish.oldList, live.bytes);
  if (options.recutAll) return;
  const ids = await resortIds(options.data);
  for (const { id, version } of listed.filter((resort) => ids.includes(resort.id))) {
    await mkdir(options.baseMaps, { recursive: true });
    await copyFile(join(publish.site, "v1/packages", id, version, "basemap.pmtiles"), join(options.baseMaps, `${id}.pmtiles`));
  }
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
  /** What the resort job printed when it made the packages. */
  jobOutput: string;
  /** Where the reports can be read on the web, ending with a slash. */
  reports: string;
}

/** Adds the packages to the site, and returns a summary in Markdown and whether there is anything to publish. */
export async function finish(publish: Publish, options: FinishOptions, print: Print): Promise<{ summary: string; changed: boolean }> {
  const oldBytes = existsSync(publish.oldList) ? await readFile(publish.oldList) : null;
  await prepareSite({ data: options.data, packages: options.packages, site: publish.site }, print);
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
  const leaving = [...old.keys()].filter((id) => !next.some((resort) => resort.id === id));
  const rows = await Promise.all(next.map((resort) => summaryRow(resort, old.get(resort.id), options)));
  const warnings = jobWarnings(options.jobOutput);
  const summary = [
    changed ? "## Ready to publish" : "## Nothing to publish\n\nWhat is online already matches this commit, so this run doesn't ask for approval.",
    "| Resort | Live version | New version | Change | Size | Uncertain IDs |\n|---|---|---|---|---|---|\n" + rows.join("\n"),
    ...(leaving.length > 0 ? [`**No longer offered:** ${leaving.join(", ")}. Their files stay online.`] : []),
    `- Versions kept, with any new ones: ${versions.size} of at most ${ARCHIVE_LIMIT}\n` +
      `- Files in the site: ${files.size} of at most ${FILE_COUNT_LIMIT}`,
    warnings === "" ? "The resort job gave no warnings." : `### Warnings from the resort job\n\n<pre>\n${escapeHtml(warnings)}\n</pre>`,
  ].join("\n\n");
  return { summary, changed };
}

async function summaryRow(resort: ListedResort, old: ListedResort | undefined, { data, reports }: FinishOptions): Promise<string> {
  const change = old === undefined ? "New" : old.version === resort.version ? "None" : "Changed";
  const uncertain = (await uncertainPairs(data, resort.id))?.length ?? "Unknown";
  const size = `${(resort.size / 1_000_000).toFixed(1)} MB`;
  return `| ${resort.id} | ${old?.version ?? "None"} | ${resort.version} | ${change} | ${size} | ` +
    `${uncertain} ([report](${reports}${resort.id}/report.txt)) |`;
}

/** Each warning, with the indented lines below it. */
function jobWarnings(output: string): string {
  let isWarning = false;
  return output.split("\n").filter((line) => {
    if (!line.startsWith("  ")) isWarning = line.includes(": warning: ");
    return isWarning;
  }).join("\n");
}

function escapeHtml(text: string): string {
  return text.replaceAll("&", "&amp;").replaceAll("<", "&lt;").replaceAll(">", "&gt;");
}

/** Says whether the old or the new list is online, and stops if it is neither, because the site has changed since. */
export async function whichListIsLive(publish: Publish, address: string): Promise<"old" | "new"> {
  const { bytes } = await readLiveList(address);
  if (bytes?.equals(await readFile(publish.newList))) return "new";
  const old = existsSync(publish.oldList) ? await readFile(publish.oldList) : null;
  if (bytes === null ? old === null : old !== null && bytes.equals(old)) return "old";
  throw new SiteError([`The list at ${address} isn't the one that this run was prepared for. Start a new run`]);
}

/** Keeps each version in the new list in the release. One that is already there must be the same, and is left alone. */
export async function keep(publish: Publish, release: Release, print: Print): Promise<void> {
  for (const { id, version } of parseList(await readFile(publish.newList)).resorts) {
    const name = archiveName(id, version);
    const folder = join(publish.site, "v1/packages", id, version);
    const files = new Map<string, Buffer>();
    for (const path of [...(await filesIn(folder)).keys()].sort()) files.set(path, await readFile(join(folder, path)));
    const kept = release.archives.find((archive) => archive.name === name);
    if (kept === undefined) {
      await release.add(name, pack(new Map([...files].map(([path, bytes]) => [`${id}/${version}/${path}`, bytes]))));
      print(`${name}: added to the release`);
      continue;
    }
    const keptFiles = await checkArchive(id, version, await release.download(kept));
    const isSame = keptFiles.size === files.size && [...files].every(([path, bytes]) => keptFiles.get(path)?.equals(bytes));
    if (!isSame) throw new SiteError([`${name} in the release has different contents. A version can't change`]);
    print(`${name}: already in the release`);
  }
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
  keep: "Keep the new versions in the release",
  files: "Deploy the files with the old list",
  "check-files": "Check the files at the real address",
  list: "Deploy the new list",
  "check-list": "Check the whole site at the real address",
};

const RETRY = "To carry on, fix the cause and choose **Re-run failed jobs**.";

/** Says in Markdown which step failed and what is online. [steps] is the workflow's `steps` context. */
export function explainFailure(steps: Record<string, { outcome: string; outputs?: Record<string, string> }>): string {
  const outcome = (id: string) => steps[id]?.outcome;
  const isBad = (id: string) => ["failure", "cancelled"].includes(outcome(id) ?? "");
  const failed = Object.keys(STEPS).find(isBad);
  let live: string;
  if (outcome("list") === "success" || steps.live?.outputs?.list === "new") {
    live = "**The new list is live.** If the site is wrong, undo it: in Cloudflare, go to **Workers & Pages > skimapper > " +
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
      "job-output": { type: "string" },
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
    case "restore":
      return restore(publish, await Release.read(repository()), {
        data,
        baseMaps: resolve(values["base-maps"] ?? join(data, ".base-maps")),
        address: values.address,
        firstPublish: values["first-publish"] === "true",
        recutAll: values["recut-all"] === "true",
      }, console.log);
    case "finish": {
      const { GITHUB_SERVER_URL: server, GITHUB_REPOSITORY: name, GITHUB_SHA: commit } = process.env;
      const { summary, changed } = await finish(publish, {
        data,
        packages: resolve(values.packages ?? join(data, ".packages")),
        jobOutput: values["job-output"] === undefined ? "" : await readFile(values["job-output"], "utf8"),
        reports: commit === undefined ? "resort-data/" : `${server}/${name}/blob/${commit}/resort-data/`,
      }, console.log);
      await give("GITHUB_STEP_SUMMARY", summary);
      return give("GITHUB_OUTPUT", `changed=${changed}`);
    }
    case "check-live":
      return give("GITHUB_OUTPUT", `list=${await whichListIsLive(publish, values.address)}`);
    case "keep":
      return keep(publish, await Release.read(repository()), console.log);
    default:
      throw new SiteError(["Give a step: check-ids, restore, finish, check-live, keep, deploy-errors or explain-failure"]);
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
