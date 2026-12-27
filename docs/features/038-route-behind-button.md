---
status: qa-passed
release: first
fixes: "004"
---

# Keep the whole route clear of the location button

When a route is shown, no part of it should be hidden behind the "Show my location" button.

This also fixes [feature 026](026-route-from-my-location.md), which failed QA for the same reason.

**Severity: low.** The route and steps are right, and moving the map uncovers the hidden part. But when starting from "My location", the hidden part is the start, which is what a skier looks for first.

**Where:** Android and iPhone, in portrait at the normal text size. On a small iPhone the button hid much less.

**Steps, for feature 004's criterion 4**

1. Choose "Bottom of Médran 2" as the start and "Bottom of Mayentzet" as the end, with no limit.
2. Look at the bottom right of the map.

- **Expected:** the whole line is in view.
- **Actual:** the button covers the line where it leaves the top of Médran 2 and follows Mix.

**Steps, for feature 026's criterion 2**

1. Put the phone at 46.0931, 7.2508 and allow location.
2. Choose "My location" as the start and "Bottom of Mayentzet" as the end.

- **Expected:** all of the line is in view, starting beside the blue dot.
- **Actual:** the button partly covers the Start marker and the blue dot.

## Spec

### Problem

A skier who has just plotted a route looks at the map to see where it starts and which way it goes. The map fits the route with the same small margin on every side, and the "Show my location" button sits on top of the bottom right corner. A route that runs into that corner is partly hidden, and from "My location" the hidden part can be the start.

### Behaviour

When the map moves by itself to show a route, it leaves a wider margin at the left and right, so that the whole route is clear of the button. That covers the line, both markers, their "Start" and "End" labels and, when the start is "My location", the position the route was found from.

- **Margins for a route:** 84 at the left and right, and 32 at the top and bottom as now. These are points on iPhone and dp on Android. The button and its gap take up 60 of the 84 on Android and 56 on iPhone. The rest is room for half a marker's label.
- **When it applies:** every time the map moves to show a route. That is when one is found, found again after a new end, a new limit or **Update route**, or shown again after **Clear** removes a selected run or lift.
- **Everything else stays as it is.** The opening view and a selected run or lift keep a margin of 32 on every side. The closest zoom is still level 16. The button keeps its size, place, label and action.

A route that is wide for its height is drawn a little smaller than before. The map still has the same place at its centre.

| State | What happens |
|---|---|
| No route: none chosen, being found, not found, or cleared | The map moves, or stays, as in feature 004 |
| Route found while a run or lift is selected | The map stays on the selection, as now. **Clear** then shows the route with the wider margins |
| The user moves or zooms the map, or taps "Show my location" | The map goes where they asked, even if the route is then behind the button |
| Phone rotated while a route is shown | Both apps keep the centre and zoom. On Android this is since [feature 040](040-keep-map-position.md); before, it showed the route again |
| Map failed to load | No map and no button, as now |
| Offline, or a slow phone | No difference, because nothing here uses the network |

### Technical limits

- **Core.** Which margins to use is a rule for both apps, so the core gives the side margin with the area to show, in `MapFocus`. The apps only apply it.
- **Narrow change.** Don't reorganise the map code: feature 027 is changing the same files. No new library.
- **Diagnostics.** Debug builds get one more row, `diagnostic-route-behind-button`, reading "Route behind button: yes" or "Route behind button: no". It asks MapLibre whether the `route`, `route-ends` or `route-end-labels` layer is drawn in the square at the map's bottom right corner that holds the button and its gap (60 dp on Android, 56 points on iPhone). It uses the same check, once a second, that already finds which layers are drawn. With no route it says "no". Release builds don't have it.

### Acceptance criteria

Check each one on both apps in portrait at the normal text size, using the Verbier package with the network blocked.

1. "Bottom of Médran 2" to "Bottom of Mayentzet" with no limit still gives 8 steps. The whole line, both markers and both labels are in view, and none of them is behind the button.
2. At 46.0931, 7.2508 with location allowed, "My location" to "Bottom of Mayentzet" still gives 3 steps. The whole line, both markers and labels, and the blue dot are in view, and none of them is behind the button.
3. With the route in criterion 1, choosing Combe from search moves the map to Combe. **Clear** then brings back the same view of the route as in criterion 1.
4. The opening view, and the view of Combe chosen from search, have the same zoom and centre as before this change. **Clear route** returns to that opening view.
5. With the route in criterion 2, tapping "Show my location" still puts the blue dot in the middle of the map.
6. In landscape, choosing the ends in criterion 1 shows the whole route clear of the button.

### Tests

- **Core:** a found route, and one shown again after **Clear**, have the wider side margin. The opening view, a selection, and the view after **Clear route** don't. The existing test that the whole resort fits a small phone's map at the lowest zoom also passes with 84 at each side. The new diagnostics row has both its wordings tested.
- **Maestro:** `check-route.yaml` and `check-route-from-combe.yaml` each also expect "Route behind button: no", looked for after the route is known to be drawn. The existing checks still pass, including that the route has the same centre in portrait and landscape, with 0 network requests. Before relying on the new check, confirm on each app that it says "yes" for criterion 1 with the old margins, and record that in the pull request.
- **By hand:** that the labels and blue dot are clear, criterion 4's comparison with `main`, criterion 5 and criterion 6. Attach a screenshot of the routes in criteria 1 and 2 from each app to the pull request.

This changes the core and both apps, so `docs/development.md` requires the iPhone checks to pass on the commit to be merged.

### Non-functional needs

- **Accessibility.** Nothing changes for VoiceOver or TalkBack. The button stays at least 44 points on iPhone and 48 dp on Android.
- **Performance and cost.** No noticeable difference, and no cost.
- **Analytics.** No new events.
- **Privacy.** The new row says only yes or no. Nothing about the user's position is saved, logged or sent.

### Out of scope

- A selected run or lift behind the button.
- Keeping the route clear of the button after the user has moved the map.
- Fitting the route again when an iPhone is turned, which is in [feature 042](042-small-polish.md), and keeping the map's position on Android, which is [feature 040](040-keep-map-position.md).
- Moving, shrinking or hiding the button.
- The statuses of features 004 and 026. They are tested again after this merges.

### Assumptions

- **Both sides, not only the right.** A wider margin on the right alone would draw wide routes slightly larger, but would move the route off the map's centre by an amount that depends on the zoom. The same margin on both sides keeps the centre, so other behaviour and existing checks aren't affected. It is one number to change later.
- **84 is enough.** Markers reach 12 from their centre. The labels sit above or below their markers, and "Start", the wider one, should reach a little over 20 to each side. If a label still touches the button, make the margin a little larger and update this spec.
- **The lowest zoom still fits.** All of the Verbier package is about 133 points wide at zoom 11, and a map 320 points wide leaves 152 between the margins. Feature 027 brings larger resorts, and has to check its own lowest zoom.

## QA

Checked on 27 December 2026 from `main` at 7115803, using debug builds with the network blocked: the Android emulator (Android 17) and the iOS Simulator (iOS 27). No real phone was used.

**Result: passed.**

| Criterion | Android | iPhone | What was seen |
|---|---|---|---|
| 1. Médran 2 to Mayentzet | Pass | Pass | 8 steps. Line, markers and labels are clear of the button. Zoom 13.1 on Android and 13.04 on iPhone |
| 2. From "My location" | Pass | Pass | 3 steps. The Start label and blue dot are just left of the button, and clear of it |
| 3. Combe, then **Clear** | Pass | Pass | The same view of the route comes back |
| 4. Other views unchanged | Pass | Pass | Same zoom and centre as a build of a187a98, from before this change. Opening: 11.88 on Android and 11.8 on iPhone. Combe: 14.1 and 14.02. **Clear route** returns to the opening view |
| 5. "Show my location" | Pass | Pass | Zoom 15.0, with the dot in the middle |
| 6. Landscape | Pass | Pass | The whole route is clear, turned either way on Android and one way on iPhone |

Also tried: the largest text on both, in portrait and landscape. On Android, a small screen (320 dp wide), the longest lift, and very short and very wide routes. The route was clear of the button each time.
