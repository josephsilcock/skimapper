import assert from "node:assert/strict";
import { spawnSync } from "node:child_process";
import { readFileSync } from "node:fs";
import { join } from "node:path";
import { test } from "node:test";
import { STEPS } from "../publish/publish.ts";
import { repository } from "./support.ts";

/** CI never runs the publish workflow, so nothing else would show these mistakes before a publish. */

const publish = read("publish.yml");

function read(name: string): string {
  return readFileSync(join(repository, ".github/workflows", name), "utf8");
}

const [prepareJob, publishJob, heldBackJob] = publish.split(/^  (?:publish|held-back):$/m) as [string, string, string];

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

test("no failure in the publish workflow is ignored", () => {
  assert.doesNotMatch(publish, /continue-on-error/);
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
  // An automatic run holds such a resort back instead.
  assert.deepEqual(check.match(/^ *(if|continue-on-error):.*/gm), ["        if: github.event_name != 'schedule'"]);
  const build = prepare.get("Build the resorts that need it")!;
  // These print names from OpenSkiData too, so GitHub is told not to read commands from them.
  for (const step of [build, prepare.get("Make the packages")!]) {
    assert.doesNotMatch(step, /^ *continue-on-error:/m);
    assert.match(step, /echo "::stop-commands::\$token"\n[^]*gradlew[^]*\n          echo "::\$token::"\n/);
    assert.match(step.trimEnd(), /\n          exit "\$status"$/);
  }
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

const [settings] = publish.split(/^jobs:$/m) as [string];
const IS_ON = "github.ref == 'refs/heads/main' && (github.event_name != 'schedule' || vars.AUTOMATIC_UPDATES == 'on')";
const ENVIRONMENT = "${{ github.event_name == 'schedule' && 'production-automatic' || 'production' }}";

/** Runs a step's script as GitHub would. */
function runStep(step: string, env: Record<string, string>): { status: number | null; stdout: string } {
  const [, script] = /^        run: \|\n([^]*)/m.exec(step)!;
  return spawnSync("bash", ["-eo", "pipefail", "-c", script!], { env: { PATH: process.env.PATH, ...env }, encoding: "utf8" });
}

test("automatic runs are weekly, and wait for other runs without cancelling any", () => {
  assert.match(settings, /^  schedule:\n(    #.*\n)?    - cron: "17 3 \* \* 3"\n  workflow_dispatch:$/m);
  assert.match(settings, /^concurrency:\n  group: publish\n  cancel-in-progress: false\n(  #.*\n)?  queue: max$/m);
});

test("both jobs do nothing in an automatic run unless AUTOMATIC_UPDATES is exactly on", () => {
  assert.ok(prepareJob.includes(`\n    if: ${IS_ON}\n`));
  assert.ok(publishJob.includes(`\n    if: ${IS_ON} && needs.prepare.outputs.changed == 'true'\n`));
  for (const [job, before] of [[prepareJob, 0], [publishJob, 1]] as const) {
    const steps = stepsIn(job);
    const index = steps.findIndex((step) => step.startsWith("name: Check that automatic updates are on"));
    assert.equal(index, before);
    assert.match(steps[index]!, /^        if: github\.event_name == 'schedule'$/m);
    assert.equal(setting(steps[index]!, "AUTOMATIC_UPDATES"), "${{ vars.AUTOMATIC_UPDATES }}");
    for (const value of ["", "off", "ON", "On", " on", "on ", "true"]) assert.equal(runStep(steps[index]!, { AUTOMATIC_UPDATES: value }).status, 1, value);
    assert.equal(runStep(steps[index]!, { AUTOMATIC_UPDATES: "on" }).status, 0);
  }
});

test("only a run that the schedule started skips approval", () => {
  assert.ok(publishJob.includes(`\n    environment:\n      name: ${ENVIRONMENT}\n`));
  assert.equal(publish.match(/^ *environment:/gm)!.length, 1);
  // Nothing else can start the workflow.
  const events = /^on:\n([^]*?)\n\n/m.exec(settings)![1]!;
  assert.deepEqual([...events.matchAll(/^  (\w+):$/gm)].map(([, event]) => event), ["schedule", "workflow_dispatch"]);
  assert.match(settings, /^permissions:\n  contents: read$/m);
  assert.doesNotMatch(prepareJob.split(/^jobs:$/m)[1]!, /^ *permissions:/m);
});

test("an automatic run holds back what fails, and never cuts a base map", () => {
  assert.match(settings, /^  AUTOMATIC: \$\{\{ github\.event_name == 'schedule' \}\}$/m);
  assert.match(prepareJob, /^      HOLD_BACK: \$\{\{ github\.event_name == 'schedule' && '--hold-back' \|\| '' \}\}$/m);
  assert.match(prepare.get("Build the resorts that need it")!, /--args="build \$BUILD --results \$RUNNER_TEMP\/publish\/build-outcomes\.json \$HOLD_BACK"/);
  assert.match(prepare.get("Make the packages")!, /--args="package --results \$RUNNER_TEMP\/publish\/package-outcomes\.json \$HOLD_BACK"/);
  assert.match(prepare.get("Restore the published versions and their data")!, / --automatic "\$AUTOMATIC"/);
  assert.match(prepare.get("Prepare the site and the data archives")!, / --automatic "\$AUTOMATIC"/);
  assert.match(prepare.get("Cut the base maps that are needed")!, /^        if: github\.event_name != 'schedule'$/m);
});

test("no input is put into a shell command", () => {
  const restore = prepare.get("Restore the published versions and their data")!;
  assert.equal(setting(restore, "RESORTS"), "${{ inputs.resorts }}");
  assert.match(restore, / --resorts="\$RESORTS"/);
  for (const step of [prepareJob, publishJob, heldBackJob].flatMap(stepsIn)) {
    assert.doesNotMatch(step.split(/^        run: /m)[1] ?? "", /\$\{\{/);
  }
});

test("a run that held something back fails after publishing, with no permissions or secrets", () => {
  assert.match(heldBackJob, /^    needs: \[prepare, publish\]$/m);
  assert.ok(heldBackJob.includes("\n    if: ${{ !cancelled() && github.event_name == 'schedule' && needs.prepare.outputs.held_back != '' }}\n"));
  assert.match(heldBackJob, /^    permissions: \{\}$/m);
  assert.doesNotMatch(heldBackJob, /secrets\.|github\.token|uses:/);
  assert.match(prepareJob, /^      held_back: \$\{\{ steps\.finish\.outputs\.held_back \}\}$/m);
  const [step, ...others] = stepsIn(heldBackJob);
  assert.deepEqual(others, []);
  const { status, stdout } = runStep(step!, { HELD_BACK: "one two" });
  assert.equal(status, 1);
  assert.match(stdout, /^::error::Held back: one two\. /);
});
