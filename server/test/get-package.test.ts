import assert from "node:assert/strict";
import { spawn } from "node:child_process";
import { readdirSync, rmSync, writeFileSync } from "node:fs";
import { join } from "node:path";
import { suite, test } from "node:test";
import { getPackage } from "../publish/get-package.ts";
import { contents, fileStates, PretendSite, repository, Workspace } from "./support.ts";

/** A site with a published Verbier, and the folder to download it to. */
async function start() {
  const workspace = new Workspace();
  workspace.resort("verbier");
  workspace.resort("other");
  await workspace.prepare();
  const online = await new PretendSite().start();
  online.deploy(workspace.folders.site);
  const parent = join(workspace.parent, "published");
  const folder = join(parent, "verbier");
  const output: string[] = [];
  return {
    workspace,
    online,
    folder,
    output,
    get: () => getPackage(folder, online.address, 0, (line) => output.push(line)),
    /** Changes the package, and puts it online. */
    async publish(baseMap: string) {
      workspace.resort("verbier", "Test Mountain", baseMap);
      await workspace.prepare();
      online.deploy(workspace.folders.site);
    },
    assertHasTheLivePackage() {
      assert.deepEqual(contents(folder), contents(join(workspace.folders.packages, "verbier")));
      assert.deepEqual(readdirSync(parent), ["verbier"], "Nothing should be left beside it");
    },
  };
}

suite("getting the package that the apps include", () => {
  test("downloads every file of the live version, then nothing until there is a newer one", async () => {
    const { online, folder, get, publish, assertHasTheLivePackage } = await start();
    await get();
    assertHasTheLivePackage();

    const before = fileStates(folder);
    online.requests = 0;
    await get();
    assert.equal(online.requests, 1, "Only the list should be read");
    assert.deepEqual(fileStates(folder), before);

    await publish("A newer base map");
    await get();
    assertHasTheLivePackage();
  });

  test("replaces a package that is damaged or has a file missing or added", async () => {
    const { folder, get, assertHasTheLivePackage } = await start();
    await get();
    for (const spoil of [
      () => writeFileSync(join(folder, "basemap.pmtiles"), "Damaged"),
      () => writeFileSync(join(folder, "manifest.json"), "{"),
      () => writeFileSync(join(folder, "extra.txt"), "Not part of the package"),
      () => rmSync(join(folder, "style.json")),
    ]) {
      spoil();
      await get();
      assertHasTheLivePackage();
    }
  });

  test("follows the address in the list", async () => {
    const { online, folder, get, workspace } = await start();
    const { package: address } = workspace.list().resorts.find(({ id }: any) => id === "verbier");
    for (const [path, bytes] of [...online.files]) {
      if (!path.startsWith(`v1/${address}`)) continue;
      online.files.delete(path);
      online.files.set(path.replace(`v1/${address}`, "elsewhere/"), bytes);
    }
    const list = `${online.files.get("v1/resorts.json")}`.replace(address, "../elsewhere/");
    online.files.set("v1/resorts.json", Buffer.from(list));
    await get();
    assert.deepEqual(contents(folder), contents(join(workspace.folders.packages, "verbier")));
  });

  test("reads the list again if a file isn't found", async () => {
    const { online, workspace, get, assertHasTheLivePackage } = await start();
    const old = online.files;
    workspace.resort("verbier", "Test Mountain", "A newer base map");
    await workspace.prepare();
    online.change = (path) => {
      // The old version goes offline just after the list with it was read.
      if (path !== "v1/resorts.json" || online.files !== old) return;
      online.deploy(workspace.folders.site);
      for (const file of old.keys()) if (file.startsWith("v1/packages/verbier/")) online.files.delete(file);
      const newer = contents(join(workspace.folders.packages, "verbier"));
      const { version } = JSON.parse(`${newer.get("manifest.json")}`);
      for (const [file, bytes] of newer) online.files.set(`v1/packages/verbier/${version}/${file}`, bytes);
    };
    await get();
    assertHasTheLivePackage();
  });

  test("gives up after five attempts, keeps the old package and says what to do", async () => {
    const { online, folder, output, get, publish } = await start();
    await get();
    const before = fileStates(folder);
    await publish("A newer base map");
    for (const [change, message] of [
      [(answer) => (answer.status = 404), /basemap\.pmtiles can't be read: status 404/],
      [(answer) => (answer.body = "Changed on the way"), /"basemap\.pmtiles" doesn't match its checksum/],
    ] satisfies [(answer: { status: number; body: string | Buffer }) => void, RegExp][]) {
      let attempts = 0;
      online.change = (path, answer) => {
        if (!path.endsWith("/basemap.pmtiles")) return;
        attempts++;
        change(answer);
      };
      output.length = 0;
      await assert.rejects(get(), (error: any) => {
        assert.match(error.message, message);
        assert.match(error.message, /in 5 attempts\. Check your connection, and try again in a few minutes$/);
        return true;
      });
      assert.equal(attempts, 5);
      assert.equal(output.length, 4);
      assert.deepEqual(fileStates(folder), before);
    }
  });

  test("the command exits with an error if there is no Verbier online", async () => {
    const { online, folder, assertHasTheLivePackage } = await start();
    async function run(): Promise<{ code: number; output: string }> {
      const command = ["publish/get-package.ts", "--folder", folder, "--address", online.address, "--wait", "0"];
      const child = spawn(process.execPath, command, { cwd: join(repository, "server") });
      let output = "";
      for (const stream of [child.stdout, child.stderr]) stream.on("data", (chunk) => (output += chunk));
      return new Promise((resolve) => child.on("close", (code) => resolve({ code: code!, output })));
    }
    assert.equal((await run()).code, 0);
    assertHasTheLivePackage();
    online.files.set("v1/resorts.json", Buffer.from('{"formatVersion":1,"resorts":[]}'));
    const { code, output } = await run();
    assert.equal(code, 1);
    assert.match(output, /verbier isn't in the live resort list/);
  });
});
