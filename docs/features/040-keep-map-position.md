---
status: qa-passed
release: first
---

# Keep the map's position when an Android phone is rotated

On Android, rotating the phone should leave the map where the user put it, as it does on iPhone.

Found while testing [feature 002](002-resort-map.md) and [feature 006](006-my-location.md). It isn't one of their criteria.

**Severity: medium.** Someone who has zoomed in on where they are loses their place when they turn the phone.

**Where:** Android only.

**Steps**

1. Allow location at 46.0931, 7.2508 and tap "Show my location". The map moves to zoom 15 on the blue dot. Moving the map by hand instead gives the same result.
2. Rotate the phone.

- **Expected:** the map stays centred on the same place at the same zoom. On iPhone it does.
- **Actual:** the map goes back to the view of the whole resort, at about zoom 11.9.

## Spec

### Problem

A skier on Android zooms in on where they are, then turns the phone to see more. The map jumps back to the whole resort, and they have to find their place again, perhaps with gloves on.

Android closes the app's screen and makes a new one each time the phone is rotated. The route, search and location are kept outside the screen, but the map isn't. A new map opens on what was last chosen: the whole resort, a run or lift, or a route.

### Behaviour

Rotating the phone leaves the map's centre and zoom as they were. The map only changes shape, so a wide, short map shows more to the sides and less above and below. This is what iPhone does.

| State | What rotating does |
|---|---|
| The map was moved or zoomed by hand, or by "Show my location" | Same centre and zoom |
| A route, or a run or lift from search, is shown and the map hasn't been moved since | Same centre and zoom. In landscape, its top and bottom may be out of view. Until now Android fitted it again |
| Something is chosen or cleared after rotating | The map moves to it as now, fitted to the map's new shape |
| "Show my location" is tapped after rotating | The map moves there as now |
| Search, its keyboard or the limit choices are open | They stay open, with the text typed so far |
| Loading, or a message such as "Couldn't load this resort." or "Couldn't load the map." | The same thing is shown, fitted to the new shape |
| Offline, or a slow phone | No difference, because nothing here uses the network |

### Technical limits

- **One small change, in `androidApp/src/main/AndroidManifest.xml`.** Give `MainActivity` `android:configChanges="screenSize|smallestScreenSize|orientation|screenLayout"`. Android then keeps the screen and its map when the size changes, and Compose lays it out again. These are the values that [Android's guide](https://developer.android.com/guide/topics/resources/runtime-changes) gives for this.
- **Leave the map code and the core alone.** Feature 027 is changing some of the same files. Nothing new is stored.
- **Two comments become out of date,** so correct only their wording: the one on `ResortViewModel`, and "The phone can be turned after something was cleared" in `ResortScreenView.kt`. The code they describe is still needed when Android restarts the screen for another reason, such as a new text size.
- **If the map doesn't keep its place with this change alone,** stop and report what happened, instead of adding a second fix.

### Acceptance criteria

Check these on Android, using the Verbier package with the network blocked. "Same view" means that diagnostics give the same zoom and centre as before.

1. With location allowed at 46.0931, 7.2508, tap "Show my location". The view is zoom 15.0 at 46.0931, 7.2508. It is the same view after rotating to landscape, and after rotating back.
2. Drag and zoom the map by hand, then rotate to landscape and back. It is the same view each time.
3. With the route from "Bottom of Médran 2" to "Bottom of Mayentzet" shown, move the map, then rotate. It is the same view, and both ends, "8 steps", and the line and markers are still there.
4. In landscape, choose Combe from search. The map moves to it. Rotate to portrait: it is the same view, and Combe is still selected. **Clear** then shows the route from criterion 3 fitted to the portrait map.
5. After rotating to landscape, the map fills its space with nothing stretched or blank, it can be dragged and zoomed, and the search button, location button, credit and list are clear of the camera cut-out and system bars. The same is true after rotating back.
6. With "med" typed in search, rotating keeps search open with the same text and results. With the limit choices open, rotating leaves every choice reachable, and choosing one works.
7. With TalkBack on, rotating after **Clear route** doesn't announce "Route cleared." again, and rotating with a route shown doesn't announce the route again.

### Tests

- **Maestro:** `maestro/steps/check-route-ends.yaml` already fits a route in landscape, rotates to portrait, and expects a different zoom from the one that portrait would choose. Only iPhone checks that, because Android fits the route again. Remove the `when: { platform: iOS }` condition so that both apps check it, and correct the comment above. This adds no steps.
- **Proof that it finds the bug:** run `maestro/routes.yaml` on Android with the changed check but without the fix, and record in the pull request that the zoom check fails. Then run the whole flow with the fix.
- **By hand:** all seven criteria, because Maestro covers only the zoom and centre of a route after rotating to portrait. Record the zoom and centre before and after for criteria 1 to 4, and attach a landscape screenshot for criterion 5.
- **Core:** no test, because the core doesn't change.
- **iPhone:** the app doesn't change, but `maestro/` is shared by both apps, and CI's list of paths counts it as an iPhone change. So the iPhone checks in `docs/development.md` have to pass on the commit to be merged.

### Non-functional needs

- **Performance.** Rotating is quicker, because the map isn't loaded again.
- **Accessibility.** Text and buttons are laid out for the new shape as now, including at the largest text size.
- **Privacy.** The map's position can be the user's own. It stays in memory only.
- **Analytics and cost.** No new events, and no cost.

### Out of scope

- Keeping the map's position when Android restarts the screen for another reason: a change of text size, display size, language, or light or dark theme. The map still goes back to what was last chosen. Phones that turn dark at sunset can do this while the app is open, so it may be worth a feature of its own.
- Keeping it after the app itself is closed.
- Fitting a route or run again when the phone is rotated.
- Any change to the iPhone app.

### Assumptions

- **iPhone's behaviour is the right one, even with a route shown.** This replaces the line in [feature 038](038-route-behind-button.md) that says Android shows the route again on rotation. The feature asks for the map to stay where the user put it, and one rule for every case is simpler than guessing whether they moved it.
- **Keeping the screen is better here than saving the position.** Android's guide warns against this setting as a quick way to avoid losing things, because other changes still restart the screen. Saving the position would cover those too, but it means changing the map code that feature 027 is working on. It can be added later without undoing this.
- **The map keeps its centre when its size changes.** MapLibre passes a new size on to the map that it already has, and iPhone already relies on that. This was read from the library's code and not tried in the app, so try it first.
- **Folding phones and split screen** get the same behaviour, because Android treats them as size changes too. They don't have to be checked.
- **Android 8 to 16 should behave the same,** because the setting is in all of them. Only Android 17 has to be checked, as that is what CI and the shared emulator run.

## QA

Checked on 27 December 2026 from `main` at 7115803, using debug builds with the network blocked: the Android emulator (Android 17). No real phone was used. TalkBack was checked by reading its log, not by listening.

**Result: passed.**

| Criterion | Android | What was seen |
|---|---|---|
| 1. "Show my location" | Pass | Zoom 15.0 at 46.0931, 7.2508 in portrait, landscape and portrait again |
| 2. Moved by hand | Pass | Zoom 14.1 at 46.092, 7.2354 throughout |
| 3. Route shown and map moved | Pass | Zoom 13.1 at 46.0902, 7.2378 throughout. Ends, 8 steps, line and markers are still there |
| 4. Combe chosen in landscape | Pass | Zoom 11.78 at 46.0952, 7.2474 in both, and still selected. **Clear** fits the route to portrait, at 13.1 |
| 5. Landscape layout | Pass | The map fills its space, and drags and zooms. Everything is clear of the bars and of an emulated cut-out, turned either way |
| 6. Search or limits open | Pass | Text, results and keyboard are kept. All five limits can be reached |
| 7. TalkBack | Pass | After **Clear route**, turning says only "Landscape" or "Portrait". With a route shown it says the same, if the item TalkBack is on stays in view. See below |

If TalkBack is on a step that goes out of view in landscape, it moves to the result line and reads it, such as "8 steps". The log shows this as TalkBack moving its place, not as the app announcing the route, so it isn't counted as a failure. But the user loses their place in the steps.

Also tried: turning while a route was being found, and 8 quick turns. The route and view were kept. On iPhone, turning still keeps the route, zoom and centre.
