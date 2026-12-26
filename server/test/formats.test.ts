import assert from "node:assert/strict";
import { existsSync, readdirSync, readFileSync } from "node:fs";
import { join } from "node:path";
import { suite, test } from "node:test";
import { type Format, formatProblems } from "../publish/formats.ts";
import { examples, repository } from "./support.ts";

function read(file: string): any {
  return JSON.parse(readFileSync(file, "utf8"));
}

function examplesOf(format: Format, kind: "valid" | "invalid"): string[] {
  const folder = join(examples, format, kind);
  const files = readdirSync(folder).map((name) => join(folder, name));
  assert.notEqual(files.length, 0);
  return files;
}

for (const format of ["resort-list", "manifest", "resort"] satisfies Format[]) {
  suite(format, () => {
    for (const file of examplesOf(format, "valid")) {
      test(`${file.slice(examples.length + 1)} matches the schema`, () => {
        assert.deepEqual(formatProblems(format, read(file)), []);
      });
    }

    for (const file of examplesOf(format, "invalid")) {
      test(`${file.slice(examples.length + 1)} has exactly one mistake`, () => {
        assert.equal(formatProblems(format, read(file)).length, 1);
      });
    }

    test("fields that aren't known are allowed everywhere", () => {
      for (const file of examplesOf(format, "valid")) {
        assert.deepEqual(formatProblems(format, withUnknownFields(read(file), format === "manifest")), []);
      }
    });
  });
}

/** A manifest's `files` is a map, so anything in it is a file and not a field. */
function withUnknownFields(value: any, isManifest: boolean): any {
  if (Array.isArray(value)) return value.map((item) => withUnknownFields(item, isManifest));
  if (typeof value !== "object" || value === null) return value;
  const fields = Object.entries(value).map(([name, field]) => [
    name,
    isManifest && name === "files" ? field : withUnknownFields(field, isManifest),
  ]);
  return { ...Object.fromEntries(fields), addedLater: { anything: [true] } };
}

test("a manifest's paths must be safe", () => {
  const manifest = read(join(examples, "manifest/valid/every-field.json"));
  const checksum = "a".repeat(64);
  const unsafe = ["", "/a", "a/", "a//b", "../a", "a/../b", ".", "a/.b", "a\\b", "a b", "a%2e", "é", "a\n"];
  for (const path of unsafe) {
    assert.deepEqual(
      formatProblems("manifest", { ...manifest, files: { [path]: checksum } }),
      [`/files: ${JSON.stringify(path)} isn't a safe path`],
    );
  }
  for (const path of ["a", "a/b-c_d@2x.png", "a..b/0-255.pbf"]) {
    assert.deepEqual(formatProblems("manifest", { ...manifest, files: { [path]: checksum } }), []);
  }
});

test("a manifest's checksums must be SHA-256 in lowercase hexadecimal", () => {
  const manifest = read(join(examples, "manifest/valid/every-field.json"));
  for (const checksum of ["", "a".repeat(63), "a".repeat(65), "A".repeat(64), "g".repeat(64), `${"a".repeat(64)}\n`]) {
    const problems = formatProblems("manifest", { ...manifest, files: { "style.json": checksum } });
    assert.equal(problems.length, 1, checksum);
    assert.match(problems[0]!, /^\/files\/style\.json: must match pattern/);
  }
});

test("a problem with a file whose name has a control character doesn't repeat the character", () => {
  const manifest = read(join(examples, "manifest/valid/every-field.json"));
  const problems = formatProblems("manifest", { ...manifest, files: { "a\u001b[2Jb": "not a checksum" } });
  assert.equal(problems.length, 2);
  for (const problem of problems) {
    assert.ok(problem.includes("a\\u001b[2Jb"), problem);
    assert.doesNotMatch(problem, /\p{Cc}/u);
  }
});

test("a manifest's version must be safe in an address", () => {
  const manifest = read(join(examples, "manifest/valid/every-field.json"));
  for (const version of ["", ".", "..", "../a", "a/b", "a b"]) {
    assert.equal(formatProblems("manifest", { ...manifest, version }).length, 1, version);
  }
});

test("the committed files match the schemas", () => {
  const data = join(repository, "resort-data");
  const resorts = readdirSync(data).filter((id) => existsSync(join(data, id, "settings.json")));
  assert.ok(resorts.length >= 3);
  for (const id of resorts) assert.deepEqual(formatProblems("resort", read(join(data, id, "resort.json"))), [], id);
  assert.deepEqual(formatProblems("resort", read(join(repository, "resorts/verbier/resort.json"))), []);
  assert.deepEqual(formatProblems("manifest", read(join(repository, "resorts/verbier/manifest.json"))), []);
});
