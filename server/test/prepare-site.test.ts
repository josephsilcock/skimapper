import assert from "node:assert/strict";
import { spawnSync } from "node:child_process";
import { mkdirSync, readdirSync, readFileSync, renameSync, rmSync, symlinkSync, truncateSync, writeFileSync } from "node:fs";
import fsPromises from "node:fs/promises";
import { syncBuiltinESMExports } from "node:module";
import { join } from "node:path";
import { suite, test } from "node:test";
import { contents, fileStates, filesIn, repository, Workspace, write } from "./support.ts";

function workspaceWith(...ids: string[]): Workspace {
  const workspace = new Workspace();
  for (const id of ids) workspace.resort(id);
  return workspace;
}

/** Files and folders, so that an empty folder shows too. */
function everythingIn(folder: string): string[] {
  return readdirSync(folder, { recursive: true, encoding: "utf8" }).sort();
}

function assertListedPackagesAreComplete(workspace: Workspace, ids: string[]): void {
  const { resorts } = workspace.list();
  assert.deepEqual(resorts.map((resort: any) => resort.id), ids);
  for (const resort of resorts) {
    const published = join(workspace.folders.site, "v1", resort.package);
    assert.deepEqual(contents(published), contents(join(workspace.folders.packages, resort.id)));
  }
}

/** Prepares a good site, then checks that [change] stops the next run and leaves the site alone. */
async function assertStops(messages: string[], change: (workspace: Workspace) => void): Promise<void> {
  const workspace = workspaceWith("one", "two");
  await workspace.prepare();
  const before = fileStates(workspace.folders.site);
  // A new version of a good resort must not be added either.
  workspace.resort("two", "Corrected");
  change(workspace);

  await assert.rejects(workspace.prepare(), (error: Error) => {
    for (const message of messages) assert.ok(error.message.includes(message), error.message);
    return true;
  });
  assert.deepEqual(fileStates(workspace.folders.site), before);
  assert.deepEqual(workspace.output, []);
}

suite("preparing the site", () => {
  test("adds an exact copy of each package, and a list in order of ID", async () => {
    const workspace = workspaceWith("two", "one");
    await workspace.prepare();

    const { formatVersion, resorts } = workspace.list();
    assert.equal(formatVersion, 1);
    assert.deepEqual(resorts.map((resort: any) => resort.id), ["one", "two"]);
    for (const resort of resorts) {
      const folder = join(workspace.folders.packages, resort.id);
      const packaged = contents(folder);
      assert.deepEqual(contents(join(workspace.folders.site, "v1", resort.package)), packaged);
      assert.deepEqual(resort, {
        id: resort.id,
        name: "Test Mountain",
        country: "CH",
        area: { west: 7.1, south: 46, east: 7.4, north: 46.2 },
        version: JSON.parse(readFileSync(join(folder, "manifest.json"), "utf8")).version,
        size: [...packaged.values()].reduce((sum, bytes) => sum + bytes.length, 0),
        package: `packages/${resort.id}/${resort.version}/`,
      });
    }
    assert.deepEqual(workspace.output, [
      ...resorts.map((resort: any) => `${resort.id}: version ${resort.version}, ${resort.size} bytes, new`),
      `The site in ${workspace.folders.site} has 11 files`,
    ]);
    // Nothing is left beside the site.
    assert.deepEqual(filesIn(workspace.parent).filter((path) => path.includes("partial")), []);
  });

  test("changes no file if the packages are the same as last time", async () => {
    const workspace = workspaceWith("one");
    await workspace.prepare();
    const before = fileStates(workspace.folders.site);
    await workspace.prepare();
    assert.deepEqual(fileStates(workspace.folders.site), before);
    assert.match(workspace.output[0]!, /already in the site$/);
  });

  test("keeps the old version of a corrected resort", async () => {
    const workspace = workspaceWith("one");
    await workspace.prepare();
    const [old] = workspace.list().resorts;
    const oldFolder = join(workspace.folders.site, "v1", old.package);
    const before = fileStates(oldFolder);

    workspace.resort("one", "Corrected");
    await workspace.prepare();
    const [corrected] = workspace.list().resorts;
    assert.equal(corrected.name, "Corrected");
    assert.notEqual(corrected.version, old.version);
    assert.deepEqual(fileStates(oldFolder), before);
  });

  test("stops listing a resort whose folder has gone, but keeps its files", async () => {
    const workspace = workspaceWith("one", "two");
    await workspace.prepare();
    const removed = workspace.list().resorts[0];
    rmSync(join(workspace.folders.data, "one"), { recursive: true });
    await workspace.prepare();
    assert.deepEqual(workspace.list().resorts.map((resort: any) => resort.id), ["two"]);
    assert.equal(filesIn(join(workspace.folders.site, "v1", removed.package)).length, 5);
  });

  test("replaces a missing or damaged list", async () => {
    const workspace = workspaceWith("one");
    await workspace.prepare();
    const file = join(workspace.folders.site, "v1/resorts.json");
    const good = readFileSync(file, "utf8");
    for (const damage of [() => rmSync(file), () => writeFileSync(file, good.slice(0, 20))]) {
      damage();
      await workspace.prepare();
      assert.equal(readFileSync(file, "utf8"), good);
    }
  });

  test("finishes a run that stopped before it wrote the list", async () => {
    const workspace = workspaceWith("one", "two");
    await workspace.prepare();
    const complete = contents(workspace.folders.site);
    rmSync(join(workspace.folders.site, "v1/resorts.json"));
    rmSync(join(workspace.folders.site, "v1/packages/two"), { recursive: true });
    await workspace.prepare();
    assert.deepEqual(contents(workspace.folders.site), complete);
  });

  test("replaces the list last, so that a run that fails while adding packages leaves a working site", async () => {
    const workspace = workspaceWith("one");
    await workspace.prepare();
    const before = contents(workspace.folders.site);
    workspace.resort("one", "Corrected");
    workspace.resort("two");
    const obstacle = join(workspace.folders.site, "v1/packages/two");
    writeFileSync(obstacle, "Not a folder");

    await assert.rejects(workspace.prepare());
    const after = contents(workspace.folders.site);
    // The old list, and every file of the version it names.
    for (const [path, bytes] of before) assert.deepEqual(after.get(path), bytes, path);

    rmSync(obstacle);
    await workspace.prepare();
    assertListedPackagesAreComplete(workspace, ["one", "two"]);
    assert.equal(workspace.list().resorts[0].name, "Corrected");
  });

  test("adds each version in one step, so that a copy that fails leaves no part of it in the site", async (t) => {
    const workspace = workspaceWith("one");
    await workspace.prepare();
    const before = everythingIn(workspace.folders.site);
    const states = fileStates(workspace.folders.site);
    workspace.resort("one", "Corrected");

    const copy = fsPromises.cp;
    let copied = 0;
    const failing = t.mock.method(fsPromises, "cp", async (from: string, to: string, options: object) => {
      let seen = 0;
      const filter = () => {
        // The folder itself is the first.
        if (++seen === 4) throw new Error("The disk is full");
        return true;
      };
      try {
        await copy(from, to, { ...options, filter });
      } finally {
        copied = filesIn(to).length;
      }
    });
    // Makes the change reach the code's own import of `cp`.
    syncBuiltinESMExports();
    try {
      await assert.rejects(workspace.prepare(), /The disk is full/);
    } finally {
      failing.mock.restore();
      syncBuiltinESMExports();
    }
    assert.ok(copied > 0 && copied < 5, `${copied} files were copied`);
    assert.deepEqual(everythingIn(workspace.folders.site), before);
    assert.deepEqual(fileStates(workspace.folders.site), states);
    assert.deepEqual(everythingIn(workspace.parent).filter((path) => path.includes("partial")), []);

    await workspace.prepare();
    assertListedPackagesAreComplete(workspace, ["one"]);
    assert.equal(workspace.list().resorts[0].name, "Corrected");
  });

  test("allows a file of exactly 25 MiB", async () => {
    const workspace = workspaceWith("one");
    truncateSync(workspace.packaged("one", "basemap.pmtiles"), 26_214_400);
    workspace.manifest("one");
    await workspace.prepare();
  });

  test("allows 20,000 files and no more", async () => {
    const workspace = workspaceWith("one");
    // The list, and the five files in the package.
    const others = 20_000 - 6;
    const old = join(workspace.folders.site, "v1/packages/old/1");
    mkdirSync(old, { recursive: true });
    for (let number = 0; number < others; number++) writeFileSync(join(old, `${number}`), "");
    await workspace.prepare();
    assert.match(workspace.output.at(-1)!, /has 20000 files$/);

    const before = fileStates(workspace.folders.site);
    workspace.resort("one", "Corrected");
    await assert.rejects(workspace.prepare(), /The site would have 20005 files. Cloudflare's limit is 20000/);
    assert.deepEqual(fileStates(workspace.folders.site), before);
  });
});

suite("stops and leaves the site unchanged", () => {
  const again = 'package one"';

  test("with no package for a resort", () =>
    assertStops(["one: there is no package", again], (workspace) =>
      rmSync(join(workspace.folders.packages, "one"), { recursive: true })));

  test("with no packages at all", () =>
    assertStops(["There are no packages in", './gradlew :resortJob:run --args="package"'], (workspace) =>
      rmSync(workspace.folders.packages, { recursive: true })));

  test("with no resorts", () =>
    assertStops(["There are no resorts in"], (workspace) => rmSync(workspace.folders.data, { recursive: true })));

  test("if the resort file isn't the committed one", () =>
    assertStops(["one: resort.json isn't the same as", again], (workspace) =>
      write(join(workspace.folders.data, "one/resort.json"), "{}")));

  test("if there is no committed resort file", () =>
    assertStops(["one: there is no", "restore it from Git"], (workspace) =>
      rmSync(join(workspace.folders.data, "one/resort.json"))));

  test("if the manifest doesn't match its schema", () =>
    assertStops(["one: manifest.json: must have required property 'version'"], (workspace) =>
      workspace.manifest("one", (manifest) => delete manifest.version)));

  test("if the manifest isn't JSON", () =>
    assertStops(["one: manifest.json isn't valid JSON"], (workspace) =>
      write(workspace.packaged("one", "manifest.json"), "{")));

  test("if the manifest or resort file is missing", async () => {
    for (const path of ["manifest.json", "resort.json"]) {
      await assertStops([`one: ${path} is missing`, again], (workspace) => rmSync(workspace.packaged("one", path)));
    }
  });

  test("if the manifest has no baseMapArea", () =>
    assertStops(["one: manifest.json has no baseMapArea", again], (workspace) =>
      workspace.manifest("one", (manifest) => delete manifest.baseMapArea)));

  test("if the resort file doesn't match its schema", () =>
    assertStops(["one: resort.json: /formatVersion: must be equal to constant"], (workspace) => {
      const file = workspace.packaged("one", "resort.json");
      const changed = readFileSync(file, "utf8").replace('"formatVersion":1', '"formatVersion":2');
      write(file, changed);
      write(join(workspace.folders.data, "one/resort.json"), changed);
      workspace.manifest("one");
    }));

  test("if the list wouldn't match its schema", () =>
    assertStops(["One: the resort list: /resorts/0/id: must match pattern"], (workspace) => {
      renameSync(join(workspace.folders.data, "one"), join(workspace.folders.data, "One"));
      renameSync(join(workspace.folders.packages, "one"), join(workspace.folders.packages, "One"));
    }));

  test("if a file isn't in the manifest", () =>
    assertStops(['one: "extra.txt" isn\'t in manifest.json'], (workspace) =>
      write(workspace.packaged("one", "extra.txt"), "")));

  test("if a file in the manifest is missing", () =>
    assertStops(['one: "style.json" is in manifest.json, but there is no such file'], (workspace) =>
      rmSync(workspace.packaged("one", "style.json"))));

  test("if a checksum is wrong", () =>
    assertStops(['one: "style.json" doesn\'t match its checksum'], (workspace) =>
      write(workspace.packaged("one", "style.json"), "[]")));

  test("if a path leaves the package", () =>
    assertStops(['one: manifest.json: /files: "../two/style.json" isn\'t a safe path'], (workspace) =>
      workspace.manifest("one", (manifest) => {
        manifest.files["../two/style.json"] = manifest.files["style.json"];
      })));

  test("if the version leaves the resort's folder", () =>
    assertStops(["one: manifest.json: /version: must match pattern"], (workspace) =>
      workspace.manifest("one", (manifest) => (manifest.version = "../two"))));

  test("if the package has a link", async () => {
    await assertStops(['one: "style.json" is a link'], (workspace) => {
      rmSync(workspace.packaged("one", "style.json"));
      symlinkSync(workspace.packaged("two", "style.json"), workspace.packaged("one", "style.json"));
    });
    await assertStops(['one: "sprites" is a link'], (workspace) => {
      rmSync(workspace.packaged("one", "sprites"), { recursive: true });
      symlinkSync(workspace.packaged("two", "sprites"), workspace.packaged("one", "sprites"));
    });
    await assertStops(["one: ", "isn't a folder"], (workspace) => {
      rmSync(join(workspace.folders.packages, "one"), { recursive: true });
      symlinkSync(join(workspace.folders.packages, "two"), join(workspace.folders.packages, "one"));
    });
  });

  test("if a file is one byte over 25 MiB", () =>
    assertStops(['one: "basemap.pmtiles" is 26214401 bytes. Cloudflare\'s limit is 26214400'], (workspace) => {
      truncateSync(workspace.packaged("one", "basemap.pmtiles"), 26_214_401);
      workspace.manifest("one");
    }));

  test("if a file has changed under a version that is already in the site", () =>
    assertStops(['one: "manifest.json" isn\'t the same as in version', '"style.json" isn\'t the same'], (workspace) => {
      const { version } = JSON.parse(readFileSync(workspace.packaged("one", "manifest.json"), "utf8"));
      write(workspace.packaged("one", "style.json"), "[]");
      workspace.manifest("one", (manifest) => (manifest.version = version));
    }));

  test("and reports every resort that has a problem", () =>
    assertStops(['one: "style.json" is in', 'two: "style.json" is in'], (workspace) => {
      for (const id of ["one", "two"]) rmSync(workspace.packaged(id, "style.json"));
    }));
});

test("the command uses the folders it is given, and exits with an error if it fails", () => {
  const workspace = workspaceWith("one");
  const { data, packages, site } = workspace.folders;
  const moved = join(workspace.parent, "elsewhere");
  renameSync(packages, moved);
  function run() {
    const command = ["publish/prepare-site.ts", "--data", data, "--packages", moved, "--site", site];
    return spawnSync(process.execPath, command, { cwd: join(repository, "server"), encoding: "utf8" });
  }

  const good = run();
  assert.equal(good.status, 0, good.stderr);
  assert.match(good.stdout, /^one: version .* new\n/);
  assert.equal(workspace.list().resorts.length, 1);

  rmSync(join(moved, "one/style.json"));
  const bad = run();
  assert.equal(bad.status, 1);
  assert.match(bad.stderr, /^one: "style.json" is in manifest.json, but there is no such file\nThe site hasn't changed\n$/);
});
