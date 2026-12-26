import { request } from "./request.ts";
import { LIST_PATH, parse, type ResortList, SiteError } from "./site.ts";

export interface LiveList {
  /** The exact contents, or null if the address answers with anything that isn't a valid list. */
  bytes: Buffer | null;
  /** Why there is no valid list. */
  problem: string;
}

/** Throws if the site can't be reached or has a fault, because that doesn't show whether it has a list. */
export async function readLiveList(address: string): Promise<LiveList> {
  const list = new URL(LIST_PATH, address);
  const { status, body } = await request(`${list}`, list);
  if (status === 429 || status >= 500) throw new SiteError([`${list} can't be read: status ${status}. Try again later`]);
  if (status !== 200) return { bytes: null, problem: `${list} gives status ${status}` };
  try {
    parse(`${list}`, "resort-list", body);
    return { bytes: body, problem: "" };
  } catch (error) {
    if (!(error instanceof SiteError)) throw error;
    return { bytes: null, problem: error.message };
  }
}

export function parseList(bytes: Uint8Array): ResortList {
  return parse("The resort list", "resort-list", bytes) as ResortList;
}
