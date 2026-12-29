import { readFileSync } from "node:fs";
import { join } from "node:path";
import { Ajv2020, type ErrorObject } from "ajv/dist/2020.js";

export type Format = "resort-list" | "manifest" | "resort" | "peaks";

const folder = join(import.meta.dirname, "../../formats");
const ajv = new Ajv2020({ allErrors: true });
for (const format of ["resort-list", "manifest", "resort", "peaks"] satisfies Format[]) {
  ajv.addSchema(JSON.parse(readFileSync(join(folder, `${format}.schema.json`), "utf8")));
}

/** Returns what is wrong with a file's contents, which is nothing if they match the format's schema. */
export function formatProblems(format: Format, contents: unknown): string[] {
  const validate = ajv.getSchema(`${format}.schema.json`)!;
  if (validate(contents)) return [];
  // A name that breaks its pattern is reported twice: once for the pattern and once for the name.
  return validate.errors!.filter((error) => error.propertyName === undefined).map(describe);
}

function describe(error: ErrorObject): string {
  // It can include a file's name, so keep characters that could change the terminal out of the output.
  const path = JSON.stringify(error.instancePath).slice(1, -1);
  const place = path === "" ? "" : `${path}: `;
  if (error.keyword === "propertyNames") return `${place}${JSON.stringify(error.params.propertyName)} isn't a safe path`;
  return `${place}${error.message}`;
}
