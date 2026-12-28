---
status: qa-passed
release: first
---

# Prepare resort data

Turn OpenSkiData into resort files with a job instead of by hand, so that we can offer more than the one trial resort. This is the first part of the resort build job in the [tech stack](../decisions/001-tech-stack.md).

Start with three resorts of different sizes, including Verbier. For each one, the job joins up lifts and runs that don't meet, adds short walking links, and checks that routes really can be found before the file is used.

[Feature 023](023-package-resorts.md) adds the base map and the rest of the package. [Feature 027](027-show-packaged-resorts.md) replaces the hand-made Verbier files in the apps. [Feature 024](024-stable-resort-ids.md) keeps our IDs the same between builds. Getting the files to phones is [feature 021](021-deliver-resort-data.md).

## Spec

### Problem

The only resort file covers a small part of Verbier and was made by hand. Its two walking links were found by trial and error. That can't be repeated for every resort, or every time the data changes. The user of this feature is the maintainer, and the features that follow need its files. Skiers see no change yet.

### What gets built

- **A command-line job in Kotlin**, in its own Gradle module that runs on the JVM. It uses the shared core to write and read the resort format and to find routes.
- **A settings file for each resort**, saying what to include.
- **Three resort files** made by the job and committed, each with a report.
- **Instructions** in `docs/development.md`.

Settings, resort files and reports go in a new top-level `resort-data/` folder. They must not go in `resorts/`, because the Android app includes everything in that folder.

### Commands

The names are up to the implementer, but there must be a way to:

1. **Download** OpenSkiData's `runs.geojson` and `lifts.geojson`.
2. **Build** one resort, or all of them, from the downloaded files. This never uses the network.

**Downloading.** OpenSkiData allows one automated download a day, so:

- If the last attempt was under 24 hours ago, the job doesn't contact the server. It says when the files were downloaded and when it can try again. There is no option to override this. A failed or interrupted attempt counts.
- Files are kept in a folder that Git ignores. Its location can be changed, so that several worktrees can share one copy.
- A download replaces the old copy only once both files have arrived in full.
- The job records when each file was downloaded, and the date the server gives for it.
- CI never downloads from OpenSkiData.

### The resorts

| Resort | Size | Area to start from (latitude, longitude) |
|---|---|---|
| Arolla | Small | 45.99 to 46.04, 7.44 to 7.51 |
| Crans-Montana | Medium | 46.28 to 46.39, 7.43 to 7.56 |
| Verbier, with the linked areas of La Tzoumaz, Bruson, Nendaz, Veysonnaz and Thyon | Large | 46.02 to 46.22, 7.15 to 7.41 |

The areas are approximate. Adjust one if it cuts off part of the resort or takes in a neighbour.

Each settings file has the resort's ID, name, country and area, the two ends of its example route, and any corrections. Adding a resort means adding a settings file, with no code change.

### What goes in a file

Include every run and lift that is wholly inside the area, except the ones below. The report counts each group that was left out, and lists the ones that cross the edge.

| Left out | Why |
|---|---|
| Runs without the `downhill` use | Walking, touring and cross-country trails aren't pistes |
| Runs with difficulty `extreme` | They can need ropes. Runs with difficulty `freeride`, and ordinary runs named "itinéraire", go in a part of their own. [Feature 032](032-freeride-runs.md#which-runs-go-in) has the rule |
| Freeride runs that the source says aren't patrolled | Nobody checks them, so sending someone down one could be dangerous |
| Runs with no difficulty | Guessing could send someone down a run that is too hard |
| Runs drawn as an area, not a line | They have no line to follow |
| Runs and lifts that aren't operating, and private lifts | Skiers can't use them |
| Railways, but not funiculars | They aren't ski lifts |
| Runs and lifts with a note in brackets in their name that says they are closed, such as "(abandonné)" | Some mappers write it there and leave the status as operating. [Feature 090](090-runs-named-as-closed.md) has the rule |

**Names** are copied from OpenSkiData. A run or lift with no name has none in the file.

**Direction.** Runs go downhill and lifts go uphill. If the elevations at the two ends show that a line is the wrong way round by more than 2 metres, reverse it. Otherwise keep the direction it is mapped in, and list it in the report. If a line has no elevations, also keep its direction and list it.

**Lifts in several parts.** If a lift's line is in separate parts, each part becomes its own lift with the same name.

**IDs** are our own: `run-`, `lift-` or `walk-` and a short code worked out from OpenSkiData's ID, or from the two ends for a walking link. The same input always gives the same IDs. Two items never share one. Until feature 024, an ID can change when the source changes, so nothing should store them yet.

**Format.** Write today's format, version 1, exactly as the core's `ResortFile` reads it. Don't rename, remove or change the meaning of any field. Feature 002 is adding an optional `country`, a two-letter code such as `CH`. Write it from the settings file if the field is on `main` by the time this merges. If it isn't, feature 023 starts writing it. This feature adds no fields of its own.

**Credit.** `licence` is the same as in the trial file. `credit` names OpenSkiData, OpenSkiMap.org, OpenStreetMap contributors with the ODbL, Skimap.org, Who's On First, Mapterhorn and Protomaps.

### Joining lifts and runs

The core joins two lines only where they share exactly the same point. The job adds what is missing:

| Gap | What the job does |
|---|---|
| Up to 5 metres | Adds a shared point, so that no walk is shown |
| Over 5 and up to 60 metres | Adds a walking link |
| Over 60 metres | Nothing, unless the settings file has a hand-written link |

- Joins start from the end of a run or lift. They go to the nearest point on each nearby run, including part way along it, or to the end of a nearby lift. They never go to the middle of a lift, because nobody can get on or off there.
- A walking link can't climb or drop more than 15 metres, because links work both ways.
- Don't add a link between two lines that already share a point or have a shorter link. This applies to each place where the two lines come close, not to the pair as a whole, because a run can meet a lift at both ends.
- Moving or adding points must not move any part of a run or lift by more than 5 metres.
- Two runs that cross on the map without a shared point aren't joined, because one may be on a bridge. The report counts them.
- A hand-written link can be up to 300 metres. The settings file must say why it is there.

### Checks

The job reads each finished file back with the core, then checks:

1. **The format is valid,** every walking link is within its limits, and every point is inside the area.
2. **The resort joins up.** The *main part* of a resort is the largest group of lifts where each can be reached from all the others. At least 90% of the lifts must be in it, and at least 90% of the runs must be reachable from it. A run is reachable if it can be joined anywhere before its end, and the report lists the runs that can be joined only part way along. A settings file can set a lower figure only with a written reason, such as an area linked by bus.
3. **The example route works.** The core's `RouteFinder` finds a route between the resort's two ends, using at least one lift and one run. Verbier keeps the trial route's ends, the bottom of Médran 2 and the bottom of Mayentzet.
4. **Sample routes work.** `RouteFinder` finds a route between 50 pairs of lifts in the main part. The same pairs are picked each time.

If a check fails, the job says which one and why, exits with an error, and leaves the last good file alone. When building all resorts, it carries on with the others and fails at the end.

### The report

Each build writes a short text report next to the resort file, for a person to read. It gives:

- the date of the source files
- how many runs, lifts and walking links there are, and what was left out
- the size of the main part, every run and lift outside it, and every run with no way back to a lift
- the steps of the example route
- the slowest sample route, by calculation time. This is printed instead of being written to the file, because it varies

### Other states

| State | What happens |
|---|---|
| No downloaded files | The build stops and gives the download command |
| Offline or failed download | It says so and keeps the old copy. Building from that copy still works |
| Damaged source file, or a field that isn't as expected | The build stops and names the file and problem. OpenSkiData's format can change without notice |
| No runs or no lifts in the area | That resort fails |
| Unknown resort ID | The job lists the ones it knows |
| Slow | It prints each stage as it starts |

### Acceptance criteria

Check these by running the job. Nothing changes in the apps.

1. With downloaded files in place and no network, one command builds Arolla, Crans-Montana and Verbier. All checks pass, and each has a resort file and a report in `resort-data/`.
2. Building again from the same source gives resort files and reports that are identical byte for byte.
3. The core reads all three committed files. Its `RouteFinder` finds each example route, and the Verbier one goes from the bottom of Médran 2 to the bottom of Mayentzet. A test in CI checks this.
4. Comparing the Verbier file with [OpenSkiMap](https://openskimap.org) at three places where a lift and a run don't meet shows a sensible join or walking link at each. The pull request lists the places.
5. In tests with small made-up data, the job handles gaps of 3, 30 and 70 metres as in the table above. It also reverses a run mapped uphill, never joins to the middle of a lift, and leaves out each group in the "Left out" table.
6. In a test, a resort whose lifts don't join up fails with a clear message and an exit code other than 0, and its previous file isn't changed.
7. In tests with a pretend server, a second download within 24 hours makes no request, and an interrupted download leaves the old files in place.
8. Someone can follow `docs/development.md` to download the data, build a resort, read its report and add a new resort. A pull request that changes the job or the core runs the job's tests in CI.

### Non-functional needs

- **Speed.** Building all three resorts takes under 5 minutes on a laptop, after downloading.
- **Memory.** The source files cover the whole world, so read them one feature at a time. The build works with 2 GB of memory.
- **Size.** Each resort file is under 5 MB.
- **Security.** Treat the downloaded files as untrusted. Use HTTPS, and never use a name from the data as a file path or command.
- **Privacy.** No personal details, machine names or local paths in the files or reports. The apps collect nothing new.
- **Cost.** Nothing.
- **Libraries.** Use only Kotlin's own libraries, the ones the core already has, and Java's standard library.
- **Accessibility and analytics.** Not applicable, because no screen changes.

### Out of scope

- The base map, style, fonts, icons and manifest: feature 023
- Any change to `resorts/verbier` or the apps: feature 027
- Keeping IDs the same when the source changes: feature 024
- Putting files online, or running the job on a schedule: feature 021 or later
- Showing runs whose difficulty is unknown, freeride routes, or pistes drawn as areas
- Riding a lift down, or getting off part way
- Bus links between areas
- A JSON Schema. It comes with the Worker in feature 021, the first thing that isn't Kotlin to use these files
- Making `RouteFinder` faster. Print its time here, and deal with it in feature 027 if it is slow

### Assumptions

- Three resorts are "a few". All are in one Swiss region, so that their data is easy to compare. Other countries' difficulty colours belong to feature 002.
- "Verbier" means the whole linked ski area, because skiers cross it on one pass.
- The limits of 5, 15, 60 and 300 metres, and the 90% figure, are starting points. 60 metres comes from feature 017, where 30 wasn't enough. The implementer can change the 5, 15 or 60 metre limit if the real data shows a clear reason, and must then update this spec.
- Leaving out a run is safer than guessing its difficulty. The report shows how many are affected, so this can be looked at again.
- OpenSkiData may join several names for one run. They are copied as they are for now, and feature 028 deals with them before the apps use the files.
- The core's types are internal to it. The implementer can choose how the job gets at them, but the part that Swift sees should stay small.
- Feature 002 is being built at the same time and may change the core. Keep changes there as small as possible.
- OpenSkiData's files were last downloaded on 23 December 2026, by hand for feature 017, and that copy wasn't kept. The first download for this feature is on 24 December or later.
- Committing the three files is fine. They are small, and later features and tests need them without a download.

## QA

Checked on 26 December 2026 from `main` at 350fcf1, by running the job on a Mac with the source files of 23 December 2026. [Feature 035](035-resort-data-out-of-git.md) has since moved the job's files out of Git, so criteria 1 and 3 were judged against that: the files are made, but not committed.

**Result: every criterion passed.** The maintainer checked criterion 4.

| Criterion | Result | What was seen |
|---|---|---|
| 1. One command, no network | Pass | With all network access blocked, all three were built in 17 seconds, and matched the last files that were in Git byte for byte |
| 2. Same again | Pass | Identical |
| 3. The core reads the files | Pass | The job reads each file back with the core and finds its example route. Verbier's goes from Médran 2 to Mayentzet in 8 steps. CI now tests a made-up resort instead of the committed files |
| 4. Three places on OpenSkiMap | Pass | All three look right. See below |
| 5. Gaps, direction and what is left out | Pass | Automated tests |
| 6. A resort that doesn't join up | Pass | Automated tests, and seen with a real one: Zinal, with 9 of 17 lifts joined, failed with a clear report and no resort file |
| 7. Downloads | Pass | With a pretend server: no request at 23 h 59 min, one at 24 h. After a dropped connection, a 404, no server and a killed download, the old files were unchanged and still built |
| 8. Instructions and CI | Pass | Zinal was added by following them. It built once it had `lowerLimits`. The job's tests run in CI |

**Criterion 4:** the maintainer compared the three places listed in [pull request 10](https://github.com/josephsilcock/skimapper/pull/10) on OpenSkiMap on 24 December 2026, and all look right. In this QA they were also compared with OpenSkiData, which OpenSkiMap draws. Each has a walking link of the right length: 36 metres from the top of Médran 2 to Mix, 16 from the bottom of Lac des Vaux 1 to Col, and 24 from the top of Chaux-Express to Bleue à Fernand.

Also tried: source files that were empty, cut short, web pages, or had missing or wrong fields, and more than a dozen kinds of mistake in `settings.json`. Every one stopped the build and left the resort's files unchanged.

Found outside these criteria: a lift with a status that the job doesn't know is left out without a warning, and the status of runs isn't checked ([feature 044](044-check-source-status.md)). Small points are in [feature 045](045-small-data-polish.md).
