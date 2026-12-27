---
status: qa-passed
release: first
---

# Small polish from QA of the first features

Small points from testing features [004](004-plot-route.md) and [006](006-my-location.md). None stops anyone using the app.

**Severity: low.**

1. **Buttons that don't look like buttons (iPhone).** **Clear** and **Open Settings** are plain black text, like the rows around them. **Clear route** and **Update route** are blue.
2. **The end of a route can go out of view (iPhone and Android).** Show the route from "Bottom of Médran 2" to "Bottom of Mayentzet", then turn the phone sideways. The map keeps its centre and zoom, so the End marker is off the top. Android has done this since [feature 040](040-keep-map-position.md), by design.
3. **The list jumps when "Last updated" comes or goes (seen on iPhone).** Everything below it moves by a row. At the largest text size, the button VoiceOver was on slid under the "Route" heading.
4. **An approximate position tints the map (seen on iPhone).** Its circle covers most of the resort and dulls the colours of the runs, which show how hard they are.
5. **A small accuracy circle is hard to see (seen on Android).** With the whole resort in view, a circle of 150 metres is nearly invisible.
6. **"Unnamed run, Run, Blue (easy)"** says "run" twice. Seen in the list and the steps.
7. **TalkBack can lose its place when the phone is turned (Android).** If it is on a step that goes out of view in landscape, it jumps to the result line, such as "8 steps". Found while testing [feature 040](040-keep-map-position.md).

## Spec

### Problem

A skier using the app on a mountain meets small annoyances: buttons that look like text, a list that moves under their finger, a circle that hides how hard the runs are, and a line that says "run" twice. Each has a small fix, and together they make one small pull request.

### What is done with each point

| Point | Decision |
|---|---|
| 1. Buttons that don't look like buttons | Fix, on iPhone |
| 2. The end of a route can go out of view | **Not done.** It works as intended. [Feature 040](040-keep-map-position.md) decided that turning the phone keeps the map's centre and zoom on both apps, even with a route shown. Any fix would break that rule |
| 3. The list jumps | Fix, on both |
| 4. The circle dulls the runs | Fix, on both |
| 5. A small circle is hard to see | Fix, on both |
| 6. "Unnamed run, Run" | Fix, on both |
| 7. TalkBack can lose its place | **Not done.** The step that TalkBack was on is out of view after turning, so TalkBack picks another item by itself. The app would have to track which item TalkBack is on and scroll to it after each turn. That is a lot of code for a rare case, and could move the list for no clear reason |

### Behaviour

**Buttons (1).** On iPhone, **Clear** and **Open Settings** have the same blue as **Clear route** and **Update route**. Nothing changes on Android, where they already look like buttons.

**Last updated (3).** The "Last updated" row is there whenever the app has a position, instead of only when the position is over 60 seconds old. So the rows below it stay where they are when a position gets old or a new one arrives.

| Position | What the row says |
|---|---|
| Up to 60 seconds old | "Last updated just now" |
| Older | "Last updated 1 minute ago", "Last updated 2 minutes ago" and so on, as now |
| None: waiting for the first one, refused, or location turned off | No row, as now |

This also applies when the position is approximate, not accurate enough, outside the map or far from any run. The dot still turns grey after 60 seconds. What screen readers announce after a tap doesn't change.

**The location circle (4 and 5).** The pale blue circle is drawn under the runs, lifts, route and highlight, so it tints only the land. A run is the same colour inside the circle as outside it. The circle gets a dashed blue edge, so that it can be seen when it is small. The edge goes under the runs and lifts, but over the route and highlight. It is dashed so that no part of it looks like a blue run. The dot stays on top of everything.

**Unnamed runs and lifts (6).** A run without a name is "Unnamed run" with only its difficulty: "Unnamed run, Blue (easy)". A lift without a name is just "Unnamed lift". This is the same everywhere: the list, a route's steps ("7. Unnamed run, Red (intermediate)"), "Nearest:" and "Starts on". Runs and lifts with names don't change.

**Other states.** Nothing here uses the network, so offline and slow connections make no difference. Loading and error messages don't change.

### Technical notes

- **1:** `.foregroundStyle(.tint)` on the two buttons, in `ResortScreenView.swift` and `LocationView.swift`.
- **3:** in the core, `LocationState.rows` includes the `location-updated` row whenever there is a position, and `Wording.lastUpdated` says "just now" for a position that isn't stale. The apps don't change.
- **4 and 5:** in `resorts/trial/style.json`, which goes in every package:
  - Move the `location-accuracy` layer to just before `highlight-edge`. Keep its colour and opacity.
  - Add a line layer, `location-accuracy-edge`, just before `runs`, from the same source and with the same filter: colour `#1d4ed8`, width 2, dashes `[2, 1]`. If it doesn't look right, the width and dashes may be adjusted, but it has to stay dashed and under the runs.
  - Then run `tools/update-manifest.sh trial <new version>`.
  - `MapPart.LOCATION` doesn't need the new layer, because the circle and dot already tell the tests whether the position is drawn.
- **6:** in the core, `runRow` and `liftRow` leave out "Run" or "Lift" when there is no name.
- Nothing needs a new library, setting or download.

### Acceptance criteria

Check on both iPhone and Android unless a criterion says otherwise. Use the trial (`resort` set to `trial`) with the network blocked.

1. On iPhone, **Clear** (after choosing Combe from search) and **Open Settings** (after refusing location) are the same blue as **Clear route**, in light and dark mode. Both still work.
2. With location allowed at 46.0931, 7.2508, the section says "Nearest: Combe, Run, Red (intermediate)", "About 10 metres away" and "Last updated just now". With no new position for over a minute, the last line changes to "Last updated 1 minute ago". When a new position arrives, it goes back to "just now". The "Route" heading and everything below it stay in the same place both times.
3. The same is true on iPhone at the largest text size with VoiceOver on the "From" button: the button stays in view, clear of the "Route" heading, through both changes.
4. With only approximate location allowed, the runs, lifts and route inside the circle have the same colours as they do with location refused. The circle's edge is dashed and passes under the runs.
5. On Android, with a precise position that is accurate to 150 metres and the map as it opens, the circle can be seen at a glance in a screenshot, and no dot is drawn. On iPhone, whose simulator can't set the accuracy, criterion 4 is enough.
6. In the list, `run-unnamed-19` is "Unnamed run, Blue (easy)" and `lift-unnamed-3` is "Unnamed lift". From "Bottom of Médran 2" to "Bottom of Mayentzet", step 7 is "7. Unnamed run, Red (intermediate)", and step 1 is still "1. Médran 2, Lift".
7. With a precise position, the blue dot is still above everything else on the map. It turns grey when the position is over a minute old.

### Tests

- **Core:** update the expected words. Cover the "Last updated" row at 0, 60,000 and 60,001 milliseconds, with an approximate position, and with no position. Check that the announcement after a tap is the same as before. Cover a run and a lift with and without a name.
- **Maestro:** update the words for unnamed runs and lifts in `opening.yaml`, `check-route.yaml`, `check-limited-route.yaml` and `check-route-from-combe.yaml`. In `check-location.yaml`, check once that `location-updated` is shown, and accept any age, because the iPhone simulator sends a position only once. The section is one row taller, so a step that expects something to be in view without scrolling may need `scroll-down-to.yaml`.
- **By hand:** criteria 1 to 5 and 7. Attach screenshots of the circle to the pull request: approximate on both apps, and 150 metres on Android.
- The iPhone checks in `docs/development.md` have to pass on the commit to be merged, because the iPhone app and shared files change.

### Non-functional needs

- **Safety.** Colours show how hard a run is, so nothing about the position may tint, cover or look like a run. The dot is the one exception, as now: it covers the spot where the skier is.
- **Accessibility.** Screen readers already call **Clear** and **Open Settings** buttons, and that doesn't change. They have one more row to pass in "Your location". Its changes aren't announced.
- **Performance and size.** No noticeable change. The map draws one more layer.
- **Privacy.** The position's age was already shown. Nothing new is stored or sent.
- **Analytics and cost.** No events, and no cost.

### After merging

The style goes in every package, so the published packages differ from the new one. Nobody sees that yet, because the apps are built with the style in this repository. But if automatic updates are on, they hold back a resort whose style has changed until the maintainer [starts a hand run](../development.md#let-a-change-through). Say so in the pull request. This doesn't hold up the feature.

### Out of scope

- Points 2 and 7, for the reasons above
- Fitting a route again when the phone is turned
- Any other change to the look of buttons, the key or the map
- Publishing the resorts again

### Assumptions

- **A row that is always there is better than one that comes and goes,** although it takes up a line. A position gets old each time the phone has been in a pocket, so the row would keep moving the list just as someone starts to read it.
- The list still moves once, when the first position arrives and replaces "Finding your location…". It can also move when the "Nearest" line or a message changes to one with more lines, or at very large text sizes when "Last updated 10 minutes ago" needs one more line. These are rarer, and fixing them would mean leaving empty space.
- This replaces the lines in [feature 006](006-my-location.md) that add "Last updated" only after 60 seconds. Older features' specs keep their old words for unnamed runs.
- The dashed edge and its blue are a starting point, to be adjusted after use on a mountain.

## QA

Checked on 27 December 2026 from `main` at fcae462, using debug builds and the trial with the network blocked: the iPhone simulator (iOS 27) and the Android emulator (Android 17). No real phone was used. Colours were compared pixel by pixel between screenshots.

**Result: passed.** Criterion 5 has a weak spot, described below.

| Criterion | iPhone | Android | What was seen |
|---|---|---|---|
| 1. Blue buttons | Pass | Not needed | **Clear**, **Open Settings** and **Clear route** are all `#0088ff`. Dark mode looks the same, because the app is always light. Both buttons work |
| 2. "Last updated" | Pass | Pass | "Just now", then "1 minute ago", then "just now". Only that line and the dot changed on the screen |
| 3. Largest text with VoiceOver on "From" | Pass | Not needed | "From" stayed in the same place, clear of the "Route" heading, through both changes |
| 4. Approximate location | Pass | Pass | Every pixel in the plain colours of the runs, lifts and route was the same as with location refused. The edge is dashed, and passes under the runs and lifts and over the route |
| 5. Accurate to 150 metres | Not needed | Pass | No dot. The circle was easy to see in six of the seven places tried |
| 6. Unnamed runs and lifts | Pass | Pass | The list and steps 1 and 7 have the expected words |
| 7. The dot | Pass | Pass | Above lift icons, names and, on Android, the Start marker. It turns grey after a minute |

**The weak spot in criterion 5.** At 46.0931, 7.2508, among several runs and beside a lift icon, the circle isn't seen at a glance. Its dashes look like loose pieces among the blue runs. It passed because the criterion names no place, and the circle was easy to see on open ground and on or beside runs elsewhere. The list also says that the location isn't accurate enough.

On the simulator, **Open Settings** opens the main page of Settings, not the app's own. Check this on a real iPhone.

Also tried on Android: a highlighted run inside the circle, which keeps its colours; "Nearest:" an unnamed run; a position far from any run, outside the map, and with location turned off and on again; and the largest text on a small screen while the position got old. All behaved as the spec says.

The whole Maestro flow wasn't run again. It passed on iPhone and in CI for pull request 49, with the same app files.
