# 001: Tech stack

Decided December 2026, when this file was merged.

## Decision

| Part | Choice |
|---|---|
| iPhone app | Swift and SwiftUI |
| Android app | Kotlin and Jetpack Compose |
| Shared core | Kotlin Multiplatform, used by both apps |
| Map | MapLibre Native on each platform, with one shared map style |
| Routing | In the shared core, running on the phone |
| Resort data | A Kotlin build job turns OpenSkiData into one versioned file per resort, plus a manifest listing them |
| Base map | Protomaps extracts, stored with our own files |
| Backend | One Cloudflare Worker in TypeScript. It serves the resort files and a small API for live lift data |
| Published packages | The Worker serves them. One GitHub release in this repository, `resort-packages`, keeps the latest two versions of each resort, because each deployment replaces everything online |
| Resort IDs and reports | Another GitHub release, `resort-data`, keeps an archive for each of the latest published versions, with the list of every ID the resort has had. Git has only each resort's settings |
| Large files | Cloudflare R2, only if a file exceeds the Worker's 25 MiB limit |
| Analytics | PostHog, EU region |
| Error reporting | Sentry, EU region |
| App tests | Maestro on the iOS Simulator and Android emulator |
| CI | GitHub Actions |

## Backend

The Worker is a backend for the app (a BFF). It fetches lift status and queue times from each source and returns them in one common form. The app never talks to a source directly, so when a source changes or a new one is added, we update the Worker and not the app.

- **One adapter per source.** Each turns that source's format into ours: lift or run, open or closed, queue minutes if known, the source, and when it was last updated.
- **Our own IDs.** The resort build gives each lift and run an ID that stays the same between builds. Adapters match each source's names to those IDs.
- **Fetched when asked for, then cached** for a few minutes, so that sources aren't called for resorts nobody is viewing.
- **Failures stay contained.** If a source is down, the API returns the last known data with its age, or says there is none.
- **Keys stay on the server,** never in the app or this repository.

Maps, search and routing still run on the phone from downloaded files. The app has to work fully without the API, because there is often no signal.

The first version needs only the resort files. The live API arrives with features 012 and 013.

A backend doesn't give us the right to use a source's data. Each source needs its terms checked before we add an adapter.

## What is shared

| Shared core | Separate in each app |
|---|---|
| Resort data model and file reading | Screens, navigation and gestures |
| Routing, difficulty limits and directions | Drawing the map and highlighting routes |
| Search | Location, background tracking and permissions |
| Downloading, storing and updating resorts | Notifications, widgets and other platform features |
| Calling the live data API | Accessibility behaviour |
| What each screen shows, as plain state | How it looks |

If both apps need the same rule, it belongs in the core. The apps turn the core's state into native screens and send user actions back.

The resort build job uses the same core, so it can check that each resort really can be routed before publishing it.

The Worker is TypeScript and can't use the core. The resort file and API formats are therefore defined once as JSON Schema, and both sides are tested against it.

## Why native

| | Native with a shared core | Expo | Flutter |
|---|---|---|---|
| Screens to build | Two sets | One | One |
| Logic to build | Once | Once | Once |
| Map library | MapLibre Native directly | Wrapper with open [crash bugs](https://github.com/maplibre/maplibre-react-native/issues/1738) | Wrapper |
| Background location | The platform's own | Library | Plugin |
| CodeQL scans the app code | Not yet, see [Versions](#versions) | Yes | No |
| Code updates without an app release | No | Yes | Yes |

Maps and location are the heart of this app, and native removes a layer of third-party code from both. It also gives the best base for live guidance, battery life and platform features such as widgets.

What it costs us:

- Every screen is built, reviewed and tested twice, and the two apps can drift apart. A feature isn't done until it meets its acceptance criteria on both.
- Code fixes need an app store release. New resorts and data fixes don't.

Kotlin Multiplatform is [stable on Android and iOS](https://kotlinlang.org/docs/multiplatform/supported-platforms.html). Its direct [Swift export](https://kotlinlang.org/docs/native-swift-export.html) is still in beta, so keep the part of the core that Swift calls small and simple.

## Versions

Use the latest stable version of everything, including Kotlin, Xcode and libraries. Don't use betas, and don't hold a version back to suit a scanning tool.

CodeQL can't scan the Kotlin or Swift code yet:

- It [supports Kotlin up to 2.4.2x and Swift up to 6.3](https://codeql.github.com/docs/codeql-overview/supported-languages-and-frameworks/). The latest Kotlin is 2.5.0.
- It [can't scan compiled code with Xcode 27](https://blog.github.com/changelog/2026-10-19-codeql-changes-for-macos-27-xcode-27-and-swift-6-4/).

Add each language once CodeQL supports the version we use, and make its check required after the first clean scan. Look at CodeQL's supported versions whenever we upgrade Kotlin or Xcode. Until then, limit CodeQL to the languages it can scan, such as the Worker's TypeScript, so that it doesn't fail on every pull request.

## Prove this first

Build a bare version of both apps that download one resort, display it from local files and find one route using the shared core. That means the style, runs and lifts, base map, fonts and icons together. It has to work in airplane mode after a restart, on a real iPhone and a real Android phone.

This proves the parts fit together before features depend on them. If the map fails, change how resorts are packaged, not the framework.

**Status: proven on Android, but not yet on iPhone.** [Feature 017](../features/017-prove-the-stack.md) shows it working on simulators and a real Android phone, but with files copied from inside the app, not downloaded. The [check on a real iPhone](../development.md#check-it-on-real-phones) is still outstanding. Record its results here:

| Phone | System version | Date | Result |
|---|---|---|---|
| iPhone | | | Not checked yet |
| OnePlus 9 Pro (LE2123) | Android 14 | 27 December 2026 | Pass, with a debug build of `main` at fcae462. In airplane mode, it opened Verbier and showed the route on the first launch ("Copied this launch") and after a restart ("Already stored"), with 0 network requests. The maintainer found one small fault, that the map can be dragged too far to the left ([feature 092](../features/092-whole-resort-map-polish.md)) |

Download our own files instead of using MapLibre's offline packs, which [don't support the PMTiles format](https://maplibre.org/maplibre-native/android/examples/data/PMTiles/) our base map uses.

## What the data means for features

- **Lifts and runs often don't join up.** In a small OpenStreetMap sample, only 23 of 78 lift ends in the Verbier area shared a point with a run. 56 were within 30 metres of one. The build job has to connect them, add short walking links and check every resort. This is the hardest part of routing.
- **Some runs have no name:** just over a third in the same sample. Search and directions need to cope.
- **IDs change when a run is edited**, so saved places, shared routes and live data can't rely on OpenSkiData's IDs. The build job has to keep our own IDs stable.
- **Queue times have no dependable, clearly licensed source.** Live lift status is patchy. Both stay optional and show how old the data is.

## Licences

- OpenSkiData can be used commercially, but automated downloads are limited to once a day, and its [map tiles can't be used directly](https://openskidata.org/).
- Our resort files must be published under the [Open Database License](https://opendatacommons.org/licenses/odbl/1-0/), with credit shown in the app. This doesn't decide the licence of the app's code.
- Keep any data that can't be shared, such as from a resort agreement, in separate files.

This is our reading of the licences, not legal advice.

## Testing limits

- Test tools can't see runs and lifts drawn on the map. Provide an accessible list of visible runs and lifts, which also helps screen reader users, and expose the map's state in test builds.
- Give matching controls the same identifier in both apps, so that one Maestro test can cover both.
- The iOS Simulator has no supported way to turn off the network. Use a switch in test builds, and check on a real iPhone before release.
- Maestro doesn't support real iPhones, so those checks are manual.

## Costs

Everything above has a free tier that should cover an early version.

- Apple and Google charge developer account fees, whichever stack we use.
- A domain we control is worth buying before launch, so that hosting can move without breaking installed apps.
- The Worker's free plan allows 100,000 API requests a day and 10 ms of processing time for each. Waiting for a source doesn't count, but parsing a large web page might exceed it. Serving resort files is free and unlimited.
- Sentry's free plan allows one user and 5,000 errors a month. PostHog's allows 1 million events a month.
- Cloudflare's free plan didn't need a payment card. We haven't confirmed whether Sentry does.
