import { readFile } from "node:fs/promises";
import { SiteError } from "./site.ts";

/** What the resort job says happened to one resort, from `Outcome.kt`. Its text can have names from OpenSkiData in it. */
export interface Outcome {
  failure: { message: string } | null;
  /** What looks wrong in the new build, compared with the live version. */
  findings: Finding[];
  report: string | null;
}

export interface Finding {
  problem: string;
  /** The runs or lifts that it is about. */
  items: string[];
}

/** Reads what the job wrote for these resorts, and stops if anything is missing, because a check could have been missed. */
export async function readOutcomes(file: string, ids: string[]): Promise<Map<string, Outcome>> {
  if (ids.length === 0) return new Map();
  let outcomes: Record<string, Outcome>;
  try {
    outcomes = JSON.parse(await readFile(file, "utf8"));
  } catch {
    throw new SiteError([`${file} is missing or can't be read, so what the resort job found isn't known`]);
  }
  return new Map(ids.map((id) => {
    const outcome = outcomes[id];
    if (outcome === undefined) throw new SiteError([`${file} doesn't have ${id}, so what the resort job found isn't known`]);
    return [id, outcome];
  }));
}
