---
status: qa-passed
release: first
---

# Keep the Android CI job well within its time limit

The Android job in CI tests every pull request that changes the apps or the core. It should finish well before its limit, so that a pull request never fails only because the test has grown.

Found while testing [feature 018](018-android-37-in-ci.md). It isn't one of its criteria.

**Severity: medium.** Nobody using the app is affected. But the job uses 49 of its 60 minutes, and most new app features add to the test. Once it passes 60, every pull request that needs it fails. Each one already waits most of an hour.

**Where:** the "Core and Android app" job in `.github/workflows/ci.yml`.

**Steps**

1. On GitHub, open **Actions > CI**, then [run 51974918403](https://github.com/josephsilcock/skimapper/actions/runs/51974918403).
2. Look at how long "Core and Android app" took, and its step "Test the Android app".

- **Expected:** a clear margin. Feature 018 asked for less than 35 minutes, with 10 to spare.
- **Actual:** 49 minutes, with 11 to spare. [Run 51947036288](https://github.com/josephsilcock/skimapper/actions/runs/51947036288) took the same. The app test step alone grew from 7 minutes in feature 018 to 41. The limit was already raised from 45 to 60 minutes in feature 026.

## Spec

### Problem

The maintainer waits 49 minutes for each pull request that changes the apps or the core, and about 11 more minutes of tests would stop them all from merging. Nobody using the app is affected.

Both runs above split up in the same way, in minutes:

| Work | Time |
|---|---|
| Core tests | 1.8 |
| Build and lint | 3 |
| Install Maestro and start the emulator | 3.4 |
| App test: first launch, whole list, first route, panning | 2.9 |
| App test: search | 4.0 |
| App test: choose and check a route | 0.7 |
| App test: route ends | 6.5 |
| App test: difficulty limit | 6.0 |
| App test: route and diagnostics again | 1.0 |
| App test: things that go wrong | 4.0 |
| App test: normal launch afterwards | 1.1 |
| App test: location | 7.4 |
| App test: route from my location | 7.1 |

No step is broken or waits for a long timeout. The time goes on hundreds of slow scrolls and taps, so the only way to save much without losing checks is to run parts of the app test at the same time.

### Behaviour

**The app test has three parts.** Each is a flow directly in `maestro/`, so its `steps/…` paths stay the same. The times come from the table.

| Part | What it checks, in order | About |
|---|---|---|
| `opening.yaml` | Everything in `resort.yaml` today from the first launch to `check-search`, then choose and check a route, zoom in and check diagnostics ("Already stored"). Then things that go wrong, and the normal launch that recovers | 14 min |
| `routes.yaml` | Its own first launch, then choose a route, `check-route-ends`, `check-limit`, and the route, zoom and diagnostics that follow them today ("Already stored") | 14 min |
| `location.yaml` | `check-location`, then `check-route-from-location` | 15 min |

- `resort.yaml` becomes the list of parts, in that order, and nothing else. `maestro test maestro/resort.yaml` is still the one complete test, for either app.
- **No part relies on another.** Each starts by clearing the app's stored data, which also gives the retry a clean start:
  - `opening.yaml` already does, in its first launch.
  - `routes.yaml` starts with a launch that has `clearState: true`, no network and permissions denied. Before choosing a route, it must run `copy-view` and save `output.openingZoom` and `output.openingCentre`. `check-route-ends` and `check-limit` use them, and today only `check-search` sets them.
  - `location.yaml` starts with Maestro's `clearState` command. Its steps set the location, launch the app and save the opening view themselves.
- **Every launch and check stays**, including "Closed and reopened, still with no network" straight after the first launch, and the recovery launch straight after things go wrong. The route and diagnostics after reopening run in both `opening.yaml` and `routes.yaml`, so that each part checks its own state.
- Move the steps without rewording them. Don't change `maestro/steps/` unless a part can't work otherwise.

**CI has three stages** in place of today's one job:

| Job | What it does | Limit |
|---|---|---|
| Build the Android app | Checks the Gradle wrapper, lists the parts, runs the core tests and both lints, and builds debug and release. Uploads the debug app for the next stage | 20 min |
| Test the Android app (`<part>`) | One job per part, at the same time, with `fail-fast: false`. Each starts its own emulator, installs that same debug app and runs its part. Each keeps the check of the device's version, the display crash check, the failure evidence and the single retry for a dropped emulator connection | 45 min |
| Core and Android app | Waits for the others and gives the result. This is the check that GitHub requires, so the name must match exactly | 5 min |

The first two run only if something relevant changed. The conditions for that don't change.

**`resort.yaml` is the only list of parts.** The build job reads the parts from it and passes them to the matrix. That step fails, naming the problem, if:

- `resort.yaml` runs anything other than `- runFlow: <part>.yaml` lines
- it lists a file that doesn't exist, or the same one twice
- a `.yaml` file directly in `maestro/` isn't in the list
- there are no parts

So adding a part means adding its file and one line. Adding a check to a part needs no change in CI.

**The final job always runs**, with `if: ${{ always() }}`, because GitHub counts a skipped required check as passed. It fails unless one of these is true:

| Finding what changed | Relevant change | Build | Every part | Result |
|---|---|---|---|---|
| success | `true` | success | success | Pass |
| success | `false` | any | any | Pass |
| anything else | | | | Fail |

"Anything else" includes a job that failed, was cancelled or was skipped, and an output that is empty. The job prints each result, so its log says why it failed.

**When something fails:**

- **Build or core tests:** no part runs, and the final job fails. The evidence is in `android-failure-build`.
- **A part:** the other parts still finish, and the final job fails. The evidence is in `android-failure-<part>`, with the same files as today apart from the core reports, which are in the build's.
- **A slow or failed download:** that job fails, as today. No retry or longer wait is added.
- **A newer push:** the old run is cancelled, as today. Its final job may show as failed, but only the newest commit's result counts.

### Acceptance criteria

1. On the pull request's final commit, the build job, one job for each of the three parts, and "Core and Android app" all pass.
2. In that run, every part's job takes 20 minutes or less, with a limit of 45. The run takes 32 minutes or less from start to finish, not counting time spent waiting for a runner.
3. Every launch and check in the old `resort.yaml` is in a part, with none skipped, loosened or given a longer wait. The pull request lists where each block went.
4. Each part passes alone on a newly installed app, which the CI jobs show. The whole of `maestro/resort.yaml` passes on the iPhone simulator on the final commit.
5. Run locally, the step that lists the parts gives the three parts. It fails for each of the four problems under "`resort.yaml` is the only list of parts".
6. Run locally, the final job's script passes for the two passing rows above. It fails when the build or the parts are `failure`, `cancelled` or `skipped`, when finding what changed didn't succeed, and when its output is empty.
7. On an early commit with one deliberate, temporary failure near the start of one part:
   - that part fails and uploads its evidence
   - the other parts finish
   - "Core and Android app" fails
   - GitHub gives the pull request's `mergeable_state` as `blocked`

   The pull request links to the run. The final commit has nothing left of the failure.
8. The core tests, both lints, both builds, the device version check, the display crash check and the single retry are all still in `ci.yml`, with the same conditions. The logs of the final run show each one that a passing run reaches.

### Non-functional needs

- **Margin.** The slowest part should take about 19 minutes, or 42% of its limit. That leaves about 26 minutes for new checks. When a part's job passes 25 minutes, split it or move checks to another part instead of raising the limit.
- **Waiting time.** About 25 minutes in total, down from 49.
- **Cost.** None, because the repository is public and standard GitHub runners are free. A run uses more machine time in total, because each part starts its own emulator. It needs up to three runners at once for the parts.
- **Security.** Use only GitHub's own actions, pinned as `publish.yml` pins them. `ci.yml` will also need `actions/download-artifact`, so add it to that workflow's entry in `.github/workflows/actions.lock`. No job gets extra permissions. Pass job results and part names to scripts through `env`.
- **Documentation.** Correct what this makes wrong in the tests section of `docs/development.md` and in "What enforces the rules" in `docs/pipeline.md`. Say how to run one part, how to add one, and when to split one.
- **Accessibility, analytics and offline use.** Not affected, because the app doesn't change.

### Out of scope

- Changing the apps, or making the scrolls and taps faster
- The iPhone job, which stays [skipped](019-iphone-job-in-ci.md) and still runs `maestro/resort.yaml`
- Caching the emulator, Gradle or Maestro
- Changing repository settings, CodeQL or `.claude/`
- Work for features 027 and 038, which are being built and touch some of the same files

### Assumptions

- Building once and sharing the debug app is better than building in every part. All the parts then test the same app, and the core tests and lints need to run only once.
- Three parts are enough. Location is the longest at about 15 minutes, and splitting it wouldn't help, because the other two take 14.
- The debug app is kept for 7 days, so that a failed part can be run again without building. A second build in the same run replaces it.
- The complete test on one device takes about two minutes longer than today, for the extra launches and the repeated route and diagnostics.
- Feature 027 adds `maestro/packaged-resort.yaml`. Once both are merged, it has to be a line in `resort.yaml`, and CI then gives it its own job. Whichever branch merges second makes that change, and keeps the limits here instead of raising them.

## QA

Checked on 26 December 2026 from `main` at b98d09d, from the logs of the runs on GitHub, the log of the iPhone test on the maintainer's Mac, and the scripts in `ci.yml` run on a computer. No run was started.

**Result: passed.**

| Criterion | Result | What was seen |
|---|---|---|
| 1. Every job passes | Pass | In [run 51991463720](https://github.com/josephsilcock/skimapper/actions/runs/51991463720), on the final commit |
| 2. Time | Pass | The parts took 14.2, 15.9 and 16.7 minutes, with a limit of 45. The run took 20.4 |
| 3. No check lost | Pass | Every line of the old `resort.yaml` is in a part, and `maestro/steps/` didn't change. Every step in the log of [the old run](https://github.com/josephsilcock/skimapper/actions/runs/51974918403) is also in the new logs, at least as many times and with the same waits |
| 4. Each part alone, and the whole test on iPhone | Pass | Each part passed on its own new emulator. The iPhone log from 19:57 shows all three parts finishing in 58 minutes, with no failed step. The test wasn't run again for this |
| 5. Listing the parts | Pass | It gave the three parts, and failed with a clear message for each of the four problems |
| 6. The final job's script | Pass | Of 240 combinations of results, only the two passing rows passed. `cancelled`, `failure`, `skipped` and an empty output all failed |
| 7. A failing part blocks a merge | Pass | In [run 51988726172](https://github.com/josephsilcock/skimapper/actions/runs/51988726172), the routes part and "Core and Android app" failed, the other two parts finished, and the evidence was uploaded. The final commit has nothing left of the failure. See below for `blocked` |
| 8. Nothing else lost | Pass | The final run's logs show the core tests, both lints, both builds, and each part's device version and display crash checks. The single retry is still there, but wasn't needed |

**The `blocked` state** was recorded in pull request 35 and can't be read again. What GitHub shows now agrees with it: the required check failed on that commit, and the rule that requires it has been on since 23 December 2026, with nobody allowed to bypass it. An open pull request whose check hadn't finished was also `BLOCKED`.

**A pull request that changes nothing relevant** has now been seen too. In [run 52011763784](https://github.com/josephsilcock/skimapper/actions/runs/52011763784) and [run 52012009422](https://github.com/josephsilcock/skimapper/actions/runs/52012009422), for pull request 38, the Android jobs were skipped and "Core and Android app" passed.

**Not seen on GitHub:** the final job after a cancelled job. Its script fails correctly when run on a computer.
