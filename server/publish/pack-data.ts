import { mkdir, readFile, writeFile } from "node:fs/promises";
import { join, resolve } from "node:path";
import { parseArgs } from "node:util";
import { checkNothingIsLost, filesToKeep, packData, readData } from "./data-archives.ts";
import { ADDRESS, liveResortFile, liveResorts } from "./live-site.ts";
import { DATA } from "./release.ts";
import { SiteError } from "./site.ts";

/**
 * Makes the data archive of each version that is live, from a folder with the files that it was built from. If any resort's
 * files aren't the ones that are live, it writes nothing. Returns the names of the archives.
 */
export async function packLiveData(data: string, output: string, address: string): Promise<string[]> {
  const archives: { name: string; bytes: Buffer }[] = [];
  const problems: string[] = [];
  for (const { id, version } of await liveResorts(address)) {
    try {
      const file = join(data, id, "resort.json");
      const resort = await readFile(file).catch(() => null);
      if (resort === null) throw new SiteError([`there is no ${file}`]);
      if (!(await liveResortFile(address, id, version))?.equals(resort)) throw new SiteError([`${file} isn't the same as the live one`]);
      const archive = packData(id, version, await filesToKeep(join(data, id)));
      checkNothingIsLost(readData(archive.name, archive.bytes), resort, []);
      archives.push(archive);
    } catch (error) {
      if (!(error instanceof SiteError)) throw error;
      problems.push(...error.problems.map((problem) => `${id}: ${problem}`));
    }
  }
  if (archives.length === 0 && problems.length === 0) problems.push("No resorts are live");
  if (problems.length > 0) throw new SiteError(problems);
  await mkdir(output, { recursive: true });
  for (const { name, bytes } of archives) await writeFile(join(output, name), bytes);
  return archives.map(({ name }) => name);
}

if (import.meta.main) {
  const { values } = parseArgs({
    options: { data: { type: "string" }, output: { type: "string" }, address: { type: "string", default: ADDRESS } },
  });
  try {
    if (values.data === undefined || values.output === undefined) {
      throw new SiteError(["Give the folder with the old files with --data, and one for the archives with --output"]);
    }
    const output = resolve(values.output);
    const names = await packLiveData(resolve(values.data), output, values.address);
    console.log(`Made these in ${output}:\n${names.map((name) => `  ${name}`).join("\n")}\n`);
    console.log(`Nothing has been uploaded. The text for the ${DATA.tag} release, titled "${DATA.title}":\n\n${DATA.description}`);
  } catch (error) {
    if (!(error instanceof SiteError)) throw error;
    console.error(`${error.message}\nNo archives were made`);
    process.exitCode = 1;
  }
}
