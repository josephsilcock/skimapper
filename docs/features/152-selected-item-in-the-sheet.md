---
status: idea
release: first
---

# Show a selected run or lift by itself in the sheet

Someone who looks up a lift while following a route should see that lift, and then get back to the step they were on.

This follows [feature 151](151-one-thing-in-the-sheet.md). The approved design is in [feature 110](110-map-with-a-sheet.md#design), which lists [what each part builds](110-map-with-a-sheet.md#which-feature-builds-what). Follow it, and its "Controls" and "What must stay true". Feature [112](112-tap-to-show-on-map.md) needs this one.

## What this covers

- **A selected run or lift takes the place of the steps or planning** in the sheet, with its name, kind and difficulty, and a cross labelled **Close**. The sheet fits it.
- **With a route showing,** the start and end stay at the top, and the route stays on the map. **Close** brings the steps back at the same height and scroll position, and the map returns to the route as it does now.
- **Without a route,** **Close** brings back planning, and the map returns to the opening view as it does now.
- **Back on Android** closes the selected item instead of leaving the app.
- **Screen readers:** closing still announces "Selection cleared." The screen reader goes to the steps' heading if a route comes back, otherwise to "Search runs and lifts".
- The "Selected" section and its **Clear** button go.

If there is a message about a route instead of steps, **Close** brings that back.

"Your location" stays in the sheet as in feature 110 until feature 153.

## To settle in the spec

- "You've moved" and the warning are part of the route, so they are out of view while an item is selected. Decide whether that is safe enough, or whether "You've moved" should show there too.

## Effect on other features and tests

- It changes features [003](003-search.md), [033](033-screen-reader-after-clearing.md) and [039](039-back-loses-route.md), as [the design's table](110-map-with-a-sheet.md#effect-on-other-features) says.
- The app tests that use `selected` and `clear` need changing: `opening`, `packaged-resort`, `check-search`, `check-limit`, `check-location` and `check-route-ends`.
