---
status: built
release: first
---

# Prove the stack

Build the smallest version of both apps that shows the parts in `docs/decisions/001-tech-stack.md` work together, before real features depend on them. This is the "Prove this first" step in that file.

It should include:

- a shared Kotlin core that reads one resort file and finds one route through it
- a bare iPhone app and a bare Android app, each with one screen showing the resort's runs and lifts, a base map, labels, icons and that route
- one small resort file prepared by hand, using part of Verbier unless the maintainer picks another resort
- the resort copied or downloaded to the phone's storage and shown from there, including in airplane mode after a restart
- CI that builds and tests the core and both apps on every pull request

Agents can check this on simulators. The maintainer does the final airplane mode check on a real iPhone and a real Android phone, so list the steps for that.

Leave out the resort build job, the Worker, analytics, error reporting, search, a choice of start and end, and any visual design.

## Spec

### Problem

The maintainer has chosen a stack whose parts haven't been run together: a shared Kotlin core, two native apps, and MapLibre drawing a PMTiles base map, fonts and icons from files on the phone. Every later feature depends on that working with no signal. This feature finds out before anything is built on it. Its user is the maintainer, not skiers, and the apps aren't released.

### What gets built

- **Shared core** (Kotlin Multiplatform). It stores the resort on the phone, reads it, finds the route, and gives each app plain state to display.
- **iPhone app** (SwiftUI) and **Android app** (Compose), each with one screen.
- **One resort package**, prepared by hand and included in both apps from a single copy in the repository.
- **One Maestro flow** that runs against both apps.
- **CI** on every pull request.
- **Short setup and run instructions** in the repository, including how the resort package was made.

### The resort package

A set of files, not a build job:

| File | Contents |
|---|---|
| Resort file (JSON) | Format version, resort name, credit text, runs, lifts, walking links, and the route's start and end |
| Base map (PMTiles) | A Protomaps extract covering the runs and lifts with a margin around them |
| Map style (JSON) | One style, used unchanged by both apps apart from filling in file locations |
| Fonts and icons | Only the glyph ranges and sprites the style uses, with their licence files |

**Area.** The Médran and Les Ruinettes side of Verbier. Include every downhill run and lift that lies wholly between latitudes 46.078 and 46.108 and longitudes 7.210 and 7.262. Leave out freeride routes and anything that crosses the edge.

**Source.** Runs and lifts come from one manual download of OpenSkiData's GeoJSON files. Don't script repeated downloads: the limit is one a day. Don't use its map tiles. The base map comes from one Protomaps daily build, cut with `pmtiles extract`. Record both dates. CI and the apps never contact either service.

**Runs and lifts.** Each has our own ID, a kind (run or lift), a name if it has one, a difficulty for runs, and its line. Lines are stored in the direction of travel: runs downhill, lifts uphill. Check the directions while preparing the file.

**Walking links.** Add short links by hand wherever the route needs them, each at most 60 metres long and usable both ways. In OpenStreetMap data from 23 December 2026, no route between the two places below exists with links of 30 metres or less, but one does at 60. One link is about 36 metres, at the top of Médran 2. Another is about 19 metres, at the bottom of the Mayentzet chairlift.

### The route

The route is fixed: from the bottom of the **Médran 2** gondola to the bottom of the **Mayentzet** chairlift.

The core finds the quickest route using these rules:

- Runs can be skied only downhill, and joined or left at any point they share with another run or a link.
- Lifts can be ridden only from bottom to top, with no getting on or off part way.
- Skiing is 6 m/s at every difficulty, lifts are 5 m/s plus 120 seconds to board, and walking is 1 m/s plus 5 seconds a link. These are placeholders, not real estimates, so the app doesn't show a time.
- If two routes take the same time, the result is the same on every run and on both platforms.

With the December 2026 data, the named steps are **Médran 2 (lift), Mix, Route des Ruinettes, Les Profs**, possibly followed by a very short piece of Combe and an unnamed run. If the downloaded data gives something different, check it against the map, then record the expected steps in the core's tests and in the pull request.

The route must be calculated on the phone. Don't store the answer in the resort file.

### Behaviour

**The screen** has two parts, in this order from the top:

1. A map that can be panned and zoomed. It opens showing the whole route. It shows the base map, runs coloured by difficulty, lifts in a different line style, run and lift names, an icon on each lift, and the route highlighted above them. The data credit is always visible on or next to the map.
2. A scrolling list with the route's steps in order, then all lifts, then all runs. Each run shows its difficulty as text. A run or lift without a name appears as "Unnamed run" or "Unnamed lift". Consecutive pieces of the same run are one step, and a walking link is a step called "Walk".

Below the list is a small diagnostics section, described under [Checking the map](#checking-the-map).

**First launch.** The app copies the package from inside the app to its own private storage, checks each file against a checksum, and displays it from there. The map must not read the copies inside the app.

**Later launches.** The app uses the stored package without copying it again. It copies again if a file is missing or damaged, or if the app contains a different package version. File locations are worked out at each launch, because iOS can change an app's folder.

**Interrupted copy.** A copy counts only once every file is in place. If the app is closed part way through, the next launch starts the copy again.

| State | What the user sees |
|---|---|
| Loading | "Loading resort…" until the resort has been read. The app stays responsive |
| Slow | The same message, however long it takes. The list appears as soon as it is ready, without waiting for the map |
| Offline | No difference from online, and no offline message |
| Package can't be copied or read | "Couldn't load this resort." and a **Try again** button, which repeats the copy. No crash and no blank map |
| Resort has no runs or lifts | "This resort has no runs or lifts." |
| No route | "No route found." in place of the steps. The map and lists still work |
| Map fails to load | "Couldn't load the map." in place of the map. The lists still work |

### Checking the map

Test tools can't see what a map has drawn, so debug builds show a diagnostics section. Release builds don't have it. It contains:

- where the resort was loaded from: "Copied this launch" or "Already stored"
- the map's state: loading, ready or failed
- whether each of these has been **drawn** on the map: base map, runs, lifts, labels, icons and route. This comes from asking MapLibre what it rendered, not from checking that the layer exists
- the number of network requests the map has tried to make

Debug builds also accept launch options that:

- **block the network**, so that every request fails and is counted. The iOS Simulator has no airplane mode
- **break the package**, one option for each of the last four rows of the table above

### Acceptance criteria

Check each one on both the iOS Simulator and the Android emulator, unless it says otherwise.

1. On a fresh install, the app opens to one screen showing the Verbier map and list, with no sign-in, permission request or other step.
2. The map visibly shows the base map, coloured runs, lifts in a different style, readable names, lift icons and a highlighted route. Diagnostics reports all six as drawn.
3. The route steps start with the Médran 2 lift and end at the bottom of the Mayentzet chairlift. Both apps list the same steps in the same order, and they match the expected steps in the core's tests.
4. The highlighted line on the map follows the listed steps, with no gaps.
5. The list contains every run and lift in the resort file. Unnamed ones appear as "Unnamed run" or "Unnamed lift".
6. The map can be panned and zoomed, and names and icons still appear after zooming.
7. The first launch reports "Copied this launch". After the app is fully closed and reopened, it reports "Already stored".
8. With the network blocked from the first launch after install, criteria 2 and 3 still pass. They pass again after the app is fully closed and reopened. Diagnostics reports 0 network requests.
9. On the Android emulator, with airplane mode on and the emulator restarted, criteria 2 and 3 still pass.
10. After a stored file is deleted or damaged, the next launch copies the package again and shows the resort.
11. With an unreadable package, the app shows "Couldn't load this resort." and **Try again**, and doesn't crash.
12. With no possible route, the app shows "No route found." and still shows the map and lists. With no runs or lifts, it shows "This resort has no runs or lifts."
13. With a broken map style, the app shows "Couldn't load the map." and still shows the lists.
14. The credit is visible without scrolling. It names OpenSkiData, OpenSkiMap.org, OpenStreetMap contributors with the ODbL, and Protomaps.
15. With VoiceOver or TalkBack, someone can reach the route steps, lifts, runs and **Try again**, and each is read out with its name, kind and difficulty where it has one. This can be checked with accessibility inspection tools on a simulator.
16. At the largest system text size, list text isn't cut off and every part of the screen can still be reached.
17. A release build of each app has no diagnostics section and ignores the launch options.
18. The core's tests cover reading the resort file, rejecting a damaged file or unknown format version, and the expected route. They also cover not skiing uphill, not riding a lift down, finding no route, and recovering from an interrupted copy. They run on the JVM and on an iOS simulator.
19. A pull request runs CI, which tests the core, builds the Android app and runs the Maestro flow against it. A failing test in any of these fails CI. The iPhone app gets the same checks on a Mac before merging, until [feature 019](019-iphone-job-in-ci.md) brings its CI job back.
20. Someone with the listed tools can build and run both apps by following the repository's instructions.

Criteria 1 to 20 can be met without a real phone. The feature proves the stack only once the maintainer's check below has also passed.

### Maintainer's check on real phones

Repeat on one iPhone and one Android phone, using debug builds.

1. Connect the phone to the computer and install the app by following the repository's instructions. The iPhone needs an Apple account selected for signing in Xcode. Don't commit that setting.
2. Before opening the app, turn on airplane mode, and check that Wi-Fi and Bluetooth are off too.
3. Open the app. Check that the base map, runs, lifts, names, icons and route all appear, and that diagnostics says "Copied this launch". If the iPhone refuses to open the app because the developer isn't trusted or can't be verified, go online, trust it in Settings, open it once, and then continue from step 4.
4. Restart the phone, leaving airplane mode on.
5. Open the app again. Check the same things, and that diagnostics says "Already stored" and 0 network requests.
6. Pan and zoom around the resort. Check that nothing is missing and that movement is smooth.
7. Report the phone model, system version and result for each phone. If something failed, include a screenshot of the map and diagnostics.

### Non-functional needs

- **Speed.** On a simulator or emulator that is already running, the list appears within 3 seconds of a later launch and the map is ready within 10. Finding the route takes under 100 milliseconds. Copying, reading and routing don't block the screen.
- **Size.** The whole resort package is under 10 MB, and no file is near the Worker's 25 MiB limit.
- **Storage.** The stored package is private to the app and left out of phone backups, because it can always be copied again.
- **Privacy.** The app makes no network requests, asks for no permissions and collects nothing.
- **Accessibility.** The list is the accessible version of the map. Difficulty is never shown by colour alone.
- **Shared identifiers.** Matching elements have the same identifier in both apps, so that one Maestro flow covers both.
- **Cost.** Nothing. CI uses GitHub's standard runners, which are free for public repositories.
- **CI security.** Only GitHub-owned actions, pinned to full commit SHAs, with a read-only token. Tools downloaded in CI have a pinned version and a checked checksum. No secrets are needed.
- **Licences.** The resort file is marked as published under the ODbL. Font and icon licences are kept with those files.

### Technical limits

- Versions are the latest stable ones that Kotlin's [multiplatform compatibility guide](https://kotlinlang.org/docs/multiplatform/multiplatform-compatibility-guide.html) lists together. On 23 December 2026 that was Kotlin 2.5.0, Gradle 9.8.1, Android Gradle plugin 9.4.1 and Xcode 27.0. Later 27.x versions of Xcode are fine if the build and tests pass.
- Use the `com.android.kotlin.multiplatform.library` plugin for the core, because Kotlin 2.5.0 deprecates the older `androidTarget` setup.
- Swift calls the core through the normal Kotlin framework, not Swift export, which is in beta.
- MapLibre reads the base map through a `pmtiles://file://` address with a full path. Fonts and icons use `file://` addresses. Avoid spaces in stored file and folder names.
- Don't use MapLibre's offline packs, which don't support PMTiles.
- Storing, reading, routing and wording that both apps need belong in the core. Drawing and MapLibre code belong in each app.
- If the map can't be made to work from local files, change how the resort is packaged. If that fails too, stop and tell the maintainer instead of changing the stack.

### Out of scope

- The resort build job, the Worker, and any download or update of resorts
- Analytics, error reporting and search
- Choosing a resort, start or end, and route options or times
- Visual design, dark mode, tablet layouts, translations and app icons
- The phone's location
- App store accounts, signing for release and publishing
- A JSON Schema for the resort file. Only the core reads this trial format. The schema comes with the resort build job or the Worker, whichever is first
- Making CI checks required on GitHub, which the maintainer does after the first successful run

### Assumptions

- Verbier is used because no other resort was picked.
- Copying the package from inside the app is enough. The feature allows "copied or downloaded", and there is no Worker to download from yet. Downloading therefore stays unproven until feature 007.
- The resort format, routing speeds and hand-made links are temporary. Later features can replace them without supporting this version.
- Kotlin's own `kotlinx` libraries, such as the one for reading JSON, count as part of Kotlin and not as a new major library. The same goes for the standard AndroidX libraries that Compose needs. Any other library needs the maintainer's agreement.
- XcodeGen may generate the Xcode project, because it is a build tool and isn't included in the app.
- The apps support iOS 18 and Android 8.0 (API 26) or later. This can change before release.
- The app identifiers are placeholders and will be chosen properly before the first store release.
- Text is in English only.

## QA

The [maintainer's check](#maintainers-check-on-real-phones) passed on a real Android phone on 27 December 2026. It hasn't been done on an iPhone, so the status stays `built`. The results are in the [tech stack](../decisions/001-tech-stack.md#prove-this-first).
