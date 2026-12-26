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

const [prepareJob, publishJob] = publish.split(/^  publish:$/m) as [string, string];

function stepsIn(job: string): string[] {
  return job.split(/^      - /m).slice(1);
}

test("the publish job has every step that a failure message looks for, in order", () => {
  const ids = [...publishJob.matchAll(/^        id: (\S+)$/gm)].map(([, id]) => id!);
  assert.deepEqual(ids.filter((id) => id in STEPS), Object.keys(STEPS));
});

test("nothing is deployed unless the new versions were kept first", () => {
  const steps = stepsIn(publishJob);
  const keep = steps.findIndex((step) => step.includes("publish.ts keep "));
  assert.match(steps[keep]!, /^        id: keep$/m);
  assert.doesNotMatch(steps[keep]!, /^ *(if|continue-on-error):/m);
  const deploys = [...steps.keys()].filter((index) => steps[index]!.includes("wrangler deploy"));
  assert.equal(deploys.length, 2);
  for (const index of deploys) assert.ok(index > keep);
  assert.doesNotMatch(prepareJob, /wrangler deploy/);
});

test("the workflows use the same Gradle wrapper and Node.js", () => {
  const ci = read("ci.yml");
  for (const name of ["GRADLE_WRAPPER_SHA256", "NODE_VERSION"]) {
    const value = (workflow: string) => [...workflow.matchAll(new RegExp(`^ *${name}: (\\S+)$`, "gm"))].map(([, found]) => found);
    assert.equal(value(ci).length, 1, name);
    assert.deepEqual(value(publish), value(ci), name);
  }
});

/** The steps of the prepare job, by name. */
const prepare = new Map(stepsIn(prepareJob).map((step) => [/name: (.*)/.exec(step)?.[1] ?? step.split("\n")[0]!, step]));

function setting(step: string, name: string): string {
  const [, value] = new RegExp(`^          ${name}: (.*)$`, "m").exec(step) ?? [];
  assert.ok(value !== undefined, name);
  return value;
}

test("OpenSkiData is contacted only if something has to be built, and every attempt is remembered", () => {
  const names = [...prepare.keys()];
  const steps = [
    "Restore the published versions and their data",
    "Get the last download of OpenSkiData's files",
    "Download OpenSkiData's files, unless they are less than 24 hours old",
    "Keep the download and when it was tried",
    "Build the resorts that need it",
    "Check that no resort has uncertain IDs",
    "Make the packages",
    "Prepare the site and the data archives",
    "Save every data archive, and the reports of what was built",
  ];
  assert.deepEqual(names.filter((name) => steps.includes(name)), steps);
  for (const name of [steps[1]!, steps[2]!, steps[4]!]) {
    assert.match(prepare.get(name)!, /^        if: steps\.restore\.outputs\.build != ''$/m, name);
  }
  assert.match(prepare.get(steps[2]!)!, /--args="download --if-needed"/);
  assert.match(prepare.get(steps[3]!)!, /if: \$\{\{ always\(\) && steps\.download\.outcome != 'skipped'/);
  // Otherwise the next run wouldn't find what this one saved, and would download again.
  const [restored, saved] = [prepare.get(steps[1]!)!, prepare.get(steps[3]!)!];
  assert.equal(setting(restored, "path"), setting(saved, "path"));
  assert.ok(setting(saved, "key").startsWith(setting(restored, "restore-keys")));
  const downloads = [...prepare.values()].filter((step) => step.includes("download --if-needed") || step.includes('args="download'));
  assert.equal(downloads.length, 1);
});

test("a failed build or uncertain IDs stop the prepare job, and build_all reaches the restore step", () => {
  const check = prepare.get("Check that no resort has uncertain IDs")!;
  assert.match(check, /^        run: node server\/publish\/publish\.ts check-ids$/m);
  assert.doesNotMatch(check, /^ *(if|continue-on-error):/m);
  const build = prepare.get("Build the resorts that need it")!;
  assert.doesNotMatch(build, /^ *continue-on-error:/m);
  assert.match(build.trimEnd(), /\n          exit "\$status"$/);
  const restore = prepare.get("Restore the published versions and their data")!;
  assert.equal(setting(restore, "BUILD_ALL"), "${{ inputs.build_all }}");
  assert.match(restore, / --build-all "\$BUILD_ALL"/);
});

test("every data archive is also saved for as long as GitHub allows", () => {
  const step = prepare.get("Save every data archive, and the reports of what was built")!;
  assert.equal(setting(step, "path"), "${{ runner.temp }}/publish/data");
  assert.equal(setting(step, "retention-days"), "90");
});

test("only the steps that write to the releases get a token that can", () => {
  assert.doesNotMatch(prepareJob, /contents: write|secrets\./);
  const steps = stepsIn(publishJob).filter((step) => step.includes("github.token"));
  assert.deepEqual(steps.map((step) => /publish\.ts (\S+)/.exec(step)?.[1]), ["keep", "delete-old"]);
  for (const step of steps) assert.doesNotMatch(step, /secrets\./);
  // Every step would get anything that is set here.
  const [forAllJobs] = publish.split(/^jobs:$/m);
  const [forAllSteps] = publishJob.split(/^    steps:$/m);
  for (const text of [forAllJobs!, forAllSteps!]) {
    assert.match(text, /^ *env:$/m);
    assert.doesNotMatch(text, /github\.token|secrets\./);
  }
});

test("old versions are deleted last, and only if the whole site was right", () => {
  const steps = stepsIn(publishJob);
  const [check, remove, explain, ...others] = steps.slice(steps.findIndex((step) => /^        id: check-list$/m.test(step)));
  assert.match(check!, /check-site\.ts/);
  assert.match(remove!, /publish\.ts delete-old .*--address "\$ADDRESS"/);
  for (const step of [check!, remove!]) assert.doesNotMatch(step, /^ *(if|continue-on-error):/m);
  assert.match(explain!, /publish\.ts explain-failure/);
  assert.deepEqual(others, []);
  assert.doesNotMatch(prepareJob, /delete-old/);
});
