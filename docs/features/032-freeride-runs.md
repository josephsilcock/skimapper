---
status: ready
release: first
---

# Put freeride runs in the resort files

Have the resort job put freeride runs in each resort's file, apart from the ordinary runs, so that the apps can later show them and use them in routes without ever mistaking one for a groomed run. Nothing changes in the apps yet.

Freeride runs aren't groomed. Without them, some resorts are partly cut off. In Verbier they are the only ways down to Tortin and Nendaz, so the app can find a route from Nendaz to Verbier but not back. In Crans-Montana, the only way down from the top of Toula is one.

This is the first of four parts. The others follow it, in this order:

| Feature | What it adds |
|---|---|
| [140](140-show-freeride-runs.md) | Freeride runs on the map, in the key, in the list and in search |
| [141](141-routes-with-freeride-runs.md) | A choice beside the difficulty limit to use them in routes. It is off until chosen |
| [142](142-start-on-freeride-run.md) | "Nearest" and "My location" when someone is on one |

Build it after features 046 and 092 have merged.

## Spec

### Problem

A skier in Verbier who wants to go to Nendaz is told that there is no route, because the resort file leaves out every freeride run. The file has to have them before an app can offer them. It also has to make them impossible to confuse with ordinary runs, because a mistake here could hurt someone.

**What the data can't tell us.** OpenSkiData has no field that says whether a freeride run is on the piste map, is marked, or is made safe from avalanches. OpenStreetMap's guide uses `freeride` for [off-piste runs](https://wiki.openstreetmap.org/wiki/Key:piste:difficulty) in general, although in these resorts it is mostly used for the resort's own ski routes. So nothing we publish or show may say that one is marked, patrolled or safe.

### What the source has

From the OpenSkiData files of 23 December 2026. These are the runs with difficulty `freeride` that are for downhill skiing. All are inside the resort's area, drawn as lines and have the status `operating`.

| | Verbier | Crans-Montana | Arolla |
|---|---|---|---|
| Freeride runs | 34 | 7 | 6 |
| Total length | 36.2 km | 4.2 km | 8.0 km |
| Grooming `backcountry` / `classic` | 21 / 13 | 7 / 0 | 6 / 0 |
| Patrolled: not known / no / yes | 34 / 0 / 0 | 7 / 0 / 0 | 0 / 6 / 0 |
| At least 30 degrees steep over some 100 metres | 8 | 2 | 1 |
| No name | 2 | 1 | 0 |
| Marked `extreme` | 1 | 0 | 0 |

Worldwide, only 3 of the 3,454 freeride runs for downhill skiing say that they are patrolled, and 166 say that they aren't.

What they connect:

| | Without them, as now | With them |
|---|---|---|
| Verbier: lifts in the main part | 32 of 78 | 61 of 78 |
| Verbier: ordinary runs that can be reached from it | 304 of 347 | 304 of 347 |
| Crans-Montana: lifts in the main part | 20 of 38 | 22 of 38 |
| Crans-Montana: ordinary runs that can be reached from it | 87 of 109 | 109 of 109 |
| Arolla: lifts, and ordinary runs | 6 of 6, and 20 of 20 | The same |

- **Verbier:** Chassoure-Tortin and Gentianes-Tortin lead down to Tortin, and from there to Siviez, Nendaz, Veysonnaz and Thyon. Both have a part steeper than 30 degrees. Three can't be reached from the main part (les Ottanes, Itinéraire Le Châble and Itinéraire Bruson). Nine have no way back to a lift, including all seven pieces of L'Eteygeon.
- **Crans-Montana:** Les Bosses leads from the top of Toula to the Toula and Tsa side. Tsampi and 23a B2 have no way back to a lift.
- **Arolla:** Pra-Gra (2 pieces), Guitza, Mont-Dolin, La Cassorte and Les Chottes only add other ways down between places that are already joined.

### Which runs go in

A run goes in the freeride part if its difficulty is `freeride` and it passes every rule that ordinary runs do: operating, for downhill skiing, drawn as a line, wholly inside the area, and not [named as closed](090-runs-named-as-closed.md). These stay out, and the report counts each kind by itself:

| Left out | Why |
|---|---|
| Difficulty `extreme` | The maintainer decided this. They can need ropes |
| Freeride runs whose `patrolled` is `false` | The source says outright that nobody patrols them. In these three resorts, leaving them out breaks no connection. Arolla then has none |

- `patrolled` can be `true`, `false` or `null`. Any other value on a freeride run, or no such field, stops the job, as an [unknown status](044-check-source-status.md) does.
- `null` means that it isn't known, not that the run is patrolled. It is usual, so the run goes in.
- `grooming` is ignored. A freeride run marked `classic`, which can mean groomed, is still a freeride run.

### In the resort file

A new optional field, `freeride`, comes last in `resort.json`:

```json
"freeride": {
  "runs": [{ "id": "run-0d8b21b3bd13", "name": "L'Eteygeon", "line": [[7.35, 46.14], [7.36, 46.13]] }],
  "walkingLinks": [{ "id": "walk-0123456789ab", "line": [[7.36, 46.13], [7.3601, 46.1301]] }]
}
```

- **Freeride runs are never in `runs`,** and `difficulty` gets no new value. A freeride run has no difficulty, grooming or patrol field, so no code can treat it as a groomed run by accident.
- **The rest of the file doesn't change.** Without the `freeride` field, it has exactly the same bytes as if the source had no freeride runs: the same runs, lines, IDs, names, walking links and example route.
- A resort with no freeride runs has no `freeride` field, so its file is the same as now.
- Its walking links are the ones needed to join freeride runs. They may be used only when freeride runs are, or they could give an ordinary route a short cut that nobody checked.
- IDs are unique across the whole file. A run that changes from ordinary to freeride, or back, keeps its ID.

### Joining them

First join the ordinary runs and lifts exactly as now. Then join the freeride runs to the result, by the same limits: a shared point up to 5 metres, a walking link up to 60 metres and 15 metres of climb.

- **Only the freeride runs change.** They join at points that the ordinary lines already have. No point is added to an ordinary line, and none is moved. In a trial calculation this joined just as much as adding points did, in all three resorts.
- Joining everything at once isn't safe. In a trial build it changed the lines of 2 ordinary runs in Verbier and 1 in Crans-Montana, and the times of 134 ordinary routes between named places in Verbier.
- Names are worked out the same way. Ordinary runs get theirs as now, before freeride runs are looked at.
- Ordinary runs are matched to the IDs of the last build first, then freeride runs to what is left.
- The way down is set from the heights, as for ordinary runs.

### Checks, and what holds a resort back

The existing checks and `lowerLimits` still look only at the ordinary part, with no looser limits. An ordinary route has to work without any freeride run.

**The lower limits stay, and `settings.json` doesn't change.** They describe the resort without freeride runs, which is what everyone gets by default. They couldn't go in any case: even with freeride runs, only 61 of Verbier's 78 lifts and 22 of Crans-Montana's 38 join up, which is under 90%.

An automatic run also holds a resort back if any of these is true. They are new, because the checks that exist would not see the `freeride` field at all:

| Change since the live version | Limit |
|---|---|
| Freeride runs added, removed or renamed | More than 2, or 2% of the live ones if that is more. Each is counted by itself |
| A run was freeride and is now ordinary | Any. It is reported with "Runs became easier" |
| A freeride run goes the other way, or under 80% of it is in the same place | Any |
| A freeride run can no longer be reached or has no way back to a lift, or is new and has the same problem | Any. This is worked out with freeride runs included |

A run that was ordinary and is now freeride counts as an ordinary run removed, as it does today, and as a freeride run added.

### The report and the summary

- The report counts freeride runs and their walking links, and both kinds left out.
- It says how many lifts are in the main part with freeride runs included, next to the number without them.
- It lists the freeride runs, and those that can't be reached or have no way back to a lift.
- The publish summary's lists of what was added and removed include freeride runs, and say "freeride" beside each. The server's check that no ID is lost covers them too.
- The font check covers their names.

### What the apps do

The core reads the `freeride` field and checks it like the rest of the file: at least two points in each line, and no repeated IDs. A file that breaks this can't be loaded, with the message there is now. Nothing else uses the field, so the map, key, list, search, routes and nearest run or lift don't change.

| App | File | What happens |
|---|---|---|
| Without this feature | With freeride runs | It refuses the whole file, because the core refuses fields that it doesn't know. The apps never download one, so this only stops a build on a branch that lacks this change. Merge `main` into it |
| Without this feature, if a later one makes the core [ignore unknown fields](../development.md#rules-for-the-app) first | With freeride runs | It sees exactly the ordinary resort |
| With this feature | Without freeride runs | The same as now |
| With this feature | With freeride runs | The same as now |

### What the next publish changes

- **Apps already installed:** nothing. Each has its own copy of a package, and doesn't read what is online.
- **The next app build** gets the new package through `npm run get-package`, and shows the same as before.
- **A hand run** that builds Verbier or Crans-Montana puts their freeride runs online without asking, whoever starts it and for whatever reason. For Verbier it adds 34, and 7 for Crans-Montana, if the source hasn't changed. Arolla doesn't change. If the change from [feature 090](090-runs-named-as-closed.md) isn't live yet, the same run also removes its 3 closed runs from Verbier.
- **An automatic run** holds both resorts back until someone does that hand run, because more than 2 freeride runs are added. Until then they get no other updates either.

Don't start a publish as part of this feature. Say all of this in the pull request.

### States

There are no screens. If the source has something unexpected, the job stops as it does now and leaves the last files as they were. The build doesn't use the network.

### Acceptance criteria

Check these by running the job, its tests and the server's tests. Never publish.

1. Built from the OpenSkiData files of 23 December 2026, Verbier has 34 freeride runs, Crans-Montana 7 and Arolla none. Arolla's report says that 6 were left out because they aren't patrolled, and Verbier's that 1 was left out as `extreme`. None of them is in `runs`.
2. For each of the three resorts, `resort.json` without its `freeride` field has the same bytes as the file that `main` builds from the same source, settings and ID list.
3. With freeride runs included, the reports say that 61 of 78 lifts are in Verbier's main part and 22 of 38 in Crans-Montana's. Without them they still say 32 and 20. No `settings.json` has changed.
4. A freeride run that is `extreme`, not patrolled, not operating, named as closed, drawn as an area, not for downhill skiing or partly outside the area stays out and is counted. One with `patrolled` missing or unknown stops the job. One marked `classic` goes in.
5. For each row of the table of what holds a resort back, a test shows a resort held back for the right reason. For the limit on numbers, another shows a change just inside it going through. A run that changes between ordinary and freeride keeps its ID in both directions.
6. The schema, the core and the server agree on the new field. Valid examples with and without it are read and written back unchanged. Both sides refuse a freeride run with no ID, or with a line of one point. The core refuses an ID that is in both `runs` and `freeride`.
7. The publish summary lists added and removed freeride runs as such, and publishing stops if a new ID list lacks the ID of one.
8. Both apps, built with a package of Verbier that has freeride runs, look and behave as they do with the same package without them. On the same build, the routes, search results and nearest run or lift are the same, which core tests check. The app test passes on both.

### Tests

- Add freeride runs to the made-up resort's later source, including one that joins an ordinary run part way along, and one that was ordinary in the earlier source.
- For criterion 2, a test builds the made-up resort with and without its freeride runs and compares the bytes. The three real resorts are compared by hand, and the result goes in the pull request.
- For criterion 8, copy the locally made package over `resort-data/.published/verbier/`, as [the guide](../development.md#get-the-package-for-the-apps) says, and put the published one back afterwards.
- The trial doesn't change. Feature 140 adds a freeride run to it.

### Documents to update

- `docs/development.md`: the report, the settings (a freeride run can be the missing connection, and still needs `lowerLimits`), what is held back, the contents of `resort.json`, and the note about merging `main` once a package with the new field is published.
- The "Left out" table in [feature 020](020-prepare-resort-data.md#what-goes-in-a-file).

### Non-functional needs

- **Time:** building all three resorts takes at most a few seconds longer. Opening Verbier on a simulator or emulator still takes under 3 seconds.
- **Size:** Verbier's `resort.json` grows from about 245 KB by no more than 60 KB.
- **Accessibility, analytics and privacy:** nothing changes.
- **Cost:** none. No new library, service or download.

### Out of scope

- Showing freeride runs, or using them in a route (140, 141 and 142).
- Ski touring routes, `extreme` runs, and runs with no known difficulty.
- Ordinary runs that the source marks as `backcountry`, such as "Jean Blanc (itineraire)" in Verbier. They are in today's files as ordinary runs, and this doesn't change that.
- Avalanche bulletins, and whether a run is open today.
- Publishing.

### Assumptions

- **A separate field is safer than a new difficulty.** With a new difficulty, any code that lists runs would include freeride ones unless someone remembered to leave them out. With a separate field, leaving them out is what happens by default.
- **Leaving out runs that aren't patrolled is the careful choice.** If a source later says that Chassoure-Tortin isn't patrolled, that run disappears and routes to Nendaz go with it. That is meant to happen. It is one rule, so it is easy to change.
- An app that doesn't know that a run was left out can't warn about it. It doesn't today either.
- The steepness comes from OpenSkiData's heights, every 25 metres or so. It is only for this spec, and isn't published, because it is too rough to rely on.
- The numbers come from a trial build and a separate calculation with the job's rules. If the job gives other numbers from the same source, find out why before changing this spec.
