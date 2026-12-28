import { parse, SiteError } from "./site.ts";

const ID = /^(run|lift)-[0-9a-f]{12}$/;
const LAYOUT = /^([^]*?\n"entries":\[\n)([^]+)(\n\]\n\}\n)$/;

interface Entry {
  id: string;
  state: "in use" | "gone" | "replaced";
  before?: string;
  replacedBy?: string;
}

/** Every run and lift ID that a resort has had, as the resort job writes them in `ids.json`. */
export interface IdList {
  /** The file's text before and after its entries. */
  start: string;
  end: string;
  /** The line of each entry, exactly as it is in the file, by its ID. */
  lines: Map<string, string>;
}

/** Reads `ids.json`, and refuses a format or a layout that isn't known, because entries could then be missed. */
export function parseIdList(bytes: Uint8Array): IdList {
  const fail = (problem: string): never => {
    throw new SiteError([`ids.json ${problem}`]);
  };
  let text = "";
  let version: unknown;
  let entries: Entry[] = [];
  try {
    text = new TextDecoder("utf-8", { fatal: true, ignoreBOM: true }).decode(bytes);
    ({ formatVersion: version, entries } = JSON.parse(text));
  } catch {
    fail("isn't valid JSON");
  }
  if (version !== 1) fail(`has an unknown format version, ${JSON.stringify(version)}`);
  const [, start, body, end] = LAYOUT.exec(text) ?? fail("has an unknown layout");
  const lines = body!.split(",\n");
  if (!Array.isArray(entries) || entries.length !== lines.length) fail("has an unknown layout");

  const list: IdList = { start: start!, end: end!, lines: new Map() };
  for (const [index, line] of lines.entries()) {
    const entry = entryIn(line) ?? fail("has an unknown layout");
    if (typeof entry.id !== "string" || !ID.test(entry.id) || entry.id !== entries[index]?.id) fail("has an ID that isn't a run's or a lift's");
    if (!["in use", "gone", "replaced"].includes(entry.state)) fail(`has an unknown state for ${entry.id}`);
    if ((entry.state === "replaced") !== (entry.replacedBy !== undefined)) fail(`has the wrong state for ${entry.id}`);
    if (list.lines.has(entry.id)) fail(`has ${entry.id} twice`);
    list.lines.set(entry.id, line);
  }
  return list;
}

function entryIn(line: string): Entry | undefined {
  try {
    return JSON.parse(line) ?? undefined;
  } catch {
    return undefined;
  }
}

/**
 * Returns the text of [base] with every ID that is only in [others] added, as gone unless it was replaced. [others] has
 * the newest first, which gives the details. If there is nothing to add, the text is exactly what it was.
 */
export function mergeIdLists(base: IdList, others: IdList[]): string {
  const lines = new Map(base.lines);
  for (const other of others) {
    for (const [id, line] of other.lines) {
      if (lines.has(id)) continue;
      // What it was in an earlier build says nothing about the build before the next one.
      const { before: _, ...entry } = JSON.parse(line) as Entry;
      lines.set(id, JSON.stringify({ ...entry, state: entry.state === "replaced" ? "replaced" : "gone" }));
    }
  }
  const sorted = lines.size === base.lines.size ? [...lines] : [...lines].sort(([a], [b]) => (a < b ? -1 : 1));
  return base.start + sorted.map(([, line]) => line).join(",\n") + base.end;
}

/** Returns the IDs in [other] that [list] lacks. */
export function idsNotIn(list: IdList, other: IdList): string[] {
  return [...other.lines.keys()].filter((id) => !list.lines.has(id)).sort();
}

export interface NamedItem {
  id: string;
  name?: string;
  isFreeride?: true;
}

export interface ResortItems {
  /** Without the freeride runs. */
  runs: NamedItem[];
  lifts: NamedItem[];
  freeride: NamedItem[];
}

/** Reads the runs and lifts in a `resort.json`. */
export function readResort(bytes: Uint8Array): ResortItems {
  const { runs, lifts, freeride } = parse("resort.json", "resort", bytes) as {
    runs: NamedItem[]; lifts: NamedItem[]; freeride?: { runs: NamedItem[] };
  };
  return { runs, lifts, freeride: (freeride?.runs ?? []).map(({ id, name }) => ({ id, name, isFreeride: true })) };
}

/** Returns the IDs that [list] should have but doesn't: those in [resort], and those in each of [kept]. */
export function missingIds(list: IdList, resort: Uint8Array, kept: IdList[]): string[] {
  const { runs, lifts, freeride } = readResort(resort);
  const expected = new Set([...runs, ...lifts, ...freeride].map(({ id }) => id));
  for (const { lines } of kept) for (const id of lines.keys()) expected.add(id);
  return [...expected].filter((id) => !list.lines.has(id)).sort();
}
