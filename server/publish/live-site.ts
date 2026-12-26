import { request } from "./request.ts";
import { type ListedResort, SiteError } from "./site.ts";
import { parseList, readLiveList } from "./live-list.ts";

export const ADDRESS = "https://skimapper.skimapper-app.workers.dev";

/** Returns the resorts that are online, and stops if there is no list. */
export async function liveResorts(address: string): Promise<ListedResort[]> {
  const live = await readLiveList(address);
  if (live.bytes === null) throw new SiteError([`The live resort list can't be used. ${live.problem}`]);
  return parseList(live.bytes).resorts;
}

/** Returns the `resort.json` of a version that has been published, or null if it isn't online. */
export async function liveResortFile(address: string, id: string, version: string): Promise<Buffer | null> {
  const url = new URL(`v1/packages/${id}/${version}/resort.json`, address);
  const { status, body } = await request(`${url}`, url);
  if (status === 404) return null;
  if (status !== 200) throw new SiteError([`${url} can't be read: status ${status}. Try again later`]);
  return body;
}
