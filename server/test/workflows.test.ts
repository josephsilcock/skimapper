import assert from "node:assert/strict";
import { readFileSync } from "node:fs";
import { join } from "node:path";
import { test } from "node:test";
import { STEPS } from "../publish/publish.ts";
import { repository } from "./support.ts";

/** The publish workflow runs only by hand, so nothing else would show these mistakes before a publish. */

const publish = read("publish.yml");

function read(name: string): string {
  return readFileSync(join(repository, ".github/workflows", name), "utf8");
}

test("the publish job has every step that a failure message looks for", () => {
  const [, job] = publish.split(/^  publish:$/m);
  assert.ok(job !== undefined);
  const ids = [...job.matchAll(/^        id: (\S+)$/gm)].map(([, id]) => id);
  for (const id of Object.keys(STEPS)) assert.ok(ids.includes(id), id);
});

test("the workflows use the same Gradle wrapper and Node.js", () => {
  const ci = read("ci.yml");
  for (const name of ["GRADLE_WRAPPER_SHA256", "NODE_VERSION"]) {
    const value = (workflow: string) => [...workflow.matchAll(new RegExp(`^ *${name}: (\\S+)$`, "gm"))].map(([, found]) => found);
    assert.equal(value(ci).length, 1, name);
    assert.deepEqual(value(publish), value(ci), name);
  }
});
