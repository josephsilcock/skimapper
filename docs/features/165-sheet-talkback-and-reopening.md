---
status: ready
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
