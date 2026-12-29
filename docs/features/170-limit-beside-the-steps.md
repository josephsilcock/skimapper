---
status: idea
release: first
---

# Show and change the limit beside the steps

Someone following a route should see how hard its runs may be, and be able to change that in two taps, without opening **Change route**.

This follows [feature 151](151-one-thing-in-the-sheet.md), which it was split from. It can be built before or after features [152](152-selected-item-in-the-sheet.md) and [153](153-location-note.md). The approved design is in [feature 110](110-map-with-a-sheet.md#design). Follow it, and its "Controls" and "What must stay true".

## What this covers

- **The limit is a small button in the steps' heading,** which says "Hardest runs" and the limit, such as "No limit". Dragging or tapping the rest of the heading still changes the sheet's height.
- **At large text sizes,** over 1.3 times the normal size, the button is below the steps instead.
- **Its choices open in the sheet,** headed "Hardest runs", with a cross, in place of today's menu. They fit their content, as planning does. The same choices open from Hardest runs in planning and **Change route**.
- **A new limit** finds the route again and keeps the sheet's height. Closing the choices any other way changes nothing, and brings back what was there, at the same height and scroll position. The map doesn't move.
- **The heading also counts the lifts, runs and walks,** as in [the prototype](../../prototypes/declutter/option-1.html), except at large text sizes.
- **Back on Android** closes the choices.

## To settle in the spec

- What the heading's button does at low, and while a route is being found.
- Where the choices lead back to when they were opened from **Change route**.
- Where the screen reader goes when the choices open and close, and after a new limit.

## Effect on other features and tests

- It changes features [005](005-difficulty-limits.md) and [110](110-map-with-a-sheet.md), whose heading has only the number of steps.
- The app tests that choose or read the limit need changing: `open-limits`, `choose-limit`, `check-limit-choice` and `check-limit-choices`. The iPhone's menu doesn't pass on identifiers, but choices in the sheet can.
