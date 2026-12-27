---
status: qa-passed
release: first
---

# Show the packaged Verbier in the apps

Show the resort job's Verbier in both apps, in place of the trial format and hand-made files from feature 017. Skiers then see the whole linked ski area, from Bruson to Thyon, instead of a small part of it.

This follows [feature 023](023-package-resorts.md), which makes the package, [feature 028](028-resort-names.md), which gives each run its own name, [feature 031](031-name-characters.md), which adds the characters that the map's font doesn't have, and [feature 035](035-resort-data-out-of-git.md), which moves the data out of Git.

## Spec

### Problem

A skier in Verbier sees 50 runs and 10 lifts around Médran. The resort has about 350 runs and 78 lifts. Outside that small part, the map, search, location and routes are no use to them.

The full package is already published. The apps can't use it, because the map's area is fixed in the code and the app includes the hand-made files.

### What changes for the skier

- The map, list, search, nearest run or lift, and routes cover all of the published Verbier. Nothing is added to the screen.
- The app opens on the whole resort, and can zoom out to zoom 9 instead of 11.
- The map's centre stays inside the package's own base map. "You're outside the area of this map." is judged by the same area.
- Everything still works with no network from the first launch, because the package is inside the app.

| State | Behaviour |
|---|---|
| First launch, or the first after an app update with a different package | "Loading" until the package is copied and checked, as now. The trial that an older build stored is replaced |
| Offline | Everything works |
| The package is damaged, has no `baseMapArea`, or can't be copied, such as when the phone is full | "Couldn't load this resort." with **Try again**, as now |
| No route between two places | "No route found. Try another start or end.", or the limit that would help, as now. This is more common, because some parts of the resort join only by bus or by freeride runs, which are left out |

### The package decides the area

- `MIN_ZOOM` becomes 9 for every resort. `BaseMap.AREA` goes. Both apps and the location rules use `baseMapArea` from the stored package's manifest. The other two zooms stay in code.
- The field stays optional in the manifest's schema, but the core treats a package without it as one that can't be loaded.
- At zoom 9 the whole of Verbier is about 156 by 163 points, which fits in portrait on every phone we support. In landscape the map can be less than 163 points high, so the top and bottom may need a small pan. Showing it all there would need zoom 8, which could load place names in Greek and Cyrillic, and those need more font files.
- The resort job's font check follows `MIN_ZOOM`, so it now starts at zoom 5 and not 7. The base maps of all three resorts have no name there that the font can't draw. **No font file is needed.**

### How the package gets into the apps

Nothing generated is added to Git, and nothing depends on a particular published version.

1. **Get it.** A new command in `server/`, `npm run get-package`, downloads the live Verbier package.
   - It reads the live list, follows its `package` address, and checks every file against the manifest.
   - It puts the package in a folder under `resort-data/` that Git ignores, and replaces the old one only when the new one is complete.
   - It downloads nothing if that version is already there, needs no sign-in, and doesn't use GitHub's API, whose limit is shared between CI machines.
   - If a file isn't found, it reads the list again, because a publish may be under way. It tries a few times before failing with a message that says what to do.
2. **Assemble it.** Each app's build makes the package it includes from:
   - `resort.json`, `basemap.pmtiles` and `baseMapArea` from the downloaded package
   - the style, fonts and icons in this repository

   So a change to the style can be built and tested before anything is published. This step has the resort job's checks, including that the core finds the example route. It is **not** compared with `settings.json`. Otherwise, merging a new area for Verbier would break every app build until the next publish. The version comes from the contents, as in the resort job. Reuse `Packager` where possible.
3. **Include it.** The Android and Xcode builds run step 2 themselves, so an old style can't be included by mistake. A build never downloads a package. If there is none, it stops and names the command to run.

CI runs `npm run get-package` before it builds the Android app, and the switched-off iPhone job gets the same step. The `changes` job also has to start the app jobs when any code that gets or assembles the package changes.

**On the Mac this is built on, nothing needs downloading.** Copy a ready-made Verbier package into the folder from step 1. Don't change the original. CI tests the command against the real site.

### The trial becomes test data

The tests check exact names, IDs, distances and routes. If they used the live package, a publish could fail every open pull request, whatever it changed. So they keep the trial, which never changes.

- `resorts/verbier/` moves to `resorts/trial/`. It is already in Git, so this adds no data. Its manifest gains `baseMapArea`, and `tools/update-manifest.sh` keeps that field.
- It stays a complete package, and is still the one place for the style, fonts and icons. The resort job, the app builds and the tests all read them there.
- **Debug builds include the trial as well.** A new launch option, `resort` with the value `trial`, opens it. Without the option, every build opens the real Verbier. An unknown value stops the app, as `breakPackage` does. The two are stored in separate folders.
- **Release builds don't include the trial**, and ignore the option.
- The existing Maestro flow passes `resort: trial` at every launch and otherwise checks what it does today, including the tests from features 038, 039 and 040.
- **A second, short Maestro flow** opens the real Verbier with the network blocked. It uses no run, lift or place name, ID or count from the resort. It checks:
  - the map's label and the credit
  - that the base map, runs and lifts are drawn, with 0 network requests
  - that a search for one letter gives results, and choosing one highlights it
  - that choosing two ends gives an answer, whether a route or "No route found"

  CI runs both flows on Android.

What a new publish does to other pull requests:

| Change in the live package | Effect |
|---|---|
| A name, ID, route, run or lift | None. No test reads them |
| Older versions deleted | None. The live one is always used |
| A Verbier that the app can't show, or with no example route | The app job fails. The publish workflow already checks for this, so it should be rare, and it would be a real fault |
| The site is down | The app job fails after its retries, and says why. Run it again later |

### Acceptance criteria

Check each on both iPhone and Android, unless it says otherwise. Use builds with the packaged Verbier.

1. On a first launch with no network, the app opens on the whole resort in portrait: Bruson in the south-west and Thyon in the east are both in view. Runs, lifts and the base map are drawn, and diagnostics say 0 network requests.
2. The map can be zoomed out to zoom 9 and no further. After it is dragged far to the east, its centre comes to rest at longitude 7.42, the edge of the package's base map.
3. The list and search have runs and lifts from the whole resort. For example, searching for "tracouet" finds the lift above Nendaz, which the trial doesn't have.
4. "Bottom of Médran 2" to "Bottom of Mayentzet" with no limit still gives a route, drawn on the map with its steps in the list. A route between two places outside the trial's area does too.
5. With the phone at 46.16, 7.36, which is outside the trial's area, the app names the nearest run or lift. At 46.2044, 6.1432 it says "You're outside the area of this map."
6. Installing this build over one that has stored the trial opens the whole of Verbier. After closing and reopening it, diagnostics say "Already stored".
7. In a debug build, `resort` set to `trial` opens the trial, and the existing Maestro flow passes on it. The next launch without the option opens the whole of Verbier. A release build doesn't contain the trial's files.
8. With no downloaded package, both app builds stop with a message that names the command to run. In CI, the command gets the live package, and both Maestro flows pass on Android.

### Speed, size and cost

- **Finding a route:** the answer must appear within 1 second of choosing the second end, for any two places in Verbier and any limit, including when there is no route.
  - A trial run on a Mac's JVM, over 5,256 pairs, took 8 ms at the median, 16 ms at the 95th percentile and 56 ms at most. Trying all the limits for the slowest pair took 29 to 81 ms. Phones are slower, so measure there.
  - Measure on the iPhone simulator or Android emulator: the example route, a sample of pairs across the resort, a pair with no route at any limit, and a route from "My location". Record the median and slowest, and the kind of build. The timing code needn't be committed.
  - If it is too slow, replace the scan for the nearest point with a priority queue in the core, and keep the same routes and tie-breaks. Don't change it otherwise.
- **Opening:** a stored resort should show its map within 3 seconds on the simulator and emulator. Record that and the first launch. The core checks 12 MB at each launch, which took under 20 ms on the Mac.
- **Panning and zooming** the whole resort should feel smooth. Say in the pull request that real phones weren't tested.
- **App size:** record the Android release APK and the iPhone release app, before and after, from the same kind of build. The package grows from 4.5 to 12.7 MB, so expect each to grow by about 8 MB.
- **Accessibility:** identifiers and labels don't change. Check that the longer list still scrolls and reads properly with TalkBack or VoiceOver on one platform.
- **Analytics:** none, because feature 009 hasn't been built.
- **Cost:** none. Each CI run downloads about 13 MB of static files, which Cloudflare serves free.

### Documents to update

- `README.md`, where it says the apps show one small resort.
- `docs/development.md`: the layout, how to get the package before building either app, the tests, the launch options, "Names and fonts", "Make a package" and "The resort package".
- The check on real phones in `docs/development.md`, if any of its steps no longer match.

### Out of scope

- Choosing, downloading or updating resorts in the apps: features 001, 007 and 008. The app's Verbier changes only when the app is built again.
- Showing Crans-Montana or Arolla.
- Publishing anything, or changing a release, the published packages or their format.
- Better travel times, or joining up more of Verbier.
- Turning the iPhone CI job back on: [feature 019](019-iphone-job-in-ci.md).
- Deleting the trial's base map from Git, because the resort job's tests use it too.

### Assumptions

- An app built today has whichever Verbier is live today, so two builds of one commit can differ. That is acceptable before the first store release, and features 007 and 008 replace it.
- The trial may stay in Git, although generated resort data shouldn't be added. It is small, made by hand and never updated.
- An overview is enough at the opening zoom. Names that don't fit are hidden by the map until the user zooms in, as now. Lift icons weren't: the style drew all of them at every zoom, so at the opening zoom they would cover nearly all of the runs. The style now hides icons that don't fit below zoom 12, and draws them all from there.
- The published resort file's format is one that the core on `main` can read. A new format is published beside the old one, as [Change a format](../development.md#change-a-format) says.
- This wasn't split. Neither getting the package nor reading its area shows a skier anything alone.

## QA

Checked on 27 December 2026 from `main` at 8fcd9f8, on the Android emulator (Android 17) and the iOS Simulator (iOS 27.0). Debug builds were used, and release builds for the speeds. No real phone was used, so how smoothly the map moves on one is unknown. Screen readers were checked by reading their captions or log, not by listening.

The builds included a package made on a Mac on 25 December, version e6792033a548eb53. It isn't the live one, which was 383c2bd9216a13b6 when CI ran for [the pull request](https://github.com/josephsilcock/skimapper/pull/36). `npm run get-package` wasn't run here.

**Result: every criterion passed.** Part of 7 and part of 8 rest on evidence from the pull request.

| Criterion | Android | iPhone | What was seen |
|---|---|---|---|
| 1. First launch, no network | Pass | Pass | Opens from Bruson to Thyon, with runs, lifts and base map drawn and 0 network requests. Android was in airplane mode. The simulator has none, so `blockNetwork` was used |
| 2. Zoom and edges | Pass | Pass | Stops at 9.0. Dragged far east, the centre comes to rest at 7.42 |
| 3. Whole resort in list and search | Pass | Pass | "tracouet" finds the lift and a run. Accents, capitals and "œ" typed as "oe" work |
| 4. Routes | Pass | Pass | Médran 2 to Mayentzet has 8 steps. Outside the trial's area, Prarion-Plan-du-Fou to Siviez has 7, and Piccolo to Tracouet has 41. Lines and steps are shown |
| 5. Location | Pass | Pass | "Nearest: Tsa", about 300 metres away, then "You're outside the area of this map." |
| 6. Update from the trial | Pass | Pass | Opens the whole of Verbier, then says "Already stored" after reopening |
| 7. The trial | Pass | Pass | `resort=trial` opens it, and the next launch opens Verbier. The release builds don't contain it, and the iPhone one ignored the option. **From the pull request, not run here:** the whole Maestro flow on the trial passed at 83c25ad, which has the same files, on iPhone by hand and on Android in CI |
| 8. No downloaded package | Pass | Pass | Both builds stop and name `npm run get-package`. **From CI's logs:** the command got the live package, and both flows passed on Android |

`maestro/packaged-resort.yaml` was also run here on both, and passed.

**Also tried, with no fault found:**

- Turning an Android phone with the whole of Verbier open, including nine quick turns with a 41-step route. The map's position and zoom, the route and the app all stayed.
- TalkBack on 11 runs and the main controls, and VoiceOver on the first 9 runs. Each was read properly and the list scrolled along.
- Every difficulty limit, two places with no route between them, and the same place as start and end. The number of steps agreed with a separate calculation.
- The largest text, landscape, and quick zooming in and out. Lift icons came back each time.
- A full Android phone: "Couldn't load this resort.", and **Try again** worked once there was space.
- Portrait screens of 375 by 667, 360 by 640 and 320 by 569 points on Android. At the smallest the resort only just fits, and two names are cut off at the edges.

**Speed**, in release builds, timed from screen recordings. Route times run from when the search screen closes to when the answer is on screen.

| | Target | iPhone simulator | Android emulator |
|---|---|---|---|
| Opening for the first time | None | 2.3 s | 2.0 s |
| Opening a stored resort | 3 s | 1.1 s | 2.1 to 2.4 s |
| Route answer | 1 s | 0.02 to 0.5 s, for 5 routes | 0.3 to 0.6 s in 15 of 16 tries |

The other Android try took 2.8 seconds. It was the first search after opening, while other work on the Mac was heavy (its load average reached 54 within a few minutes). The keyboard still covered the answer for that time, so the recording can't show whether the search itself was slow. Four more first searches, at a load of 7 to 13, took 0.3 to 0.5 seconds. A busy Mac is the likely cause, here and in the pull request's two slow searches, but that isn't proved.

**The opening map** shows where each area is, how they link up, and the runs' colours. The runs around Verbier and Thyon are too close together to tell apart until you zoom in.

**Found outside the criteria.** None stops anyone using the app. The first is in [feature 091](091-order-the-list.md), the second in [feature 090](090-runs-named-as-closed.md) and the rest in [feature 092](092-whole-resort-map-polish.md):

1. **The list is in no useful order.** It has 428 runs and lifts in the order of their IDs, and 161 have no name. The first rows are "Unnamed lift". Search is the only practical way to find something.
2. **Three runs are named "(abandonné)"**, which is French for abandoned: Les Chottes, La Meina and Piste Noire Greppon Blanc 3. They are drawn like open runs, and can be chosen as a start or end. No quickest route between the bottoms of any two named lifts uses them.
3. **"Mont-Fort" looks like the name of the wrong run on the opening map.** It is beside a black run further east that has no name and joins nothing. The real Mont-Fort lift and runs are mostly hidden by names.
4. **"Show my location" can show an empty map.** At 46.16, 7.36 the nearest run is about 300 metres away, which is off the screen at that zoom.
5. **Plain strips beside the map.** Zoomed right out, the base map ends before the left edge on iPhone, and before both sides in landscape on both.
