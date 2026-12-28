---
status: idea
release: first
---

# Put the full list in search, and the key behind a button

The sheet should be about planning and the route. Today someone who scrolls past the steps reaches a key and hundreds of runs and lifts.

This follows [feature 110](110-map-with-a-sheet.md), which puts today's list in a sheet. The approved design is in [feature 110](110-map-with-a-sheet.md#design), which lists [what each part builds](110-map-with-a-sheet.md#which-feature-builds-what). Follow it, and its "Controls" and "What must stay true".

## What this covers

- **"Search runs and lifts" shows the full list before anything is typed,** with its Lifts and Runs headings, instead of only "Type the name of a run or lift." Choosing any row selects it, including those with no name, which can't be found by typing. Typing gives today's results.
- **Choosing a start or end keeps today's prompt,** with "My location" offered for the start only.
- **A Key button beside the credit** opens the key in the sheet, with a cross to close it. The key fits its content, up to just over half the screen, and then scrolls. Closing it brings back what was there, at the same height and scroll position. The map doesn't move.
- **Back on Android** closes the key.
- **The Key, Lifts and Runs sections leave the sheet.** Selected, Your location and Route stay until features 151 to 153.
- The credit is also in full at the bottom of the search screen, as in the prototype. The keyboard may cover it.

## To settle in the spec

- Each row in the list is one piece of a run, but a search result joins pieces with the same name. Decide what choosing a row highlights. The simplest is the same as its search result, or the piece alone if it has no name.
- The diagnostics rows for people, which debug builds have at the end of the list, need a new place. After the key is the simplest.
- [Feature 091](091-order-the-list.md) sorts this list. It can be built before or after this.

## Effect on other features and tests

- It changes features [002](002-resort-map.md) and [003](003-search.md), as [the design's table](110-map-with-a-sheet.md#effect-on-other-features) says.
- The app tests that look for `key-…`, `lift-…` and `run-…` rows in the sheet need to open the key or search first: `opening`, `check-opening`, `check-route`, `check-limit`, `check-no-route-shown`, `check-location` and `check-search`.
