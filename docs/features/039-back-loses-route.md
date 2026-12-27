---
status: qa-passed
release: first
---

# Keep the route after going Back out of the Android app

On Android, leaving the app with Back should keep the chosen start, end and route, as leaving with Home does.

Found while testing [feature 004](004-plot-route.md). It isn't one of that feature's criteria.

**Severity: medium.** A skier has to choose the route again, perhaps with gloves on and in the cold. It is easy to do by accident, because dragging the map from the left edge of the screen counts as Back.

**Where:** Android only. iPhone has no Back.

**Steps**

1. Choose "Bottom of Médran 2" as the start and "Bottom of Mayentzet" as the end.
2. Press Back, or drag inwards from the left edge of the map.
3. Open SkiMapper again from the home screen.

- **Expected:** the route is still there, as it is after pressing Home.
- **Actual:** the section says "Choose a start" and "Choose an end". Android still had the app running, but its screen had been closed.

The limit is kept, because it is stored. Losing the route after the app itself is closed is by design.

## Spec

### Problem

A skier on Android plots a route, puts the phone away and takes it out again on the next lift. If they left with Back, or dragged in from the edge of the map by accident, the route is gone. Android closes the app's screen on Back, and the route is kept only as long as that screen. Home leaves the screen alone.

Seen again while writing this, on Android 17 with the app opened as its icon opens it: Back and the edge drag both close the screen, and Home doesn't.

### Behaviour

On the app's main screen, Back does what Home does: the app goes to the background with its screen still open. Opening it again shows it as it was. That includes the start, end, steps and line, a run or lift chosen from search, where the map was, and how far the list was scrolled.

Dragging in from the left or right edge is the same as Back, so it is fixed too.

| State | What Back does |
|---|---|
| Keyboard, search or the limit choices are open | Closes that first, as now. The next Back leaves the app |
| No route, or only one end chosen | Leaves the app, and what was chosen is kept |
| A route is being found | Leaves the app. The route is there on return |
| The start is "My location" | Leaves the app and stops using the location, as Home does. On return the route is still there, and the position updates again |
| Loading, or a message such as "Couldn't load this resort." | Leaves the app. On return it is still loading, has loaded, or shows the same message with **Try again** |
| Offline, or a slow phone | No difference, because nothing here uses the network |
| The app itself is closed: swiped away from recent apps, force stopped, or ended by Android to free memory | The route is lost and the limit is kept, as now. This is by design |

iPhone has no Back, and doesn't change.

### Technical limits

- **One small change, in `MainActivity.kt`.** Add a `BackHandler` that calls `moveTaskToBack(true)`. Put it before `ResortScreenView`, so that the one in `SearchView.kt` still comes first when search is open.
- **Nothing is stored.** Don't save the route or location to the phone, and don't change `ResortViewModel`, the map code or the core. Feature 027 is changing some of the same files.
- No new library. `BackHandler` is in one that the app already uses.

### Acceptance criteria

Check these on Android in portrait, using the Verbier package with the network blocked. "Open the app again" means tapping its icon on the home screen.

1. Choose "Bottom of Médran 2" to "Bottom of Mayentzet" with no limit. Press Back, and the home screen appears. Open the app again: both ends, "8 steps", and the line and markers on the map are still there.
2. The same is true after dragging inwards from the left edge of the map instead of pressing Back.
3. With that route, choose Combe from search, then move the map. After Back and opening the app again, Combe is still selected, and the map has the same zoom and centre.
4. With search open and its keyboard hidden, Back closes search and stays in the app. With the limit choices open, Back closes them and stays in the app.
5. With location allowed at 46.0931, 7.2508, choose "My location" to "Bottom of Mayentzet". After Back, Android's location indicator goes away. Open the app again: the route still has 3 steps, and the blue dot is on the map.
6. With `breakPackage` set to `unreadable`, Back leaves the app. Opening it again shows "Couldn't load this resort." and **Try again**.
7. With the route in criterion 1 and a limit of Red (intermediate), swipe the app away from recent apps and open it again. The route is gone and the limit is still Red (intermediate).

### Tests

- **Maestro:** in `maestro/routes.yaml`, straight after the first "8 steps" check, add these steps for Android only: `back`, check that `route-status` isn't visible, `launchApp` with `stopApp: false`, then wait for `route-status` to say "8 steps". Keep `permissions: { all: deny }` and `blockNetwork: "true"` on that launch. It needs no new route or restart, and should add only a few seconds.
- **Proof that it finds the bug:** a trial of these steps on a build without the fix failed after Back, and passed when Home was used instead. Repeat the Back part in `routes.yaml` without the fix, and record the failure in the pull request.
- **By hand:** criteria 2, 3, 5, 6 and 7. The existing flow already covers criterion 4.
- **Core:** no test, because the core doesn't change.
- **iPhone:** the app doesn't change, but `maestro/` is shared by both apps, and CI's list of paths counts it as an iPhone change. So the iPhone checks in `docs/development.md` have to pass on the commit to be merged.

### Non-functional needs

- **Accessibility.** TalkBack's own Back gesture works the same way. Opening the app again doesn't repeat an old announcement, as with Home.
- **Performance and cost.** Opening the app again is quicker, because the resort and map are still loaded. The app stays in memory until Android needs the space, as with Home. No cost.
- **Privacy.** The location stays in memory only, and isn't used while the app is in the background.
- **Analytics.** No new events.

### Out of scope

- Keeping the route after the app itself is closed.
- Stopping a drag from the edge of the map from counting as Back.
- Asking "Are you sure?" before leaving.
- Keeping the map's position when the phone is rotated, which is [feature 040](040-keep-map-position.md).

### Assumptions

- **Back works like Home on every screen,** not only when there is a route. One rule is simpler, and the map's position is worth keeping too.
- **The preview of the home screen is lost.** Recent Android versions show the home screen behind the app during a slow edge drag. An app that handles Back itself doesn't get that. Android 16 and later have a built-in way to keep it (`SystemOnBackInvokedCallbacks`), but older versions would still need this one. It can be added later.
- **Android 8 to 16 should behave the same,** because `moveTaskToBack` is in all of them. Only Android 17 has to be checked, as that is what CI and the shared emulator run.

## QA

Checked on 27 December 2026 from `main` at 7115803, using debug builds with the network blocked: the Android emulator (Android 17). No real phone was used.

**Result: passed.** iPhone has no Back, so it wasn't tested.

| Criterion | Android | What was seen |
|---|---|---|
| 1. Back, then open again | Pass | Both ends, 8 steps, line and markers are still there |
| 2. Dragging from the edge | Pass | The same from the left and right edges |
| 3. Combe selected and the map moved | Pass | Combe is still selected, with the same zoom and centre |
| 4. Search or limits open | Pass | Back closes them and stays in the app |
| 5. From "My location" | Pass | Android's location indicator goes away, and comes back on opening the app. The 3 steps and blue dot are there. The emulator has this indicator switched off, so it was switched on for the check |
| 6. `unreadable` | Pass | The message and **Try again** are there on return |
| 7. Swiped away | Pass | The route is gone, and the limit is still Red (intermediate) |

Also tried: Back while a route was being found (it was there on return), and 3 minutes away with Android asked to free memory (the route was kept).
