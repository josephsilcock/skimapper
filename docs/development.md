# Development

Both apps show one small resort, to [prove the stack](features/017-prove-the-stack.md). They can [search](features/003-search.md) for its runs and lifts, and [plot a route](features/004-plot-route.md) between them, within a [limit on how hard the runs are](features/005-difficulty-limits.md). They can also [show where the user is](features/006-my-location.md).

## Layout

| Folder | Contents |
|---|---|
| `core/` | The shared Kotlin core: storing and reading the resort and the difficulty limit, finding the route, searching, the nearest run or lift to the user, and the state and wording of the screen |
| `androidApp/` | The Android app |
| `iosApp/` | The iPhone app. `project.yml` describes the Xcode project, which isn't committed |
| `resorts/verbier/` | The resort package. Both apps include this one copy |
| `maestro/` | The test that runs against both apps |
| `tools/` | The script that updates a resort package's checksums, and the source of the lift icon |

## Tools

- Java 25, with `JAVA_HOME` set to it
- For Android: the Android SDK, with `ANDROID_HOME` set to it. Gradle downloads the parts it needs, once you have accepted the SDK's licences
- For iPhone, on a Mac with Apple silicon: Xcode 27 and [XcodeGen](https://github.com/yonaskolb/XcodeGen) 2.49 or later
- For the app test: [Maestro](https://docs.maestro.dev) 2.14 or later

Use `./gradlew`, not a Gradle you installed yourself. Kotlin limits which Gradle, Android Gradle plugin and Xcode versions work together, so check its [compatibility guide](https://kotlinlang.org/docs/multiplatform/multiplatform-compatibility-guide.html) before upgrading any of them.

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
./gradlew :core:lintAndroidMain :androidApp:lintDebug    # Android lint, for the core and the app
maestro test maestro/resort.yaml                         # Either app. Install a debug build first
```

If both an emulator and a simulator are running, choose one with `maestro --device <id> test …`. Set `MAESTRO_CLI_NO_ANALYTICS=1` to stop Maestro sending usage data.

Maestro allows every permission unless told otherwise, so launch the app with `permissions: { all: deny }` in a flow that isn't about location.

When a pull request changes the Android app or something both apps use, CI tests the core on the JVM, then builds, lints and tests the Android app. The `changes` job in `.github/workflows/ci.yml` lists the paths, so update it when you add code somewhere new.

The iPhone job is [skipped for now](features/019-iphone-job-in-ci.md). If a pull request changes the iPhone app or something both apps use, run the iPhone checks on a Mac before merging, on the commit to be merged. They stop at the first failure:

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

GitHub won't start a workflow whose actions aren't in `.github/workflows/actions.lock`. After changing which actions a workflow uses, update it with GitHub's [`gh actions-lock`](https://github.com/github/gh-actions-lock) extension. `--no-narrow` keeps the full commit SHAs in the workflow:

```sh
gh actions-lock --no-narrow
```

## Debug builds

The list ends with a diagnostics section, which says where the resort was loaded from, which parts of the map are drawn in the current view, how many network requests the map has tried to make, and the map's zoom and centre. Labels count as drawn only if both run names and lift names are in view, so it can say "Labels: not drawn" until you zoom in. "Route ends: drawn" means that a marker at an end of the route is in view with its label. "Highlight: drawn" means that the run or lift chosen from search is highlighted in view. "Location: drawn" means that the user's dot or the circle around it is in view. That row doesn't say where the user is, but after a tap on the location button the map's centre is their position, so check a screenshot before sharing it. Release builds don't have it, and ignore these launch options:

| Option | Value | Effect |
|---|---|---|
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
3. Open the app. The base map, runs, lifts and icons should all appear. Under Route, check that Hardest runs says "No limit", and choose it if it doesn't. Choose the bottom of Médran 2 as the start and the bottom of Mayentzet as the end. The route should appear on the map with its steps in the list, and run names once you zoom in. Diagnostics should say "Copied this launch". If the iPhone won't open the app because the developer isn't trusted or can't be verified, go online, trust it in Settings, open it once, and carry on from step 4.
4. Restart the phone, leaving airplane mode on.
5. Open the app again, check that Hardest runs still says "No limit", choose the same start and end, and check the same things. Diagnostics should say "Already stored" and 0 network requests.
6. Pan and zoom around the resort. Nothing should be missing, and movement should be smooth.
7. Record the phone model, system version and result in the table under [Prove this first](decisions/001-tech-stack.md#prove-this-first). If something failed, take a screenshot of the map and diagnostics.

## The resort package

| File | Contents |
|---|---|
| `manifest.json` | The package's version, and a SHA-256 checksum for each file |
| `resort.json` | The resort's country, runs, lifts, walking links, the ends of an example route for the tests, and the credit. Published under the [ODbL](https://opendatacommons.org/licenses/odbl/1-0/) |
| `basemap.pmtiles` | The base map |
| `style.json` | The map style. The core replaces `{package}` with the folder the package is stored in |
| `fonts/` | Noto Sans, characters 0 to 255, under the SIL Open Font License |
| `sprites/` | The lift icon, from Maki, under CC0 |

After changing any file, give the package a new version and update the checksums. Phones copy it again when the version or a checksum changes.

```sh
tools/update-manifest.sh verbier 2026-12-24.4
```

`country` in `resort.json` is optional: a two-letter ISO 3166-1 code in capitals, such as `"CH"`. `Signs.kt` in the core turns it and a run's difficulty into a colour and words. A country that isn't listed there gets the European ones.

The key takes its lift, route and land colours from `MapKey.kt` in the core, so change them there and in `style.json` together.

This is a trial format, prepared by hand. The resort build job will replace it.

### How Verbier was made

- **Runs and lifts** come from one manual download of OpenSkiData's `runs.geojson` and `lifts.geojson` on 23 December 2026, built that morning. Downloads are limited to one a day, so don't script them.
  - It has the 50 downhill runs and 10 lifts wholly between latitudes 46.078 and 46.108 and longitudes 7.210 and 7.262. Ski touring routes, freeride routes and anything crossing the edge were left out.
  - IDs are our own. Some lines are also part of a longer named trail, and OpenSkiData lists every name. Only the run's own name was kept, and names of ski touring routes were dropped.
  - Directions were checked against the elevations in the data. Every lift goes up. Three short, almost flat runs rise by 0.3 to 1.1 metres, which is within the elevation data's error, so they keep the direction they are mapped in.
  - Two walking links were added by hand: 36 metres from the top of Médran 2 to a point part way down Mix, and 19 metres to the bottom of the Mayentzet chairlift.
- **The base map** was cut from Protomaps' build of 23 December 2026, with go-pmtiles 1.31.2:

  ```sh
  pmtiles extract https://build.protomaps.com/20261223.pmtiles basemap.pmtiles --bbox=7.190,46.064,7.282,46.122
  ```

  `BaseMap` in the core holds the same area, which both apps keep the camera within, and the minimum zoom. Place names shown at or above that zoom must stay within the packaged font's characters, 0 to 255. In this extract, names outside that range occur only at zooms 1 to 5. Check this again after changing the base map, the font or the minimum zoom.

- **The font** is from [protomaps/basemaps-assets](https://github.com/protomaps/basemaps-assets), commit `028c18f`. Its folder has no spaces in its name, because spaces would need escaping in file addresses.
- **The lift icon** is [Maki](https://github.com/mapbox/maki)'s `aerialway`, commit `28e2a36`, on a white circle. `tools/lift-icon.svg` was drawn at 24 and 48 pixels.

## Things to know about MapLibre

- **The camera's limit** differs. iPhone keeps the whole view inside the base map, but Android keeps only the centre inside it. At the edge, Android can show a strip of plain background.
- **Android** uses the OpenGL build, `android-sdk-opengl`. The default build needs Vulkan, which some Android 8 phones don't have.
- **Android's** library asks for location and network permissions. The app's manifest keeps the one for checking whether there is a connection, and declares both location permissions itself for the user's position. It removes the rest. Feature 007 will need to put `INTERNET` back.
- **iPhone:** a style given when the map view is created loads before the view can have a delegate, so its events are lost. Setting `styleJSON` to something that isn't JSON crashes the app. `ResortMap.swift` deals with both.
