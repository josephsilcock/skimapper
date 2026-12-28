import assert from "node:assert/strict";
import { spawn } from "node:child_process";
import { existsSync, mkdirSync, readdirSync, readFileSync, rmSync, writeFileSync } from "node:fs";
import { join } from "node:path";
import { suite, test } from "node:test";
import { pack, unpack } from "../publish/archive.ts";
import { describeBuilt, describeChanges } from "../publish/built-summary.ts";
import { packData, readData } from "../publish/data-archives.ts";
import { getData } from "../publish/get-data.ts";
import { mergeIdLists, parseIdList } from "../publish/id-list.ts";
import { packLiveData } from "../publish/pack-data.ts";
import { checkIds, type Publish } from "../publish/publish.ts";
import { contents, madeUp, repository, write } from "./support.ts";
import { NEW_IN_LATER, Publishing } from "./publishing.ts";

const EARLIER = madeUp("earlier", "ids.json");
const LATER = madeUp("later", "ids.json");

async function published(...ids: string[]): Promise<Publishing> {
  const publishing = await Publishing.start(...(ids.length === 0 ? ["one"] : ids));
  await publishing.publishFirst();
  publishing.checkout();
  publishing.github.changes = [];
  return publishing;
}

/** The same archive with its ID list or another file changed, and the right name for its contents. */
function changedData(name: string, bytes: Buffer, change: (files: Map<string, Buffer>) => void): { name: string; bytes: Buffer } {
  const { resort, version, files } = readData(name, bytes);
  change(files);
  return packData(resort, version, files);
}

suite("an ID list", () => {
  test("is read only if all of it is understood", () => {
    const first = EARLIER.split("\n").find((line) => line.startsWith('{"id"'))!;
    for (const [text, message] of [
      ["", /isn't valid JSON/],
      ["null", /isn't valid JSON/],
      [EARLIER.slice(0, 900), /isn't valid JSON/],
      [EARLIER.replace('"formatVersion":1', '"formatVersion":2'), /unknown format version, 2/],
      [EARLIER.replace('"formatVersion":1,', ""), /unknown format version/],
      [JSON.stringify(JSON.parse(EARLIER)), /unknown layout/],
      [EARLIER.replace("},\n{", "},{"), /unknown layout/],
      [EARLIER.replace('"in use"', '"lost"'), /unknown state/],
      [EARLIER.replace('"in use"', '"replaced"'), /the wrong state/],
      [EARLIER.replace("lift-510282b3ec0b", "lift-5"), /isn't a run's or a lift's/],
      [EARLIER.replace(first, `${first}\n${first}`), /twice/],
    ] as const) {
      assert.throws(() => parseIdList(Buffer.from(text)), message, text.slice(0, 200));
    }
  });

  test("gets the IDs that are only in other lists, and is otherwise the same", () => {
    const [earlier, later] = [EARLIER, LATER].map((text) => parseIdList(Buffer.from(text)));
    assert.equal(mergeIdLists(earlier!, [later!]), madeUp("undone", "ids.json"));
    assert.equal(mergeIdLists(later!, [earlier!]), LATER);
    assert.equal(mergeIdLists(earlier!, []), EARLIER);
  });

  test("keeps what is known about a replaced ID, and takes the details from the newest list", () => {
    const line = (id: string) => LATER.split("\n").find((text) => text.startsWith(`{"id":"${id}"`))!;
    const [id] = NEW_IN_LATER;
    const change = (from: string, to: string) => parseIdList(Buffer.from(LATER.replace(line(id!), line(id!).replace(from, to))));
    const replaced = change('"state":"in use"', '"state":"replaced","replacedBy":"run-88dd5137088d"');
    const merged = (...others: ReturnType<typeof parseIdList>[]) =>
      JSON.parse(parseIdList(Buffer.from(mergeIdLists(parseIdList(Buffer.from(EARLIER)), others))).lines.get(id!)!);
    assert.deepEqual([merged(replaced).state, merged(replaced).replacedBy], ["replaced", "run-88dd5137088d"]);
    const renamed = change('"name":"', '"name":"Newer ');
    assert.match(merged(renamed, replaced).name, /^Newer /);
    assert.equal(merged(renamed, replaced).state, "gone");
  });
});

suite("a data archive", () => {
  const files = () => new Map([["ids.json", Buffer.from(EARLIER)], ["report.txt", Buffer.from("A report")], ["settings.json", Buffer.from("{}")]]);
  const version = "0123456789abcdef";

  test("has a name that depends only on what is in it", () => {
    const { name, bytes } = packData("one-two", version, files());
    assert.match(name, /^one-two-0123456789abcdef-[0-9a-f]{16}\.tar\.gz$/);
    const archive = readData(name, bytes);
    assert.deepEqual([archive.resort, archive.version, archive.files], ["one-two", version, files()]);
    assert.notEqual(packData("one-two", version, files().set("report.txt", Buffer.from("Another"))).name, name);
  });

  test("is refused if anything about it is wrong", () => {
    const { name, bytes } = packData("one", version, files());
    const inside = unpack(bytes);
    const path = `one/${version}/report.txt`;
    for (const [otherName, other, message] of [
      ["notes.txt", bytes, /its name isn't/],
      [`one-${version}.tar.gz`, bytes, /its name isn't/],
      [name, bytes.subarray(0, 100), /damaged/],
      [name, pack(new Map([...inside, [path, Buffer.from("Changed")]])), /don't match the checksum in its name/],
      [name, pack(new Map([...inside, [`one/${version}/more.txt`, Buffer.from("")]])), /doesn't have exactly/],
      [name, pack(new Map([...inside].filter(([other]) => other !== path))), /doesn't have exactly/],
      [name.replace("one-", "two-"), bytes, /doesn't have exactly/],
    ] as const) {
      assert.throws(() => readData(otherName, other), message);
    }
    const unknown = packData("one", version, files().set("ids.json", Buffer.from(EARLIER.replace('"formatVersion":1', '"formatVersion":2'))));
    assert.throws(() => readData(unknown.name, unknown.bytes), /unknown format version/);
  });
});

suite("a run starts from", () => {
  test("the live version's files, exactly as they were, and builds nothing", async () => {
    const publishing = await Publishing.start("one", "two");
    const before = ["one", "two"].map((id) => ["resort.json", "ids.json", "report.txt"].map((name) => publishing.read(id, name)));
    await publishing.publishFirst();
    publishing.checkout();
    const publish = await publishing.start();
    assert.deepEqual(["one", "two"].map((id) => ["resort.json", "ids.json", "report.txt"].map((name) => publishing.read(id, name))), before);
    assert.deepEqual(publishing.builds, []);
    const { summary, changed } = await publishing.finish(publish);
    assert.equal(changed, false);
    assert.match(summary, /^## Nothing to publish/);
    assert.match(summary, /\*\*Built:\*\* none/);
    assert.ok(!existsSync(publish.newData));
    assert.equal(readdirSync(publish.keptData).length, 2);
  });

  test("a build of only the resorts that are new or have other settings, unless all of them are to be built", async () => {
    const publishing = await published("one", "two");
    publishing.settings("two", '{"id":"two","name":"Corrected"}');
    publishing.settings("three", '{"id":"three"}');
    await publishing.start();
    assert.deepEqual(publishing.builds, [
      { id: "three", reason: "It is a new resort" },
      { id: "two", reason: "Its settings have changed" },
    ]);
    assert.ok(!existsSync(publishing.file("three", "ids.json")));
    await publishing.start({ buildAll: true });
    assert.deepEqual(publishing.builds.map(({ id }) => id), ["one", "three", "two"]);
  });

  test("the newest archive if the resort isn't live", async () => {
    const publishing = await published("one", "two");
    await publishing.publishLater("two");
    const settings = publishing.read("two", "settings.json");
    rmSync(join(publishing.workspace.folders.data, "two"), { recursive: true });
    const withdrawn = await publishing.start();
    await publishing.finish(withdrawn);
    await publishing.runPublishJob(withdrawn);
    assert.doesNotMatch(publishing.liveList.toString(), /"two"/);

    publishing.settings("two", settings);
    await publishing.start();
    assert.deepEqual(publishing.builds, []);
    assert.equal(publishing.read("two", "ids.json"), LATER);
    assert.equal(publishing.read("two", "resort.json"), JSON.stringify({ ...JSON.parse(madeUp("later", "resort.json")), name: "Test Mountain" }));
  });

  test("the newest details of an ID that is only in archives of other versions", async () => {
    const publishing = await published();
    const [live] = publishing.github.data.assets;
    for (const [version, name] of [["0000000000000001", "Older"], ["0000000000000002", "Newer"]] as const) {
      const files = new Map(readData(live!.name, live!.bytes).files);
      const other = packData("one", version, files.set("ids.json", Buffer.from(LATER.replace('"name":"Blue Run"', `"name":"${name}"`))));
      publishing.github.data.keep(other.name, other.bytes);
    }
    await publishing.start();
    assert.equal(publishing.read("one", "ids.json"), madeUp("undone", "ids.json").replace('"name":"Blue Run"', '"name":"Newer"'));
  });

  test("a build if an earlier publish kept the data and not the package", async () => {
    const publishing = await Publishing.start("one");
    const publish = await publishing.restore({ firstPublish: true });
    await publishing.finish(publish);
    publishing.github.onChange = (route) => {
      if (route === "POST /packages/upload") throw new Error();
    };
    await assert.rejects(publishing.keep(publish), /Pretend fault/);
    assert.equal(publishing.github.data.assets.length, 1);
    await publishing.start({ firstPublish: true });
    assert.deepEqual(publishing.builds, [{ id: "one", reason: "An earlier publish stopped before it kept the package" }]);
    assert.equal(publishing.read("one", "ids.json"), EARLIER);
    assert.ok(!existsSync(publishing.file("one", "resort.json")));
  });
});

suite("a run stops before it builds, changing nothing online,", () => {
  async function assertStops(publishing: Publishing, message: RegExp): Promise<void> {
    const before = { files: new Map(publishing.online.files), data: [...publishing.github.data.assets], packages: [...publishing.github.packages.assets] };
    await assert.rejects(publishing.start(), (error: Error) => {
      assert.match(error.message, message);
      assert.match(error.message, /development\.md#repair-a-data-archive/);
      return true;
    });
    assert.deepEqual(publishing.github.changes, []);
    assert.deepEqual({ files: publishing.online.files, data: publishing.github.data.assets, packages: publishing.github.packages.assets }, before);
    assert.ok(!existsSync(publishing.file("one", "ids.json")));
  }

  test("if there is no resort-data release", async () => {
    const publishing = await published();
    const { version } = JSON.parse(publishing.liveList.toString()).resorts[0];
    Object.assign(publishing.github.data, { release: null, assets: [] });
    await assertStops(publishing, new RegExp(`There is no resort-data release\none-${version}-….tar.gz is needed`));
  });

  test("if a live version has no data archive, even if another version has", async () => {
    const publishing = await published();
    await publishing.publishLater("one");
    publishing.checkout();
    publishing.github.changes = [];
    publishing.github.data.assets.pop();
    await assertStops(publishing, /is needed in the resort-data release, because that version is online/);
  });

  test("if a live version that is about to be withdrawn has none", async () => {
    const publishing = await published("one", "two");
    rmSync(join(publishing.workspace.folders.data, "two"), { recursive: true });
    publishing.github.data.assets.splice(publishing.github.data.assets.findIndex(({ name }) => name.startsWith("two")), 1);
    await assertStops(publishing, /two-[0-9a-f]{16}-….tar.gz is needed/);
  });

  test("if a resort that was published before, but isn't live, has none", async () => {
    const publishing = await published("one", "two");
    const list = JSON.parse(publishing.liveList.toString());
    publishing.online.files.set("v1/resorts.json", Buffer.from(JSON.stringify({ ...list, resorts: list.resorts.slice(1) })));
    publishing.github.data.assets.splice(publishing.github.data.assets.findIndex(({ name }) => name.startsWith("one")), 1);
    await assertStops(publishing, /one has been published, but it has no data archive to start from/);
  });

  test("if any data archive is damaged", async () => {
    const publishing = await published();
    await publishing.publishLater("one");
    publishing.checkout();
    publishing.github.changes = [];
    const [old] = publishing.github.data.assets;
    old!.bytes = old!.bytes.subarray(0, 100);
    await assertStops(publishing, new RegExp(`"${old!.name}" in the resort-data release: it is damaged`));
  });
});

suite("a publish", () => {
  test("keeps each data archive before any package, and leaves it alone from then on", async () => {
    const publishing = await Publishing.start("one", "two");
    const publish = await publishing.restore({ firstPublish: true });
    await publishing.finish(publish);
    await publishing.keep(publish);
    const kinds = publishing.github.changes.map((change) => change.split("?")[0]);
    assert.deepEqual(kinds, ["POST ", "POST /data/upload", "POST /data/upload", "POST ", "POST /packages/upload", "POST /packages/upload"]);
    const { release, assets } = publishing.github.data;
    assert.equal(release.tag_name, "resort-data");
    assert.equal(release.prerelease, true);
    assert.equal(release.make_latest, "false");
    assert.match(release.body, /don't change or delete anything[^]*OpenStreetMap contributors[^]*Open Database License/);
    assert.deepEqual(contents(publish.newData), new Map(assets.map(({ name, bytes }) => [name, bytes] as const).sort()));
    assert.equal(readData(assets[0]!.name, assets[0]!.bytes).files.get("ids.json")!.toString(), EARLIER);
  });

  test("that fails at any step loses, replaces and duplicates nothing when it is run again", async () => {
    for (let failing = 0; ; failing++) {
      const publishing = await Publishing.start("one", "two");
      const publish = await publishing.restore({ firstPublish: true });
      await publishing.finish(publish);
      let count = 0;
      publishing.github.onChange = () => {
        if (count++ === failing) throw new Error();
      };
      let hasFailed = false;
      await publishing.keep(publish).catch(() => (hasFailed = true));
      const [data, packages] = [publishing.github.data, publishing.github.packages].map(({ assets }) => [...assets]);
      assert.ok(packages!.length === 0 || data!.length === 2, "A package was kept before every data archive");
      await publishing.runPublishJob(publish);
      for (const [kept, { assets }] of [[data!, publishing.github.data], [packages!, publishing.github.packages]] as const) {
        assert.equal(assets.length, 2);
        assert.deepEqual(assets.slice(0, kept.length), kept);
      }
      assert.ok(publishing.github.changes.every((change) => !change.startsWith("DELETE")));
      publishing.github.changes = [];
      await publishing.keep(publish);
      assert.deepEqual(publishing.github.changes, []);
      if (!hasFailed) return assert.equal(failing, 6);
    }
  });

  test("finishes a data archive that was only partly uploaded", async () => {
    const publishing = await Publishing.start("one");
    const publish = await publishing.restore({ firstPublish: true });
    await publishing.finish(publish);
    await publishing.keep(publish);
    const [asset] = publishing.github.data.assets;
    const complete = asset!.bytes;
    Object.assign(asset!, { state: "starter", bytes: Buffer.alloc(0) });
    publishing.github.changes = [];
    await publishing.keep(publish);
    assert.deepEqual(publishing.github.changes, [`DELETE /assets/${asset!.id}`, `POST /data/upload?name=${asset!.name}`]);
    assert.deepEqual(publishing.github.data.assets.map(({ bytes }) => bytes), [complete]);
  });

  test("stops if the copy that is downloaded again isn't the same", async () => {
    const publishing = await Publishing.start("one");
    const publish = await publishing.restore({ firstPublish: true });
    await publishing.finish(publish);
    publishing.github.damage = (bytes) => Buffer.concat([bytes, Buffer.from("x")]);
    await assert.rejects(publishing.keep(publish), /isn't the same in the resort-data release as what was uploaded/);
    assert.deepEqual(publishing.github.packages.assets, []);
    await assert.rejects(publishing.keep(publish), /in the resort-data release: it is damaged/);
  });

  async function readyToPublish(): Promise<{ publishing: Publishing; publish: Publish }> {
    const publishing = await published();
    const publish = await publishing.start({ buildAll: true });
    publishing.workspace.build("one", "later");
    publishing.workspace.package("one");
    await publishing.finish(publish);
    return { publishing, publish };
  }

  async function assertKeepsNothing(publishing: Publishing, publish: Publish, message: RegExp): Promise<void> {
    const before = [publishing.github.data, publishing.github.packages].map(({ assets }) => [...assets]);
    await assert.rejects(publishing.keep(publish), message);
    assert.deepEqual(publishing.github.changes, []);
    assert.deepEqual([publishing.github.data, publishing.github.packages].map(({ assets }) => assets), before);
  }

  test("stops if another run has added a data archive, or one has gone", async () => {
    const { publishing, publish } = await readyToPublish();
    const [asset] = publishing.github.data.assets;
    const other = changedData(asset!.name, asset!.bytes, (files) => files.set("report.txt", Buffer.from("Another run")));
    publishing.github.data.keep(other.name, other.bytes);
    await assertKeepsNothing(publishing, publish, new RegExp(`prepared without: ${other.name}. Start a new run`));
    publishing.github.data.assets = [];
    await assertKeepsNothing(publishing, publish, new RegExp(`no longer has ${asset!.name}`));
    publishing.github.data.release = null;
    await assertKeepsNothing(publishing, publish, /no longer has/);
  });

  test("stops if the new list lacks an ID that a kept list or the resort file has", async () => {
    const { publishing, publish } = await readyToPublish();
    const [name] = readdirSync(publish.newData);
    const good = readFileSync(join(publish.newData, name!));
    const gone = "run-88dd5137088d";
    for (const id of [gone, NEW_IN_LATER[0]!]) {
      const bad = changedData(name!, good, (files) => {
        const lines = files.get("ids.json")!.toString().split("\n").filter((line) => !line.startsWith(`{"id":"${id}"`));
        files.set("ids.json", Buffer.from(lines.join("\n").replace("},\n]", "}\n]")));
      });
      rmSync(publish.newData, { recursive: true });
      mkdirSync(publish.newData);
      writeFileSync(join(publish.newData, bad.name), bad.bytes);
      await assertKeepsNothing(publishing, publish, new RegExp(`lacks ${id}. This is a fault in the code, so don't work around it`));
    }
  });

  test("stops before publishing if the new list lacks an ID", async () => {
    const publishing = await published();
    const publish = await publishing.start({ buildAll: true });
    publishing.workspace.build("one", "later");
    write(publishing.file("one", "ids.json"), EARLIER);
    publishing.workspace.package("one");
    await assert.rejects(publishing.finish(publish), new RegExp(`^Error: one: the new ID list for one lacks ${NEW_IN_LATER.toSorted().join(", ")}`));
  });

  test("stops before publishing if there would be too many versions, even though the old ones would be deleted", async () => {
    const publishing = await published();
    const publish = await publishing.start({ buildAll: true });
    const order = JSON.parse(readFileSync(publish.order, "utf8"));
    for (let number = 1; number < 1000; number++) {
      const version = `${number}`.padStart(16, "0");
      write(join(publish.site, "v1/packages/one", version, "resort.json"), "{}");
      order.packages.unshift(`one-${version}.tar.gz`);
    }
    write(publish.order, JSON.stringify(order));
    publishing.workspace.build("one", "later");
    publishing.workspace.package("one");
    await assert.rejects(publishing.finish(publish), /There would be 1001 versions. A GitHub release can keep 1000/);
  });

  test("stops before publishing if there would be too many data archives", async () => {
    const publishing = await published();
    const publish = await publishing.start({ buildAll: true });
    const [name] = readdirSync(publish.keptData);
    const bytes = readFileSync(join(publish.keptData, name!));
    for (let number = 1; number < 1000; number++) {
      const other = changedData(name!, bytes, (files) => files.set("report.txt", Buffer.from(`${number}`)));
      writeFileSync(join(publish.keptData, other.name), other.bytes);
    }
    publishing.workspace.build("one", "later");
    publishing.workspace.package("one");
    await assert.rejects(publishing.finish(publish), /There would be 1001 data archives. A GitHub release can keep 1000/);
  });

  test("keeps no new data if a build changes no package", async () => {
    const publishing = await published();
    const publish = await publishing.start({ buildAll: true });
    write(publishing.file("one", "report.txt"), publishing.read("one", "report.txt").replace("23 Dec", "24 Dec"));
    const { summary, changed } = await publishing.finish(publish);
    assert.equal(changed, false);
    assert.match(summary, /### one\n\nEvery resort was to be built\. .* 0 added and 0 removed/);
    assert.ok(!existsSync(publish.newData));
  });
});

test("after a publish is undone, the next one starts from the earlier list and keeps the new IDs reserved", async () => {
  const publishing = await published();
  const list = publishing.liveList;
  await publishing.publishLater("one");
  assert.equal(publishing.github.data.assets.length, 2);
  publishing.online.files.set("v1/resorts.json", list);
  publishing.checkout();

  await publishing.start();
  // The resort job's tests build from this list. The same runs get their IDs back, and no other run does.
  assert.equal(publishing.read("one", "ids.json"), madeUp("undone", "ids.json"));
  assert.deepEqual(JSON.parse(publishing.read("one", "resort.json")).runs, JSON.parse(madeUp("earlier", "resort.json")).runs);
  assert.deepEqual(publishing.builds, []);

  // The same version can be published again, with another list. The runs that came back were gone before.
  const again = NEW_IN_LATER.reduce((text, id) => text.replace(`{"id":"${id}","state":"in use",`, '$&"before":"gone",'), LATER);
  assert.equal(again.match(/"before":"gone"/g)!.length, NEW_IN_LATER.length);
  await publishing.publishLater("one", again);
  assert.equal(publishing.github.packages.assets.length, 2);
  assert.equal(publishing.github.data.assets.length, 3);
  await publishing.start();
  assert.equal(publishing.read("one", "ids.json"), again);
});

suite("the summary of what was built", () => {
  test("shows why, the counts, each run and lift added or removed, and the report", async () => {
    const publishing = await published("one", "two");
    publishing.settings("one", '{"id":"one","name":"Corrected"}');
    const publish = await publishing.start();
    publishing.workspace.build("one", "later");
    publishing.workspace.package("one");
    const { summary } = await publishing.finish(publish);
    assert.match(summary, /\*\*Built:\*\* 1\./);
    assert.match(summary, /### one\n\nIts settings have changed\. It has 7 runs, 3 freeride runs and 2 lifts\. Since the live version, 5 added and 2 removed\./);
    const changes = "Added: 5\n  run-210a14e3b7b3, [Fox](https://example.com) `&lt;b&gt;`\n  run-4076da3137a3, Blue Run\n" +
      "  run-c358af3c3f99, Itinéraire du Renard (freeride)\n  run-cc3e481349ca, Couloir (freeride)\n  run-f44eace68cd0, Old Path (freeride)\n" +
      "Removed: 2\n  run-88dd5137088d, Blue\n  run-f44eace68cd0, Old Path\n";
    assert.ok(summary.includes(`<details open><summary>Added and removed</summary>\n\n<pre>\n${changes}</pre>`), summary);
    const report = madeUp("later", "report.txt").replaceAll(">", "&gt;").replaceAll("<", "&lt;");
    assert.ok(summary.includes(`<details><summary>Full report</summary>\n\n<pre>\n${report}</pre>`), summary);
    assert.doesNotMatch(summary, /report\]\(/);
    assert.equal(readFileSync(join(publish.reports, "one.txt"), "utf8"), madeUp("later", "report.txt"));
    assert.equal(readFileSync(join(publish.reports, "one-changes.txt"), "utf8"), changes.replace("&lt;b&gt;", "<b>"));
  });

  test("lists freeride runs that were removed, and a run that is no longer one", () => {
    const freeride = (id: string) => ({ id, name: id, isFreeride: true as const });
    const text = describeChanges({
      id: "one", reason: "", runs: [{ id: "run-1", name: "run-1" }], lifts: [], freeride: [freeride("run-3")],
      live: [freeride("run-1"), freeride("run-2"), freeride("run-3")], report: "",
    });
    assert.equal(text, "Added: 1\n  run-1, run-1\nRemoved: 2\n  run-1, run-1 (freeride)\n  run-2, run-2 (freeride)\n");
  });

  test("shows a name as plain text, whatever is in it", async () => {
    const name = "</pre>\n\n[a](https://example.com) <img src=x> &amp; **b**";
    const text = describeBuilt([{ id: "one", reason: "It is a new resort", runs: [{ id: "run-1", name }], lifts: [], freeride: [], live: null, report: name }], 10_000);
    assert.ok(text.includes("  run-1, &lt;/pre&gt;  [a](https://example.com) &lt;img src=x&gt; &amp;amp; **b**\n"), text);
    // Everything from OpenSkiData is inside one of the two blocks.
    assert.equal(text.match(/<pre>/g)!.length, 2);
    assert.equal(text.match(/<\/pre>/g)!.length, 2);
    assert.doesNotMatch(text.replace(/<pre>[^]*?<\/pre>/g, ""), /example\.com/);
  });

  test("says what doesn't fit, leaving out reports before changes", () => {
    const resort = (id: string, size: number) =>
      ({ id, reason: "It is a new resort", runs: [{ id: "run-1", name: "é".repeat(50) }], lifts: [], freeride: [], live: null, report: "é".repeat(size) });
    const text = describeBuilt([resort("large", 5_000), resort("small", 10)], 2_000);
    assert.ok(Buffer.byteLength(text) <= 2_000);
    assert.match(text, /\*\*Too long for this summary:\*\* large \(report\)\. Read them in `reports` in this run's `resort-data` artifact/);
    assert.equal(text.match(/Added and removed<\/summary>/g)!.length, 2);
    assert.equal(text.match(/Full report<\/summary>/g)!.length, 1);
  });
});

test("an uncertain pair stops the run, and nothing is kept", async () => {
  const publishing = await published();
  await publishing.start({ buildAll: true });
  publishing.workspace.build("one", "later");
  await assert.rejects(checkIds(publishing.workspace.folders.data), /"old": "run-88dd5137088d", "new": "run-4076da3137a3"/);
  assert.deepEqual(publishing.github.changes, []);
});

suite("getting the published data", () => {
  test("needs no sign-in, and gives what the workflow starts from", async () => {
    const publishing = await published("one", "two");
    const { api, name } = publishing.github.repository;
    const { data } = publishing.workspace.folders;
    publishing.settings("three", '{"id":"three"}');
    write(publishing.file("one", "resort.json"), "Built here");
    const output: string[] = [];
    await getData(data, ["one", "three"], publishing.online.address, { api, name }, (line) => output.push(line));
    assert.equal(publishing.read("one", "ids.json"), EARLIER);
    assert.equal(publishing.read("one", "report.txt"), madeUp("earlier", "report.txt"));
    assert.deepEqual(JSON.parse(publishing.read("one", "resort.json")).runs, JSON.parse(madeUp("earlier", "resort.json")).runs);
    assert.ok(!existsSync(publishing.file("two", "ids.json")));
    assert.match(output.join("\n"), /one: has the files of version [0-9a-f]{16}, which is live\nthree: is new, so there is nothing to get/);
    assert.deepEqual(publishing.github.changes, []);

    await assert.rejects(getData(data, ["four"], publishing.online.address, { api, name }, () => {}), /There is no .*four/);
    publishing.github.data.assets = [];
    await assert.rejects(getData(data, ["one"], publishing.online.address, { api, name }, () => {}), /is needed in the resort-data release/);
  });
});

suite("packing the live data", () => {
  async function packed(change: (publishing: Publishing) => void = () => {}): Promise<{ publishing: Publishing; output: string; names: Promise<string[]> }> {
    const publishing = await Publishing.start("one", "two");
    await publishing.publishFirst();
    change(publishing);
    const output = join(publishing.workspace.parent, "archives");
    return { publishing, output, names: packLiveData(publishing.workspace.folders.data, output, publishing.online.address) };
  }

  test("makes archives that a run can start from", async () => {
    const { publishing, output, names } = await packed();
    publishing.github.changes = [];
    assert.deepEqual((await names).toSorted(), publishing.github.data.assets.map(({ name }) => name).toSorted());
    publishing.github.data.assets = [];
    for (const [name, bytes] of contents(output)) publishing.github.data.keep(name, bytes);
    publishing.checkout();
    const publish = await publishing.start();
    assert.deepEqual(publishing.builds, []);
    assert.equal((await publishing.finish(publish)).changed, false);
    assert.deepEqual(publishing.github.changes, []);
  });

  test("refuses files that aren't the live ones, and a list that lacks an ID", async () => {
    for (const [change, message] of [
      [(publishing: Publishing) => write(publishing.file("one", "resort.json"), "{}"), /one: .*resort.json isn't the same as the live one/],
      [(publishing: Publishing) => rmSync(publishing.file("one", "resort.json")), /one: there is no .*resort.json/],
      [(publishing: Publishing) => rmSync(publishing.file("one", "report.txt")), /one: there is no .*report.txt/],
      [(publishing: Publishing) => {
        const lines = EARLIER.split("\n").filter((line) => !line.startsWith('{"id":"lift-510282b3ec0b"'));
        write(publishing.file("one", "ids.json"), lines.join("\n"));
      }, /^Error: one: the new ID list for one lacks lift-510282b3ec0b/],
    ] as const) {
      const { output, names } = await packed(change);
      await assert.rejects(names, message);
      assert.ok(!existsSync(output));
    }
  });
});

test("both commands work, and say what went wrong", async () => {
  const publishing = await Publishing.start("one");
  await publishing.publishFirst();
  const { api, name } = publishing.github.repository;
  async function run(command: string, ...options: string[]): Promise<{ code: number; text: string }> {
    const child = spawn(process.execPath, [`publish/${command}.ts`, "--data", publishing.workspace.folders.data, "--address", publishing.online.address, ...options], {
      cwd: join(repository, "server"),
      env: { ...process.env, GITHUB_API_URL: api, GITHUB_REPOSITORY: name },
    });
    let text = "";
    for (const stream of [child.stdout, child.stderr]) stream.setEncoding("utf8").on("data", (part) => (text += part));
    return new Promise((resolve) => child.on("close", (code) => resolve({ code: code!, text })));
  }
  const output = join(publishing.workspace.parent, "archives");
  const packed = await run("pack-data", "--output", output);
  assert.equal(packed.code, 0);
  assert.match(packed.text, /one-[0-9a-f]{16}-[0-9a-f]{16}\.tar\.gz[^]*Nothing has been uploaded[^]*Open Database License/);
  assert.equal((await run("pack-data")).code, 1);
  publishing.checkout();
  assert.deepEqual((await run("get-data", "one")).code, 0);
  assert.equal(publishing.read("one", "ids.json"), EARLIER);
  const unknown = await run("get-data", "four");
  assert.equal(unknown.code, 1);
  assert.doesNotMatch(unknown.text, /    at /);
});
