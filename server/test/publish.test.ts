import assert from "node:assert/strict";
import { spawn, spawnSync } from "node:child_process";
import { existsSync, readFileSync, rmSync } from "node:fs";
import { join } from "node:path";
import { suite, test } from "node:test";
import { gunzipSync, gzipSync } from "node:zlib";
import { pack, unpack } from "../publish/archive.ts";
import { checkIds, deployErrors, explainFailure, finish, keep, Publish, restore, whichListIsLive } from "../publish/publish.ts";
import { Release, type Repository } from "../publish/release.ts";
import { contents, listen, PretendSite, repository, Workspace, write } from "./support.ts";

const NO_PAIRS = "Test Mountain (one)\n\nUncertain, so given a new ID: 0\n\nNames changed: 0\n";
const PAIR = "run-aaaaaaaaaaaa, Red `one`, starts at 46.1, 7.0E-4. It may be run-bbbbbbbbbbbb, no name, starts at -46.2, 7.2";

/** Stands in for the part of GitHub's API that keeps the release. */
class PretendGitHub {
  release: any = null;
  assets: { id: number; name: string; state: string; bytes: Buffer }[] = [];
  changes: string[] = [];
  repository!: Repository;

  async start(): Promise<this> {
    const api = await listen(async (request, response) => {
      const chunks: Buffer[] = [];
      for await (const chunk of request) chunks.push(chunk);
      const body = Buffer.concat(chunks);
      const url = new URL(request.url!, "http://github");
      const route = `${request.method} ${url.pathname.replace("/repos/owner/name/releases", "")}`;
      const answer = (status: number, json?: unknown) => response.writeHead(status).end(json === undefined ? "" : JSON.stringify(json));
      const describe = ({ id, name, state, bytes }: (typeof this.assets)[number]) =>
        ({ id, name, state, size: bytes.length, url: `${api}/repos/owner/name/releases/assets/${id}` });
      if (request.headers.authorization !== "Bearer pretend") return answer(401, { message: "Bad credentials" });
      if (request.method !== "GET") this.changes.push(`${route}${url.search}`);

      if (route === "GET /tags/resort-packages") return this.release === null ? answer(404, { message: "Not Found" }) : answer(200, this.release);
      if (route === "POST ") {
        this.release = { ...JSON.parse(body.toString()), id: 7, upload_url: `${api}/upload{?name,label}` };
        return answer(201, this.release);
      }
      if (route === "GET /7/assets") {
        const page = Number(url.searchParams.get("page"));
        return answer(200, this.assets.slice((page - 1) * 100, page * 100).map(describe));
      }
      const asset = this.assets.find(({ id }) => route.endsWith(` /assets/${id}`));
      if (route.startsWith("GET /assets/") && asset !== undefined) return response.writeHead(200).end(asset.bytes);
      if (route.startsWith("DELETE /assets/") && asset !== undefined) {
        this.assets.splice(this.assets.indexOf(asset), 1);
        return answer(204);
      }
      if (route === "POST /upload") {
        const name = url.searchParams.get("name")!;
        if (this.assets.some((other) => other.name === name)) return answer(422, { message: "already_exists" });
        this.keep(name, body);
        return answer(201, describe(this.assets.at(-1)!));
      }
      return answer(500, { message: `Unexpected: ${route}` });
    });
    this.repository = { api, name: "owner/name", token: "pretend" };
    return this;
  }

  keep(name: string, bytes: Buffer, state = "uploaded"): void {
    this.assets.push({ id: this.assets.length + 100, name, state, bytes });
  }

  read(): Promise<Release> {
    return Release.read(this.repository);
  }
}

/** A resort, its package, and pretend versions of everywhere that the workflow publishes to. */
class Publishing {
  readonly workspace = new Workspace();
  readonly online = new PretendSite();
  readonly github = new PretendGitHub();
  readonly baseMaps = join(this.workspace.parent, "base-maps");
  output: string[] = [];
  runs = 0;

  static async start(...ids: string[]): Promise<Publishing> {
    const publishing = new Publishing();
    for (const id of ids) publishing.resort(id);
    await publishing.online.start();
    await publishing.github.start();
    return publishing;
  }

  resort(id: string, name?: string, baseMap?: string): void {
    this.workspace.resort(id, name, baseMap);
    write(join(this.workspace.folders.data, id, "report.txt"), NO_PAIRS);
  }

  newFolder(): Publish {
    return new Publish(join(this.workspace.parent, `publish-${++this.runs}`));
  }

  async restore({ firstPublish = false, recutAll = false } = {}): Promise<Publish> {
    const publish = this.newFolder();
    const options = { data: this.workspace.folders.data, baseMaps: this.baseMaps, address: this.online.address, firstPublish, recutAll };
    await restore(publish, await this.github.read(), options, (line) => this.output.push(line));
    return publish;
  }

  finish(publish: Publish) {
    const { data, packages } = this.workspace.folders;
    return finish(publish, { data, packages, reports: "https://example.com/" }, () => {});
  }

  /** Does what the publish job does after it is approved. */
  async approve(publish: Publish): Promise<void> {
    assert.equal(await whichListIsLive(publish, this.online.address), "old");
    await this.keep(publish);
    this.online.deploy(publish.site);
    this.online.files.set("v1/resorts.json", readFileSync(publish.newList));
  }

  async keep(publish: Publish): Promise<void> {
    await keep(publish, await this.github.read(), () => {});
  }

  async publishFirst(): Promise<Publish> {
    const publish = await this.restore({ firstPublish: true });
    await this.finish(publish);
    await this.approve(publish);
    return publish;
  }

  get liveList(): Buffer {
    return this.online.files.get("v1/resorts.json")!;
  }
}

suite("a publish", () => {
  test("that is the first has no list with its files, and keeps each version in the release", async () => {
    const publishing = await Publishing.start("one", "two");
    const publish = await publishing.restore({ firstPublish: true });
    const { summary, changed } = await publishing.finish(publish);
    assert.equal(changed, true);
    assert.ok(!existsSync(publish.oldList));
    const { resorts } = JSON.parse(readFileSync(publish.newList, "utf8"));
    assert.deepEqual(resorts.map((resort: any) => resort.id), ["one", "two"]);
    assert.match(summary, new RegExp(`\\| one \\| None \\| ${resorts[0].version} \\| New \\| .* \\| 0 \\(\\[report\\]\\(https://example.com/one/report.txt\\)\\) \\|`));
    assert.match(summary, /Versions kept, with any new ones: 2 of at most 1000/);
    assert.match(summary, /Files in the site: 11 of at most 20000/);

    await publishing.approve(publish);
    assert.equal(publishing.github.release.tag_name, "resort-packages");
    assert.equal(publishing.github.release.make_latest, "false");
    assert.match(publishing.github.release.body, /OpenStreetMap contributors[^]*Open Database License/);
    assert.deepEqual(publishing.github.assets.map(({ name }) => name), resorts.map((resort: any) => `${resort.id}-${resort.version}.tar.gz`));
  });

  test("with a correction keeps every old file, and has the old list until the new one is deployed", async () => {
    const publishing = await Publishing.start("one", "two");
    await publishing.publishFirst();
    const before = new Map(publishing.online.files);
    publishing.resort("one", "Corrected");
    // The same list, but not as this code would write it.
    const oldList = Buffer.from(JSON.stringify(JSON.parse(publishing.liveList.toString())));
    assert.notDeepEqual(oldList, publishing.liveList);
    publishing.online.files.set("v1/resorts.json", oldList);
    before.set("v1/resorts.json", oldList);

    const publish = await publishing.restore();
    const { summary, changed } = await publishing.finish(publish);
    assert.equal(changed, true);
    assert.deepEqual(readFileSync(publish.oldList), oldList);
    const files = contents(publish.site);
    for (const [path, bytes] of before) assert.deepEqual(files.get(path), bytes, path);
    assert.equal(files.size, before.size + 5);
    const [corrected, same] = JSON.parse(readFileSync(publish.newList, "utf8")).resorts;
    assert.equal(corrected.name, "Corrected");
    const [old] = JSON.parse(publishing.liveList.toString()).resorts;
    assert.ok(summary.includes(`| one | ${old.version} | ${corrected.version} | Changed |`), summary);
    assert.ok(summary.includes(`| two | ${same.version} | ${same.version} | None |`), summary);

    const kept = [...publishing.github.assets];
    await publishing.approve(publish);
    assert.deepEqual(publishing.github.assets.slice(0, 2), kept);
    assert.equal(publishing.github.assets.length, 3);
  });

  test("with no correction has nothing to publish", async () => {
    const publishing = await Publishing.start("one");
    await publishing.publishFirst();
    const { summary, changed } = await publishing.finish(await publishing.restore());
    assert.equal(changed, false);
    assert.match(summary, /^## Nothing to publish/);
  });

  test("says which resorts would no longer be offered", async () => {
    const publishing = await Publishing.start("one", "two");
    await publishing.publishFirst();
    rmSync(join(publishing.workspace.folders.data, "one"), { recursive: true });
    const { summary, changed } = await publishing.finish(await publishing.restore());
    assert.equal(changed, true);
    assert.match(summary, /\*\*No longer offered:\*\* one\./);
  });

  test("uses the published base maps again, unless all of them are to be cut", async () => {
    const publishing = await Publishing.start("one");
    await publishing.publishFirst();
    await publishing.restore({ recutAll: true });
    assert.ok(!existsSync(publishing.baseMaps));
    await publishing.restore();
    assert.deepEqual([...contents(publishing.baseMaps)], [["one.pmtiles", Buffer.from("A base map")]]);
  });

  test("uses the base map from the version in the live list after a rollback, not from the newest one", async () => {
    const publishing = await Publishing.start("one");
    await publishing.publishFirst();
    const oldList = publishing.liveList;
    publishing.resort("one", undefined, "A bad base map");
    const publish = await publishing.restore();
    await publishing.finish(publish);
    await publishing.approve(publish);
    assert.equal(publishing.github.assets.length, 2);
    await publishing.restore();
    assert.deepEqual([...contents(publishing.baseMaps)], [["one.pmtiles", Buffer.from("A bad base map")]]);

    publishing.online.files.set("v1/resorts.json", oldList);
    await publishing.restore();
    assert.deepEqual([...contents(publishing.baseMaps)], [["one.pmtiles", Buffer.from("A base map")]]);
  });
});

suite("restoring stops", () => {
  async function published(): Promise<Publishing> {
    const publishing = await Publishing.start("one");
    await publishing.publishFirst();
    return publishing;
  }

  test("if a kept version is damaged", async () => {
    const publishing = await published();
    const [asset] = publishing.github.assets;
    const good = asset!.bytes;
    const files = unpack(good);
    const [style] = [...files.keys()].filter((path) => path.endsWith("style.json"));
    const outside = new Map([...files].map(([path, bytes]) => [path === style ? "one/../../style.json" : path, bytes]));
    const otherResort = new Map([...files].map(([path, bytes]) => [path.replace("one/", "two/"), bytes]));
    const link = gunzipSync(good);
    // The type of the first entry, and the sum of its header.
    link.write("2", 156);
    link.write(`${(parseInt(link.toString("utf8", 148, 154), 8) + 2).toString(8).padStart(6, "0")}`, 148);
    for (const [bytes, message] of [
      [good.subarray(0, 100), /it is damaged, or isn't a .tar.gz file/],
      [gzipSync(gunzipSync(good).subarray(0, 1024)), /it is cut short/],
      [gzipSync(link), /isn't an ordinary file/],
      [pack(new Map([...files, [style!, Buffer.from("[]")]])), /"style.json" doesn't match its checksum/],
      [pack(new Map([...files].filter(([path]) => path !== style))), /"style.json" is in manifest.json, but there is no such file/],
      [pack(outside), /"one\/..\/..\/style.json" isn't in one\//],
      [pack(otherResort), /isn't in one\//],
    ] as const) {
      asset!.bytes = bytes;
      await assert.rejects(publishing.restore(), message);
    }
  });

  test("if a path in a kept version leaves its folder", async () => {
    const publishing = await published();
    const [asset] = publishing.github.assets;
    const files = unpack(asset!.bytes);
    const folder = [...files.keys()][0]!.split("/").slice(0, 2).join("/");
    asset!.bytes = pack(new Map([...files, [`${folder}/../../../outside`, Buffer.from("")]]));
    await assert.rejects(publishing.restore(), /"..\/..\/..\/outside" isn't in manifest.json/);
    assert.ok(!existsSync(join(publishing.workspace.parent, `publish-${publishing.runs}`)));
  });

  test("if a kept version isn't the one in its archive's name", async () => {
    const publishing = await published();
    publishing.github.keep("one-0123456789abcdef.tar.gz", publishing.github.assets[0]!.bytes);
    await assert.rejects(publishing.restore(), /isn't in one\/0123456789abcdef\//);
    const files = [...unpack(publishing.github.assets[0]!.bytes)];
    publishing.github.assets[1]!.bytes = pack(new Map(files.map(([path, bytes]) => [path.replace(/^one\/[^/]+/, "one/0123456789abcdef"), bytes])));
    await assert.rejects(publishing.restore(), /manifest.json has version/);
    publishing.github.assets[1]!.name = "notes.txt";
    await assert.rejects(publishing.restore(), /"notes.txt" in the release: its name isn't a resort and a version/);
  });

  test("if a version in the live list isn't kept", async () => {
    const publishing = await published();
    const [asset] = publishing.github.assets.splice(0);
    await assert.rejects(publishing.restore(), { message: `${asset!.name} is online but isn't in the release` });
    publishing.github.release = null;
    await assert.rejects(publishing.restore(), /isn't in the release/);
  });

  test("if the live list can't be read or isn't valid", async () => {
    const publishing = await published();
    for (const [change, message] of [
      [{ status: 503 }, /can't be read: status 503/],
      [{ status: 404 }, /status 404\nIf nothing has been published yet, start again with first_publish/],
      [{ body: "{" }, /isn't valid JSON/],
      [{ body: '{"formatVersion":2,"resorts":[]}' }, /formatVersion/],
    ] as const) {
      publishing.online.change = (_, answer) => Object.assign(answer, change);
      await assert.rejects(publishing.restore(), message);
    }
    publishing.online.address = "http://127.0.0.1:1";
    await assert.rejects(publishing.restore(), /can't be reached/);
    await assert.rejects(publishing.restore({ firstPublish: true }), /can't be reached/);
  });

  test("if it is said to be the first publish but there is a valid list", async () => {
    const publishing = await published();
    await assert.rejects(publishing.restore({ firstPublish: true }), /There is already a resort list/);
  });

  test("but not if another page is online before the first publish", async () => {
    const publishing = await Publishing.start("one");
    publishing.online.change = (_, answer) => Object.assign(answer, { status: 200, body: "Hello World!" });
    await publishing.restore({ firstPublish: true });
  });
});

suite("running the publish job again", () => {
  test("is safe whichever list is live, and stops if it is another one", async () => {
    const publishing = await Publishing.start("one");
    await publishing.publishFirst();
    publishing.resort("one", "Corrected");
    const publish = await publishing.restore();
    await publishing.finish(publish);
    const { address } = publishing.online;
    assert.equal(await whichListIsLive(publish, address), "old");
    await publishing.approve(publish);
    assert.equal(await whichListIsLive(publish, address), "new");

    publishing.online.files.set("v1/resorts.json", Buffer.from('{"formatVersion":1,"resorts":[]}'));
    await assert.rejects(whichListIsLive(publish, address), /Start a new run/);
    publishing.online.files.delete("v1/resorts.json");
    await assert.rejects(whichListIsLive(publish, address), /Start a new run/);
  });

  test("stops if a later run has published since, even if this run's list is live again", async () => {
    const publishing = await Publishing.start("one");
    const first = await publishing.publishFirst();
    const firstList = publishing.liveList;
    publishing.resort("one", "Corrected");
    const second = await publishing.restore();
    await publishing.finish(second);
    await publishing.approve(second);

    publishing.online.files.set("v1/resorts.json", firstList);
    assert.equal(await whichListIsLive(first, publishing.online.address), "new");
    publishing.github.changes = [];
    await assert.rejects(publishing.keep(first), {
      message: `The release has versions that this run was prepared without: ${publishing.github.assets[1]!.name}. Start a new run`,
    });
    assert.deepEqual(publishing.github.changes, []);
    assert.equal(publishing.github.assets.length, 2);
  });

  test("leaves a kept version alone, and finishes one that was only partly uploaded", async () => {
    const publishing = await Publishing.start("one", "two");
    const publish = await publishing.restore({ firstPublish: true });
    await publishing.finish(publish);
    await publishing.keep(publish);
    const [one, two] = publishing.github.assets;
    const complete = two!.bytes;
    Object.assign(two!, { state: "starter", bytes: Buffer.alloc(0) });
    // What was only partly uploaded was never online.
    await publishing.restore({ firstPublish: true });

    publishing.github.changes = [];
    await publishing.keep(publish);
    assert.deepEqual(publishing.github.changes, ["DELETE /assets/101", `POST /upload?name=${two!.name}`]);
    assert.equal(publishing.github.assets[0], one);
    assert.deepEqual(publishing.github.assets[1]!.bytes, complete);
    publishing.github.changes = [];
    await publishing.keep(publish);
    assert.deepEqual(publishing.github.changes, []);
  });

  test("stops if a kept version has different contents", async () => {
    const publishing = await Publishing.start("one");
    const publish = await publishing.restore({ firstPublish: true });
    await publishing.finish(publish);
    await publishing.keep(publish);
    const { version } = JSON.parse(readFileSync(publish.newList, "utf8")).resorts[0];
    const other = new Workspace();
    other.resort("one", "Another");
    other.manifest("one", (manifest) => (manifest.version = version));
    const files = contents(join(other.folders.packages, "one"));
    publishing.github.assets[0]!.bytes = pack(new Map([...files].map(([path, bytes]) => [`one/${version}/${path}`, bytes])));
    publishing.github.changes = [];
    await assert.rejects(publishing.keep(publish), /has different contents. A version can't change/);
    assert.deepEqual(publishing.github.changes, []);
  });
});

test("reads every page of the release's archives", async () => {
  const github = await new PretendGitHub().start();
  github.release = { id: 7, upload_url: "" };
  for (let number = 0; number < 201; number++) github.keep(`${number}`, Buffer.alloc(0));
  assert.equal((await github.read()).archives.length, 201);
});

test("reports what GitHub refuses", async () => {
  const { repository } = await new PretendGitHub().start();
  await assert.rejects(Release.read({ ...repository, token: "wrong" }), /status 401, "Bad credentials"/);
});

test("tar can open the archives", () => {
  const files = new Map([["one/1/a.txt", Buffer.from("A")], ["one/1/b/c.txt", Buffer.alloc(513, "B")], ["one/1/empty", Buffer.alloc(0)]]);
  const archive = pack(files);
  assert.deepEqual(pack(files), archive);
  assert.deepEqual([...unpack(archive)], [...files]);
  const list = spawnSync("tar", ["-tzf", "-"], { input: archive, encoding: "utf8" });
  assert.equal(list.stdout, "one/1/a.txt\none/1/b/c.txt\none/1/empty\n");
  const extracted = spawnSync("tar", ["-xzOf", "-"], { input: archive, encoding: "utf8" });
  assert.equal(extracted.stdout, `A${"B".repeat(513)}`);
});

suite("uncertain IDs", () => {
  function dataWith(report: string | null): string {
    const workspace = new Workspace();
    workspace.resort("one");
    if (report !== null) write(join(workspace.folders.data, "one/report.txt"), report);
    return workspace.folders.data;
  }

  test("don't stop a publish if there are none", async () => {
    await checkIds(dataWith(NO_PAIRS));
  });

  test("can be read from every committed report", async () => {
    try {
      await checkIds(join(repository, "resort-data"));
    } catch (error) {
      assert.doesNotMatch(`${error}`, /can't be read/);
    }
  });

  test("stop a publish, with links and an entry that doesn't suggest an answer", async () => {
    const report = NO_PAIRS.replace("ID: 0\n", `ID: 1\n  ${PAIR}\n`);
    await assert.rejects(checkIds(dataWith(report)), (error: Error) => {
      for (const part of [
        "one: 1 uncertain",
        "`run-aaaaaaaaaaaa, Red 'one'` ([map](https://openskimap.org/#17/46.1/0.0007))",
        "`run-bbbbbbbbbbbb, no name` ([map](https://openskimap.org/#17/-46.2/7.2))",
        '{ "old": "run-bbbbbbbbbbbb", "new": "run-aaaaaaaaaaaa", "same": TRUE_OR_FALSE, "reason": "WHY" }',
      ]) assert.ok(error.message.includes(part), error.message);
      return true;
    });
  });

  test("stop a publish if the report or its section is missing or incomplete", async () => {
    for (const report of [null, "Test Mountain (one)\n", NO_PAIRS.replace("ID: 0", "ID: 1")]) {
      await assert.rejects(checkIds(dataWith(report)), /one: report.txt is missing, or its list of uncertain IDs can't be read/);
    }
  });
});

test("a failure says which step it was and what is live", () => {
  const passed = { outcome: "success" };
  const failed = { outcome: "failure" };
  const skipped = { outcome: "skipped" };
  const old = { outcome: "success", outputs: { list: "old" } };
  for (const [steps, step, live] of [
    [{ live: failed, keep: skipped }, "Read the live list again", "what is live couldn't be confirmed"],
    [{ live: old, keep: failed, files: skipped, list: skipped }, "Keep the new versions", "This attempt changed nothing online"],
    [{ live: old, keep: passed, files: failed, list: skipped }, "Deploy the files with the old list", "The list hasn't changed"],
    [{ live: old, files: passed, "check-files": failed, list: skipped }, "Check the files", "the list hasn't changed"],
    [{ live: old, files: passed, "check-files": passed, list: failed }, "Deploy the new list", "The new list may be too"],
    [{ live: old, files: passed, list: passed, "check-list": failed }, "Check the whole site", "The new list is live"],
    [{ live: { ...passed, outputs: { list: "new" } }, files: skipped, list: failed }, "Deploy the new list", "The new list is live"],
  ] as const) {
    const text = explainFailure(steps as any);
    assert.ok(text.includes(`The step that failed: ${step}`) && text.includes(live), text);
  }
});

test("a refused deployment shows only its error lines, not whose account it is", () => {
  // From Wrangler 4.177.0, with a pretend Cloudflare that refuses the token.
  const output = `
\x1b[31m✘ \x1b[41;31m[\x1b[41;97mERROR\x1b[41;31m]\x1b[0m \x1b[1mA request to the Cloudflare API (/accounts/0123/workers/services/skimapper) failed.\x1b[0m

  Authentication error [code: 10000]


📎 It looks like you are authenticating Wrangler via a custom API token set in an environment variable.
Please ensure it has the correct permissions for this operation.

Getting User settings...
👋 You are logged in with an Account API Token, associated with the account Someone@example.com's Account.
┌───────────────────────────────┬────────────┐
│ Account Name                  │ Account ID │
├───────────────────────────────┼────────────┤
│ Someone@example.com's Account │ 0123       │
└───────────────────────────────┴────────────┘
🎢 Membership roles in "Someone@example.com's Account": Contact account super admin to change your permissions.
- Super Admin
`;
  assert.deepEqual(deployErrors(output), [
    "✘ [ERROR] A request to the Cloudflare API (/accounts/0123/workers/services/skimapper) failed.",
    "Authentication error [code: 10000]",
  ]);
  assert.deepEqual(deployErrors("👋 You are logged in\n"), []);
});

test("the command gives GitHub Actions its results, and exits with an error if it fails", async () => {
  const publishing = await Publishing.start("one");
  const { data } = publishing.workspace.folders;
  const folder = join(publishing.workspace.parent, "publish");
  const summary = join(publishing.workspace.parent, "summary.md");
  const output = join(publishing.workspace.parent, "output.txt");
  const { api, name, token } = publishing.github.repository;
  let printed = "";
  function run(step: string, ...options: string[]): Promise<number> {
    const child = spawn(process.execPath, ["publish/publish.ts", step, "--folder", folder, "--data", data, ...options], {
      cwd: join(repository, "server"),
      env: { ...process.env, GITHUB_API_URL: api, GITHUB_REPOSITORY: name, GITHUB_TOKEN: token, GITHUB_STEP_SUMMARY: summary, GITHUB_OUTPUT: output },
      stdio: ["ignore", "pipe", "ignore"],
    });
    printed = "";
    child.stdout.setEncoding("utf8").on("data", (text) => (printed += text));
    return new Promise((resolve) => child.on("close", (code) => resolve(code!)));
  }

  const address = ["--address", publishing.online.address];
  assert.equal(await run("check-ids"), 0);
  assert.equal(await run("restore", ...address), 1);
  assert.match(readFileSync(summary, "utf8"), /^## Stopped\n\nThe live resort list can't be used/);
  assert.equal(await run("restore", ...address, "--first-publish", "true"), 0);
  assert.equal(await run("finish"), 0);
  assert.match(readFileSync(summary, "utf8"), /## Ready to publish/);
  assert.equal(await run("check-live", ...address), 0);
  assert.equal(await run("keep"), 0);
  assert.equal(publishing.github.assets.length, 1);
  assert.equal(readFileSync(output, "utf8"), "changed=true\nlist=old\n");

  const published = new Publish(folder);
  publishing.online.deploy(published.site);
  publishing.online.files.set("v1/resorts.json", readFileSync(published.newList));
  const again = (name: string) => [...address, "--folder", join(publishing.workspace.parent, name), "--base-maps", publishing.baseMaps];
  assert.equal(await run("restore", ...again("recut"), "--recut-all", "true"), 0);
  assert.ok(!existsSync(publishing.baseMaps));
  assert.equal(await run("restore", ...again("reuse"), "--recut-all", "false"), 0);
  assert.ok(existsSync(join(publishing.baseMaps, "one.pmtiles")));

  const deployOutput = join(publishing.workspace.parent, "deploy.txt");
  write(deployOutput, "✘ [ERROR] A request failed.\n👋 You are logged in with the account Someone@example.com's Account.\n");
  assert.equal(await run("deploy-errors", "--deploy-output", deployOutput), 0);
  assert.match(printed, /✘ \[ERROR\] A request failed\./);
  assert.doesNotMatch(printed, /Someone/);

  write(join(data, "one/report.txt"), NO_PAIRS.replace("ID: 0\n", `ID: 1\n  ${PAIR}\n`));
  write(summary, "");
  assert.equal(await run("check-ids"), 1);
  assert.match(readFileSync(summary, "utf8"), /^## Stopped\n\none: 1 uncertain/);
});
