---
status: qa-passed
release: first
---

# Resort map

See all of a resort's runs and lifts on a map, with runs coloured by difficulty, so that I can understand the area at a glance. Difficulty colours differ between countries, so they should match what skiers see on the signs.

## Spec

### Problem

A skier who has just arrived, or is planning a day, wants to know what the resort is like: where the runs go, how hard they are and which lifts serve them.

The map from [feature 017](017-prove-the-stack.md) already draws runs, lifts, names, icons and a base map from files on the phone. Four things stop it doing this job:

1. It opens on the fixed trial route, not the resort.
2. The trial route is drawn on top of the runs, so it hides their difficulty colours.
3. Colours follow one European scheme everywhere. In North America, for example, a blue sign means intermediate, but the app would show that run in red.
4. Nothing on the screen says what the colours mean.

This feature fixes those four and keeps everything else.

### Behaviour

**Opening view.** The map opens on the whole resort: every run and lift in the resort file, with a small margin. It opens the same way whether or not there is a route. In portrait, nothing is cut off. In landscape the map is short, so the edges may need panning to.

**Difficulty colours.** The resort's country decides the colours and the words used for them:

| Difficulty in the data | Europe, and any country not listed | United States, Canada, Australia, New Zealand | Japan |
|---|---|---|---|
| Novice | Green (novice) | Green (novice) | Green (novice) |
| Easy | Blue (easy) | Green (easy) | Green (easy) |
| Intermediate | Red (intermediate) | Blue (intermediate) | Red (intermediate) |
| Advanced | Black (advanced) | Black diamond (advanced) | Black (advanced) |
| Expert | Black (expert) | Double black diamond (expert) | Black (expert) |

The words appear in the key, the route steps and the list of runs. They always agree with the colour on the map. The green, blue, red and black are the ones the map already uses.

**Trial route.** The fixed route stays until [feature 004](004-plot-route.md) replaces it, because the check on real phones uses it. It is drawn underneath the runs and lifts, wide enough to show on both sides of them, so that the run colours stay visible.

**Key.** A section headed "Key" is the first thing in the scrolling list below the map. It has one entry for each difficulty that occurs in the resort, easiest first, then "Lift" if there are any lifts, then "Route" if there is a route. Each entry has a sample of the line as drawn on the map, and its words. Keep it compact, with several entries on a row where they fit. Samples must be visible in light and dark mode, including the black ones.

**Names** appear where there is room, as now. More appear as the user zooms in.

| State | What the user sees |
|---|---|
| Loading or slow | As now: "Loading resort…", then the key and list without waiting for the map |
| Offline | No difference from online, and no message |
| Resort can't be read | As now: "Couldn't load this resort." and **Try again** |
| No runs or lifts | As now: "This resort has no runs or lifts." and no key |
| Map fails to load | As now: "Couldn't load the map." The key and lists still work |
| No route | As now, with no "Route" entry in the key. The map still opens on the whole resort |
| Country missing or not in the table | The European colours. No error |

### Resort file

Add one optional field to `resort.json`: `country`, a two-letter ISO 3166-1 code in capitals, such as `"CH"`. Set it for Verbier and update the package's version and checksums. The format version stays at 1, and files without the field still load.

Feature 020 is being built at the same time. Its job should write this field for each resort. If it doesn't yet, resorts get the European colours, so neither feature has to wait for the other.

### Technical limits

- The rule that turns a country and difficulty into a colour and words is in the shared core, in one place. The map, key and list all use it.
- Both apps keep using one unchanged map style for every country.
- Debug builds accept a new launch option, `country`, which overrides the resort's country for that launch, for example `US`. It doesn't change the stored package. Release builds ignore it. Describe it in `docs/development.md` with the others.
- The key's entries have the same identifiers in both apps.

### Acceptance criteria

Check each one on both the iOS Simulator and the Android emulator.

1. On opening in portrait, the map shows all 50 runs and 10 lifts in the Verbier package, with none cut off by the map's edge. With `breakPackage` set to `no-route`, it opens on the same view.
2. In Verbier, novice runs are green, easy runs blue, intermediate runs red and advanced runs black on the map. The words in the list match.
3. Where the trial route follows a run, both the run's difficulty colour and the route's highlight are visible.
4. The key is visible below the map on opening. For Verbier it lists Green (novice), Blue (easy), Red (intermediate), Black (advanced), Lift and Route, in that order, and each sample matches the map. There is no "Black (expert)", because Verbier's file has no expert runs.
5. With `country` set to `US`, easy runs are green and intermediate runs blue, and advanced runs are called "Black diamond (advanced)". With `JP`, easy runs are green and intermediate runs red. The map, key, route steps and list agree each time.
6. With `country` set to `ZZ`, the app looks the same as for Verbier. A core test shows that a resort file with no `country` loads and gets the European colours.
7. A screen reader reads each key entry by its words. At the largest system text size, no key entry is cut off, and the whole list can still be reached.
8. The Maestro flow passes on both apps with the network blocked, including the error states from feature 017. It covers the key and the `US` colours' words, and still finds the base map, runs, lifts, labels, icons and route drawn. It may zoom in first to check labels.

Core tests cover every cell of the colour table, the order and contents of the key, and the opening area. Colours on the map itself are checked by looking at screenshots, because test tools can't see them. Attach one of each app to the pull request.

### Non-functional needs

- **Performance.** Feature 017's limits still apply on a simulator or emulator that is already running: the list within 3 seconds of a later launch, and the map within 10.
- **Accessibility.** The key and list give difficulty in words, so nobody has to rely on colour.
- **Privacy and network.** No network requests, new permissions or data collection.
- **Analytics.** No events. Analytics arrives with feature 009.
- **Cost.** None. No new library or service.

### Out of scope

- The rest of Verbier and other resorts. The package covers only the Médran and Les Ruinettes side, and feature 020 prepares more. The camera limits in `BaseMap` stay as they are
- Tapping a run or lift for details, search (003), and choosing a route (004)
- The phone's location (006) and live lift status (012)
- Arrows showing which way runs go, sign shapes drawn on the map, and a button to return to the opening view
- Freeride and ski touring routes, and runs with no known difficulty. The resort format doesn't have them yet
- A new screen layout or visual design

### Assumptions

- "All of a resort's runs and lifts" means all those in its resort file.
- The three colour schemes follow the ones [OpenSkiData uses](https://github.com/russellporter/openskidata-format/blob/master/src/Run.ts), and the [OpenStreetMap guide](https://wiki.openstreetmap.org/wiki/Key:piste:difficulty) for which countries use the North American one.
- Novice runs stay green across Europe. Some countries, including Switzerland, are usually described as having only blue, red and black, but sources disagree about Verbier. One short Verbier run is affected. The table is in one place, so a country can be corrected later.
- Individual resorts that differ from their country's usual signs aren't handled.
- A country that needs a scheme of its own needs an app update. Until then it uses the European colours, so new resorts still work without one.

## QA

Checked on 26 December 2026 from `main` at a187a98, using debug builds with the network blocked: the Android emulator (Android 17) and the iOS Simulator (iOS 27). No real phone was used, and screen readers were checked by reading their captions or logs, not by listening.

**Result: passed.**

| Criterion | Android | iPhone | What was seen |
|---|---|---|---|
| 1. Opening view | Pass | Pass | Every run and lift is in view. `no-route` opens on the same view |
| 2. Colours | Pass | Pass | Map colours match the words in the list |
| 3. Route over a run | Pass | Pass | Both colours show |
| 4. Key | Pass | Pass | Right order and samples, no expert entry. Since feature 004 the key is below the Route section, and "Route" is in it only when there is a route |
| 5. `US` and `JP` | Pass | Pass | Map, key, list, route steps and limit choices agree |
| 6. `ZZ` | Pass | Pass | Looks the same as Verbier. The core tests pass |
| 7. Screen reader and large text | Pass | Pass | Each key entry is read by its words, and nothing is cut off |
| 8. Maestro flow | Pass | Pass | On Android, CI's run for pull request 26. On iPhone, run again for this check |

Found while trying to break it, outside these criteria: on Android, rotating the phone loses the map's position ([feature 040](040-keep-map-position.md)), and at the largest text the credit crowds out the list ([feature 041](041-credit-at-large-text.md)).
