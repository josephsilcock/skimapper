---
status: qa-passed
release: first
---

# Put freeride runs in the resort files

Have the resort job put freeride runs in each resort's file, apart from the ordinary runs, so that the apps can later show them and use them in routes without ever mistaking one for a groomed run. The apps don't show or use them yet.

A run named "itinéraire" counts as a freeride run, even if the source gives it an ordinary difficulty. The maintainer decided this on 28 December 2026. In the first three resorts it moves two runs in Verbier, both called "Jean Blanc (itineraire)", which apps show as ordinary red runs today.

Freeride runs aren't groomed. Without them, some resorts are partly cut off. In Verbier they are the only ways down to Tortin and Nendaz, so the app can find a route from Nendaz to Verbier but not back. In Crans-Montana, the only way down from the top of Toula is one.

This is the first of four parts. The others follow it, in this order:

| Feature | What it adds |
|---|---|
| [140](140-show-freeride-runs.md) | Freeride runs on the map, in the key, in the list and in search |
| [141](141-routes-with-freeride-runs.md) | A choice beside the difficulty limit to use them in routes. It is off until chosen |
| [142](142-start-on-freeride-run.md) | "Nearest" and "My location" when someone is on one |

## Spec

### Problem

A skier in Verbier who wants to go to Nendaz is told that there is no route, because the resort file leaves out every freeride run. The file has to have them before an app can offer them. It also has to make them impossible to confuse with ordinary runs, because a mistake here could hurt someone.

The app also makes that mistake today. "Jean Blanc (itineraire)" is an ungroomed ski route, but its difficulty in the source is `intermediate`, so the apps draw it as a red run and send people down it.

**What the data can't tell us.** OpenSkiData has no field that says whether a freeride run is on the piste map, is marked, or is made safe from avalanches. OpenStreetMap's guide uses `freeride` for [off-piste runs](https://wiki.openstreetmap.org/wiki/Key:piste:difficulty) in general, although in these resorts it is mostly used for the resort's own ski routes. So nothing we publish or show may say that one is marked, patrolled or safe.

### What the source has

From the OpenSkiData files of 23 December 2026. All of these runs are for downhill skiing, inside the resort's area, drawn as lines and have the status `operating`. The first table is of those with difficulty `freeride`.

| | Verbier | Crans-Montana | Arolla |
|---|---|---|---|
| Freeride runs | 34 | 7 | 6 |
| Total length | 36.2 km | 4.2 km | 8.0 km |
| Grooming `backcountry` / `classic` | 21 / 13 | 7 / 0 | 6 / 0 |
| Patrolled: not known / no / yes | 34 / 0 / 0 | 7 / 0 / 0 | 0 / 6 / 0 |
| At least 30 degrees steep over some 100 metres | 8 | 2 | 1 |
| No name | 2 | 1 | 0 |
| Marked `extreme` | 1 | 0 | 0 |

**Ordinary runs named "itinéraire":** two in Verbier, and none in Crans-Montana or Arolla.

| Run | Difficulty in the source | Length | Steepest 100 metres | Patrolled |
|---|---|---|---|---|
| Jean Blanc (itineraire), `run-ec34811c4eb5` | `intermediate` | 1,920 m | 9 degrees | Not known |
| Jean Blanc (itineraire), `run-0f36f344c1c8` | `intermediate` | 389 m | 23 degrees | Not known |

The decision also expected "Itinéraire de Pralan / Les Reines" in Crans-Montana. Every piece of it is at Anzère, at least 3 km west of Crans-Montana's area, so no resort file has it. The rule will catch it if Anzère is added.

Worldwide, only 3 of the 3,454 freeride runs for downhill skiing say that they are patrolled, and 166 say that they aren't.

What all of them connect, with the two Jean Blanc runs counted as freeride:

| | Without them | With them |
|---|---|---|
| Verbier: lifts in the main part | 32 of 78 | 61 of 78 |
| Verbier: ordinary runs that can be reached from it | 302 of 345 | 302 of 345 |
| Crans-Montana: lifts in the main part | 20 of 38 | 22 of 38 |
| Crans-Montana: ordinary runs that can be reached from it | 87 of 109 | 109 of 109 |
| Arolla: lifts, and ordinary runs that can be reached | 6 of 6, and 20 of 20 | The same |

Verbier's ordinary runs were 304 of 347 with Jean Blanc among them. Its lifts were 32 of 78 then too.

- **Verbier:** Chassoure-Tortin and Gentianes-Tortin lead down to Tortin, and from there to Siviez, Nendaz, Veysonnaz and Thyon. Both have a part steeper than 30 degrees. Three can't be reached from the main part (les Ottanes, Itinéraire Le Châble and Itinéraire Bruson). Nine have no way back to a lift, including all seven pieces of L'Eteygeon.
- **Crans-Montana:** Les Bosses leads from the top of Toula to the Toula and Tsa side. Tsampi and 23a B2 have no way back to a lift.
- **Arolla:** Pra-Gra (2 pieces), Guitza, Mont-Dolin, La Cassorte and Les Chottes only add other ways down between places that are already joined.

### Which runs go in

A run is a freeride run if either is true:

- its difficulty is `freeride`
- its name has the word "itinéraire", and its difficulty is one that ordinary runs have

It goes in the freeride part if it passes every rule that ordinary runs do: operating, for downhill skiing, drawn as a line, wholly inside the area, and not [named as closed](090-runs-named-as-closed.md). These stay out, and the report counts each kind by itself:

| Left out | Why |
|---|---|
| Difficulty `extreme` | The maintainer decided this. They can need ropes |
| Freeride runs of either kind whose `patrolled` is `false` | The source says outright that nobody patrols them. In these three resorts, leaving them out breaks no connection. Arolla then has none |

- `patrolled` can be `true`, `false` or `null`. Any other value on a freeride run, or no such field, stops the job, as an [unknown status](044-check-source-status.md) does.
- `null` means that it isn't known, not that the run is patrolled. It is usual, so the run goes in.
- `grooming` is ignored, both ways. A freeride run marked `classic`, which can mean groomed, is still a freeride run. An ordinary run marked `backcountry` is still ordinary, unless its name says "itinéraire". The maintainer decided that Mont-Fort, Clambin, Course Ancienne Speedski and L'Arbiche stay ordinary.

**The rule for names:**

- **The word** is "itinéraire" or "itinéraires", as a whole word, anywhere in the name. Capitals and accents don't matter, however the source encodes the accents. "L'Itinéraire" counts. "Itinerario" doesn't.
- **Which name.** Use the name exactly as OpenSkiData gives it, before [feature 028](028-resort-names.md) tidies it, as for closed runs. If any part of a joined name has the word, the run is freeride. That can hide a groomed run that shares its name with a ski route, which is the safer mistake.
- **It is the same for every resort,** with no setting. Keep it in one place in the resort job.
- **It never brings back a run that is left out.** `extreme`, named as closed, no known difficulty, not operating and the other reasons all come first.
- **Its difficulty is dropped.** Like every other freeride run, it has none in the file. "Intermediate" describes the slope, not the grooming or the avalanche risk, and would make it look like a red run. The report still says what the source called it.

### In the resort file

A new optional field, `freeride`, comes last in `resort.json`:

```json
"freeride": {
  "runs": [{ "id": "run-0d8b21b3bd13", "name": "L'Eteygeon", "line": [[7.35, 46.14], [7.36, 46.13]] }],
  "walkingLinks": [{ "id": "walk-0123456789ab", "line": [[7.36, 46.13], [7.3601, 46.1301]] }]
}
```

- **Freeride runs are never in `runs`,** and `difficulty` gets no new value. A freeride run has no difficulty, grooming or patrol field, so no code can treat it as a groomed run by accident.
- **Freeride runs never change the rest of the file.** Without the `freeride` field, it has exactly the same bytes as if the source had no freeride runs of either kind: the same runs, lines, IDs, names, walking links and example route. For Arolla and Crans-Montana, that is today's file. For Verbier, it is today's file without [what Jean Blanc takes with it](#what-verbiers-ordinary-part-loses).
- A resort with no freeride runs has no `freeride` field, so its file is the same as now.
- Its walking links are the ones needed to join freeride runs. They may be used only when freeride runs are, or they could give an ordinary route a short cut that nobody checked.
- IDs are unique across the whole file. A run that changes from ordinary to freeride, or back, keeps its ID.

### What Verbier's ordinary part loses

From trial builds with and without the rule. Exactly three things go from the ordinary part, and no other run, line, name, ID, lift or link changes:

- the two Jean Blanc runs, which leave the four places at their tops and bottoms
- `walk-ff0832dcfe24`, a link of 28 metres between the top of Jean Blanc and the bottom of Greppon Blanc 1. The freeride part gets one there instead

| What depended on them | Effect |
|---|---|
| Lifts, and other ordinary runs | None is cut off. Jean Blanc led to Combatseline, which can still be reached |
| Routes between the ends of the other named runs and lifts | All 84,893 still exist. 24,634 of them take longer, by 33 seconds to 11 minutes at the rough speeds that routes use now, because they used Jean Blanc or that link |
| Example route and `lowerLimits` | No change. Both checks still pass |
| Someone standing on Jean Blanc | Until [feature 142](142-start-on-freeride-run.md), "Nearest" names the nearest ordinary run or lift, and a route from "My location" starts there, if it is near enough. Today both use Jean Blanc |

So nothing in the first three resorts can only be reached on an itinéraire. If one does cut something off in a later resort, that is accepted, and the report shows it. Don't work round it.

### Joining them

First join the ordinary runs and lifts exactly as now. Then join the freeride runs to the result, by the same limits: a shared point up to 5 metres, a walking link up to 60 metres and 15 metres of climb.

- **Only the freeride runs change.** They join at points that the ordinary lines already have. No point is added to an ordinary line, and none is moved. In a trial calculation this joined just as much as adding points did, in all three resorts.
- Joining everything at once isn't safe. In a trial build it changed the lines of 2 ordinary runs in Verbier and 1 in Crans-Montana, and the times of 134 ordinary routes between named places in Verbier.
- Names are worked out the same way. Ordinary runs get theirs first, from the ordinary runs alone.
- Ordinary runs are matched to the IDs of the last build first, then freeride runs to what is left.
- The way down is set from the heights, as for ordinary runs.

### Checks, and what holds a resort back

The existing checks and `lowerLimits` still look only at the ordinary part, with no looser limits. An ordinary route has to work without any freeride run.

**The lower limits stay, and `settings.json` doesn't change.** Without Jean Blanc, 41% of Verbier's lifts and 87% of its runs join up, and its limits are 40% and 85%. They describe the resort without freeride runs, which is what everyone gets by default. They couldn't go in any case: even with freeride runs, only 61 of Verbier's 78 lifts and 22 of Crans-Montana's 38 join up, which is under 90%.

An automatic run also holds a resort back if any of these is true. They are new, because the checks that exist would not see the `freeride` field at all:

| Change since the live version | Limit |
|---|---|
| Freeride runs added, removed or renamed | More than 2, or 2% of the live ones if that is more. Each is counted by itself |
| A run was freeride and is now ordinary | Any. It is reported with "Runs became easier" |
| A freeride run goes the other way, or under 80% of it is in the same place | Any |
| A freeride run can no longer be reached or has no way back to a lift, or is new and has the same problem | Any. This is worked out with freeride runs included |

A run that was ordinary and is now freeride counts as an ordinary run removed, as it does today, and as a freeride run added. This is also what happens when a mapper adds "itinéraire" to a name. If a mapper takes the word out, the run is ordinary again, so the second row holds the resort back for someone to look.

### The report and the summary

- The report counts freeride runs and their walking links, and both kinds left out.
- It says how many lifts are in the main part with freeride runs included, next to the number without them.
- A new section, "Counted as freeride because of their name", lists each such run with the difficulty that the source gives it. They are also in the count of freeride runs.
- It lists the freeride runs, and those that can't be reached or have no way back to a lift.
- The publish summary's lists of what was added and removed include freeride runs, and say "freeride" beside each. The server's check that no ID is lost covers them too.
- The font check covers their names.

### What the apps do

The core reads the `freeride` field and checks it like the rest of the file: at least two points in each line, and no repeated IDs. A file that breaks this can't be loaded, with the message there is now. Nothing else uses the field, so the map, key, list, search, routes and nearest run or lift don't change.

| App | File | What happens |
|---|---|---|
| Without this feature | With freeride runs | It refuses the whole file, because the core refuses fields that it doesn't know. The apps never download one, so this only stops a build on a branch that lacks this change. Merge `main` into it |
| Without this feature, if a later one makes the core [ignore unknown fields](../development.md#rules-for-the-app) first | With freeride runs | It sees exactly the ordinary resort, without Jean Blanc |
| With this feature | Made before it, without the field | The same as now. In Verbier's, Jean Blanc is still a red run |
| With this feature | With freeride runs | The ordinary resort. Jean Blanc isn't on the map, in the list, in search or in any route |

### What the next publish changes

- **Apps already installed:** nothing, ever, from a publish. Each has its own copy of a package, and doesn't read what is online. **They go on showing Jean Blanc as a red run and using it in routes** until they are replaced by an app build that has the new package.
- **The next app build** gets the new package through `npm run get-package`. Jean Blanc disappears from it, and the routes above change. It comes back, as a freeride run, with [feature 140](140-show-freeride-runs.md). Nothing else looks different.
- **So Jean Blanc is fixed for a skier only after three steps:** this is merged, someone does a hand run that builds Verbier, and an app is built from that package. Merging alone fixes nothing.
- **A hand run** that builds Verbier or Crans-Montana puts their freeride runs online without asking, whoever starts it and for whatever reason. If the source hasn't changed, Verbier gets 36, of which two are Jean Blanc, moved from its ordinary runs. Crans-Montana gets 7. Arolla doesn't change. If the change from [feature 090](090-runs-named-as-closed.md) isn't live yet, the same run also removes its 3 closed runs from Verbier.
- **An automatic run** holds both resorts back until someone does that hand run, because more than 2 freeride runs are added. Until then they get no other updates either. The ordinary runs that go wouldn't hold Verbier back by themselves: 5 with the closed ones, and its limit is 7. A trial build compared with the live version found nothing else.

Don't start a publish as part of this feature. Say all of this in the pull request.

### States

There are no screens. If the source has something unexpected, the job stops as it does now and leaves the last files as they were. The build doesn't use the network.

### Acceptance criteria

Check these by running the job, its tests and the server's tests. Never publish.

1. Built from the OpenSkiData files of 23 December 2026, Verbier has 36 freeride runs, Crans-Montana 7 and Arolla none. Arolla's report says that 6 were left out because they aren't patrolled, and Verbier's that 1 was left out as `extreme`. Verbier's also names the two Jean Blanc runs as freeride because of their name, and `intermediate` in the source. None of the freeride runs is in `runs`, and none has a difficulty.
2. **Only itinéraires, and what depended on them, change.** Without its `freeride` field, each `resort.json` has the same bytes as the file that `main` builds from the same settings, ID list and source, once the runs that the name rule moves are deleted from that source. For Arolla and Crans-Montana that is the file `main` builds today. For Verbier, the only differences from today's are that `run-0f36f344c1c8`, `run-ec34811c4eb5` and `walk-ff0832dcfe24` are gone. Both runs keep their IDs in the freeride part.
3. With freeride runs included, the reports say that 61 of 78 lifts are in Verbier's main part and 22 of 38 in Crans-Montana's. Without them they still say 32 and 20, and that 302 of Verbier's 345 runs can be reached. No `settings.json` has changed.
4. A freeride run that is `extreme`, not patrolled, not operating, named as closed, drawn as an area, not for downhill skiing or partly outside the area stays out and is counted. So does one named "itinéraire". One with `patrolled` missing or unknown stops the job. One marked `classic` goes in.
5. **The name rule.** Tests show that "Jean Blanc (itineraire)", "ITINÉRAIRE X", "L'Itinéraire", "Itinéraires du Lac", a decomposed accent and one part of a joined name each make a run with an ordinary difficulty freeride, in a resort that isn't one of the three. A run with no difficulty stays out. "Itinerario Luna", and an ordinary run marked `backcountry` without the word, stay ordinary, as Mont-Fort, Clambin, Course Ancienne Speedski and L'Arbiche do in the real files.
6. For each row of the table of what holds a resort back, a test shows a resort held back for the right reason. For the limit on numbers, another shows a change just inside it going through. A run that changes between ordinary and freeride keeps its ID in both directions, including when only its name changes.
7. The schema, the core and the server agree on the new field. Valid examples with and without it are read and written back unchanged. Both sides refuse a freeride run with no ID, or with a line of one point. The core refuses an ID that is in both `runs` and `freeride`. The publish summary lists added and removed freeride runs as such, and publishing stops if a new ID list lacks the ID of one.
8. Both apps, built with a package of Verbier that has freeride runs, look and behave as they do with the same package with the `freeride` field taken out. On the same build, the routes, search results and nearest run or lift are the same, which core tests check. Searching for "Jean Blanc" finds nothing. The app test passes on both.

### Tests

- Add freeride runs to the made-up resort's later source, including one that joins an ordinary run part way along, one that was ordinary in the earlier source, and one with an ordinary difficulty that is named "itinéraire".
- For criterion 2, a test builds the made-up resort with and without its freeride runs of both kinds and compares the bytes. The three real resorts are compared by hand, and the result goes in the pull request, with the table of [what Verbier's ordinary part loses](#what-verbiers-ordinary-part-loses).
- For criterion 8, copy the locally made package over `resort-data/.published/verbier/`, as [the guide](../development.md#get-the-package-for-the-apps) says, and put the published one back afterwards.
- The trial doesn't change. Feature 140 adds a freeride run to it.

### Documents to update

- `docs/development.md`: the report, the name rule and where to change it, the settings (a freeride run can be the missing connection, and still needs `lowerLimits`), what is held back, the contents of `resort.json`, and the note about merging `main` once a package with the new field is published.
- The "Left out" table in [feature 020](020-prepare-resort-data.md#what-goes-in-a-file).

### Non-functional needs

- **Time:** building all three resorts takes at most a few seconds longer. Opening Verbier on a simulator or emulator still takes under 3 seconds.
- **Size:** Verbier's `resort.json` grows from about 244 KB by no more than 60 KB.
- **Accessibility, analytics and privacy:** nothing changes.
- **Cost:** none. No new library, service or download.

### Out of scope

- Showing freeride runs, or using them in a route (140, 141 and 142).
- Ski touring routes, `extreme` runs, and runs with no known difficulty.
- Ordinary runs that the source marks as `backcountry`. They stay ordinary, by the maintainer's decision.
- Other words for a ski route, such as "itinerario" in Italian and Spanish, or "Skiroute" in German. None of the ordinary runs in these resorts is named "itinerario". Ask the maintainer about them before adding a resort that uses them.
- Avalanche bulletins, and whether a run is open today.
- Publishing.

### Assumptions

- **A separate field is safer than a new difficulty.** With a new difficulty, any code that lists runs would include freeride ones unless someone remembered to leave them out. With a separate field, leaving them out is what happens by default.
- **Leaving out runs that aren't patrolled is the careful choice.** If a source later says that Chassoure-Tortin isn't patrolled, that run disappears and routes to Nendaz go with it. That is meant to happen. It is one rule, so it is easy to change.
- **A run named "itinéraire" with no known difficulty stays out,** as it does now. It could be as hard as `extreme`. There is none in the three resorts.
- **The name rule will move some runs that are groomed, once more resorts are added.** In the whole source, 29 open downhill runs with an ordinary difficulty have the word, and 17 of them are marked `classic`. Most of those are around St-Luc. Look at the new section of the report when adding a resort.
- An app that doesn't know that a run was left out can't warn about it. It doesn't today either.
- The steepness comes from OpenSkiData's heights, every 25 metres or so. It is only for this spec, and isn't published, because it is too rough to rely on.
- The numbers come from a trial build and a separate calculation with the job's rules. If the job gives other numbers from the same source, find out why before changing this spec.

## QA

Checked on 28 December 2026 from `main` at 82cc457. The resort job was run on a computer with the OpenSkiData files of 23 December 2026, and compared with the version just before this feature (743613d). Both started from the published resort files and ID lists. The apps were debug builds with the network blocked, on the Android emulator and an iPhone simulator. No real phone was used, and nothing was published.

**Result: passed.** No freeride run gets into the ordinary part of a resort, and the apps show nothing of them.

| Criterion | Result | What was seen |
|---|---|---|
| 1. Which runs | Pass | 36 in Verbier, 7 in Crans-Montana and none in Arolla. They are the same runs as a separate count from the source files gives. None is in `runs` or has a difficulty. The reports say 1 `extreme`, 6 not patrolled, and both Jean Blanc runs with `intermediate` |
| 2. Nothing else changes | Pass | Without `freeride`, all three files have the same bytes as the older version makes with the two Jean Blanc runs deleted from the source, and also with every freeride run deleted. In Verbier only the two runs and `walk-ff0832dcfe24` go, and both runs keep their IDs. Arolla and Crans-Montana are the same as before |
| 3. What joins up | Pass | 61 and 32 of 78 lifts in Verbier, 22 and 20 of 38 in Crans-Montana, and 302 of 345 runs, in the reports and in a separate calculation. No `settings.json` changed |
| 4. What stays out | Pass | The tests pass. A freeride run and an ordinary run renamed "Itinéraire Clambin" in Verbier's source were each given every fault in this criterion, and were left out and counted. With `patrolled` missing, or any of 8 wrong values, the job stopped and the files didn't change. `classic` went in |
| 5. The name rule | Pass | The tests pass. In Crans-Montana, 35 other names with the word all became freeride, with other accents, capitals, digits, emoji, brackets and 20,000 characters. Names such as "Itinerary" and "Itinérairement" stayed ordinary, as did Mont-Fort, Clambin, Course Ancienne Speedski and L'Arbiche. A trial resort around St-Luc had 14 runs that count because of their name |
| 6. Holding back | Pass | The tests pass. In Verbier, 2 renamed runs went through and 3 were held back, and so were 3 added or removed. A freeride run that became ordinary, was turned round, moved, or was the only way to another was held back for that reason. IDs stayed the same in both directions, and going back gave the same file |
| 7. The format | Pass | The core, resort job and server tests pass. Of 27 files made for this, both sides refused those with no ID or a line of one point, and the core refused each repeated ID and a freeride run with a difficulty. The summary lists 36 added and 5 removed for Verbier, marks the freeride ones, and has Jean Blanc in both lists. An ID taken out of the new list was found |
| 8. The apps | Pass on Android and iPhone | See below |

**Criterion 8, on both phones**

- With and without the field, screenshots of 11 steps were the same, apart from the blinking cursor on iPhone: the opening map, four searches, two places on freeride runs, three routes and the diagnostics.
- "Jean Blanc", "itiner" and "eteygeon" find nothing. On Jean Blanc, the nearest run is Greppon Blanc 1&2 sup., about 160 metres away. There is still no route from Médran 2 to Combatseline.
- With the published package, a route from the bottom of Greppon Blanc 1 to the bottom of Combatseline has 7 steps and uses Jean Blanc. With the new one it has 12 and doesn't.
- Installed over an app with the published package, the new one replaced it, and Jean Blanc was gone from search.
- `packaged-resort.yaml`, the only part of the app test that uses the packaged Verbier, passed with freeride runs in the package.
- In the core, with the real Verbier, the map's data, key, list, searches for every name, the nearest run or lift at 12,007 places and 13,940 routes were the same with and without the field. Compared with before this feature, none of those routes was lost or added, and 2,169 were different.

**Not run again:** the whole app test. The builder's runs of it passed on both phones, with freeride runs in the package on fb2af16. On ee290af, the same code as `main`, it passed with the published package, on Android in CI and on iPhone on a Mac. The core tests weren't run again on an iPhone simulator.

**Also checked**

- 60 builds with a random 3% to 25% of a resort's runs made freeride, some of them moved a little. In the 55 that could be built, the ordinary part had the same bytes as with those runs deleted. The other 5 failed both ways.
- Building all three resorts takes about 18 seconds, as before. Verbier's `resort.json` grows by 39 KB. On the emulator, the stored Verbier was drawn within 2 seconds.

**Not faults, but worth knowing**

1. The upper part of "Gentianes-Tortin" is two runs that the source calls `intermediate`, so search still finds it as a red run. The rest is freeride. [Feature 140](140-show-freeride-runs.md) will have one name with both kinds.
2. A name with an invisible character inside the word, such as a soft hyphen, isn't recognised. No name like that was seen in the three resorts.
