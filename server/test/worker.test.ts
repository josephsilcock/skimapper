import assert from "node:assert/strict";
import { type ChildProcess, spawn, spawnSync } from "node:child_process";
import { mkdirSync } from "node:fs";
import { createServer, type Server } from "node:net";
import { join } from "node:path";
import { after, before, suite, test } from "node:test";
import { checkSite } from "../publish/check-site.ts";
import { filesIn, repository, sha256, Workspace } from "./support.ts";

let proxy: Server;
let proxyAddress: string;
const contacted: string[] = [];
const workers: ChildProcess[] = [];

/** Starts the Worker with the documented command, and returns its address when it is ready. */
async function start(site: string): Promise<string> {
  // Any request that isn't to this computer goes to the proxy, which only records it.
  const env = { ...process.env, HTTP_PROXY: proxyAddress, HTTPS_PROXY: proxyAddress, NO_PROXY: "127.0.0.1,localhost" };
  const worker = spawn("npm", ["start", "--", "--assets", site, "--port", "0", "--inspector-port", "0"], {
    cwd: join(repository, "server"),
    // Its own process group, so that stopping it stops everything that npm started.
    detached: true,
    env,
    stdio: ["ignore", "pipe", "pipe"],
  });
  workers.push(worker);
  let output = "";
  return new Promise((resolve, reject) => {
    for (const stream of [worker.stdout, worker.stderr]) {
      stream.on("data", (chunk) => {
        output += chunk;
        const address = /Ready on (http:\/\/127\.0\.0\.1:\d+)/.exec(output)?.[1];
        if (address !== undefined) resolve(address);
      });
    }
    worker.on("exit", () => reject(new Error(`The Worker stopped:\n${output}`)));
  });
}

before(async () => {
  proxy = createServer((socket) => {
    socket.on("error", () => {});
    socket.once("data", (data) => {
      contacted.push(data.toString().split("\r\n")[0]!);
      socket.destroy();
    });
  });
  await new Promise<void>((resolve) => proxy.listen(0, "127.0.0.1", resolve));
  const address = proxy.address();
  assert.ok(typeof address === "object" && address !== null);
  proxyAddress = `http://127.0.0.1:${address.port}`;
});

after(() => {
  for (const worker of workers) process.kill(-worker.pid!);
  proxy.close();
});

function assertNotFound(response: Response, body: string): void {
  assert.equal(response.status, 404);
  assert.equal(response.headers.get("Cache-Control"), "no-store");
  assert.equal(body, '{"error":"Not found"}');
}

suite("the Worker", { timeout: 60_000 }, () => {
  const workspace = new Workspace();
  let list: string;
  let oldResort: any;

  before(async () => {
    workspace.resort("one");
    workspace.resort("two");
    await workspace.prepare();
    oldResort = workspace.list().resorts[0];
    workspace.resort("one", "Corrected");
    await workspace.prepare();
    list = `${await start(workspace.folders.site)}/v1/resorts.json`;
  });

  async function downloadPackage(listed: any): Promise<void> {
    const folder = new URL(listed.package, list);
    const manifest: any = await (await fetch(new URL("manifest.json", folder))).json();
    assert.equal(manifest.version, listed.version);
    assert.equal(Object.keys(manifest.files).length, 4);
    for (const [path, checksum] of Object.entries(manifest.files)) {
      for (const written of new Set([path, path.replaceAll("@", "%40")])) {
        const response = await fetch(new URL(written, folder));
        assert.equal(response.status, 200, written);
        assert.equal(response.headers.get("Cache-Control"), "public, max-age=31536000, immutable");
        assert.equal(response.headers.get("X-Content-Type-Options"), "nosniff");
        assert.equal(sha256(await response.bytes()), checksum, written);
      }
    }
  }

  test("serves every file of each resort in the list", async () => {
    const { resorts }: any = await (await fetch(list)).json();
    assert.deepEqual(resorts.map((resort: any) => resort.name), ["Corrected", "Test Mountain"]);
    for (const resort of resorts) await downloadPackage(resort);
  });

  test("still serves the old version of a corrected resort", async () => {
    assert.notEqual(oldResort.version, workspace.list().resorts[0].version);
    await downloadPackage(oldResort);
  });

  test("has the list checked before each use", async () => {
    const response = await fetch(list);
    assert.equal(response.headers.get("Cache-Control"), "public, max-age=0, must-revalidate");
    assert.equal(response.headers.get("X-Content-Type-Options"), "nosniff");
    const again = await fetch(list, { headers: { "If-None-Match": response.headers.get("ETag")! } });
    assert.equal(again.status, 304);
  });

  test("answers 404 if no file matches", async () => {
    const folder = `packages/one/${oldResort.version}`;
    const unknown = [
      "/", "/v1", "/v1/", `/v1/${folder}`, `/v1/${folder}/`, `/v1/${folder}/nothing.json`,
      "/v1/packages/one/unknown/manifest.json", `/v1/packages/unknown/${oldResort.version}/manifest.json`,
      "/v2/resorts.json", "/_headers",
    ];
    for (const path of unknown) {
      const response = await fetch(new URL(path, list));
      assertNotFound(response, await response.text());
    }
    assert.equal((await fetch(new URL("/unknown", list), { method: "HEAD" })).status, 404);
  });

  test("refuses other methods with 405", async () => {
    for (const address of [list, new URL("/unknown", list)]) {
      assert.equal((await fetch(address, { method: "HEAD" })).status, address === list ? 200 : 404);
      for (const method of ["POST", "PUT", "DELETE", "OPTIONS"]) {
        assert.equal((await fetch(address, { method })).status, 405, `${method} ${address}`);
      }
    }
  });

  test("answers 404 to everything if the site is empty", async () => {
    const empty = join(workspace.parent, "empty");
    mkdirSync(empty);
    const address = await start(empty);
    for (const path of ["/", "/v1/resorts.json"]) {
      const response = await fetch(new URL(path, address));
      assertNotFound(response, await response.text());
    }
  });

  test("passes the check of a running site", async () => {
    const output: string[] = [];
    await checkSite(workspace.folders.site, new URL("/", list).href, 0, (line) => output.push(line));
    // The list, five files in each of three versions, and two addresses that aren't there.
    assert.match(output.at(-1)!, /18 addresses checked$/);
  });

  test("can be deployed as far as that can be checked without an account", () => {
    const command = ["--no-install", "wrangler", "deploy", "--dry-run", "--assets", workspace.folders.site, "--message", "Test"];
    const env = { ...process.env, HTTP_PROXY: proxyAddress, HTTPS_PROXY: proxyAddress, WRANGLER_SEND_METRICS: "false", WRANGLER_HIDE_BANNER: "true" };
    const result = spawnSync("npx", command, { cwd: join(repository, "server"), encoding: "utf8", env });
    assert.equal(result.status, 0, result.stderr);
  });

  test("contacts nothing outside this computer", () => {
    assert.deepEqual(contacted, []);
  });
});

test("the site has only what the packages and the list need", async () => {
  const workspace = new Workspace();
  workspace.resort("one");
  await workspace.prepare();
  const { package: folder } = workspace.list().resorts[0];
  assert.deepEqual(filesIn(workspace.folders.site), [
    "_headers",
    ...["basemap.pmtiles", "manifest.json", "resort.json", "sprites/sprite@2x.png", "style.json"].map((path) => `v1/${folder}${path}`),
    "v1/resorts.json",
  ]);
});
