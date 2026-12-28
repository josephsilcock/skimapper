---
status: idea
release: first
---

# Show either planning or the route in the sheet

Once there is a route, someone should see where it starts and ends, and its steps, without the controls that they used to plan it.

This follows [feature 150](150-full-list-in-search.md). The approved design is in [feature 110](110-map-with-a-sheet.md#design), which lists [what each part builds](110-map-with-a-sheet.md#which-feature-builds-what). Follow it, and its "Controls" and "What must stay true". Features [113](113-steps-and-route-line.md) and [114](114-planning-shortcuts.md) need this one.

## What this covers

- **With no route,** the sheet has only planning: "Plan a route", From, To and Hardest runs. It fits its content.
- **With both ends chosen,** the start and end take the place of search at the top, with a cross that clears the route. Search joins the location button in one small control on the map, which hides at high.
- **The sheet then has only the steps,** at the three heights from feature 110, and no taller than they need. Everything else fits its content, up to just over half the screen, and then scrolls.
- **Changing a route:** tapping the start and end, or **Change route** on a message, opens planning in the sheet, headed "Change route", with a cross. Closing it leaves the route as it was, at the same height and scroll position. Choosing a new start or end there finds the new route, which opens at middle.
- **The limit** is a small button in the steps' heading. At large text sizes it is below the steps instead. Its choices open in the sheet, headed "Hardest runs", in place of today's menu. A new limit keeps the height.
- **The heading** also counts the lifts, runs and walks, as in the prototype, except at large text sizes.
- **Messages about a route that can't be shown** take the place of the steps, with **Change route**. **Update route** is there only when no route was found or the end is too close, because otherwise the app already tries again by itself.
- **At large text sizes,** the words "From" and "To" leave the bar at the top. Screen readers still say them.
- **Back on Android** closes the limit choices and **Change route**. It never clears a route.
- **Screen readers:** the cross still announces "Route cleared." and goes to "From, Choose a start" in the sheet.

"Selected" and "Your location" stay above planning, the steps or the message, as in feature 110, until features 152 and 153. The warning must still be in view without a tap when a route opens.

## Effect on other features and tests

- It changes features [004](004-plot-route.md), [005](005-difficulty-limits.md), [026](026-route-from-my-location.md), [033](033-screen-reader-after-clearing.md) and [038](038-route-behind-button.md), as [the design's table](110-map-with-a-sheet.md#effect-on-other-features) says.
- With only one end chosen, there is no bar at the top, so **Clear route** needs a place in planning. Decide this in the spec.
- In the app tests, every step that chooses an end or a limit while a route is showing has to open **Change route** or the limit's button first: `choose-end`, `choose-limit`, `open-limits`, `check-limit-choice`, `check-limit-choices`, `update-route`, and the flows that clear a route.
