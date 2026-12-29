---
status: qa-failed
release: first
fixes: "110"
---

# Fix TalkBack and reopening in the sheet on Android

QA of [feature 110](110-map-with-a-sheet.md) found three faults in the Android app. The iPhone app wasn't seen to have 1 or 3. For 2, it wasn't checked.

Seen on 28 December 2026 on `main` at 11da8e9, on the Android emulator (Android 17, 411 by 914 dp).

## 1. At low, TalkBack reads the warning before the map, not after the heading

**Severity: medium.** This is a safety warning. A TalkBack user who makes the sheet low is on its heading, and swiping on from there reaches nothing. The warning can still be found by touching it, or by going on from the search control.

**Steps**

1. Open the trial at 46.0931, 7.2508. Choose "My location" as the start and "Mayentzet" as the end.
2. Turn TalkBack on. Double-tap the heading until it says "low height".
3. Swipe right from the heading. Then swipe right from "Search runs and lifts" until the heading is reached.

- **Expected:** search, the map, "Show my location", the credit, the heading, then the warning.
- **Actual:** search, **the warning**, the map, "Show my location", the credit, then the heading, which is last. After moving to 46.0936, 7.2336, "You've moved." and **Update route** are also read before the map.

At middle the order is right. Turn off TalkBack's "Display speech output" for this check, because its panel covers the warning.

On iPhone the elements are in the right order at low.

## 2. **Clear route** can leave TalkBack on a lift

**Severity: low.** "Route cleared." is still heard, but the user is then somewhere unrelated. [Feature 033](033-screen-reader-after-clearing.md) was built to stop this.

**Steps**

1. With the same route and TalkBack off, scroll the list at middle until **Clear route** is the first thing below the heading.
2. Turn TalkBack on, touch **Clear route** and double-tap.

- **Expected:** "Route cleared.", then "From, Choose a start", with all of the From button in view.
- **Actual:** "Route cleared.", then "Châble - Verbier, Lift". The top of the From button is cut off. It stays like this.

This happened 4 times out of 4. With **Clear route** further down the list, TalkBack goes to From, but in 3 of 4 tries the button's top edge was slightly cut off.

It wasn't compared with the version before feature 110.

## 3. After Android closes the app in the background, it opens with planning out of view

**Severity: low.** It takes one swipe to put right. But it is likely on a ski day, because Android often closes apps to free memory, and the screen then says "Plan a route" above a list of lifts.

**Steps**

1. Open the app from its icon and choose a route. The list scrolls to the steps.
2. Press Home, then run `adb shell am kill io.github.josephsilcock.skimapper`.
3. Open the app from its icon or from recent apps.

- **Expected:** the sheet at middle with the list at its top, as 110's table says for "The app opens". Losing the route is by design, as in [feature 039](039-back-loses-route.md).
- **Actual:** the sheet is at middle and says "Plan a route", but the list is still scrolled. The key and the lifts are in view, and From, To and Hardest runs are above them.

The version before feature 110 (82cc457) opened with From and To in view after the same steps, because a new route didn't scroll the list so far.

## Spec

### Problem

The first two faults affect skiers who use TalkBack on Android. At low height they can miss the warning that the ground between them and the route may not be safe, because it isn't where they look for it. After **Clear route** they can end up on a lift that they never asked for.

The third affects anyone on Android. After the app has been closed in the background, they open it to plan a route and see a list of lifts instead.

### Behaviour

**1. TalkBack's order.** At every height, and in landscape, swiping right goes through these in order, and swiping left goes back through the same ones:

| | Portrait | Landscape |
|---|---|---|
| 1 | Search | Search |
| 2 | The map | The map |
| 3 | "Show my location", except at high | "Show my location" |
| 4 | The credit | The credit |
| 5 | The sheet's heading | The heading |
| 6 | At low, what is under the heading. At middle and high, the list | The list |

What is under the heading at low keeps the order it has on the screen: "You've moved." and **Update route** if they apply, then the warning. With text over 1.3 times the normal size, the warning is first. Nothing that the sheet covers can be reached.

**2. After Clear route.** Wherever the list was scrolled, and at middle, high or in landscape:

- "Route cleared." is announced once.
- The list scrolls until the whole From button is in view, including its top edge. If the button is taller than the list, its top is in view. This happens with TalkBack off too. If the whole button is already in view, the list doesn't have to move.
- TalkBack goes to "From, Choose a start" within two seconds and stays there.

**3. Opening the app after Android has closed it.** The app opens as it does the first time: "Plan a route" at middle, the list at its top, no route, and the limit kept. How Android closed it makes no difference. It can end the whole app to free memory, or close only its screen, which "Don't keep activities" in Android's developer options does.

Whenever the route is kept, the height and the place in the list are kept too, as now:

| What happens | Route, height and place in the list |
|---|---|
| Leaving with Home, Back or recent apps, and coming back while the app is still running | Kept |
| Turning the phone | Kept |
| Android restarts the screen with the app open, such as for a new text size | Kept. The same row is at the top, but its exact position may differ, because rows change size |
| Android closes the app or its screen in the background | All start again |

**Other states.** Nothing here uses the network or the map, so being offline, a slow phone and "Couldn't load the map." make no difference. While the resort loads, "Loading" shows as now. If **Clear route** is tapped while a route is being found, 2 applies and the result is never announced.

### Before changing anything

Reproduce each fault on `main`, on the Android emulator, with the steps above. Record in the pull request what was seen, and for fault 2 also:

- whether the version before feature 110 (82cc457) does it. The list was a different size there, so scroll until **Clear route** is the first thing in view in the list
- whether the iPhone app does it, with VoiceOver as far as the simulator allows, and at least whether the whole From button comes into view

If iPhone has fault 2, fix it there in this feature. If something can't be checked on the simulator, say so. If a fault can't be reproduced, record what was tried and don't change code for it.

### Technical limits

- **Likely causes,** from reading the code. Confirm each one before relying on it:
  1. In `SheetView.kt`, what shows at low is inside a scrolling column. The place in the reading order is set on the content, not on the column. A scrolling container is probably a group of its own for TalkBack, so its place counts as 0, the same as search.
  2. In `ResortScreenView.kt`, `ClearingAnnouncement` may look at the list before it has been laid out without the route. It then finds the route's ends still partly in view and doesn't scroll to them. The next frame has a shorter section, which can be out of view.
     - **This turned out to be wrong,** because the list is already laid out by then. TalkBack ignores a move to a control that it hasn't yet been told is on the screen, and it takes the app's scroll for the user's.
     - So with TalkBack on, the app scrolls at once, waits 500 ms, scrolls again and then moves TalkBack. Waiting for the layout instead doesn't fix it. If the user scrolls the list in that half second, it goes back to From. With TalkBack off there is no wait.
  3. Android saves the place in the list (`rememberLazyListState`) and brings it back after the app is closed. The route is only in `ResortViewModel`, which is lost.
- **For 3, the place in the list has to last exactly as long as the route.** Keeping it in `ResortViewModel` does that. Don't start to save the route, the height or the user's location.
- Don't wait for a fixed time to fix 2 if the layout itself can be waited for.
- Logic that both apps need goes in the core. None is expected.
- No new library, visible words, identifiers, sizes or colours.

### Acceptance criteria

Use the trial with the network blocked. Criteria 1 to 6 are for Android. For 1 to 4, TalkBack is really running, with touches that go through it, and its captions or focus outline are read. A list of elements from the accessibility tree isn't enough.

1. **Low, before moving.** With the route from "My location" at 46.0931, 7.2508 to "Bottom of Mayentzet", swiping right from search reaches the map, "Show my location", the credit, "3 steps, low height", then the whole warning. Swiping left goes back through the same ones. Nothing else in the app is reached.
2. **Low, after moving** to 46.0936, 7.2336. After the heading come "You've moved.", **Update route**, then the warning. With text over 1.3 times the normal size, the warning comes before the other two.
3. **Middle, high and landscape,** before and after moving. The order is as in the table under Behaviour, as it was before this feature, and nothing behind the sheet is reached.
4. **Clear route with TalkBack.** With **Clear route** as the first thing below the heading at middle, activating it gives "Route cleared.", then "From, Choose a start", with the whole button in view. The same is true with **Clear route** further down the list, at high, and in landscape. Do the first one four times, because the fault doesn't always look the same.
5. **Clear route with TalkBack off.** From the same places, the whole From button is in view afterwards. No keyboard opens and nothing stays highlighted.
6. **Opening again.** After a route, Home and `adb -s <emulator> shell am kill io.github.josephsilcock.skimapper`, opening the app from its icon shows "Plan a route" at middle, with From, To and Hardest runs in view. It does the same from recent apps, and when **Clear route** or a run far down the list was in view before.
7. **Leaving normally.** With a route at each height, and the list scrolled part of the way through the steps where there is one, Home and Back followed by opening the app again keep the route, the height and the place in the list. So does turning the phone and back. After a new text size is chosen in Android's settings, the same row is at the top.
8. **iPhone.** After **Clear route** from the places in criterion 4, the whole From button is in view, and VoiceOver goes to it as far as the simulator can show. The order at low is still right.

### Tests

| Fault | Automatic test |
|---|---|
| 1 | None. Maestro can't swipe through TalkBack's order, and a Compose test would need a new library. Give the steps and what was heard or shown in the pull request |
| 2 | In `maestro/`, for both apps: at middle, with **Clear route** as the first thing below the heading, tap it and check that the whole From button is in view. A new route leaves the list just below **Clear route**, so a short, slow drag down brings it into view. Being "visible" isn't enough, because a button that is partly cut off counts. Tap near its top edge, as `check-route-ends.yaml` does. TalkBack going there is checked by hand |
| 3 | In `maestro/routes.yaml`, for Android only: with a route, press Home, run `killApp`, then `launchApp` with `stopApp: false` and the same arguments and permissions as the other launches. Check "Plan a route, middle height", and that `route-start`, `route-end` and the limit are in view. On Android, Maestro's [`killApp`](https://docs.maestro.dev/reference/commands-available/killapp) does the same as `am kill` |

- **Proof.** Run the new checks without the fixes, and record that they fail. If the check for 2 passes without the fix, because the fault needs TalkBack, keep it, and say so in the pull request.
- **Leaving normally.** The Back check in `routes.yaml` already covers the route. Add that the first step is still in view and From isn't, so that a fix for 3 can't lose the place in the list.
- **Core.** Tests only if the core changes.
- **Whole flow.** `maestro/` changes, so the iPhone checks in `docs/development.md` have to pass on the commit to be merged, as well as the whole flow on Android. The new checks should add under a minute to each.
- **Afterwards,** put TalkBack, its speech output setting, the text size, the location and the orientation back to normal.

### Non-functional needs

- **Accessibility.** This is most of the feature. The largest text size is in criterion 2, and must still work for **Clear route**.
- **Performance.** Clearing and opening are as fast as now.
- **Privacy.** Nothing new is stored, logged or sent. The route and location stay in memory only.
- **Analytics and cost.** No events, because analytics arrives with feature [009](009-analytics-and-errors.md). No cost.

### Documents to update

None are expected. If `development.md` needs a note on closing the app in a test, add one line under "Parts of the app test".

### Out of scope

- Everything under "Passed, but awkward" in [feature 110](110-map-with-a-sheet.md)'s QA, including that "Your location" is first in the list when location is allowed. Mention any side effect on these in the pull request.
- Keeping the route after Android has closed the app.
- How the screen looks, and the order at middle and high, which is right.
- Where TalkBack goes after anything other than **Clear route**.

### Assumptions

- **One pull request.** The three faults are small and all in the Android sheet and list, so splitting them would only repeat the long app tests.
- **Starting again is right for 3,** instead of bringing the route back. That is by design in [feature 039](039-back-loses-route.md), and an old route from "My location" could start from the wrong place.
- **Closing only the screen counts as closing the app,** because the route is lost then too.
- **The From button's top edge is part of fault 2,** because QA saw it cut off in most tries, even when TalkBack went to the right place.
- **Emulator and simulator checks are enough** to merge. Listening on real phones should follow, but doesn't hold this up.

## QA

Checked on 29 December 2026 from `main` at 795e082, using debug builds of the trial with the network blocked. On the Android emulator (Android 17, 411 by 914) and an iPhone simulator (iOS 27, 402 by 874). No real phone was used, and nothing was checked by listening. TalkBack and VoiceOver were running, with touches that go through them, and their focus outline and captions were read.

**Result: one failure, at the largest text size only.** In landscape with TalkBack on, **Clear route** left the top of the From button cut off in 2 of 4 tries. [Feature 166](166-from-cut-off-at-large-text.md) has the steps. The three faults this feature was for are fixed at the normal text size, and criteria 1 to 8 pass there. The failure is against "Behaviour" and "Non-functional needs", which ask for the whole button in landscape and at the largest text size.

| Criterion | Result | What was seen |
|---|---|---|
| 1. Low, before moving | Pass | Search, the map, "Show my location", the credit, "3 steps, low height", the whole warning. The same ones going back |
| 2. Low, after moving | Pass | The heading, "You've moved.", **Update route**, then the warning. At 1.5 and 2 times the normal text size, the warning is straight after the heading |
| 3. Middle, high and landscape | Pass | The order in the table, before and after moving, both ways. Nothing behind the sheet was reached |
| 4. **Clear route** with TalkBack | Pass at the normal text size | "Route cleared.", then "From, Choose a start", within about 1.5 seconds. The whole button was in view and TalkBack stayed on it. 4 of 4 times with **Clear route** first at middle, and 3 of 3 each further down, at high and in landscape. The captions were read in all of the first four, and once in each other place |
| 5. **Clear route** with TalkBack off | Pass | The whole button was in view from all four places. No keyboard opened, and nothing looked highlighted |
| 6. Opening again | Pass | After `am kill`: from the icon and from recent apps, and with **Clear route** or the end of the list in view before. With "Don't keep activities": from the icon and from recent apps. Each time "Plan a route" at middle, with From, To and Hardest runs in view. A limit of Red (intermediate) was kept |
| 7. Leaving normally | Pass | Home, Back, and turning the phone and back kept the route, the height and the exact place, at all three heights. At 1.3 and 2 times the text size, the same row was at the top |
| 8. iPhone | Pass, as far as the simulator can show | The whole From button was in view from all four places. With VoiceOver on, it went to From at middle, further down and at high. The captions "Route cleared." and then "From, Choose a start" were read for the last two. Swiping at low gave the right order, both ways |

**Also tried, and passed**

- The largest text size: **Clear route** at middle with TalkBack on (3 times) and off, in landscape with TalkBack off, and at middle on iPhone. In landscape with TalkBack on, 1.3 and 1.5 times the normal size, once each.
- An Android screen of 320 by 569, at the normal and the largest text size, with TalkBack off.
- **Clear route** straight after **Update route**, before the new route could be shown. No route came back.
- Scrolling 0.1 and 0.4 seconds after **Clear route**, with TalkBack off. The list stayed where it was scrolled to.
- A second route after clearing. It opened with its first steps in view, and clearing it worked too, with TalkBack on.
- Turning the phone while the route was being cleared, with TalkBack on and off.

**Not tested**

- **Clear route** with VoiceOver in landscape. The simulator didn't pass on a double tap there. With VoiceOver off it works.
- How VoiceOver sounds, and its real gestures. The simulator shows only its captions and outline, so this needs a real iPhone.
- The whole app test wasn't run again. CI and the builder ran it on this change.

**Passed, but awkward**

1. For less than half a second after **Clear route**, TalkBack's outline is on a lift or an entry in the key before it goes to From. No caption for it was seen.
2. Debug builds have 16 tiny diagnostics after the map, which TalkBack and VoiceOver both stop at. On iPhone they come after the warning. Release builds don't have them.
