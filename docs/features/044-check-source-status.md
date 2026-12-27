---
status: qa-passed
release: first
---

# Check the status of lifts and runs in the source data

OpenSkiData marks each lift and run with a status, such as `operating` or `abandoned`. The resort job should use only the ones that are operating, and stop if it meets a status it doesn't know.

Found while testing [feature 020](020-prepare-resort-data.md). It isn't one of its criteria, but its spec says that a field that isn't as expected stops the build.

**Severity: low.** Nothing is wrong today: every run in the world's data of 23 December 2026 says `operating`, and every lift has a status that the job knows. If the format changed, open lifts could disappear from a resort, or an abandoned run could be used in a route. The publish summary does show how many lifts and runs were removed.

**Where:** the resort job.

**Steps**

1. In a copy of `lifts.geojson`, change the `status` of one lift in Verbier to `broken`, and build Verbier.
2. In a copy of `runs.geojson`, change the `status` of Arolla's runs to `abandoned`, and build Arolla.

- **Expected:** the first build stops and names the unknown status. The second leaves the abandoned runs out.
- **Actual:** the first counts the lift under "lifts that aren't operating" and leaves it out, with no warning. In the second, all 20 abandoned runs are still in the resort file.

## Spec

### Problem

The user is the maintainer. Skiers are affected if it goes wrong. [Automatic updates](036-automatic-resort-updates.md) can publish without anyone reading the summary first, so nobody may notice that:

- a run that has been abandoned is still in the resort file, and a route sends someone down it
- OpenSkiData has renamed or added a status, so open lifts are treated as closed

### Behaviour

OpenSkiData's format has [six statuses](https://github.com/russellporter/openskidata-format/blob/master/src/Status.ts). The job treats runs and lifts in the same way:

| `status` | What the job does |
|---|---|
| `operating` | Uses the run or lift, if nothing else rules it out |
| `proposed`, `planned`, `construction`, `disused` or `abandoned` | Leaves it out and counts it in the report |
| Anything else, including `null`, or no `status` at all | Stops, and names the file and the problem |

- **Which ones are checked.** Every run and lift that is at least partly inside the area of a resort being built, as for the other fields. An unknown status stops the build even if the run or lift would be left out for another reason, such as a private lift. One that is outside every area doesn't matter.
- **The message** follows the existing pattern: `lifts.geojson isn't as expected, at feature 123: status is broken, which isn't known`.
- **The report** gets a new line, `runs that aren't operating`, with the count. The line for lifts stays as it is. Each run or lift is counted once, and its status comes before any other reason.
- **If no run or no lift is left,** the build of that resort fails with the existing message, such as "There are no runs in its area". That is what step 2 above will now do, because it changes all of Arolla's usable runs.

### What an automatic run does

This follows feature 036's rules, and needs no new check or limit.

| What happened in the source | What the run does |
|---|---|
| An unknown status in any live resort's area | **The whole run stops**, and nothing changes online for any resort. It means that OpenSkiData's format has changed, so it isn't one resort's problem. GitHub emails the maintainer, and the log names the status. It happens each week until the job is changed |
| A lift that is live stops operating | It counts as a removed lift, so **the resort is held back** |
| Runs that are live stop operating | They count as removed runs. A few are **published without them**, and more than the limit for removed runs **holds the resort back**. So does a run or lift that can no longer be reached, or any other check that fails |
| The build fails without them, for example because the example route used one | **The resort is held back** |
| A run or lift starts operating again | It counts as added, so a lift is held back. If it was live before, it gets its old ID back |

Removing a few runs without approval is right, because the mistake it could make is to hide an open run, not to send someone down a closed one.

A hand run also stops at an unknown status. For the rest, it shows the changes and waits for approval, as now.

### Letting a new status through

Look up what it means in OpenSkiData's format, then add it to the job as one that is used or left out. There is no setting to ignore it.

### Acceptance criteria

Use copies of the source files for 1 to 4, and never publish.

1. **An unknown status stops the build.** With one Verbier lift's `status` changed to `broken`, building Verbier fails. The message names `lifts.geojson` and `broken`, and Verbier's files stay as they were. The same is true for a run, with `runs.geojson`.
2. **A missing or `null` status also stops it,** for a run and for a lift.
3. **Runs that aren't operating are left out.** With one of Arolla's usable runs that the example route doesn't need changed to `abandoned`, that run isn't in `resort.json`, and the report says `runs that aren't operating: 1`.
4. **All six statuses work for both kinds.** Tests show that `operating` is used and each of the other five is left out and counted, for a run and for a lift. An unknown status outside every resort's area doesn't stop the build.
5. **An automatic run stops at an unknown status.** A test runs the build of two resorts with `--hold-back`, with an unknown status in only one of them. The command fails, and neither resort's files change.
6. **An automatic run handles closures.** Tests build a resort again after a change of status, and look at what it finds wrong. One lift that stops operating is reported under "Lifts were removed". One run that stops operating, and that nothing else depends on, isn't reported. More runs than the limit are.
7. **Nothing changes today.** Building all three resorts from the source files of 23 December 2026 gives the same `resort.json` files, byte for byte, as before this change.
8. **The documents are right.** The "Left out" table in [feature 020](020-prepare-resort-data.md#what-goes-in-a-file), which `docs/development.md` links to, includes runs that aren't operating. `docs/development.md` says that an unknown value in the source stops the whole run, and what to do about it. CI passes.

### Non-functional needs

- **Security.** A status is untrusted text. Print it the way the job already prints other bad values.
- **Speed and cost.** No noticeable change. No new service, library or download.
- **Accessibility, analytics, offline and slow states.** Not applicable, because the apps don't change.

### Out of scope

- Any change to the apps, the core, the formats, the workflows or feature 036's limits.
- Whether a lift or run is open today. That is [feature 012](012-live-status.md).
- The status of the ski areas that a run or lift belongs to. The job doesn't use it.
- Saying in the summary that a removed run or lift was closed, not deleted. The report's counts give a hint, and its ID and place are listed.
- Checking runs and lifts outside the resorts' areas.

### Assumptions

- **The data was checked again for this spec.** In the files of 23 December 2026, all 233,844 runs say `operating`. The 33,497 lifts use only the six statuses. Seven lifts that aren't operating are in the three resorts' areas, and are left out already.
- **Stopping every resort is acceptable.** The online versions stay as they are, and an unknown difficulty or lift type already does the same. OpenSkiData works out the status itself, so a mapper's typing mistake shouldn't cause it.
- **A closed lift can stay in the app until the maintainer acts.** That comes from feature 036, which holds back any removed lift, because a wrong removal breaks many routes.
- **The made-up resort's test files** need changing too. Its runs have no `status`, so they need `operating`, as in the real data, and its expected reports need the new line. Changing them also runs the server's tests in CI. It doesn't trigger the iPhone or Android checks.

## QA

Checked on 26 December 2026 from `main` at 032c327. The resort job was run on a computer with the OpenSkiData files of 23 December 2026. For the tests with a changed status, the copies held only the runs and lifts in and around the three resorts, which build the same files as the whole ones. Nothing was published.

**Result: passed.**

| Criterion | Result | What was seen |
|---|---|---|
| 1. An unknown status stops the build | Pass | With `broken` on one Verbier lift, the job stopped with `lifts.geojson isn't as expected, at feature 4: status is broken, which isn't known`. A run gave the same with `runs.geojson`. Verbier's files didn't change |
| 2. Missing or `null` | Pass | Both stopped the build, for a run and a lift. So did an empty status, a number, a list, `Operating` with a capital, and a long one with control characters, of which only the first line was printed |
| 3. Runs that aren't operating are left out | Pass | Each of Arolla's 20 usable runs was changed to `abandoned` in turn. In 18 builds, only that run was missing, and the report said `runs that aren't operating: 1`. The other two runs are needed to join the resort up, so those builds failed their checks |
| 4. All six statuses | Pass | In Verbier, `operating` was used, and each of the other five was left out and counted, for a run and a lift. An unknown or `null` status outside every area didn't stop the build. One on a run that crosses the edge, a freeride run, a private lift or a railway did. The automatic tests cover this too |
| 5. An automatic run stops at an unknown status | Pass | With `--hold-back`, and an unknown status only in Arolla, building Verbier and Arolla failed. Neither resort's files changed, although Verbier had a change waiting |
| 6. An automatic run handles closures | Pass | One lift that stopped operating gave "Lifts were removed". From one to seven closed runs that nothing depends on gave nothing. Eight gave "8 runs were removed. The limit is 7" |
| 7. Nothing changes today | Pass | All three `resort.json` files, built from the whole source files, are the same byte for byte as with the code from before this change (6bc0c42). So are the `ids.json` files. The reports differ only by the new line |
| 8. The documents | Pass | The "Left out" table and `docs/development.md` are right, and CI passed on pull request 39 |

**Also checked**

- With all of Arolla's runs abandoned, the build failed with "There are no runs in its area", and Arolla's files didn't change.
- A run that is abandoned and also not for downhill skiing was counted once, as not operating.
- A lift that closed and opened again got its old ID back, and the resort file was the same as at first.

**Not seen on GitHub:** the publish workflow meeting an unknown status. The commands that it runs were tested instead.
