import assert from "node:assert/strict";
import { chmodSync, existsSync, readdirSync, readFileSync, rmSync, writeFileSync } from "node:fs";
import { join } from "node:path";
import { suite, test } from "node:test";
import { packData, readData } from "../publish/data-archives.ts";
import { describeHeldBack } from "../publish/held-back.ts";
import type { Outcome } from "../publish/outcomes.ts";
import type { Publish } from "../publish/publish.ts";
import { Publishing } from "./publishing.ts";
import { madeUp, write } from "./support.ts";

const AREA = { south: 46, west: 7, north: 46.2, east: 7.4 };

/** What the resort job wrote when every run in the made-up resort had become easier. Its own tests check that it still does. */
const LATER: Outcome = JSON.parse(madeUp("later", "outcomes.json"))["made-up"];
const LATER_PROBLEMS = ["3 freeride runs were added. The limit is 2", "Runs became easier"];

async function published(...ids: string[]): Promise<Publishing> {
  const publishing = await Publishing.start(...ids);
  for (const id of ids) publishing.settings(id, JSON.stringify({ id, area: AREA }));
  await publishing.publishFirst();
  publishing.github.changes = [];
  return publishing;
}

/** Builds and packages a resort so that only its name has changed. */
function rename(publishing: Publishing, id: string, name = "Renamed"): void {
  publishing.workspace.build(id, "earlier", name);
  publishing.workspace.package(id);
}

function listed(bytes: Uint8Array): any[] {
  return JSON.parse(Buffer.from(bytes).toString()).resorts;
}

function kept(publishing: Publishing): string[] {
  return [publishing.github.packages, publishing.github.data].flatMap(({ assets }) => assets.map(({ name }) => name));
}

/** Does a hand run that builds `one`, and publishes it. */
async function publishByHand(publishing: Publishing, change: () => void): Promise<void> {
  const publish = await publishing.start({ resorts: "one" });
  change();
  await publishing.finish(publish);
  await publishing.runPublishJob(publish);
  publishing.github.changes = [];
}

/** Does an automatic run up to the publish job. [change] stands in for the resort job. */
async function prepare(publishing: Publishing, change: () => void = () => {}) {
  const publish = await publishing.start({ automatic: true });
  change();
  return { publish, ...await publishing.finish(publish, true) };
}

suite("an automatic run", () => {
  test("publishes only the resort that passes, whatever is wrong with the others", async () => {
    const ids = ["broken", "new-name", "safe", "same", "suspicious", "uncertain"];
    const publishing = await published(...ids);
    // The same list, but not as this code would write it.
    const oldList = Buffer.from(JSON.stringify(JSON.parse(publishing.liveList.toString())));
    publishing.online.files.set("v1/resorts.json", oldList);
    const before = kept(publishing);

    const { publish, summary, changed, heldBack } = await prepare(publishing, () => {
      assert.deepEqual(publishing.builds.map(({ id }) => id), ids);
      publishing.outcomes.broken = { failure: { message: "These checks failed:\n  The resort doesn't join up" }, report: madeUp("earlier", "report.txt") };
      publishing.workspace.build("new-name", "earlier", "Гора");
      rmSync(join(publishing.workspace.folders.packages, "new-name"), { recursive: true });
      publishing.packageFailures["new-name"] = "The map can't draw every character";
      rename(publishing, "safe");
      rename(publishing, "suspicious");
      publishing.outcomes.suspicious = { findings: LATER.findings };
      publishing.workspace.build("uncertain", "later");
      publishing.workspace.package("uncertain");
    });
    assert.equal(changed, true);
    assert.deepEqual(heldBack, ["broken", "new-name", "suspicious", "uncertain"]);
    assert.deepEqual(readdirSync(publish.newData).map((name) => name.slice(0, 5)), ["safe-"]);

    assert.match(summary, /^## Held back: broken, new-name, suspicious, uncertain\n/);
    for (const part of [
      "### broken\n\n- **It couldn't be built**\n  - `These checks failed:`\n  - `The resort doesn't join up`\n",
      "### new-name\n\n- **Its package couldn't be made**\n  - `The map can't draw every character`\n",
      "### suspicious\n\n- **3 freeride runs were added. The limit is 2**\n  - `run-c358af3c3f99, Itinéraire du Renard, starts at 46.0089932, 7.0`\n",
      "- **Runs became easier**\n  - `run-11d6efc694ce, Red side, starts at 46.0089932, 7.0001036, from expert to intermediate`\n",
      "start a hand run with **Run workflow** and `suspicious` in `resorts`",
      "### uncertain\n\n- **It has uncertain IDs: 1**\n  - New: `run-4076da3137a3, Blue Run`",
      '    { "old": "run-88dd5137088d", "new": "run-4076da3137a3", "same": TRUE_OR_FALSE, "reason": "WHY" }',
      "so they go live now",
      "The build failed its checks.\n\n<details><summary>Full report</summary>\n\n<pre>\nMade-up",
    ]) assert.ok(summary.includes(part), `${part} is missing from: ${summary}`);
    assert.match(summary, /\| same \| .* \| None \|/);
    assert.match(summary, /\| uncertain \| .* \| Held back \|/);
    assert.match(readFileSync(join(publish.reports, "held-back.md"), "utf8"), /### suspicious/);
    // The failed build has nothing to compare, so it has no list of changes.
    const reports = readdirSync(publish.reports);
    assert.ok(reports.includes("broken.txt") && reports.includes("safe-changes.txt"), `${reports}`);
    assert.ok(!reports.includes("broken-changes.txt"), `${reports}`);

    await publishing.runPublishJob(publish);
    const [old, now] = [listed(oldList), listed(publishing.liveList)];
    assert.deepEqual(now.map(({ id }) => id), ids);
    for (const [index, resort] of now.entries()) {
      if (resort.id === "safe") assert.equal(resort.name, "Renamed");
      else assert.deepEqual(resort, old[index]);
    }
    const added = kept(publishing).filter((name) => !before.includes(name));
    assert.ok(added.length === 2 && added.every((name) => name.startsWith(`safe-${now[2].version}`)), `${added}`);
  });

  test("holds back a resort whose build failed before it made a report, and publishes the others", async () => {
    const publishing = await published("broken", "safe");
    const { publish, summary, heldBack } = await prepare(publishing, () => {
      publishing.outcomes.broken = { failure: { message: "There are no lifts in its area" }, report: null };
      rename(publishing, "safe");
    });
    assert.deepEqual(heldBack, ["broken"]);
    assert.ok(summary.includes("### broken\n\n- **It couldn't be built**\n  - `There are no lifts in its area`\n"), summary);
    const reports = readdirSync(publish.reports);
    assert.ok(reports.includes("safe.txt"), `${reports}`);
    assert.ok(!reports.includes("broken.txt") && !reports.includes("broken-changes.txt"), `${reports}`);

    await publishing.runPublishJob(publish);
    assert.deepEqual(listed(publishing.liveList).map(({ name }) => name === "Renamed"), [false, true]);
  });

  test("changes nothing if no resort has changed, or all of those that have are held back", async () => {
    const publishing = await published("one", "two");
    const same = await prepare(publishing);
    assert.deepEqual([same.changed, same.heldBack], [false, []]);
    assert.match(same.summary, /^## Nothing to publish/);
    assert.doesNotMatch(same.summary, /go live now|Held back/);

    const list = publishing.liveList;
    const held = await prepare(publishing, () => {
      rename(publishing, "one");
      publishing.outcomes.one = { findings: LATER.findings };
    });
    assert.deepEqual([held.changed, held.heldBack], [false, ["one"]]);
    assert.deepEqual(readFileSync(held.publish.newList), list);
    assert.ok(!existsSync(held.publish.newData));
    assert.deepEqual(JSON.parse(readFileSync(held.publish.deletions, "utf8")), { previous: [], packages: [], data: [] });
    assert.deepEqual(publishing.github.changes, []);
  });

  test("compares the settings with the newest of a live version's data archives", async () => {
    const publishing = await published("one", "two");
    const [first] = kept(publishing).filter((name) => /^one-.{16}-/.test(name));
    const { version, files } = readData(first!, publishing.github.data.assets.find(({ name }) => name === first)!.bytes);
    const nameWith = (settings: string) => packData("one", version, new Map(files).set("settings.json", Buffer.from(settings))).name;
    // The newer archive's name comes first, so the order of the names is the wrong one to use.
    const settings = Array.from({ length: 100 }, (_, index) => JSON.stringify({ id: "one", area: AREA, lowerLimits: { lifts: index } }))
      .find((text) => nameWith(text) < first!)!;

    await publishByHand(publishing, () => rename(publishing, "one", "B"));
    publishing.settings("one", settings);
    await publishByHand(publishing, () => rename(publishing, "one", "Test Mountain"));
    assert.deepEqual(kept(publishing).filter((name) => name.startsWith(`one-${version}-`)), [first, nameWith(settings)]);

    const { changed, heldBack, summary } = await prepare(publishing, () => rename(publishing, "one"));
    assert.deepEqual([changed, heldBack], [true, []], summary);
  });

  test("keeps the package and data of a resort that is held back, while others get new versions", async () => {
    const publishing = await published("one", "two");
    const before = kept(publishing).filter((name) => name.startsWith("one-"));
    for (const name of ["B", "C", "D", "E", "F", "G", "H"]) {
      const { publish, heldBack } = await prepare(publishing, () => {
        rename(publishing, "two", name);
        rename(publishing, "one", name);
        publishing.outcomes.one = { findings: LATER.findings };
      });
      assert.deepEqual(heldBack, ["one"]);
      await publishing.runPublishJob(publish);
    }
    assert.deepEqual(kept(publishing).filter((name) => name.startsWith("one-")), before);
    assert.equal(publishing.github.packages.assets.filter(({ name }) => name.startsWith("two-")).length, 2);
  });
});

/** What to do about `one` for each reason, by how the reason starts. The rest are about the data. */
const ADVICE = {
  "It couldn't be built": "If the source is wrong, correct it in OpenStreetMap. If not, change `resort-data/one/settings.json`, merge that, " +
    "then start a hand run with **Run workflow**.",
  "It has uncertain IDs": "Each new run or lift may be an old one redrawn. Compare the two places. Then add each entry to `sameAs` in " +
    "`resort-data/one/settings.json`, with `true` if they are the same or `false` if not, and why. Merge that, then start a hand run with **Run workflow**.",
  "Its package couldn't be made": "Fix what it says, as in [If it fails](https://github.com/josephsilcock/skimapper/blob/main/docs/development.md#if-it-fails). " +
    "Merge that, then start a hand run with **Run workflow**.",
  "It is a new resort": "To add it, start a hand run with **Run workflow**. A new resort also needs `base_map_date`.",
  "It is live, but it has no settings": "To stop offering it, start a hand run with **Run workflow**. If that isn't what you want, put its folder back.",
  "Its settings aren't those": "Check the settings, then start a hand run with **Run workflow**. If the area has changed, it also needs `base_map_date`.",
  "Other files in its package": "Check the new style, fonts, icons or base map, then start a hand run with **Run workflow**.",
};
const DATA_ADVICE = "If the changes are right, start a hand run with **Run workflow** and `one` in `resorts`. It publishes them without asking. " +
  "If they are wrong, correct them in OpenStreetMap or in the settings. Until then, do nothing.";

/** The reasons that stop a hand run until something is fixed. */
const BLOCKING = ["It couldn't be built", "It has uncertain IDs", "Its package couldn't be made"];
/** The same as [ADVICE], for a resort that also has one of those reasons. */
const BLOCKED_ADVICE = {
  ...ADVICE,
  "Its settings aren't those": "Check the settings. If the area has changed, the hand run also needs `base_map_date`.",
  "Other files in its package": "Check the new style, fonts, icons or base map before you start the hand run.",
};
const BLOCKED_DATA_ADVICE = "If the changes are wrong, correct them in OpenStreetMap or in the settings. " +
  "If they are right, first fix what stops the resort being made, then include `one` in `resorts` in the hand run.";
const FIX_ALL = "Fix everything that stops the resort being made before you start the hand run. It stops if anything is left.";

function adviceFor(reasons: string[]): string[] {
  const blocking = reasons.filter((reason) => BLOCKING.some((start) => reason.startsWith(start))).length;
  const [known, data] = blocking > 0 ? [BLOCKED_ADVICE, BLOCKED_DATA_ADVICE] : [ADVICE, DATA_ADVICE];
  const advice = reasons.map((reason) => Object.entries(known).find(([start]) => reason.startsWith(start))?.[1] ?? data);
  return [...new Set(advice), ...(blocking > 1 ? [FIX_ALL] : [])];
}

suite("a resort is held back", () => {
  /** Checks that only `one` is held back, with these reasons, and that nothing else is lost. */
  async function assertHeldBack(publishing: Publishing, change: () => void, ...reasons: string[]): Promise<string> {
    const list = publishing.liveList;
    const { publish, summary, changed, heldBack } = await prepare(publishing, change);
    assert.deepEqual([changed, heldBack], [false, ["one"]], summary);
    const [, section, next] = /### one\n\n([^]*?)\n\n\*\*What to do:\*\*\n\n((?:- .*\n)+)/.exec(summary)!;
    assert.deepEqual([...section!.matchAll(/^- \*\*(.*)\*\*$/gm)].map(([, reason]) => reason), reasons);
    const advice = `${adviceFor(reasons).map((text) => `- ${text}`).join("\n")}\n`;
    assert.equal(next, advice);
    assert.ok(readFileSync(join(publish.reports, "held-back.md"), "utf8").endsWith(`**What to do:**\n\n${advice}`));
    assert.deepEqual(readFileSync(publish.newList), list);
    return summary;
  }

  test("if it is new, even if it was published before", async () => {
    const publishing = await published("two");
    publishing.settings("one", '{"id":"one"}');
    const summary = await assertHeldBack(publishing, () => {}, "It is a new resort, so it isn't live");
    assert.match(summary, /`base_map_date`/);
    assert.deepEqual(publishing.builds.map(({ id }) => id), ["two"]);

    rmSync(join(publishing.workspace.folders.data, "one"), { recursive: true });
    const both = await published("one", "two");
    const settings = both.read("one", "settings.json");
    rmSync(join(both.workspace.folders.data, "one"), { recursive: true });
    const withdrawn = await both.start();
    await both.finish(withdrawn);
    await both.runPublishJob(withdrawn);
    both.settings("one", settings);
    await assertHeldBack(both, () => {}, "It is a new resort, so it isn't live");
  });

  test("if its folder has been removed", async () => {
    const publishing = await published("one", "two");
    rmSync(join(publishing.workspace.folders.data, "one"), { recursive: true });
    const summary = await assertHeldBack(publishing, () => {}, "It is live, but it has no settings in `resort-data/` any more");
    assert.doesNotMatch(summary, /No longer offered/);
  });

  test("if its settings differ, unless nothing would change", async () => {
    const publishing = await published("one", "two");
    const reason = "Its settings aren't those that the live version was built with";
    publishing.settings("one", JSON.stringify({ id: "one", area: AREA, lowerLimits: {} }));
    const { changed, heldBack } = await prepare(publishing);
    assert.deepEqual([changed, heldBack], [false, []]);
    await assertHeldBack(publishing, () => rename(publishing, "one"), reason);

    publishing.workspace.build("one", "earlier");
    publishing.workspace.package("one");
    publishing.settings("one", JSON.stringify({ id: "one", area: { ...AREA, east: 7.5 } }));
    await assertHeldBack(publishing, () => {}, reason);
  });

  test("if anything in its package but the resort file isn't the live one", async () => {
    const publishing = await published("one", "two");
    const reason = "Other files in its package aren't the same as the live ones";
    for (const path of ["style.json", "basemap.pmtiles", "fonts/new.pbf"]) {
      const summary = await assertHeldBack(publishing, () => {
        publishing.workspace.package("one");
        write(publishing.workspace.packaged("one", path), "[]");
        publishing.workspace.manifest("one");
      }, reason);
      assert.ok(summary.includes(`  - \`${path}\``), summary);
      rmSync(publishing.workspace.packaged("one", path));
    }
    await assertHeldBack(publishing, () => {
      publishing.workspace.package("one");
      rmSync(publishing.workspace.packaged("one", "style.json"));
      publishing.workspace.manifest("one");
    }, reason);
  });

  test("if a file in its package is over the limit", async () => {
    const publishing = await published("one", "two");
    const summary = await assertHeldBack(publishing, () => {
      write(publishing.workspace.packaged("one", "basemap.pmtiles"), " ".repeat(26_214_401));
      publishing.workspace.manifest("one");
    }, "Its package couldn't be made", "Other files in its package aren't the same as the live ones");
    assert.match(summary, /26214401 bytes\. Cloudflare's limit is 26214400/);
  });

  test("without advice to start a hand run for changed data, if it can't be made", async () => {
    const publishing = await published("one", "two");
    const lifts = { problem: "Lifts were added", items: [] };
    await assertHeldBack(publishing, () => {
      publishing.outcomes.one = { failure: { message: "No" }, findings: [lifts, ...LATER.findings!], report: madeUp("earlier", "report.txt") };
    }, "It couldn't be built", "Lifts were added", ...LATER_PROBLEMS);

    const uncertain = await published("one", "two");
    const summary = await assertHeldBack(uncertain, () => {
      uncertain.workspace.build("one", "later");
      uncertain.workspace.package("one");
      uncertain.outcomes.one = { findings: LATER.findings };
    }, "It has uncertain IDs: 1", ...LATER_PROBLEMS);
    assert.ok(summary.includes('{ "old": "run-88dd5137088d", "new": "run-4076da3137a3", "same": TRUE_OR_FALSE, "reason": "WHY" }'), summary);

    await assertHeldBack(uncertain, () => {
      uncertain.workspace.build("one", "later");
      uncertain.packageFailures.one = "The map can't draw every character";
    }, "It has uncertain IDs: 1", "Its package couldn't be made", ...LATER_PROBLEMS);

    const unpackaged = await published("one", "two");
    await assertHeldBack(unpackaged, () => {
      rename(unpackaged, "one");
      unpackaged.outcomes.one = { findings: LATER.findings };
      unpackaged.packageFailures.one = "The map can't draw every character";
    }, "Its package couldn't be made", ...LATER_PROBLEMS);
  });

  test("with advice for its own reasons, whatever is wrong with another resort", async () => {
    const publishing = await published("one", "two");
    const { summary } = await prepare(publishing, () => {
      publishing.outcomes.two = { failure: { message: "No" }, findings: LATER.findings, report: madeUp("earlier", "report.txt") };
      rename(publishing, "one");
      publishing.outcomes.one = { findings: LATER.findings };
    });
    const next = [...summary.matchAll(/\*\*What to do:\*\*\n\n((?:- .*\n)+)/g)].map(([, text]) => text);
    const list = (...reasons: string[]) => adviceFor(reasons).map((text) => `- ${text}\n`).join("");
    assert.deepEqual(next, [
      list("Runs became easier"),
      list("It couldn't be built", "Runs became easier").replace("resort-data/one/", "resort-data/two/").replace("include `one`", "include `two`"),
    ]);
  });

  test("with every reason, if there are several", async () => {
    const publishing = await published("one", "two");
    publishing.settings("one", JSON.stringify({ id: "one", area: { ...AREA, east: 7.5 } }));
    const summary = await assertHeldBack(
      publishing,
      () => {
        publishing.outcomes.one = { failure: { message: "No" }, findings: LATER.findings, report: madeUp("later", "report.txt") };
        publishing.packageFailures.one = "It covers a different area";
      },
      "It couldn't be built", "It has uncertain IDs: 1", "Its package couldn't be made", ...LATER_PROBLEMS,
      "Its settings aren't those that the live version was built with",
    );
    // From the failed build's report. The one on disk is the live version's, which has none.
    assert.match(summary, /^\| one \| .* \| Held back \| [^|]* \| 1 \|$/m);
  });
});

suite("an automatic run stops, changing nothing online,", () => {
  async function assertStops(publishing: Publishing, message: RegExp, change: () => void = () => {}, damage: (publish: Publish) => void = () => {}): Promise<void> {
    const before = { files: new Map(publishing.online.files), kept: kept(publishing) };
    await assert.rejects(async () => {
      const publish = await publishing.start({ automatic: true });
      change();
      publishing.writeOutcomes(publish);
      damage(publish);
      const write = publishing.writeOutcomes;
      publishing.writeOutcomes = () => {};
      try {
        await publishing.finish(publish, true);
      } finally {
        publishing.writeOutcomes = write;
      }
    }, message);
    assert.deepEqual({ files: publishing.online.files, kept: kept(publishing) }, before);
    assert.deepEqual(publishing.github.changes, []);
  }

  test("if the live list, a release or an archive is missing or damaged", async () => {
    for (const [damage, message] of [
      [(p) => void p.online.files.delete("v1/resorts.json"), /The live resort list can't be used/],
      [(p) => void p.online.files.set("v1/resorts.json", Buffer.from("{")), /The live resort list can't be used/],
      [(p) => void (p.github.packages.release = null), /is online but isn't in the release/],
      [(p) => void Object.assign(p.github.data, { release: null, assets: [] }), /There is no resort-data release/],
      [(p) => void (p.github.packages.assets[0]!.bytes = Buffer.from("x")), /it is damaged/],
      [(p) => void (p.github.data.assets[1]!.bytes = Buffer.from("x")), /it is damaged/],
      [(p) => void p.github.data.assets.pop(), /is needed in the resort-data release/],
    ] as [(publishing: Publishing) => void, RegExp][]) {
      const publishing = await published("one", "two");
      damage(publishing);
      await assertStops(publishing, message);
    }
  });

  test("if a new ID list lacks an ID, even if that resort would be held back", async () => {
    const publishing = await published("one", "two");
    await assertStops(publishing, /the new ID list for one lacks .*This is a fault in the code/, () => {
      publishing.workspace.build("one", "later");
      write(publishing.file("one", "ids.json"), madeUp("earlier", "ids.json"));
      publishing.workspace.package("one");
      publishing.outcomes.one = { findings: LATER.findings };
    });
  });

  test("if there would be too many files, versions or data archives", async () => {
    const publishing = await published("one", "two");
    const change = () => rename(publishing, "one");
    const addVersions = (count: number, files: number) => (publish: Publish) => {
      for (let version = 0; version < count; version++) {
        for (let file = 0; file < files; file++) {
          write(join(publish.site, "v1/packages/one", `${version}`.padStart(16, "0"), `${file}`), "");
        }
      }
    };
    await assertStops(publishing, /The site would have \d+ files/, change, addVersions(1, 20_000));
    await assertStops(publishing, /There would be 1001 versions/, change, addVersions(998, 1));
    await assertStops(publishing, /There would be 1001 data archives/, change, (publish) => {
      const [name] = readdirSync(publish.keptData);
      const { files, resort, version } = readData(name!, readFileSync(join(publish.keptData, name!)));
      for (let number = 0; number < 998; number++) {
        const other = packData(resort, version, new Map(files).set("report.txt", Buffer.from(`${number}`)));
        writeFileSync(join(publish.keptData, other.name), other.bytes);
      }
    });
  });

  test("if a check fails in a way that isn't one resort's problem", async () => {
    const publishing = await published("one", "two");
    const [{ version }] = listed(publishing.liveList) as [{ version: string }];
    await publishByHand(publishing, () => rename(publishing, "one", "B"));
    // The new package is the same as an older one that was kept, which can't be read.
    await assertStops(publishing, /EACCES/, () => rename(publishing, "one", "Test Mountain"), (publish) => {
      chmodSync(join(publish.site, "v1/packages/one", version, "style.json"), 0);
    });
  });

  test("if a folder isn't named with a resort's ID, which would be passed between jobs", async () => {
    for (const name of ["two words", "--all"]) {
      const publishing = await published("one");
      publishing.settings(name, "{}");
      for (const automatic of [true, false]) {
        publishing.builds = [];
        await assert.rejects(publishing.start({ automatic }), new RegExp(`The folder "${name}" isn't named with a resort's ID`));
        assert.deepEqual(publishing.builds, []);
        assert.ok(!existsSync(join(publishing.workspace.parent, `publish-${publishing.runs}`)));
      }
    }
  });

  test("if what the resort job found isn't known", async () => {
    const publishing = await published("one", "two");
    for (const kind of ["buildOutcomes", "packageOutcomes"] as const) {
      for (const text of ["", "{}", '{"one":']) {
        await assertStops(publishing, /what the resort job found isn't known/, undefined, (publish) => write(publish[kind], text));
      }
    }
    await assertStops(publishing, /the list of uncertain IDs in its report can't be read/, () => {
      rename(publishing, "one");
      publishing.outcomes.one = { report: "Test\n" };
    });
  });
});

suite("a resort that was held back", () => {
  test("is let through by a hand run that names it, and then hasn't changed", async () => {
    const publishing = await published("one", "two");
    const change = () => {
      rename(publishing, "one");
      publishing.outcomes.one = { findings: LATER.findings };
    };
    assert.deepEqual((await prepare(publishing, change)).heldBack, ["one"]);

    const publish = await publishing.start({ resorts: " one  one " });
    assert.deepEqual(publishing.builds, [{ id: "one", reason: "It was named in resorts" }]);
    change();
    const { summary, changed, heldBack } = await publishing.finish(publish);
    assert.deepEqual([changed, heldBack], [true, []]);
    assert.match(summary, /^## Ready to publish\n\n\|/);
    assert.match(summary, /## An automatic run would have held these back\n\n.*This run publishes them anyway\. If they are wrong, undo it\.\n\n### one\n\n- \*\*3 freeride runs were added\. The limit is 2\*\*\n  - `run-/);
    await publishing.runPublishJob(publish);
    assert.equal(listed(publishing.liveList)[0].name, "Renamed");

    publishing.outcomes = {};
    const next = await prepare(publishing, () => rename(publishing, "one"));
    assert.deepEqual([next.changed, next.heldBack], [false, []]);
  });

  test("is built as well as any with new settings, and the summary says so if nothing looks wrong", async () => {
    const publishing = await published("one", "two");
    publishing.settings("two", '{"id":"two"}');
    const publish = await publishing.start({ resorts: "one" });
    assert.deepEqual(publishing.builds.map(({ id }) => id), ["one", "two"]);
    assert.match((await publishing.finish(publish)).summary, /An automatic run would not have held back the data of any resort that was built/);
  });

  test("stops the run before anything is built if its ID isn't a resort's", async () => {
    const publishing = await published("one");
    for (const resorts of ["nowhere", "one nowhere", "one,two", "One", "$(id)", "--all", "../one", "one\ntwo"]) {
      publishing.builds = [];
      await assert.rejects(publishing.start({ resorts }), /There is no resort called ".*In `resorts`, give IDs with spaces between them, from: one/s);
      assert.deepEqual(publishing.builds, []);
      assert.ok(!existsSync(join(publishing.workspace.parent, `publish-${publishing.runs}`)));
    }
  });
});

suite("what was held back", () => {
  const NAME = "`</code> <img src=x> **b** [a](https://example.com)\n::error::x\r##[error]y";

  test("shows names as plain text, and keeps them out of the log", async () => {
    const publishing = await published("one");
    const { summary } = await prepare(publishing, () => {
      rename(publishing, "one");
      publishing.outcomes.one = { failure: { message: `First\n${NAME}` }, findings: [{ problem: "Runs became easier", items: [`run-1, ${NAME}`] }] };
      publishing.packageFailures.one = NAME;
    });
    const [held] = summary.split("## Nothing to publish");
    assert.ok(held!.includes("  - `run-1, '</code> <img src=x> **b** [a](https://example.com) ::error::x ##[error]y`\n"), held);
    // Everything that came from a name is inside a code span.
    assert.doesNotMatch(held!.replace(/`[^`\n]*`/g, ""), /example\.com|<img|error|\*\*b/);
    assert.doesNotMatch(publishing.output.join("\n"), /example\.com|::|##/);
  });

  test("leaves out runs and lifts that don't fit, but never a resort or a reason", () => {
    const items = Array.from({ length: 5_000 }, (_, index) => `run-${index}, Run`);
    const resorts = ["one", "two"].map((id) => ({ id, reasons: [{ kind: "data" as const, problem: "Runs moved", items }] }));
    const text = describeHeldBack(resorts, 10_000);
    assert.ok(Buffer.byteLength(text) <= 10_000);
    assert.equal(text.match(/\*\*Runs moved\*\*/g)!.length, 2);
    assert.equal(text.match(/and 4900 more\. See `reports\/held-back\.md`/g)!.length, 2);
    assert.ok(describeHeldBack(resorts, Infinity).includes("run-4999"));
  });
});
