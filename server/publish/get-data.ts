import { existsSync } from "node:fs";
import { join, resolve } from "node:path";
import { parseArgs } from "node:util";
import { checkLiveData, downloadData, prepareData } from "./data-archives.ts";
import { ADDRESS, liveResortFile, liveResorts } from "./live-site.ts";
import { resortIds } from "./prepare-site.ts";
import { DATA, PACKAGES, Release, type Repository } from "./release.ts";
import { SiteError } from "./site.ts";

/**
 * Puts the published files of these resorts, or of every resort in [data] if there are none, in their folders, replacing
 * what is there. The ID lists are what the publish workflow would start from. It only reads what is online.
 */
export async function getData(
  data: string, chosen: string[], address: string, repository: Repository, print: (line: string) => void,
): Promise<void> {
  const known = await resortIds(data);
  const unknown = chosen.filter((id) => !known.includes(id));
  if (unknown.length > 0) throw new SiteError(unknown.map((id) => `There is no ${join(data, id, "settings.json")}`));
  const ids = chosen.length === 0 ? known : [...new Set(chosen)];

  const listed = (await liveResorts(address)).filter(({ id }) => ids.includes(id));
  const packages = await Release.read(PACKAGES, repository);
  const release = await Release.read(DATA, repository);
  const isFor = (id: string) => (name: string) => name.startsWith(`${id}-`) && /^[0-9a-f]{16}[-.]/.test(name.slice(id.length + 1));
  const kept = await downloadData(release, (name) => ids.some((id) => isFor(id)(name)));
  checkLiveData(listed, kept, release);
  await prepareData({
    data,
    ids,
    listed,
    kept,
    packaged: new Set(ids.filter((id) => packages.archives.some(({ name }) => isFor(id)(name)))),
    resortFile: (id, version) => liveResortFile(address, id, version),
  });
  for (const id of ids) {
    const live = listed.find((resort) => resort.id === id);
    if (live !== undefined) print(`${id}: has the files of version ${live.version}, which is live`);
    else if (kept.some(({ resort }) => resort === id)) print(`${id}: isn't live, so it has the files of its newest version`);
    else print(`${id}: is new, so there is nothing to get`);
  }
}

if (import.meta.main) {
  const { positionals, values } = parseArgs({
    allowPositionals: true,
    options: {
      data: { type: "string", default: join(import.meta.dirname, "../../resort-data") },
      address: { type: "string", default: ADDRESS },
    },
  });
  try {
    const api = process.env.GITHUB_API_URL ?? "https://api.github.com";
    const name = process.env.GITHUB_REPOSITORY ?? "josephsilcock/skimapper";
    if (!existsSync(values.data)) throw new SiteError([`There is no folder ${values.data}`]);
    await getData(resolve(values.data), positionals, values.address, { api, name }, console.log);
  } catch (error) {
    if (!(error instanceof SiteError)) throw error;
    console.error(error.message);
    process.exitCode = 1;
  }
}
