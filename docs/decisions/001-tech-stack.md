# 001: Tech stack

Decided December 2026, when this file was merged. The map choice depends on the [offline map test](#test-this-first) passing.

## Decision

| Part | Choice |
|---|---|
| App | Expo (React Native) with TypeScript |
| Map | MapLibre React Native, in an Expo development build |
| Routing | Our own TypeScript code, running on the phone |
| Resort data | A build job turns OpenSkiData into one versioned file per resort, plus a manifest listing them |
| Base map | Protomaps extracts, stored with our own files |
| Backend | One Cloudflare Worker in TypeScript. It serves the resort files and a small API for live lift data |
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

## Why Expo

| | Expo | Flutter | Swift and Kotlin |
|---|---|---|---|
| Codebases | One | One | Two |
| Offline map from local files | Partly documented, has open bugs | Best documented | Most direct |
| Agent-driven testing | One Maestro suite | One Maestro suite, needs extra labelling | Best platform tools, but two apps to test |
| CodeQL scans the app code | Yes, no build needed | No, Dart isn't supported | Yes, but not with Xcode 27 yet |
| Updates without an app release | EAS Update, 1,000 monthly users free | Shorebird, 5,000 patch installs a month free | No equivalent found |

Flutter is a close second. Expo wins on security scanning and on being easier for agents to test. Native would mean building and testing every feature twice.

All three draw maps with the same MapLibre engine, and nothing we found rules any of them out.

## Test this first

We found no proof that MapLibre React Native can load a complete downloaded map from local files on real iPhones and Android phones. That means the style, runs and lifts, base map, fonts and icons together. Offline use is a first-version feature, so test this before building anything on top of it.

It passes if one resort, downloaded by the app, displays correctly in airplane mode after a restart, on a real iPhone and a real Android phone. If it fails and there is no reasonable workaround, switch the app to Flutter with `maplibre_gl`. The data, hosting and services stay the same.

Known problems to design around:

- Don't use MapLibre's offline packs. They have open [crash](https://github.com/maplibre/maplibre-react-native/issues/1646) and [startup](https://github.com/maplibre/maplibre-react-native/issues/1699) bugs. Download our own files instead.
- On iOS, an error while updating map data or moving the camera [can crash the app](https://github.com/maplibre/maplibre-react-native/issues/1738). This matters most for live guidance.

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
- The iOS Simulator has no supported way to turn off the network. Use a switch in test builds, and check on a real iPhone before release.
- Maestro doesn't support real iPhones, so those checks are manual.

## Costs

Everything above has a free tier that should cover an early version.

- Apple and Google charge developer account fees, whichever stack we use.
- A domain we control is worth buying before launch, so that hosting can move without breaking installed apps.
- The Worker's free plan allows 100,000 API requests a day and 10 ms of processing time for each. Waiting for a source doesn't count, but parsing a large web page might exceed it. Serving resort files is free and unlimited.
- Sentry's free plan allows one user and 5,000 errors a month. PostHog's allows 1 million events a month.
- If Expo's own location tracking isn't reliable enough for live guidance, the main paid alternative is $399 for one app.
- We haven't confirmed whether Cloudflare or Sentry need a payment card to sign up.
