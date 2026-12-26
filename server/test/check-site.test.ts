import assert from "node:assert/strict";
import { spawn } from "node:child_process";
import { rmSync } from "node:fs";
import { join } from "node:path";
import { suite, test } from "node:test";
import { checkSite } from "../publish/check-site.ts";
import { type PretendAnswer, PretendSite, repository, Workspace } from "./support.ts";

const workspace = new Workspace();
workspace.resort("one");
await workspace.prepare();
const [old] = workspace.list().resorts;
workspace.resort("one", "Corrected");
await workspace.prepare();
const [listed] = workspace.list().resorts;
const online = await new PretendSite().start();
online.deploy(workspace.folders.site);

suite("checking a site", () => {
  function check(wait = 0): Promise<void> {
    return checkSite(workspace.folders.site, online.address, wait, () => {});
  }

  /** Checks that one difference is found, and nothing else. */
  async function assertFails(path: string, message: string, change: (answer: PretendAnswer) => void): Promise<void> {
    let changed = 0;
    online.change = (requested, answer) => {
      if (requested !== path) return;
      changed++;
      change(answer);
    };
    await assert.rejects(check(), { message: `${online.address}/${path} ${message}` });
    assert.equal(changed, 1);
    online.change = () => {};
  }

  test("passes if everything matches", () => check());

  test("fails for a file that has changed or is missing, in a new or an old version", async () => {
    for (const { package: folder } of [listed, old]) {
      await assertFails(`v1/${folder}style.json`, "has different contents", (answer) => (answer.body = "[]"));
      await assertFails(`v1/${folder}manifest.json`, "gives status 404, not 200", (answer) => (answer.status = 404));
    }
  });

  test("fails for a wrong list", () =>
    assertFails("v1/resorts.json", "has different contents", (answer) => (answer.body = '{"formatVersion":1,"resorts":[]}')));

  test("fails for a wrong caching header", async () => {
    const forever = "public, max-age=31536000, immutable";
    const never = "public, max-age=0, must-revalidate";
    await assertFails("v1/resorts.json", `has the caching header "${forever}", not "${never}"`, (answer) => (answer.caching = forever));
    await assertFails(`v1/${listed.package}style.json`, `has the caching header "${never}", not "${forever}"`, (answer) => (answer.caching = never));
  });

  test("fails if an unknown address doesn't give 404", async () => {
    const [first] = [old.version, listed.version].sort();
    for (const path of ["v1/nothing-here.json", `v1/packages/one/${first}/nothing-here.json`]) {
      await assertFails(path, "gives status 200, not 404", (answer) => (answer.status = 200));
    }
  });

  test("fails if there is a list online but none in the folder", async () => {
    const first = new Workspace();
    first.resort("one");
    await first.prepare();
    const site = await new PretendSite().start();
    site.deploy(first.folders.site);
    rmSync(join(first.folders.site, "v1/resorts.json"));
    await assert.rejects(checkSite(first.folders.site, site.address, 0, () => {}), /resorts.json gives status 200, not 404/);
    site.files.delete("v1/resorts.json");
    await checkSite(first.folders.site, site.address, 0, () => {});
  });

  test("reports every difference", async () => {
    online.change = (_, answer) => (answer.status = 500);
    await assert.rejects(check(), (error: any) => error.problems.length === 13);
    online.change = () => {};
  });

  test("tries again only what was wrong, while there is time", async () => {
    let faults = 1;
    online.change = (path, answer) => {
      if (path === "v1/resorts.json" && faults-- > 0) answer.status = 404;
    };
    online.requests = 0;
    await check(200);
    // The list, ten files and two unknown addresses, then the list again.
    assert.equal(online.requests, 14);
    online.change = () => {};
  });

  test("the command exits with an error and says what is wrong", async () => {
    async function run(): Promise<{ code: number; output: string }> {
      const command = ["publish/check-site.ts", "--site", workspace.folders.site, "--address", online.address, "--wait", "0"];
      const child = spawn(process.execPath, command, { cwd: join(repository, "server") });
      let output = "";
      for (const stream of [child.stdout, child.stderr]) stream.on("data", (chunk) => (output += chunk));
      return new Promise((resolve) => child.on("close", (code) => resolve({ code: code!, output })));
    }
    assert.equal((await run()).code, 0);
    online.change = (path, answer) => {
      if (path === "v1/resorts.json") answer.body = "";
    };
    const { code, output } = await run();
    assert.equal(code, 1);
    assert.match(output, /resorts.json has different contents\n/);
    online.change = () => {};
  });
});
