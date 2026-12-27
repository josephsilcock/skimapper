import assert from "node:assert/strict";
import { existsSync, readFileSync, rmSync } from "node:fs";
import { join } from "node:path";
import { suite, test } from "node:test";
import { packData, readData } from "../publish/data-archives.ts";
import { parseIdList } from "../publish/id-list.ts";
import type { Publish } from "../publish/publish.ts";
import { Publishing } from "./publishing.ts";
import { write } from "./support.ts";

const EXTRA = "run-0123456789ab";

/** The made-up ID list with another run in it, which has gone. */
function withExtra(ids: string): string {
  const [line] = ids.split("\n").filter((text) => text.startsWith('{"id":"run-'));
  const { before: _, ...entry } = JSON.parse(line!.replace(/,$/, ""));
  return ids.replace('"entries":[\n', `$&${JSON.stringify({ ...entry, id: EXTRA, state: "gone" })},\n`);
}

/** The same data archive without one of its IDs, and with the right name for its contents. */
function withoutAnId({ name, bytes }: { name: string; bytes: Buffer }): { name: string; bytes: Buffer } {
  const { resort, version, files } = readData(name, bytes);
  const lines = files.get("ids.json")!.toString().split("\n");
  lines.splice(lines.findIndex((text) => text.startsWith('{"id":')), 1);
  return packData(resort, version, files.set("ids.json", Buffer.from(lines.join("\n"))));
}

/** Adds a data archive that is older than any published one, with an ID that none of those has. */
function addOldData(publishing: Publishing, id: string, version: string, day: number): string {
  const newest = publishing.github.data.assets.filter(({ name }) => name.startsWith(`${id}-`)).at(-1)!;
  const { files } = readData(newest.name, newest.bytes);
  const ids = Buffer.from(withExtra(files.get("ids.json")!.toString()));
  assert.ok(parseIdList(ids).lines.has(EXTRA));
  const { name, bytes } = packData(id, version, files.set("ids.json", ids));
  publishing.github.data.assets.unshift({ id: day, name, state: "uploaded", bytes, created: `2026-01-0${day}T00:00:00Z` });
  return name;
}

/** Prepares a publish of each of these resorts with another name, which gives each a new version. */
async function prepare(publishing: Publishing, name: string, ...ids: string[]): Promise<{ publish: Publish; summary: string }> {
  const publish = await publishing.start();
  for (const id of ids) {
    const list = publishing.read(id, "ids.json");
    publishing.workspace.build(id, "earlier", name);
    write(publishing.file(id, "ids.json"), list);
  }
  for (const id of ["one", "two"]) if (existsSync(publishing.file(id, "settings.json"))) publishing.workspace.package(id);
  return { publish, summary: (await publishing.finish(publish)).summary };
}

async function publishNamed(publishing: Publishing, name: string, ...ids: string[]): Promise<Publish> {
  const { publish } = await prepare(publishing, name, ...ids);
  await publishing.runPublishJob(publish);
  return publish;
}

function liveVersion(publishing: Publishing, id: string): string | undefined {
  return JSON.parse(publishing.liveList.toString()).resorts.find((resort: any) => resort.id === id)?.version;
}

function packages(publishing: Publishing, id: string): string[] {
  return publishing.github.packages.assets.map(({ name }) => name).filter((name) => name.startsWith(`${id}-`))
    .map((name) => name.slice(id.length + 1, -".tar.gz".length)).sort();
}

function online(publishing: Publishing, id: string): string[] {
  const paths = [...publishing.online.files.keys()].map((path) => path.split("/"));
  return [...new Set(paths.filter(([, , resort]) => resort === id).map(([, , , version]) => version!))].sort();
}

function dataNames(publishing: Publishing, id = "one"): string[] {
  return publishing.github.data.assets.map(({ name }) => name).filter((name) => name.startsWith(`${id}-`));
}

function assertKept(publishing: Publishing, id: string, ...versions: (string | undefined)[]): void {
  assert.deepEqual(packages(publishing, id), versions.toSorted());
  assert.deepEqual(online(publishing, id), versions.toSorted());
}

function idsIn(publishing: Publishing, name: string): Set<string> {
  const { bytes } = publishing.github.data.assets.find((asset) => asset.name === name)!;
  return new Set(readData(name, bytes).ids.lines.keys());
}

function deletedNames(publishing: Publishing): string[] {
  return publishing.deleted.filter((line) => line.includes(": deleted")).map((line) => line.split(":")[0]!).sort();
}

function namesToDelete(summary: string): string[] {
  const section = /### Will be deleted after publishing\n\n([^]*?)\n\n/.exec(summary)![1]!;
  return [...section.matchAll(/`([^`]+)`/g)].map(([, name]) => name!).sort();
}

/** Undoes the latest publish, by putting back what was online before it. */
function undo(publishing: Publishing, before: Map<string, Buffer>): void {
  publishing.online.files = new Map(before);
}

function failDeletes(publishing: Publishing): void {
  publishing.github.onChange = (route) => {
    if (route.startsWith("DELETE")) throw new Error();
  };
}

function snapshot(publishing: Publishing): string[] {
  return [publishing.github.packages, publishing.github.data].flatMap(({ assets }) => assets.map(({ name }) => name));
}

suite("the packages that are kept", () => {
  test("are the new version and the one that was live before, for every resort", async () => {
    const publishing = await Publishing.start("one", "two");
    await publishing.publishFirst();
    const first = liveVersion(publishing, "one");
    const firstOfTwo = liveVersion(publishing, "two");
    await publishNamed(publishing, "B", "one", "two");
    const second = liveVersion(publishing, "one");
    const secondOfTwo = liveVersion(publishing, "two");
    assertKept(publishing, "one", first, second);
    let before = second;
    for (const name of ["C", "D"]) {
      await publishNamed(publishing, name, "one");
      const live = liveVersion(publishing, "one");
      assert.notEqual(live, before);
      assertKept(publishing, "one", before, live);
      assertKept(publishing, "two", firstOfTwo, secondOfTwo);
      before = live;
    }

    rmSync(join(publishing.workspace.folders.data, "two"), { recursive: true });
    for (const name of ["E", "F", "G", "H", "I", "J"]) await publishNamed(publishing, name, "one");
    assert.equal(liveVersion(publishing, "two"), undefined);
    assert.equal(packages(publishing, "one").length, 2);
    assertKept(publishing, "two", firstOfTwo, secondOfTwo);
    assert.equal(dataNames(publishing, "two").length, 2);
  });

  test("don't include one that was undone, even though it is newer", async () => {
    const publishing = await Publishing.start("one");
    await publishing.publishFirst();
    const a = liveVersion(publishing, "one");
    const beforeB = new Map(publishing.online.files);
    await publishing.publishLater("one");
    const b = liveVersion(publishing, "one");
    const idsOfB = idsIn(publishing, dataNames(publishing).at(-1)!);
    undo(publishing, beforeB);

    const beforeC = await prepare(publishing, "C", "one");
    let filesWithOldList = new Map<string, Buffer>();
    await publishing.runPublishJob(beforeC.publish, "old", () => {
      filesWithOldList = new Map(publishing.online.files).set("v1/resorts.json", readFileSync(beforeC.publish.oldList));
    });
    const c = liveVersion(publishing, "one");
    assert.equal(new Set([a, b, c]).size, 3);
    assertKept(publishing, "one", a, c);
    assert.deepEqual(namesToDelete(beforeC.summary), [`one-${b}.tar.gz`]);
    const newest = idsIn(publishing, dataNames(publishing).at(-1)!);
    assert.deepEqual([...idsOfB].filter((id) => !newest.has(id)), []);

    undo(publishing, filesWithOldList);
    assert.equal(liveVersion(publishing, "one"), a);
    await publishNamed(publishing, "D", "one");
    assertKept(publishing, "one", a, liveVersion(publishing, "one"));
  });

  test("of a resort that was withdrawn are its last live version and the newest other", async () => {
    const publishing = await Publishing.start("one", "two");
    await publishing.publishFirst();
    await publishNamed(publishing, "B", "two");
    const before = new Map(publishing.online.files);
    const live = liveVersion(publishing, "two");
    await publishNamed(publishing, "C", "two");
    const newest = liveVersion(publishing, "two");
    undo(publishing, before);
    rmSync(join(publishing.workspace.folders.data, "two"), { recursive: true });
    await publishNamed(publishing, "D", "one");
    assertKept(publishing, "two", live, newest);
  });

  test("of a resort that didn't change are the live version and the one added last, whatever their names", async () => {
    const low = "1111111111111111";
    const live = "5555555555555555";
    const high = "9999999999999999";
    for (const [first, second] of [[low, high], [high, low]] as const) {
      const publishing = await Publishing.start("one", "two");
      const { workspace, github } = publishing;
      const setVersion = (version: string) => workspace.manifest("two", (manifest) => (manifest.version = version));
      setVersion(first);
      await publishing.publishFirst();
      const publishVersion = async (version: string) => {
        const publish = await publishing.start();
        workspace.build("two", "earlier", version);
        workspace.package("two");
        setVersion(version);
        await publishing.finish(publish);
        await publishing.runPublishJob(publish);
      };
      await publishVersion(second);
      failDeletes(publishing);
      await assert.rejects(publishVersion(live), /GitHub refused DELETE/);
      github.onChange = () => {};
      assert.deepEqual(packages(publishing, "two"), [low, live, high]);

      const publish = await publishing.start();
      workspace.build("one", "earlier", "Another");
      workspace.package("one");
      await publishing.finish(publish);
      await publishing.runPublishJob(publish);
      assert.equal(liveVersion(publishing, "two"), live);
      assertKept(publishing, "two", second, live);
    }
  });
});

suite("the data archives that are kept", () => {
  test("are the newest five and those of the kept versions", async () => {
    const publishing = await Publishing.start("one");
    await publishing.publishFirst();
    const first = liveVersion(publishing, "one");
    const [oldest] = dataNames(publishing);
    const everything = idsIn(publishing, oldest!);
    for (let run = 0; run < 5; run++) {
      const before = new Map(publishing.online.files);
      await publishNamed(publishing, `Undone ${run}`, "one");
      undo(publishing, before);
    }
    // The first is still live, but isn't one of the newest five.
    assert.equal(dataNames(publishing).length, 6);
    await publishNamed(publishing, "Seventh", "one");
    assert.equal(dataNames(publishing).length, 6);
    assert.equal(dataNames(publishing)[0], oldest);
    assertKept(publishing, "one", first, liveVersion(publishing, "one"));

    const [, ...others] = dataNames(publishing);
    const { publish, summary } = await prepare(publishing, "Eighth", "one");
    await publishing.runPublishJob(publish);
    assert.deepEqual(dataNames(publishing).slice(0, 4), others.slice(1));
    assert.equal(dataNames(publishing).length, 5);
    assert.match(summary, /Versions kept, with any new ones: 2 of/);
    assert.match(summary, /Data archives kept, with any new ones: 5 of/);
    assert.match(summary, /Files in the site: 11 of/);
    const newest = idsIn(publishing, dataNames(publishing).at(-1)!);
    assert.deepEqual([...everything].filter((id) => !newest.has(id)), []);
  });

  test("are five after seven publishes, and the summary names exactly what was deleted", async () => {
    const publishing = await Publishing.start("one");
    await publishing.publishFirst();
    const all = dataNames(publishing);
    for (const name of ["2", "3", "4", "5", "6", "7"]) {
      const before = snapshot(publishing);
      const { publish, summary } = await prepare(publishing, name, "one");
      await publishing.runPublishJob(publish);
      assert.deepEqual(before.filter((archive) => !snapshot(publishing).includes(archive)).sort(), namesToDelete(summary));
      assert.deepEqual(deletedNames(publishing), namesToDelete(summary));
      if (name === "2") assert.match(summary, /### Will be deleted after publishing\n\nNothing\n/);
      all.push(dataNames(publishing).at(-1)!);
    }
    assert.deepEqual(dataNames(publishing), all.slice(-5));
  });

  test("include an old one if no newer one has all its IDs, and the summary says so", async () => {
    const publishing = await Publishing.start("one", "two");
    await publishing.publishFirst();
    for (const name of ["2", "3", "4", "5"]) await publishNamed(publishing, name, "one");
    // Two old lists have the ID, so the newer of them is enough.
    const newer = addOldData(publishing, "one", "0000000000000002", 2);
    const older = addOldData(publishing, "one", "0000000000000001", 1);

    const { publish, summary } = await prepare(publishing, "Another", "two");
    assert.deepEqual(namesToDelete(summary), [older]);
    assert.ok(summary.includes(`**Kept only because no newer data archive has all their IDs:** \`${newer}\``), summary);
    await publishing.runPublishJob(publish);
    assert.ok(dataNames(publishing).includes(newer));
    assert.ok(!dataNames(publishing).includes(older));
  });

  test("of a resort that was withdrawn are still its newest five, and an older one if only that has an ID", async () => {
    const publishing = await Publishing.start("one", "two");
    await publishing.publishFirst();
    for (const name of ["2", "3", "4", "5"]) await publishNamed(publishing, name, "two");
    const newest = dataNames(publishing, "two");
    assert.equal(newest.length, 5);
    const onlyCopy = addOldData(publishing, "two", "0000000000000001", 1);

    rmSync(join(publishing.workspace.folders.data, "two"), { recursive: true });
    for (const name of ["6", "7"]) {
      await publishNamed(publishing, name, "one");
      assert.equal(liveVersion(publishing, "two"), undefined);
      assert.deepEqual(dataNames(publishing, "two"), [onlyCopy, ...newest]);
    }
  });
});

test("a run that is rejected or has nothing to publish deletes nothing", async () => {
  const publishing = await Publishing.start("one");
  await publishing.publishFirst();
  await publishNamed(publishing, "B", "one");
  publishing.github.changes = [];
  const { publish, summary: rejected } = await prepare(publishing, "C", "one");
  assert.equal(namesToDelete(rejected).length, 1);
  assert.deepEqual(publishing.github.changes, []);

  // An old version is left, which the next publish with a change would delete.
  failDeletes(publishing);
  await assert.rejects(publishing.runPublishJob(publish), /GitHub refused DELETE/);
  assert.equal(packages(publishing, "one").length, 3);
  publishing.github.onChange = () => {};
  publishing.github.changes = [];
  const before = snapshot(publishing);
  const { summary } = await prepare(publishing, "C", "one");
  assert.match(summary, /^## Nothing to publish[^]*### Will be deleted after publishing\n\nNothing\n/);
  assert.deepEqual(snapshot(publishing), before);
  assert.deepEqual(publishing.github.changes, []);
});

suite("the delete step", () => {
  /** Ready for a publish that deletes one package and one data archive. */
  async function ready(): Promise<{ publishing: Publishing; publish: Publish; summary: string }> {
    const publishing = await Publishing.start("one");
    await publishing.publishFirst();
    for (const name of ["2", "3", "4", "5"]) await publishNamed(publishing, name, "one");
    const { publish, summary } = await prepare(publishing, "6", "one");
    assert.equal(namesToDelete(summary).length, 2);
    return { publishing, publish, summary };
  }

  function changeDeletions(job: Publish, change: (deletions: any) => void): void {
    const deletions = JSON.parse(readFileSync(job.deletions, "utf8"));
    change(deletions);
    write(job.deletions, JSON.stringify(deletions));
  }

  /**
   * [change] gets the publish job's copy of what was prepared, after the new list has gone live, and what the prepare job
   * made. Returns the error's message.
   */
  async function assertDeletesNothing(
    change: (publishing: Publishing, job: Publish, prepared: Publish) => void, ...messages: RegExp[]
  ): Promise<string> {
    const { publishing, publish } = await ready();
    let before: string[] = [];
    let text = "";
    await assert.rejects(publishing.runPublishJob(publish, "old", (job) => {
      change(publishing, job, publish);
      before = snapshot(publishing);
      publishing.github.changes = [];
    }), (error: Error) => {
      for (const message of messages) assert.match(error.message, message);
      text = error.message;
      return true;
    });
    assert.deepEqual(snapshot(publishing), before);
    assert.deepEqual(publishing.github.changes, []);
    return text;
  }

  test("deletes nothing if the live list isn't the run's new one", async () => {
    const messages = [/isn't this run's new list, so no old versions were deleted/, /start a new run/];
    await assertDeletesNothing(({ online }) => {
      online.files.set("v1/resorts.json", Buffer.from('{"formatVersion":1,"resorts":[]}'));
    }, ...messages);
    // As when the publish has been undone: the same resorts, with their earlier versions.
    await assertDeletesNothing((publishing, _, prepared) => {
      const version = liveVersion(publishing, "one");
      publishing.online.files.set("v1/resorts.json", readFileSync(prepared.oldList));
      const undone = liveVersion(publishing, "one");
      assert.ok(undone !== undefined && undone !== version);
    }, ...messages);
  });

  test("deletes nothing if the newer list can't be downloaded, is damaged or lacks an ID", async () => {
    const newest = ({ github }: Pick<Publishing, "github">) => github.data.assets.at(-1)!;
    const both = /^one-\S+ can't be deleted, because one-\S+ should have all its IDs: /m;
    await assertDeletesNothing((publishing) => {
      const asset = newest(publishing);
      asset.bytes = asset.bytes.subarray(0, 100);
    }, both, /it is damaged/, /No old versions were deleted$/);
    await assertDeletesNothing((publishing) => {
      publishing.github.data.assets.pop();
    }, both, /it isn't in the resort-data release/, /has no data archive in the resort-data release, but it is needed/);
    await assertDeletesNothing(({ github }, job) => {
      const short = withoutAnId(newest({ github }));
      github.data.keep(short.name, short.bytes);
      changeDeletions(job, (deletions) => (deletions.data[0].coveredBy = short.name));
    }, both, /it lacks (run|lift)-[0-9a-f]{12}/);
  });

  test("deletes nothing if only the second of two newer lists lacks an ID", async () => {
    let names: string[] = [];
    const message = await assertDeletesNothing(({ github }, job) => {
      // The first is on the list already. None of these three is for a version that is needed.
      const [, second, third] = github.data.assets;
      const short = withoutAnId(third!);
      Object.assign(third!, short);
      changeDeletions(job, ({ data }) => {
        assert.equal(data.length, 1);
        data.push({ resort: "one", name: second!.name, coveredBy: short.name });
      });
      names = [second!.name, short.name];
    });
    const [problem, ...others] = message.split("\n");
    assert.ok(problem!.startsWith(`${names[0]} can't be deleted, because ${names[1]} should have all its IDs: it lacks `), message);
    assert.deepEqual(others, ["No old versions were deleted"]);
  });

  test("deletes nothing if a version that is needed has no package or data", async () => {
    await assertDeletesNothing(({ github }) => {
      github.packages.assets.splice(-2, 1);
    }, /isn't in the resort-packages release, but it is needed/);
    await assertDeletesNothing(({ github }) => {
      github.data.assets.splice(-2, 1);
    }, /has no data archive in the resort-data release, but it is needed/);
  });

  test("deletes nothing if a needed version is on its list", async () => {
    await assertDeletesNothing((_, job) => {
      changeDeletions(job, (deletions) => deletions.packages.push(...deletions.previous));
    }, /was to be deleted, but it is needed/);
    await assertDeletesNothing(({ github }, job) => {
      const [previous, newest] = github.data.assets.slice(-2).map(({ name }) => name);
      changeDeletions(job, ({ data }) => data.push({ resort: "one", name: previous, coveredBy: newest }));
    }, /^one-\S+-\S+\.tar\.gz was to be deleted, but it is needed/);
  });

  test("deletes nothing if the newer list is to be deleted too", async () => {
    await assertDeletesNothing(({ github }, job) => {
      const names = github.data.assets.map(({ name }) => name);
      changeDeletions(job, ({ data }) => {
        data[0].coveredBy = names[1];
        data.push({ resort: "one", name: names[1], coveredBy: names.at(-1) });
      });
    }, /should have all its IDs: it was to be deleted too/);
  });

  test("that fails after any number of archives is finished by running the job again", async () => {
    for (let failing = 0; ; failing++) {
      const { publishing, publish, summary } = await ready();
      const before = snapshot(publishing);
      let count = 0;
      let deletes = 0;
      publishing.github.onChange = (route) => {
        if (route.startsWith("DELETE") && count++ === failing) throw new Error();
        if (route.startsWith("DELETE")) deletes++;
      };
      let error: Error | undefined;
      await publishing.runPublishJob(publish).catch((caught) => (error = caught));
      assert.equal(deletes, Math.min(failing, 2));
      if (failing === 1) {
        assert.equal(publishing.github.packages.assets.length, 2, "The package wasn't deleted first");
        assert.equal(publishing.github.data.assets.length, 6);
      }

      publishing.github.changes = [];
      await publishing.runPublishJob(publish, "new");
      const after = snapshot(publishing);
      assert.equal(new Set(after).size, after.length);
      assert.deepEqual(before.filter((name) => !after.includes(name)).sort(), namesToDelete(summary));
      assert.equal(publishing.github.packages.assets.length, 2);
      assert.equal(publishing.github.data.assets.length, 5);
      assert.ok(publishing.github.changes.every((change) => change.startsWith("DELETE")));
      if (failing === 2) {
        assert.equal(error, undefined);
        assert.ok(publishing.deleted.every((line) => line.includes("had already gone")));
        return;
      }
      assert.match(error!.message, /GitHub refused DELETE/);
    }
  });

  test("leaves what it couldn't delete for the next publish", async () => {
    const { publishing, publish } = await ready();
    failDeletes(publishing);
    await assert.rejects(publishing.runPublishJob(publish), /GitHub refused DELETE/);
    assert.equal(publishing.github.packages.assets.length, 3);
    publishing.github.onChange = () => {};
    await publishNamed(publishing, "7", "one");
    assert.equal(publishing.github.packages.assets.length, 2);
    assert.equal(publishing.github.data.assets.length, 5);
  });

  test("doesn't stop the job from noticing what another run added, or a data archive that is missing", async () => {
    const { publishing, publish } = await ready();
    await publishing.runPublishJob(publish);
    const [asset] = publishing.github.data.assets.splice(1, 1);
    await assert.rejects(publishing.runPublishJob(publish, "new"), new RegExp(`no longer has ${asset!.name}`));
    publishing.github.data.assets.splice(1, 0, asset!);
    publishing.github.packages.keep("one-0123456789abcdef.tar.gz", Buffer.alloc(0));
    await assert.rejects(publishing.runPublishJob(publish, "new"), /prepared without: one-0123456789abcdef\.tar\.gz/);
  });
});
