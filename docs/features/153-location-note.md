---
status: idea
release: first
---

# Say where I am in a note on the map

Someone who asks where they are should get a short answer beside the blue dot, without losing the steps of their route.

This follows [feature 152](152-selected-item-in-the-sheet.md), and finishes the new layout. The approved design is in [feature 110](110-map-with-a-sheet.md#design), which lists [what each part builds](110-map-with-a-sheet.md#which-feature-builds-what). Follow it, and its "Controls" and "What must stay true".

## What this covers

- **A small note on the map** takes the place of the "Your location" section, with today's words, **Open Settings** where that is offered now, and a cross to close it. Whenever there is a position it says how old it is, starting with "Last updated just now".
- **It shows only after a tap on "Show my location".** On opening, once location is allowed, only the blue dot appears. Choosing a run, lift, start or end closes it.
- **"Show my location" keeps the steps** in the sheet. From high, the sheet drops to middle. At low it stays low.
- **At large text sizes and on small phones,** the note is in the sheet, under its heading. Large means over 1.3 times the normal size, and a small phone is about 320 by 569.
- **"My location" as the start, with no end yet:** nothing is shown until an end is chosen. Tapping "Show my location" opens the note again.
- **Route messages about the user's location** get **Open Settings** where the note would have it.
- **An old position:** once it is over 60 seconds old, the dot becomes a hollow grey ring with a small grey dot in the middle. The location button tells screen readers its age in today's words, such as "Last updated 2 minutes ago".
- **If the map can't be shown,** "Show my location" stays on the screen, so that the note can still be opened.

## To settle in the spec

- Whether a screen reader still announces the location after choosing "My location" with no end. Feature 026 does this today, but the design shows nothing then.
- The note covers part of the map, so decide whether moving the map allows for it. The user, the route and the credit mustn't be hidden by it.
- What the note does at high, at low when it belongs in the sheet, and in landscape.

## Effect on other features and tests

- It changes features [006](006-my-location.md) and [026](026-route-from-my-location.md), as [the design's table](110-map-with-a-sheet.md#effect-on-other-features) says.
- The ring changes `style.json`, which goes in every package. Automatic updates then wait for a publish by hand, as for [feature 092](092-whole-resort-map-polish.md#publishing). Only the maintainer starts that.
- The app tests `check-location` and `check-route-from-location` rely on the section appearing and changing by itself, so much of them needs rewriting.
