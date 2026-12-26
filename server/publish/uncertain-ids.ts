import { existsSync } from "node:fs";
import { readFile } from "node:fs/promises";
import { join } from "node:path";

const TITLE = "Uncertain, so given a new ID: ";
const PLACE = String.raw`((?:run|lift)-[0-9a-f]{12}), (.*), starts at (-?[\d.E-]+), (-?[\d.E-]+)`;
const PAIR = new RegExp(String.raw`^${PLACE}\. It may be ${PLACE}$`);

/** Returns the lines of a resort's report that list a pair, or null if there is no report or it has no such section. */
export async function uncertainPairs(data: string, id: string): Promise<string[] | null> {
  const file = join(data, id, "report.txt");
  return existsSync(file) ? pairsIn(await readFile(file, "utf8")) : null;
}

/** Returns the lines of a report that list a pair, or null if it has no such section. */
export function pairsIn(report: string): string[] | null {
  const lines = report.split("\n");
  const title = lines.findIndex((line) => line.startsWith(TITLE));
  if (title < 0) return null;
  const after = lines.slice(title + 1);
  const end = after.findIndex((line) => !line.startsWith("  "));
  const pairs = (end < 0 ? after : after.slice(0, end)).map((line) => line.slice(2));
  return String(pairs.length) === lines[title]!.slice(TITLE.length) ? pairs : null;
}

/** Explains a pair in Markdown, with what to copy into the resort's settings. It never suggests the answer. */
export function describePair(line: string): string {
  const [, newId, newName, newLatitude, newLongitude, oldId, oldName, oldLatitude, oldLongitude] = PAIR.exec(line) ?? [];
  if (newId === undefined) return `- ${code(line)}`;
  const place = (id: string, name: string, latitude: string, longitude: string) =>
    `${code(`${id}, ${name}`)} ([map](https://openskimap.org/#17/${Number(latitude)}/${Number(longitude)}))`;
  return [
    `- New: ${place(newId, newName!, newLatitude!, newLongitude!)}`,
    `  May be: ${place(oldId!, oldName!, oldLatitude!, oldLongitude!)}`,
    "",
    "  ```",
    `  { "old": "${oldId}", "new": "${newId}", "same": TRUE_OR_FALSE, "reason": "WHY" }`,
    "  ```",
  ].join("\n");
}

/** Shows text from OpenSkiData as it is, so that a name can't add links or formatting. */
export function code(text: string): string {
  return `\`${text.replaceAll("`", "'").replace(/\p{Cc}/gu, " ")}\``;
}
