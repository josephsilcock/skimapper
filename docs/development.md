# Development

Both apps show one resort, the [packaged Verbier](features/027-show-packaged-resorts.md). They can [search](features/003-search.md) for its runs and lifts, and [plot a route](features/004-plot-route.md) between them, within a [limit on how hard the runs are](features/005-difficulty-limits.md). They can also [show where the user is](features/006-my-location.md), and [plot a route from there](features/026-route-from-my-location.md).

## Layout

| Folder | Contents |
|---|---|
| `core/` | The shared Kotlin core: storing and reading the resort and the difficulty limit, finding the route, searching, the nearest run or lift to the user, and the state and wording of the screen |
| `androidApp/` | The Android app |
| `iosApp/` | The iPhone app. `project.yml` describes the Xcode project, which isn't committed |
| `resorts/trial/` | The [trial](#the-trial): a small part of Verbier that never changes, for the tests. It also has the one copy of the style, fonts and icons that go in every package |
| `resortJob/` | The job that turns OpenSkiData into resort files, and makes a package for each resort. See [Resort data](#resort-data) |
| `resort-data/` | Each resort's settings. The job puts the resort file, ID list and report that it makes here too, but Git ignores them. See [Where the files are kept](#where-the-files-are-kept). `.published/` has the [package that the apps include](#get-the-package-for-the-apps) |
| `server/` | The Cloudflare Worker that serves the packages, in `worker/`, and the commands that prepare, publish, check and download them, in `publish/`. See [Resort server](#resort-server) |
| `formats/` | JSON Schemas for the files that the server gives to apps, with examples. See [Change a format](#change-a-format) |
| `maestro/` | The tests that run against both apps |
| `tools/` | The script that updates a resort package's checksums, and the source of the lift icon |

## Tools

- Java 25, with `JAVA_HOME` set to it
- For Android: the Android SDK, with `ANDROID_HOME` set to it. Gradle downloads the parts it needs, once you have accepted the SDK's licences
- For iPhone, on a Mac with Apple silicon: Xcode 27 and [XcodeGen](https://github.com/yonaskolb/XcodeGen) 2.49 or later
- For the app tests: [Maestro](https://docs.maestro.dev) 2.14 or later
- For the server, and to get the package for the apps: [Node.js](https://nodejs.org) 26, which includes npm
- To cut a resort's base map: go-pmtiles 1.31.2. See [Get go-pmtiles](#get-go-pmtiles)

Use `./gradlew`, not a Gradle you installed yourself. Kotlin limits which Gradle, Android Gradle plugin and Xcode versions work together, so check its [compatibility guide](https://kotlinlang.org/docs/multiplatform/multiplatform-compatibility-guide.html) before upgrading any of them.

## Get the package for the apps

Both apps include the published package of Verbier, which isn't in Git. Get it before you first build either app, and again whenever you want the latest one:

```sh
cd server
npm ci
npm run get-package
```

This downloads about 13 MB to `resort-data/.published/verbier/`, checks every file, and needs no sign-in. If that version is already there, it downloads nothing. A build never downloads a package. If there is none, it stops and says to run this.

Each build uses only the resort file, base map and area from the download. It makes the list of [peaks](#names-and-fonts) from that base map, and adds the style, fonts and icons from `resorts/trial/`, so you can try a change to them before it is published, and runs [the same checks](#make-a-package) as for a published package. The result isn't compared with `settings.json`, so a new area can be merged before it is published.

To try a package that you [made yourself](#make-a-package), copy its folder over `resort-data/.published/verbier/`. `npm run get-package` puts the published one back.

## Run the Android app

Start an emulator or connect a phone with USB debugging on, then:

```sh
./gradlew :androidApp:installDebug
```

Open SkiMapper on the device.

## Run the iPhone app

```sh
cd iosApp
xcodegen generate
open SkiMapper.xcodeproj
```

Xcode's build runs Gradle, so Xcode needs `JAVA_HOME` too. If Xcode is already open, quit it first, then run these commands in a terminal where `JAVA_HOME` is set. Opened from the Dock, Xcode won't have it.

Choose a simulator and press Run. Run `xcodegen generate` again whenever `project.yml` changes or files are added.

If macOS asks to let Xcode use a saved github.com password, you can refuse. The packages are public.

**On a real iPhone,** turn on Developer Mode on the phone, connect it, and select it in Xcode. Under Signing & Capabilities, choose your Apple account's team. If Xcode says the bundle identifier isn't available, change it there too. These choices are in the project that XcodeGen makes, so they aren't committed, and generating it again clears them.

## Tests

```sh
./gradlew :core:jvmTest                                  # The core
./gradlew :core:iosSimulatorArm64Test                    # The core on an iOS simulator
./gradlew :resortJob:test                                # The resort job, and every resort's settings
./gradlew :core:lintAndroidMain :androidApp:lintDebug    # Android lint, for the core and the app
maestro test maestro/resort.yaml                         # Either app. Install a debug build first
```

For the server, run these in `server/`, after [installing its packages](#install):

```sh
npm run check    # The types
npm test         # The schemas, the Worker, and the commands that prepare, publish and check the site
```

If both an emulator and a simulator are running, choose one with `maestro --device <id> test …`. Set `MAESTRO_CLI_NO_ANALYTICS=1` to stop Maestro sending usage data.

No test reads the name, ID, place or number of any run or lift in the published Verbier, so a publish can't make one fail. Tests that need them use [the trial](#the-trial). Add `resort: trial` to the arguments of every launch in the app test, except in `packaged-resort.yaml`, which checks the published Verbier.

Maestro allows every permission unless told otherwise, so launch the app with `permissions: { all: deny }` in a flow that isn't about location.

When a pull request changes the Android app or something both apps use, CI gets the published package, tests the core on the JVM, then builds and lints the Android app, then runs each [part of the app test](#parts-of-the-app-test) on its own emulator. If the build job stops at the step that gets the package, the site may be down, so run it again later. The `changes` job in `.github/workflows/ci.yml` lists the paths, so update it when you add code somewhere new. Another job checks the server in the same way, when `server/`, `formats/`, `resorts/`, `resort-data/`, the made-up resort or a workflow changes. A separate job tests the resort job on every pull request.

Apart from the published package in the app builds, no test needs a real resort's files. `resortJob/src/test/made-up-resort/` has a small made-up one, with its source and what the job makes from it. The resort job's tests build it and compare every byte, and the server's tests read the same files. After a change to the job that is meant to change its files, run the tests, check the new files in `resortJob/build/made-up-resort/`, and copy them over the old ones. `later/outcomes.json` is what the job tells the publish workflow about that build. If `ids.json` changes, update `undone/ids.json` too. It is the list that the server's tests expect after `later` is published and undone.

The iPhone job is [skipped for now](features/019-iphone-job-in-ci.md). If a pull request changes the iPhone app or something both apps use, run the iPhone checks on a Mac before merging, on the commit to be merged. [Get the package](#get-the-package-for-the-apps) first. They stop at the first failure:

```sh
(
set -e
./gradlew :core:iosSimulatorArm64Test
cd iosApp
xcodegen generate
for configuration in Release Debug; do
  xcodebuild build -quiet -project SkiMapper.xcodeproj -scheme SkiMapper -configuration "$configuration" \
    -destination "platform=iOS Simulator,name=iPhone 18 Pro" -derivedDataPath build CODE_SIGNING_ALLOWED=NO
done
cd ..
xcrun simctl bootstatus "iPhone 18 Pro" -b
xcrun simctl install "iPhone 18 Pro" iosApp/build/Build/Products/Debug-iphonesimulator/SkiMapper.app
maestro test maestro/resort.yaml
)
```

### Parts of the app test

`maestro/resort.yaml` is the whole test, and lists its parts. CI reads that list and runs the parts at the same time, so that a pull request doesn't wait for one after another. To run one part, install a debug build and name its file, such as `maestro test maestro/routes.yaml`. On an iPhone simulator that has never shown its keyboard, run `opening.yaml` or `routes.yaml` before the other parts, because they close the keyboard's introduction.

- **To add a check,** put it in the part it fits, or in a file in `maestro/steps/` that the part runs. CI needs no change.
  - **Scrolling the sheet's list:** run `maestro/steps/raise-sheet.yaml` first. Maestro scrolls from the middle of the screen, which is on the map or the edge of the sheet unless the sheet is high. A new route, a choice from search and "Show my location" put it back to middle. To go back to the top of the list, use `flick-to-top.yaml`, which checks that it got there.
  - **The map:** use `pan-map.yaml` and `zoom-in.yaml`, because the middle of the map can be under the sheet.
  - **Diagnostics:** look for their identifiers without scrolling. To check that the map has moved, wait for the zoom or centre you expect. To check that it hasn't, use `copy-view.yaml`. After a change to the sheet's height, use `copy-screen-middle.yaml` too, because the centre can stay the same when new padding moves the map.
  - **The key:** use `check-key.yaml`, which opens it, checks its entries and closes it. While it is open, `sheet-heading` says "Key".
  - **The full list of runs and lifts:** it is in search, until something is typed. Use `open-list.yaml`, then `scroll-down-to.yaml`. The sheet's own list is short, so it scrolls far only with a route.
  - **The number of steps** is in `sheet-heading`, with the sheet's height. `route-status` is only the message when there is no route.
- **To add a part,** put its file directly in `maestro/` and add a `- runFlow: <part>.yaml` line to `resort.yaml`. CI fails if the file isn't listed, or if `resort.yaml` has anything else in it. Start the part by clearing the app's stored data, and don't rely on what another part did.
- **When a part's job passes 25 minutes in CI,** split the part or move checks to another. Its limit is 45 minutes, but don't raise it, because every pull request waits for the slowest part.

If a part fails, the run's `android-failure-<part>` artifact has its screenshots and logs. If the build job fails, `android-failure-build` has the core's test and lint reports.

### Workflow actions

GitHub won't start a workflow whose actions aren't in `.github/workflows/actions.lock`. After changing which actions a workflow uses, update it with GitHub's [`gh actions-lock`](https://github.com/github/gh-actions-lock) extension. `--no-narrow` keeps the full commit SHAs in the workflow:

```sh
gh actions-lock --no-narrow
```

## Debug builds

The map's key, which the **Key** button beside the credit opens, ends with a diagnostics section. Scroll the key to reach it. It says where the resort was loaded from, which parts of the map are drawn in view, how many network requests the map has tried to make, the map's zoom and centre, and the place in the middle of the screen. The same words are on tiny elements that can't be seen, at the top left of the uncovered map, so that the app test can read them without opening the key. The uncovered map is the part between the search control and the credit, or beside the panel in landscape. Only what is there counts as drawn or in view, not what the sheet hides. While the sheet is at its high height, that is the part that its middle height would leave. While the key is open, it is the part that the sheet will leave once the key is closed, so something behind the key can count as drawn. The centre is the middle of the part that was uncovered when the app last moved the map, such as for a new route. Dragging the map or changing the sheet's height doesn't change which part that is. "Screen middle" is the place in the middle of the whole screen, whatever covers it, with the sheet's height when the app asked the map, which it does once a second. If it changes with the sheet's height, the map has moved. Labels count as drawn only if both run names and lift names are in view, and lift names count only from zoom 12, so it always says "Labels: not drawn" below that. "Icons: drawn" means that a lift's icon is in view, at any zoom. "Peaks: drawn" means that a peak's name is. "Route ends: drawn" means that a marker at an end of the route is in view with its label. "Highlight: drawn" means that the run or lift chosen from search is highlighted in view. "Location: drawn" means that the user's dot or the circle around it is in view. "Route covered: yes" means that part of the route, its markers or their labels is drawn outside the uncovered map, or in the corner of it that holds the "Show my location" button. That is normal once someone has moved the map. The "Location" row doesn't say where the user is, but after a tap on the location button the map's centre is their position. A route from "My location" also shows where it starts and how far away that was. So check a screenshot of either before sharing it. Release builds don't have this section, and ignore these launch options:

| Option | Value | Effect |
|---|---|---|
| `resort` | `trial` | Opens [the trial](#the-trial), which only debug builds include. It is stored apart from Verbier, so the next launch without this opens Verbier as it was |
| `blockNetwork` | `true` | Every request fails, and is still counted |
| `breakPackage` | `unreadable` | The package fails its checksum |
| | `unreadable-once` | The same, but only for the first load, so **Try again** works |
| | `empty` | The resort has no runs or lifts |
| | `no-route` | The resort has no walking links, so most routes can't be found |
| | `broken-style` | The map style isn't valid |
| | `online-font` | The map style asks for its font from `example.invalid`, a web address that can't exist, to check that requests are counted. Names aren't drawn |
| `country` | Such as `US` | Uses that country's difficulty colours and words, whatever the resort's country is. The stored package doesn't change |

```sh
adb shell am start -S -n io.github.josephsilcock.skimapper/skimapper.android.MainActivity --es breakPackage no-route
xcrun simctl launch --terminate-running-process booted io.github.josephsilcock.skimapper -breakPackage no-route
```

The next launch without an option puts the good package back. The difficulty limit isn't part of the package, so it stays as it was last chosen. To clear it, choose "No limit", or delete the app.

## Check it on real phones

Simulators can't prove that this works with no signal on a mountain. Repeat this on one iPhone and one Android phone, with debug builds.

1. Connect the phone and install the app as described above, without opening it. For the iPhone, use Product > Build in Xcode, then add the built app to the phone in Window > Devices and Simulators.
2. Turn on airplane mode. Check that Wi-Fi and Bluetooth are off too.
3. Open the app. The map should fill the screen behind the sheet, and show the whole resort between the search control and the credit, with the base map, runs and lifts, but only a few lift icons. More icons appear as you zoom in, and all of them are drawn from zoom 12. In the sheet, check that Hardest runs says "No limit", and choose it if it doesn't. Choose the bottom of Médran 2 as the start and the bottom of Mayentzet as the end. The heading should say "8 steps", with the first of them below it. The route should appear on the uncovered map, and run names once you zoom in. Tap **Key**, and scroll to the end of it. Diagnostics should say "Copied this launch". Close it with the cross. If the iPhone won't open the app because the developer isn't trusted or can't be verified, go online, trust it in Settings, open it once, and carry on from step 4.
4. Restart the phone, leaving airplane mode on.
5. Open the app again, check that Hardest runs still says "No limit", choose the same start and end, and check the same things. In the key, diagnostics should say "Already stored" and 0 network requests.
6. Pan and zoom around the resort. Nothing should be missing, apart from names, and below zoom 12 lift icons, that don't fit until you zoom in. Movement should be smooth.
7. Record the phone model, system version and result in the table under [Prove this first](decisions/001-tech-stack.md#prove-this-first). If something failed, take a screenshot of the map and diagnostics.

## Resort data

The resort job makes a resort file for each folder in `resort-data/` from OpenSkiData's lifts and runs. It joins up lifts and runs that don't meet, then checks that routes can be found.

| File | Contents |
|---|---|
| `settings.json` | What to include. Written by hand, and the only one in Git |
| `resort.json` | The resort file, in the format that the core reads. Published under the [ODbL](https://opendatacommons.org/licenses/odbl/1-0/) |
| `ids.json` | Every run and lift ID the resort has ever had. See [Keep IDs the same](#keep-ids-the-same). Published under the ODbL too |
| `report.txt` | What the job did, for you to read |

### Where the files are kept

The [publish workflow](#publish) builds the resorts and keeps the results in two GitHub releases in this repository, so that Git doesn't fill up with old versions. It also [deletes old versions](#what-is-kept) from them. Files that you build on a computer are only for looking at, and are never published.

| Release | Contents |
|---|---|
| `resort-packages` | The latest two versions of each package, which includes its `resort.json` |
| `resort-data` | The data archives of those versions, and enough others to have the newest five for each resort. Each has a version's `ids.json` and `report.txt`, and the `settings.json` that they were built with |

**Never change or delete anything in either release by hand**, except to [repair a kept version](#repair-a-kept-version) or [a data archive](#repair-a-data-archive). The ID lists can't be made again. If one were lost, an old ID could be given to a different run, and someone's saved place would then point at the wrong one.

To get the published files of the resorts, run this in `server/`, after [installing its packages](#install):

```sh
npm run get-data               # Every resort
npm run get-data -- verbier    # One resort
```

It replaces the `resort.json`, `ids.json` and `report.txt` in `resort-data/`, needs no sign-in, and changes nothing online. The ID list is the one that the workflow would start from, so it can have more IDs than the live version's.

### Download the source files

```sh
./gradlew :resortJob:run --args="download"
```

This gets OpenSkiData's `runs.geojson` and `lifts.geojson`, a 300 MB download that takes up 1 GB. OpenSkiData allows one automated download a day, so the job refuses to try again within 24 hours, even after a failure. With `--if-needed`, it uses files that are less than 24 hours old again, and still refuses after a failure. CI never downloads them. The publish workflow does when it has to build a resort, and remembers its last download in GitHub's Actions cache.

The files go in `resort-data/.source/`, which Git ignores. To share one copy between worktrees, add `--source <folder>` to the `download` and `build` commands, with a full path:

```sh
./gradlew :resortJob:run --args="build --source /path/to/folder"
```

### Build

```sh
./gradlew :resortJob:run --args="build"            # Every resort
./gradlew :resortJob:run --args="build verbier"    # One resort, or several with spaces between them
```

For a resort that has been published, [get its files](#where-the-files-are-kept) first. Without its ID list, the job would treat it as new.

This doesn't use the network. The publish workflow adds `--results <file>`, which writes what happened to each resort and what looks wrong in it, and `--hold-back` in an automatic run, so that one resort's problem isn't an error. If a check fails, the job prints the problem and the report, and leaves that resort's files as they were. The same source files, settings and `ids.json` always give the same resort files.

### Read the report

Some runs and lifts are left out on purpose. The report counts them, and the table under [What goes in a file](features/020-prepare-resort-data.md#what-goes-in-a-file) says which and why. Look at these after each build:

- **Names changed** shows each name in the source and what the resort file has instead. OpenSkiData adds the names of trails and ski touring routes to a run's own name, and the job removes them where the data proves which they are. Check these against a piste map. If one is wrong, correct it in OpenStreetMap from the sign beside the run or another source its rules allow, not by copying the piste map. `ids.json` keeps the source's names, because the job uses them to recognise runs.
- **Joined names left as they are** still have several names, because nothing in the data says which is the run's own.
- **Lifts outside the main part** can't be reached from the rest of the resort, or have no way back to it. The same goes for **runs that can't be reached**. At least 90% of each must join up.
- **Runs that can only be joined part way along** have a start that no lift or run leads to.
- **Runs with no way back to a lift** may be right, such as a run down to a village with a bus.
- **New, back and gone** runs and lifts are compared with the last build from a different version of the source files. **Back** means that something returned after being gone, and got its old ID again. The first version has nothing to compare with.
- **Uncertain** ones may be an old run or lift that was redrawn. [Settle them](#settle-an-uncertain-match), because a publish stops if there are any, or holds the resort back if it is automatic.
- **Lines that cross the area's edge** aren't in the file. If one belongs to the resort, make the area bigger.
- **Freeride runs** aren't groomed, and nothing in the data says that one is marked or made safe from avalanches. They are in their own part of the file, and the numbers above don't count them. "Lifts, with freeride runs included" shows what more they join up. The report also lists those that **can't be reached** or have **no way back to a lift**.
- **Counted as freeride because of their name** lists runs with "itinéraire" in their name that the source gives an ordinary difficulty. If one is wrong, see [below](#correct-a-run-that-is-counted-as-freeride). Look at this section when you add a resort, because some are groomed.
- **Left out because their name says they are closed** lists each run or lift with a note in brackets such as "(abandonné)" or "(CLOSED FOR 2027)", even if the note is only about part of a year. If one is wrong, see [below](#correct-a-run-that-is-left-out-as-closed).

Each line gives a place as latitude and longitude, so that you can find it on a map such as [OpenSkiMap](https://openskimap.org).

#### Correct a run that is left out as closed

The words that mean closed are at the top of `resortJob/src/main/kotlin/skimapper/job/ClosedNames.kt`, with a line for each language. They count only inside brackets. [Feature 090](features/090-runs-named-as-closed.md#the-rule) has the whole rule. No setting keeps or leaves out one run.

- **If the run is open,** remove the note from its name in OpenStreetMap, if a source its rules allow shows that it is wrong. The run comes back with its old ID in the first build whose source files have the change.
- **If the note doesn't mean closed,** make the word's pattern narrower, and add the name to `keepsRealNames` in `ClosedNamesTest`.
- **To add a word,** put it in its language's line with its feminine and plural endings, or add a line. Put a word from a language with no spaces between words in the list below instead. Add it to `leavesOutEveryWordInAnyCapitalsAndBrackets` too. Then build every resort and check what this section of each report names.

After you merge a change to the words, [publish by hand](#publish-resorts) with `build_all`.

#### Correct a run that is counted as freeride

A run is a freeride run if its difficulty in the source is `freeride`, or if its name has the word "itinéraire" or "itinéraires", whatever its capitals and accents. The rule for names is in `resortJob/src/main/kotlin/skimapper/job/FreerideNames.kt`, and is the same for every resort. [Feature 032](features/032-freeride-runs.md#which-runs-go-in) has the whole rule. No setting changes one run.

- **If the name or the difficulty is wrong,** correct it in OpenStreetMap, if a source its rules allow shows that. The run keeps its ID.
- **To add a word,** such as one from another language, ask the maintainer first. Then add it to the pattern and to `aNameWithTheWordItineraireMakesARunFreeride` in `FreerideTest`, build every resort, and check what this section of each report names.

A freeride run that the source says isn't patrolled is left out. The job stops if the source has anything but true, false or `null` there.

After you merge a change to the rule, [publish by hand](#publish-resorts) with `build_all`.

### Add a resort

1. Make a folder in `resort-data/`, named with the resort's ID in lower case, such as `crans-montana`.
2. Add a `settings.json`. Points are `[longitude, latitude]`:

   ```json
   {
     "id": "crans-montana",
     "name": "Crans-Montana",
     "country": "CH",
     "area": { "south": 46.2995, "west": 7.45, "north": 46.39, "east": 7.56 },
     "route": { "start": [7.4673134, 46.3085835], "end": [7.498532, 46.32052] }
   }
   ```

   `country` is a two-letter ISO 3166-1 code. `route` is an example that must work, using at least one lift and one run. Each end must be within 10 metres of either end of a lift, or of any point on a run.
3. Build it on a computer, and read the report. This is optional, but it is quicker than using the workflow for each attempt.
4. Merge the settings through a pull request. CI checks that they can be read.
5. [Publish it](#publish-resorts), because phones can't get it before then. Give a `base_map_date`, because it has no base map online yet. To check first that its map fills the screen, [make its package](#make-a-package) on a computer.

If the resort doesn't join up, look at the gap on OpenSkiMap. The missing connection may be a freeride run, which doesn't count, because ordinary routes have to work without one. Or it may be a run that was left out on purpose, such as one with no difficulty. Either needs `lowerLimits`, not a link. There are two optional corrections, and both need a reason:

```json
"links": [{ "from": [7.1, 46.1], "to": [7.101, 46.1], "reason": "The path past the restaurant" }],
"lowerLimits": { "lifts": 80, "runs": 85, "reason": "Two lifts across the valley are linked only by bus" }
```

- `links` adds walking links of up to 300 metres. Each end must be within 10 metres of either end of a lift, or of any point on a run. The link can't climb more than 15 metres.
- `lowerLimits` replaces the 90% for lifts and runs.

### Correct a resort

1. Change its `settings.json`. To try it first, [get its published files](#where-the-files-are-kept) and build it on a computer.
2. Merge it through a pull request.
3. [Publish it](#publish-resorts). The workflow sees that the settings have changed and builds the resort. It uses source files up to 24 hours old, so it can bring in newer data too. The summary shows everything that changed.

To bring in newer data without changing any settings, give the resort's ID in `resorts`, or tick `build_all` for every resort.

### How lines are joined

| Gap | What the job does |
|---|---|
| Up to 5 metres | Adds a shared point |
| Over 5 and up to 60 metres | Adds a walking link, if it climbs no more than 15 metres |
| Over 60 metres | Nothing, unless the settings have a link |

Two lines can be joined in more than one place, such as a run that goes from the top of a lift to its bottom. In each place, only the shortest join is added.

Freeride runs are joined last, by the same limits, but only at points that the other lines already have. So they never change an ordinary run, lift or walking link. Their own walking links are in the `freeride` part of the file, because an ordinary route mustn't use them.

### Keep IDs the same

Our run and lift IDs stay the same when the source changes, so other features can store them. Walking links' IDs can change, so don't store those. Store the resort's ID with them, because they are unique only within a resort, and allow for an ID that is no longer in use, because a run or lift can be removed, merged or given a new ID. OpenSkiData's own IDs change whenever a run or lift is edited, so each build compares the source with `ids.json` and looks for the same OpenSkiData ID, OpenStreetMap way, or name and line. The tables under [Recognising a run or lift](features/024-stable-resort-ids.md#recognising-a-run-or-lift) give the rules.

Don't edit `ids.json`. IDs are never deleted from it, so that a run that comes back gets its old ID, and no ID is used for something else. The publish workflow [keeps every ID, though not every list](#what-is-kept), and stops if a new list lacks an ID that a kept one has. If the job says that the list is missing or damaged, get it again with `npm run get-data`. Without it, the job can't tell which IDs were used before.

#### Settle an uncertain match

If a run or lift might be an old one but the job can't be sure, it gets a new ID, and every report lists the pair until you settle it. Compare the two on a map, then add the pair to the resort's `settings.json`. If the publish workflow stopped or held the resort back, its summary has the entry to copy. Merge that, then start a run by hand:

```json
"sameAs": [
  { "old": "run-aaaaaaaaaaaa", "new": "run-bbbbbbbbbbbb", "same": true, "reason": "Redrawn from newer photos" }
]
```

- `"same": true` gives the run its `old` ID back, and the `new` ID is never used again. Once it is published, this can be undone only by [undoing the publish](#undo-a-publish) and removing the entry. The run then gets another new ID.
- `"same": false` keeps both IDs, and the report stops listing the pair.

The pair doesn't have to be one that the report lists as uncertain. A run that moved a long way is listed only as new and gone. Each ID must be in `ids.json` or be given out in the same build. If the source has changed since the ID was reported, the new run can have another ID, so the build fails. Remove the entry, build again and use the new one. Entries can stay in the file afterwards.

### Make a package

A package is everything the apps need for a resort: the resort file, a base map, a list of its peaks, and the style, fonts and icons, which are the same for every resort. The job reads those last three from `resorts/trial/` each time, so change them only there. The apps include [the published package of Verbier](#get-the-package-for-the-apps).

Git ignores the base maps and packages, because they are large and anyone can make them again.

#### Get go-pmtiles

[go-pmtiles](https://github.com/protomaps/go-pmtiles) is Protomaps' tool for cutting an area out of its map of the world. Only the person cutting a base map needs it.

1. Download version 1.31.2 for your computer from its [release page](https://github.com/protomaps/go-pmtiles/releases/tag/v1.31.2). For a Mac with Apple silicon, that is `go-pmtiles-1.31.2_Darwin_arm64.zip`, which is 16 MB.
2. Check that the download's SHA-256 checksum is the one the release page shows beside the file. For that Mac file:

   ```sh
   echo "40528f7f616fcbf91207cd48c8fc023d213f6d86c0cbf1f748732803d1880f3d  go-pmtiles-1.31.2_Darwin_arm64.zip" | shasum -a 256 --check
   ```

3. Unzip it into a folder outside the repository. It holds one program, `pmtiles`.

#### Cut the base map

```sh
./gradlew :resortJob:run --args="base-map --pmtiles /path/to/pmtiles --date 20261223"            # Every resort
./gradlew :resortJob:run --args="base-map verbier --pmtiles /path/to/pmtiles --date 20261223"    # One resort
```

`--date` is the date of a Protomaps build, from its [list of builds](https://maps.protomaps.com/builds/). Daily builds are kept for about a week. The command downloads only the resort's area with a margin of about 1.5 kilometres, which is 2 to 12 MB for the first three resorts. Cut the map again when the resort's `area` changes. With `--if-needed`, the command cuts only the base maps that are missing or that can't be used, and needs the other two options only if there are any.

Base maps go in `resort-data/.base-maps/`. To share them between worktrees, add `--base-maps <folder>` to this command and the next one, with a full path.

#### Package it

```sh
./gradlew :resortJob:run --args="package"            # Every resort
./gradlew :resortJob:run --args="package verbier"    # One resort
```

This doesn't use the network, and doesn't need OpenSkiData's files. It makes `peaks.json`, the list of the resort's peaks, from the base map: each peak with a name in the `pois` layer at zooms 13 to 15, with its height if there is one. To correct a peak, correct it in OpenStreetMap, then cut the base map again. It puts each package in `resort-data/.packages/<resort>/`, and prints its version and the size of each file. The version comes from the contents, so the same files always give the same version.

If it prints "the map may not fill the screen on the west side", or another side, the package is still made and works. But zoomed right out, a phone may show a plain strip past that edge, because the resort is close to the edge of one of the [wide map's](#things-to-know-about-maplibre) tiles. Nothing is printed for the first three resorts.

In a [publish run](#publish-resorts), the message is only in the log of the "Make the packages" step, and the run doesn't wait for you to read it. To check before publishing, run `base-map` and `package` on a computer. If the message appears, look at the resort in an app: [Get the package for the apps](#get-the-package-for-the-apps) says how to try a package you made yourself.

#### If it fails

The last good base map or package is left as it was.

| Message | What to do |
|---|---|
| There is no program that can be run, or it can't be run | Check the path, and that you have the download for your computer. If macOS blocks the program, allow it in System Settings > Privacy & Security |
| The base map couldn't be cut | Read go-pmtiles' own message below it. For "HTTP error: 404", use a newer date. Otherwise check your connection |
| There is no base map, or it can't be used | Cut it again with the command that the job prints |
| There is no `resort.json`, or it can't be used | [Build it](#build), or [get the published one](#where-the-files-are-kept) |
| A file is over the limit | Cloudflare can't publish a file over 25 MiB (26,214,400 bytes). For a base map, make the resort's area smaller |
| A file is missing, or the style is wrong | Fix it in `resorts/trial/`, where every package gets its style, fonts, icons and licences |
| The map can't draw every character in the names | [Add the font file](#add-a-font-file) that the job names. If the font has no drawing for a character, or font files don't go that far, ask the maintainer what to do |
| A font file can't be read | Restore it from Git |
| The job can't tell what a layer of the style shows | Give the layer in `style.json` a `source-layer` and a plain `text-field`, such as `["get", "name"]`, or teach the job to follow the new kind |

#### Names and fonts

The map draws letters from font files in the package, each with 256 characters. There are two in `resorts/trial/fonts/NotoSansRegular/`:

| File | Characters |
|---|---|
| `0-255.pbf` | English and most of western Europe |
| `256-511.pbf` | More European letters, such as "œ", "ł" and "š" |

The `package` command stops if the font can't draw a character in any of these:

- **Runs and lifts:** every name in the resort file.
- **Peaks:** every name in `peaks.json`.
- **Places:** the text that the style shows from the base map, which is `name` in its `places` layer. The job checks everything in that layer from zoom 5 to 15, even places that the style leaves out. The apps can't zoom out past 9, but MapLibre loads tiles four zooms lower too, so this follows `BaseMap.MIN_ZOOM`. A zoom 5 tile covers most of a thousand kilometres, so a place far from the resort can stop its package.

#### Add a font file

**Ask the maintainer before downloading one.** The job never downloads fonts. Each file makes both apps and every package bigger, by about 128 KB for the last one.

1. Find the file that the job names in `fonts/Noto Sans Regular/` in [protomaps/basemaps-assets](https://github.com/protomaps/basemaps-assets). `256-511.pbf` came from commit `028c18f713baecad011301ff7a69acc39bcc2ae7`. Use the same commit, so that the letters match.
2. Put it in `resorts/trial/fonts/NotoSansRegular/`. That folder's name has no spaces.
3. Give the trial a new version, made of today's date and a number:

   ```sh
   tools/update-manifest.sh trial 2026-12-26.1
   ```

4. Make the packages again.

The font is under the SIL Open Font License, which is in `resorts/trial/fonts/OFL.txt`.

## Resort server

A Cloudflare Worker serves the [packages](#make-a-package), with a list of the resorts, so that apps can download them. The apps' builds [get their package from it](#get-the-package-for-the-apps), but the apps themselves don't use it yet. You can run it on your computer, and [publish it](#publish) with GitHub Actions. Its address is `https://skimapper.skimapper-app.workers.dev`.

| Address | Contents |
|---|---|
| `/v1/resorts.json` | The resort list: each resort's name, area, latest version, size and package address |
| `/v1/packages/<resort>/<version>/<path>` | One file of a package. It never changes, so it can be kept for good |

Cloudflare serves these files itself. The code in `server/worker/worker.ts` only answers requests that match no file.

### Install

With Node.js 26:

```sh
cd server
npm ci
```

This installs exactly what is in `package-lock.json`, in `server/node_modules/`. Packages' own install scripts are turned off in `server/.npmrc`. Run every command below in `server/` too. Once this is done, they all work offline.

### Prepare the site

The site is the folder of files that the Worker serves. [Make the packages](#make-a-package) first, then:

```sh
npm run prepare-site
```

This checks every package, adds the new versions to `server/site/`, which Git ignores, and writes the list. It lists the resorts that have a `settings.json` in `resort-data/`.

To stop offering a resort, remove its folder there. This takes effect at the next [hand run](#publish-resorts). Until then, automatic runs keep the resort online and report it as [held back](#what-is-held-back). To offer it again later, put its `settings.json` back. Its IDs stay the same, because the workflow starts from the newest list that it kept.

- **Old versions stay in the site**, so that a phone can finish downloading one. You can delete `server/site/` at any time, because publishing doesn't use it.
- If any check fails, it prints each problem and leaves the site as it was. If it stops halfway, run it again. You can delete any `site.partial-` folder left beside the site.
- To use folders from another worktree, add `--data`, `--packages` or `--site` with a full path:

  ```sh
  npm run prepare-site -- --packages /path/to/resort-data/.packages
  ```

### Run the Worker

```sh
npm start
```

It runs on `http://127.0.0.1:8787`, which only your computer can reach. Press Ctrl+C to stop it. If the site is empty, every address gives "not found". To serve a site from another folder, add `-- --assets /path/to/site`.

In another terminal, read the list, then fetch a file from one of the `package` addresses in it:

```sh
curl http://127.0.0.1:8787/v1/resorts.json
curl http://127.0.0.1:8787/v1/packages/arolla/587df9558fe8f92b/manifest.json
```

`npm start` stops Wrangler, Cloudflare's tool, from reporting usage, fetching sample request details and looking for updates. If you run `npx wrangler` yourself, put `WRANGLER_SEND_METRICS=false` in front, because `wrangler dev` ignores `send_metrics` in `wrangler.jsonc` when it reports that it has started.

To compare a running site with its folder, use `npm run check-site`. It checks the list, every file, the caching headers and that unknown addresses give 404. It keeps trying for five minutes unless you add `--wait` with a number of seconds:

```sh
npm run check-site -- --wait 0                                                      # server/site/ and npm start
npm run check-site -- --site /path/to/site --address http://127.0.0.1:8787 --wait 0
```

### Publish

The [publish workflow](../.github/workflows/publish.yml) builds the resorts from the settings on `main`, makes their packages and puts them online. You don't need to install or sign in to anything on a computer. It can start in two ways:

- **By hand**, which this guide calls a hand run. You start it, and it publishes whatever has changed, without asking again.
- **By itself**, which it calls an automatic run. [Automatic updates](#update-resorts-automatically) are off until you turn them on. Each week they then publish newer data, but hold back any resort whose changes look wrong.

Only one run goes at a time, and the others wait.

Both kinds have the same two jobs. In a hand run:

1. **Prepare** gets back every version that has been kept and its data. It builds the resorts that are new, whose settings have changed or that you named in `resorts`, stops if any IDs are uncertain, makes the packages, and writes a summary. It cuts a new base map only if a resort has none online, if its area has changed, or if you ask. It contacts OpenSkiData only if it has to build something, and never more than once a day.
2. **Publish** keeps the new ID lists and packages, deploys the new files with the old list, checks them, then deploys the new list and checks the whole site. Last, it deletes the old versions that the summary named.

Packages are kept in this repository's `resort-packages` release, because each deployment replaces everything online. A version's ID list is kept in the `resort-data` release before the version goes online. **Don't change or delete either release or anything in them by hand**, except to [repair](#repair-a-data-archive) them, and don't turn on release immutability in the repository's settings, which would stop new versions being added.

In an automatic run, **Prepare** builds every live resort and never cuts a base map. A last job, **Say what was held back**, fails on purpose if anything was, so that GitHub emails you.

The workflow compares only the resorts. If nothing in the list would change, it doesn't deploy or keep anything, even if a resort was built or the Worker's own code has changed. The new settings aren't kept either in that case, such as when only the wording of a `reason` changed. So each later run builds that resort again, from source files up to 24 hours old, until its package changes.

As a second copy, each run that gets as far as its summary saves every data archive in its `resort-data` artifact for 90 days.

#### What is kept

A release can hold only 1,000 files, so each publish deletes old versions. For each resort, including any that is no longer offered, it keeps:

- **Packages:** the new version and the one that was live before. If those are the same, or there is only one of them, it also keeps the newest other. Any other goes offline too.
- **Data archives:** every one for those two versions, and the newest five, whichever versions they are for. An older one is deleted only if a newer one that is kept has every ID in it.

The summary names everything that will be deleted, under **Will be deleted after publishing**. It also names any data archive that is kept only because no newer one has all its IDs. Nothing is deleted if there is nothing to publish. Neither kind of run waits for anyone to read the list first.

The step **Delete old versions** runs only after the whole site has passed its checks. Before it deletes anything, it checks that the new list is still live, that both releases have the new and previous versions, and that a fresh download of the newer data archive has every ID in the one to delete. If anything is wrong, it deletes nothing.

#### Set up publishing

You only do this once. Until it is done, the workflow stops before it changes anything. Automatic updates need [a few more steps](#turn-automatic-updates-on-or-off).

In Cloudflare:

1. Check that two-factor sign-in is on for the account.
2. Check the account's name, because the workflow's logs are public and could show it. Go to **Manage account > Configurations**. By default the name has your email address in it. If **Account Name** has an email address or a personal name, select **Change Name**, enter something neutral such as `SkiMapper` and select **Save**.
3. Create an empty Worker, so that the token can be limited to it. Go to **Workers & Pages > Create application**, choose the **Hello World** option, name it exactly `skimapper` and select **Deploy**. Don't connect a Git provider. The first publish replaces it.
4. Copy the account ID from **Workers & Pages > Account Details > Account ID**.
5. Create the token, which lets the workflow deploy to that Worker. Go to **Manage account > Account API tokens > Create token**, and select **Start from scratch**. Set the scope to **Specified Workers**, choose `skimapper`, and give it the **Editor** role. Under **Token expiration**, choose **1 year**. Then select **Review token** and **Create token**. It can't delete the Worker or reach anything else in the account.

In this repository on GitHub:

6. Go to **Settings > Environments > New environment**, name it `production` and select **Configure environment**.
7. Leave **Required reviewers** off, because both kinds of run use this environment and automatic ones can't wait.
8. Under **Deployment branches**, choose **Selected branches and tags**, then add a rule for the branch `main`.
9. Under **Environment secrets**, add `CLOUDFLARE_API_TOKEN` with the token. Don't add it as a repository secret, because workflows on any branch can use those.
10. Add `CLOUDFLARE_ACCOUNT_ID` there too, with the account ID. It isn't a password, but as a secret it is hidden in the public logs.

When the token expires, create another and replace the secret. Any code that is merged to `main` can use the token, but it can only deploy to this one Worker.

#### Publish resorts

This is a hand run.

1. Go to **Actions > Publish resorts > Run workflow**, on `main`:

   | Input | When to use it |
   |---|---|
   | `base_map_date` | A base map has to be cut. Give the date of a recent [Protomaps build](https://maps.protomaps.com/builds/), such as `20261223` |
   | `recut_all` | You want newer base maps for every resort. It needs a date too |
   | `build_all` | You want newer data from OpenSkiData for every resort, or the resort job has changed. Without it, only resorts that are new, whose settings have changed or that are named in `resorts` are built |
   | `resorts` | You want newer data for only some resorts, or to [let through one that was held back](#let-a-change-through). Give their IDs with spaces between them, such as `arolla verbier`. They are built as well as any that are new or have changed settings |
   | `first_publish` | Nothing is online yet. The first publish also needs a date |

2. Read the summary on the run's page. The run doesn't wait for you, so if something is wrong, [undo the publish](#undo-a-publish). For each resort that was built, it says why, lists the runs and lifts that were added or removed, with "(freeride)" beside freeride runs, and has the full [report](#read-the-report). It also says why an automatic run would have held back the resort's data. A hand run holds nothing back. If nothing would change, the run ends without publishing.

If a run fails, its summary or log says what to fix. In an automatic run, the problems with only one resort [hold it back](#what-is-held-back) instead.

| Problem | What to do |
|---|---|
| The run says **Held back** | It worked. [Let the changes through](#let-a-change-through), or correct them |
| There is no resort called what you gave in `resorts` | Use the IDs of the folders in `resort-data/`, with only spaces between them. Nothing was downloaded or built |
| `AUTOMATIC_UPDATES` must be exactly on | [Correct the variable](#turn-automatic-updates-on-or-off). Capitals and spaces count |
| The environment needs the secrets | Finish [the setup](#set-up-publishing), then choose **Re-run failed jobs** |
| Uncertain IDs | [Settle them](#settle-an-uncertain-match). The summary has a link to each place, and the entry to copy |
| The download from OpenSkiData failed | The log says when it can be tried again, which is 24 hours after the last attempt. Until then, runs that don't build anything still work. The next weekly run tries again by itself |
| `runs.geojson` or `lifts.geojson` isn't as expected, such as a status that isn't known | Nothing was built or changed for any resort, because OpenSkiData's format has probably changed. If the message gives an unknown value, look up what it means in [the format](https://github.com/russellporter/openskidata-format/tree/master/src). Then add it to `resortJob/src/main/kotlin/skimapper/job/Source.kt`, as one that is used or left out, with a test. No setting ignores it. Merge that, then start a hand run with `build_all` ticked. Until the fix is merged, every automatic run stops too |
| A resort can't be built, or fails its checks | The log names every resort that failed and why. Correct its settings on `main`, then start a new run |
| The `resort-data` release or a data archive is missing or damaged | [Repair it](#repair-a-data-archive) |
| A new ID list lacks an ID | This is a fault in the code. Fix it. Don't work around it or change the release |
| There would be over 1,000 data archives or versions | A GitHub release can't hold more. Old ones are deleted last, so both old and new have to fit. Ask for help, because fewer have to be kept, or they need somewhere bigger |
| The live list can't be used | Try again. Tick `first_publish` only if nothing has been published |
| Resorts need a new base map | Start again with a date. If the build is gone, give a newer one |
| A version in the release is damaged, or is online but not in the release | Nothing can be published until the release has it back. [Repair it](#repair-a-kept-version) |
| A package fails its checks, such as a name that the font can't draw | Read what to do for its message in [If it fails](#if-it-fails). Fix it on `main`, then start a new run, because running this one again uses the old commit |
| The Publish job failed | The summary says which step failed and what is live. After fixing the cause, **Re-run failed jobs** is safe. If a later run has published since, it stops and says to start a new one |
| **Delete old versions** failed or was cancelled | The new list is live and passed its checks. Some old versions may be left, which does no harm. Choose **Re-run failed jobs**, or leave them for the next publish. If you have undone the publish, start a new run instead, because running this one again would publish it again |
| The list isn't this run's new list, so no old versions were deleted | The publish was probably undone. Start a new run |
| A data archive can't be deleted, because a newer one should have all its IDs | Nothing was deleted. The message names both and says what is wrong. If the newer one couldn't be reached, choose **Re-run failed jobs**. If it is damaged or missing, [repair it](#repair-a-data-archive). If it lacks an ID, that is a fault in the code, so fix it and don't delete anything by hand |
| The first deployment was refused | The old site is still live. If the token has expired, create another and replace the secret. If not, give it the next smallest access that works, and correct step 5 of [the setup](#set-up-publishing) |

#### Update resorts automatically

With automatic updates on, the workflow starts every Wednesday at 03:17 UTC. It builds every live resort from the newest OpenSkiData, and compares each with the version that is online. A resort that hasn't changed is left alone. One that passes every check is published. Any other is **held back**: it keeps the version that is live, and nothing from its new build is published or kept in the releases. If nothing passes with a change, nothing is deployed, kept or deleted.

If anything was held back, the run fails after it has published the rest, and GitHub emails you. The run's summary starts with each resort's reasons and what to do. You get the email again each week until it is dealt with.

##### What is held back

A resort is held back if any of these is true. The limits for the data are constants at the top of `resortJob/src/main/kotlin/skimapper/job/Changes.kt`, and [feature 036](features/036-automatic-resort-updates.md#what-is-held-back) gives the reason for each. [Feature 032](features/032-freeride-runs.md#checks-and-what-holds-a-resort-back) covers the checks for freeride runs.

- **It couldn't be made.** The build or the package failed, or it has uncertain IDs.
- **Its data looks wrong.**
  - Any lift was added or removed, or is no longer in the resort's main part.
  - More runs were added, removed or renamed than the larger of 2 and 2% of the live runs. Each of the three is counted by itself.
  - Any run became easier.
  - Any run or lift goes the other way, or under 80% of its line is in the same place.
  - Any run can no longer be reached or no longer has a way back to a lift, or is new and has the same problem.
  - The same for freeride runs, which are counted by themselves: more than 2, or 2% of the live ones if that is more, were added, removed or renamed, or any goes the other way or has moved, or can no longer be reached or no longer has a way back to a lift, or is new and has the same problem. This is worked out with freeride runs included.
  - Any freeride run became an ordinary one. This is under "Runs became easier".
- **You haven't published it by hand.** It is a new resort, its folder was removed, its settings differ from those that the live version was built with, or its style, fonts, icons or base map have changed.

Changed settings hold a resort back only if its package or its area has changed too. If a hand run finds nothing to publish, it doesn't keep the new settings. So the next change to that resort's data is held back for its settings, and needs another hand run.

The checks are the only thing between wrong source data and skiers. Small mistakes can get through, such as one badly drawn new run. After you merge a change to the resort job, start a hand run with `build_all`, or its effect can go live in the next automatic run.

These aren't one resort's problem, so they stop the whole run and change nothing: a live list, release or archive that is missing or damaged, source files that can't be downloaded or read, [an unknown value](#publish-resorts) in them in any live resort's area, a new ID list that lacks an ID, too many files or archives, and a tool that crashes.

##### Let a change through

This is always a hand run. It publishes what you let through without asking again, so check the changes in the held-back run's summary first.

| Reason | What to do |
|---|---|
| The data looks wrong, but it is right | Start a hand run with the resort's ID in `resorts` |
| The data is wrong | Correct it in OpenStreetMap or in the settings. Until then, do nothing |
| Uncertain IDs, or a check that needs a setting | Change the settings, merge, then start a hand run |
| A new or removed resort, changed settings, or new style, fonts or icons | Start a hand run. A new resort or a larger area also needs a base map date |

If the resort also couldn't be made or has uncertain IDs, fix that first. Until then, a hand run that builds it stops, even if its other changes are right. If its package couldn't be made only because its area has changed, there is nothing else to fix: give the hand run a `base_map_date`.

##### Turn automatic updates on or off

To turn them on the first time:

1. **Turn off approval.** In GitHub, go to **Settings > Environments > production**. Deselect **Required reviewers** and select **Save protection rules**. Check that **Deployment branches** still allows only `main`.
2. **Check that failures are emailed to you.** In your own GitHub settings, go to **Notifications** and look at **Actions**.
3. **Turn it on.** Go to **Settings > Secrets and variables > Actions > Variables > New repository variable**. Name it `AUTOMATIC_UPDATES`, with the value `on`, in lower case.

Then look at the first automatic run: its summary, the list online and both releases.

To turn them off, change the variable to `off`. That also stops a publish job that hasn't started. To stop one that has, cancel the run. Hand runs still work.

**After 60 days without activity in the repository, GitHub turns the workflow off**, including hand runs. What is online stays. To turn it back on, go to **Actions > Publish resorts > Enable workflow**.

#### Repair a kept version

If an archive in the `resort-packages` release is damaged or missing, make it again from the files that are still online. This is the only reason to change the release by hand. If you have [gone back to an older version](#undo-a-publish), that brings its files back online.

1. On a Mac, set `package` to the resort and version from the archive's name, then run:

   ```sh
   (
   package=verbier/0123456789abcdef
   set -e
   cd "$(mktemp -d)"
   address="https://skimapper.skimapper-app.workers.dev/v1/packages/$package"
   curl -fsSL --create-dirs -o "$package/manifest.json" "$address/manifest.json"
   node -p 'Object.keys(JSON.parse(fs.readFileSync(process.argv[1])).files).join("\n")' "$package/manifest.json" > files.txt
   while read -r file; do
     curl -fsSL --create-dirs -o "$package/$file" "$address/$file"
   done < files.txt
   find "$package" -type f > files.txt
   COPYFILE_DISABLE=1 tar --format ustar --uid 0 --gid 0 -czf "${package%/*}-${package#*/}.tar.gz" -T files.txt
   echo "Made $PWD/${package%/*}-${package#*/}.tar.gz"
   )
   ```

   Don't pack the folder in another way. The workflow refuses folders and the extra files that `tar` adds on a Mac.
2. On GitHub, edit the `resort-packages` release. Delete the damaged archive, if there is one, attach the new one, and select **Update release**.
3. Start a new run. It checks every file against the version's manifest before it publishes anything.

#### Repair a data archive

If an archive in the `resort-data` release is damaged or missing, put a good copy back:

1. On GitHub, go to **Actions > Publish resorts** and open the newest run that has a `resort-data` artifact under **Artifacts**. Download it and unzip it. The archives are in `kept/` and `new/`. One in `new/` was added to the release only if that run's **Publish** job got as far as adding it in the step **Keep the new versions in the releases**. An artifact has every archive from before that run deleted any, so for one that has been deleted since, open older runs until you find it.
2. Find the archive with the name that the message gives. If a live version has no archive, the message can't give the last 16 digits, so look for the resort and version. Don't unpack it or rename it, because its name has a checksum of its contents.
3. Edit the `resort-data` release. Delete the damaged archive, if there is one, attach the good one, and select **Update release**. If the whole release is gone, go to **Releases > Draft a new release** and make it again with the tag `resort-data`, and every archive from `kept/`, and from `new/` if that step added them. Attach them in the order given below. The release's title and text are in `DATA` in `server/publish/release.ts`. Tick the pre-release box below the description, which may say **This is a pre-release** or **Set as a pre-release**, so that GitHub can't mark the release as the latest. Then select **Publish release**.
4. Start a new run. It checks every archive before it builds anything.

The workflow tells which archive is newest by when it was attached. That matters for a resort that isn't live, or a version with several archives. It also affects which old ones are deleted, but never loses an ID. For those two cases, replace every later one for that resort too, in order: check that you have it from the artifact, then delete it from the release and attach it again.

To find the order, open the run that the artifact came from, and the log of its step **Restore the published versions and their data**. After the packages, it lists the data archives from `kept/`, oldest first. Any that were added from `new/` come after them. Attach them one at a time in that order, waiting for each to finish. Do the same when you make the whole release again.

If no artifact has the archive any more:

- A damaged one that isn't for a live version can be deleted, but only if another kept list has all its IDs.
- For the first three resorts, Git's history has the files of the last versions published on 26 December 2026. On a computer, with Node.js 26, run this at the top of the repository:

  ```sh
  (
  set -e
  folder=$(mktemp -d)
  git archive a187a98 resort-data | tar -x -C "$folder"
  cd server
  npm ci
  npm run pack-data -- --data "$folder/resort-data" --output "$folder/archives"
  )
  ```

  It only reads what is online, and prints where it put the archives. Attach only the one that is missing. Its last 16 digits differ from the original's, because the source files have an earlier date, but the IDs are the same. It refuses if any live resort has been published since from newer files. If it does, ask for help, as below.
- Otherwise, ask for help before publishing again. Don't start a new list.

#### Undo a publish

If automatic updates are on, [turn them off](#turn-automatic-updates-on-or-off) first, whichever kind of run the publish came from. If not, the next one could publish the same data again, because it passed the checks. Don't run the old run again either. Turn them back on once the data has been corrected.

1. In Cloudflare, go to **Workers & Pages > skimapper > Deployments**. Find the version from the latest publish whose message ends with "files, old list", such as "Publish 12: files, old list". Open the three-dot menu beside it and select **Rollback**. It has the old list and every version in either list, so downloads under way still work. To go forward again, open the same menu beside the newer version. There it says **Promote version** instead.
2. If the settings on `main` were at fault, correct them before publishing again. What the next publish starts from depends on the resort:
   - **Live after the rollback:** the files, ID list and base map of the live version, so a bad build or base map isn't used again. The resort is built again only if its settings differ from that version's, or if you name it in `resorts` or tick `build_all`.
   - **Any other**, such as one that the bad publish added: its newest data archive, which is the bad one. Correct its settings, name it in `resorts` or tick `build_all`, or the same build is published again.

IDs that were first given out by the bad publish stay reserved. The same run or lift can get its ID back, but nothing else can.

If you had [settled a match](#settle-an-uncertain-match) for the publish that was undone, you may have to settle it again, because the run or lift can get a different new ID. The workflow then stops, and its summary gives the entry to add. Keep the old entry too.

After a bad first publish, that version has no list, so the site offers no resorts. Tick `first_publish` again next time. Every resort then starts from its newest data archive, which is the bad one, so correct the settings, name the resorts in `resorts` or tick `build_all` too.

**Only the latest publish can be undone this way.** Cloudflare can go back to any of its last 100 versions, and phones can use an older one, because each has its own files. But the next publish then stops, because a live version isn't in the release. To put right something older, correct the settings and publish again instead. If you really need an older version, roll back to it, then do both of these before publishing:

- For each resort whose live version isn't in the `resort-packages` release, [repair the package](#repair-a-kept-version) from the files that are online.
- If that version's data archive has gone too, [put it back](#repair-a-data-archive) from a run's `resort-data` artifact, which lasts 90 days. After that, ask for help.

### Rules for the app

Installed apps can't be changed when the server is, so features 001, 007 and 008 have to keep to these:

1. **Ignore fields you don't know.** Except in `peaks.json`, the core refuses them today, which is safe only while it reads the package built into the app. Change that before releasing an app that downloads resorts.
2. **Resolve `package` against the list's address**, as a browser does with a link. Don't work out the address yourself, because packages may move, even to another host.
3. **If a package file isn't found, read the list again** and start with the version it gives. For a short time after a publish, some of Cloudflare's servers can have the new list and others not yet have the new files. A version also goes offline for good once it is no longer [one of the two that are kept](#what-is-kept).
4. **Check every file against the manifest's checksums**, after any decompression.
5. **Download whole files.** Cloudflare's static assets ignore requests for part of a file, so an interrupted file starts again. The largest is 12 MB today. Files already downloaded, and those whose checksum matches the stored package, needn't be downloaded again.

Follow redirects too. The Worker redirects an address with `@` in it, such as `sprites/sprite@2x.png`, to the same address with `%40`.

### Change a format

The schemas in `formats/` describe the resort list, the manifest, the resort file and the list of peaks. `v1` covers those, the addresses and the map style.

| Change | What to do |
|---|---|
| A new optional field | Stay on `v1`. Add it to the schema, an example and, for all but the resort list, the core's class (`PackageManifest`, `ResortFile` or `PeakFile`). The resort job's tests fail until the core has it. Once a package with it is published, app builds fail on branches without the core's change, so merge `main` into them |
| A field removed, renamed, now required or with a new meaning, or a style that needs a newer map library | Publish it under `/v2/` beside `/v1/`. Keep serving `/v1/` while installed apps use it |

The examples in `formats/examples/` keep the TypeScript and Kotlin sides the same. The server's tests check them against the schemas. The resort job's tests check that the core reads and writes back the valid ones, and refuses the invalid ones. The core can't read the resort list yet, so only the server's tests cover that. Give each invalid example one mistake, which the core refuses too.

## The resort package

| File | Contents |
|---|---|
| `manifest.json` | The package's version, and a SHA-256 checksum for each file. `baseMapArea` is the area that the base map covers, in degrees. The apps keep the map's centre inside it, and can't load a package without it |
| `resort.json` | The resort's country, runs, lifts, walking links, the ends of an example route for the tests, and the credit. `freeride` has the [freeride runs](#freeride-runs) and their own walking links. Published under the [ODbL](https://opendatacommons.org/licenses/odbl/1-0/) |
| `basemap.pmtiles` | The base map |
| `peaks.json` | The name, height and place of each named peak in the base map, highest first. The core chooses up to four to show while the whole resort is in view (`Peaks.kt`), and the map shows the rest from zoom 12. Packages made before [feature 186](features/186-peaks-on-the-map.md) don't have it. If it is missing or can't be read, the map has no peaks |
| `style.json` | The map style. The core replaces `{package}` with the folder the package is stored in |
| `fonts/` | Noto Sans, characters 0 to 511, under the SIL Open Font License |
| `sprites/` | The lift icon, from Maki, under CC0 |

Phones copy a package again when its version or a checksum changes. The resort job works out both. After changing any file in `resorts/trial/`, give the trial a new version and update its checksums:

```sh
tools/update-manifest.sh trial 2026-12-26.1
```

`country` in `resort.json` is optional: a two-letter ISO 3166-1 code in capitals, such as `"CH"`. `Signs.kt` in the core turns it and a run's difficulty into a colour and words. A country that isn't listed there gets the European ones.

The key takes its lift, route and land colours from `MapKey.kt` in the core, so change them there and in `style.json` together.

### Freeride runs

`freeride` in `resort.json` is optional. It has runs that aren't groomed and may not be made safe from avalanches, so **never show one as an ordinary run, or use one in a route that nobody asked to have them in**. They have no difficulty. The same goes for the walking links in it. The core reads and checks them, and nothing else uses them yet.

The core refuses fields that it doesn't know. So once a published Verbier has `freeride`, app builds fail on a branch without [feature 032](features/032-freeride-runs.md). Merge `main` into it.

### The trial

The package in `resorts/trial/` is a small part of Verbier that was prepared by hand. The tests check its exact names, IDs and routes, so **don't bring its resort file or base map up to date**. Debug builds include it beside the published Verbier, and open it with [the launch option](#debug-builds) `resort`. Release builds don't have it.

It was made like this:

- **Runs and lifts** come from one manual download of OpenSkiData's `runs.geojson` and `lifts.geojson` on 23 December 2026, built that morning. To get newer files, use the resort job's [download command](#download-the-source-files), which keeps to OpenSkiData's limit of one a day.
  - It has the 50 downhill runs and 10 lifts wholly between latitudes 46.078 and 46.108 and longitudes 7.210 and 7.262. Ski touring routes, freeride routes and anything crossing the edge were left out.
  - IDs are our own. Some lines are also part of a longer named trail, and OpenSkiData lists every name. Only the run's own name was kept, and names of ski touring routes were dropped.
  - Directions were checked against the elevations in the data. Every lift goes up. Three short, almost flat runs rise by 0.3 to 1.1 metres, which is within the elevation data's error, so they keep the direction they are mapped in.
  - Two walking links were added by hand: 36 metres from the top of Médran 2 to a point part way down Mix, and 19 metres to the bottom of the Mayentzet chairlift.
- **The base map** was cut from Protomaps' build of 23 December 2026, with go-pmtiles 1.31.2:

  ```sh
  pmtiles extract https://build.protomaps.com/20261223.pmtiles basemap.pmtiles --bbox=7.190,46.064,7.282,46.122
  ```

  The resort job's tests check that the packaged font can draw every place name in this base map that phones can load. See [Names and fonts](#names-and-fonts).

- **The list of peaks** is what the resort job makes from that base map. The job's tests check that it still is. After a change to the job that is meant to change it, make the trial's package and copy its `peaks.json` over the old one, then [update the checksums](#the-resort-package):

  ```sh
  ./gradlew :resortJob:run --args="app-package resorts/trial build/trial-package/trial"
  cp build/trial-package/trial/peaks.json resorts/trial/
  ```

- **The font** is from [protomaps/basemaps-assets](https://github.com/protomaps/basemaps-assets), commit `028c18f`. Its folder has no spaces in its name, because spaces would need escaping in file addresses.
- **The lift icon** is [Maki](https://github.com/mapbox/maki)'s `aerialway`, commit `28e2a36`, on a white circle. `tools/lift-icon.svg` was drawn at 24 and 48 pixels. Below zoom 12 the layer `lift-overview` draws each lift's icon and name together. It hides icons that don't fit, because on a whole resort they would cover the runs, and never shows a name without its icon, because the name could seem to belong to a run. From zoom 12, `lift-icons` draws every icon and `lift-labels` draws the names that fit. The lines change at the same zoom: `lifts-overview` draws them dashed below zoom 12, and `lifts` draws them dotted from there.

## Things to know about MapLibre

- **The camera's limit:** both apps keep only the map's centre inside the base map, so the rest of the screen can go past its edge. The centre is the middle of the uncovered map, because the apps give MapLibre what covers the rest as padding. The padding changes only when the app moves the map or the screen changes shape. With the sheet low on a tall phone, about 590 points can be below it. The resort job says if the wide map might not reach 600. The wide map fills that part. It is a second source in `style.json`, `basemap-wide`, which reads the same file with a `maxzoom` of 7, so that MapLibre stretches the zoom 7 tiles at every closer zoom. They cover a much larger area, with less detail and no names. Those tiles are too rough to carry on the forests and rivers at closer zooms, so two more sources read the same file and are drawn over them. `basemap-wide-9` stretches the zoom 9 tiles, and fills the edges from zoom 10 to 12. `basemap-wide-11` stretches the zoom 11 tiles, and fills the edges from zoom 12. They don't reach as far, so `basemap-wide` still fills what is past them. All the `basemap-wide-…` layers are under the detailed ones, and each is a copy of a detailed layer, so change the colours of all of them together. Every copy has the earth, rock, glaciers, villages, forest, water and roads. `basemap-wide-9` and `basemap-wide-11` have scrub and streams too, which the base map doesn't have at zoom 7. Cliffs and buildings are only in the detailed map. The base map has no cliffs below zoom 12, and only a handful of buildings at zoom 11, too few to carry on past the edge. If you add a new kind of ground, add it to every copy whose zoom has it, or a straight line shows where the detailed map ends. Android has a setting for this. iPhone's nearest one, `maximumScreenBounds`, keeps the whole view inside, which zooms in too far to show a long route in landscape. So `ResortMap.swift` lets the map move past the edge, then slides it back when it stops.
- **Keep `basemap-under-wide` straight below the wide map** in `style.json`, though it can't be seen. Without it, MapLibre iOS 7.1.0 leaves the wide map out whenever only one tile of the detailed map is in view, such as after dragging north in landscape. It cuts the wide map to the shape of that tile, because `RenderPass::bindVertex` takes one mask's position for the next one's. A layer from another source just before the wide map makes it work out the shape again. Android isn't affected. After an upgrade, try without it.
- **Keep `"fill-antialias": false` on every fill of the base map** in `style.json`. Otherwise MapLibre draws each fill twice, the second time to smooth its edges. There are more than 20 of them, and on the Android emulator dragging dropped from about 36 to 27 frames a second. The colours are close to each other, so rough edges hardly show.
- **Android** uses the OpenGL build, `android-sdk-opengl`. The default build needs Vulkan, which some Android 8 phones don't have.
- **Android's** library asks for location and network permissions. The app's manifest keeps the one for checking whether there is a connection, and declares both location permissions itself for the user's position. It removes the rest. Feature 007 will need to put `INTERNET` back.
- **iPhone:** a style given when the map view is created loads before the view can have a delegate, so its events are lost. Setting `styleJSON` to something that isn't JSON crashes the app. `ResortMap.swift` deals with both.
