---
status: ready
release: first
---

# Tap a step, run or lift to show it on the map

Tapping a route step, a run or a lift does nothing today, though people expect it to show where that is. It should.

**Prototype:** [`prototypes/declutter/option-1.html`](../../prototypes/declutter/option-1.html), which opens in a browser. Don't copy its code. It needs feature [152](152-selected-item-in-the-sheet.md) first. It can be built before or after feature [113](113-steps-and-route-line.md). Whichever comes second makes a row of joined walks one button, which marks the row, highlights all its walks and fits them all in view. The prototype shows only the first.

## Design

- **Tapping a step** marks its row and moves the map to it. From high, the sheet drops to middle. Tapping it again shows the whole route.
- **Tapping a run or lift on the map** selects it, as choosing it in search does.
- **On the map,** the step, run or lift has a turquoise band, `#7df0e6`, with a wider dark edge, `#12304f`, showing on both sides. Turquoise alone hardly shows on snow or forest. The dark edge is darker than the prototype's. This replaces the yellow band in feature [003](003-search.md). A tapped step's row is the same turquoise, with words in `#0b2740`. The band is drawn under the line, which keeps its own colour.
- **Closing a selected run or lift** goes back to the route or planning, as in feature 110.
- With VoiceOver and TalkBack, each step is a button that says whether it is chosen. Tapping the map isn't the only way to select anything, because search has every run and lift.
