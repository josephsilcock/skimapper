---
status: ready
release: first
---

# Declutter the main screen: a full map with a sheet

Someone glancing at their phone on a lift should see the map and the next few steps of their route at once, without scrolling past things they don't need.

The app was tried on an Android phone and found cluttered and hard to navigate. A review of the iPhone app found the main cause: one long page does every job, and nothing goes away when it stops being useful. With a 10-step route, only the first step is in view.

The map fills the screen. A **sheet**, a panel that slides up from the bottom, shows one thing at a time: planning a route, the route, or the run or lift that was selected.

**Prototype:** [`prototypes/declutter/option-1.html`](../../prototypes/declutter/option-1.html), which opens in a browser. [`index.html`](../../prototypes/declutter/index.html) beside it compares this with the current screen and two other options. The prototype shows the layout and flow. Don't copy its code. Where it differs from this file, follow this file. The prototype shows an old position as a solid grey dot, has no location button when the map fails, and leaves "Last updated just now" out of the note.

The prototype shows the whole design. This feature is the layout, and it comes first. The rest is in its own files:

| Feature | What it adds |
|---|---|
| [111](111-map-look-and-colours.md) | The map's look, the app's colours and peaks |
| [112](112-tap-to-show-on-map.md) | Tapping a step, run or lift |
| [113](113-steps-and-route-line.md) | Symbols on steps, and the route line |
| [114](114-planning-shortcuts.md) | The "Use" button, the start marker, names on zooming and the key |
| [115](115-mountain-shading.md) | Mountain shading |

The app must be usable after each one. Until those are built, the map, colours, steps and route line stay as they are now, inside the new layout.

## Design

### What is where

| Part | Where it goes |
|---|---|
| Map | Full screen, behind everything else |
| "Search runs and lifts" | At the top, over the map. With a route showing, the start and end take its place, and search joins the location button in one small control |
| Choosing a start, end and limit | The sheet, when there is no route |
| Route steps | The sheet, in place of planning |
| Selected run or lift | The sheet, until it is closed. Then the route or planning comes back |
| Full list of runs and lifts | In "Search runs and lifts", before anything is typed. Choosing a start or end keeps today's prompt, with "My location" offered for the start only |
| Key | Behind a **Key** button beside the credit |
| "Your location" section | A small note on the map |
| Data credit | In full, along the bottom edge of the uncovered map |

### Sheet behaviour

Only the steps of a route have three heights. Everything else (planning, no route, a message, a selected run or lift, the key, the limit) fits its content, up to just over half the screen, and then scrolls.

| Height | What it shows |
|---|---|
| Low | The number of steps, and the warning if there is one |
| Middle | About half the screen, less if the map would be left with too little room. At low and middle, at least 120 points (dp on Android) of map stay clear between the top bar and the credit |
| High | As many steps as fit, with a strip of map still in view. The search and location buttons hide |

- **A new route** opens at middle, with the whole route in the uncovered part of the map. A new limit or **Update route** keeps the height.
- **"Show my location"** centres the map and shows the note. The steps stay. From high, the sheet drops to middle.
- **Choosing from search with a route showing** puts the choice in the sheet and keeps the route on the map. **Close** brings the steps back at the same height and scroll position.
- **Changing a route:** tapping the start and end, or **Change route** on a message, opens planning in the sheet, headed "Change route". Closing it leaves the route as it was.
- **Changing the height:** drag the heading, or tap it to go from low to middle to high and back to low. Dragging the steps scrolls them. For VoiceOver and TalkBack the heading is one button that says its height and has actions to change it.
- **Back on Android** closes search, the key, the limit choices, a selected item or **Change route**. Otherwise it leaves the app with everything kept, as in feature [039](039-back-loses-route.md). It never clears a route.
- **In landscape** the sheet is a panel at the side, with one height.

### Messages

All keep today's words, except that the two sentences of the warning swap places. It becomes: "Check where you are before you set off. Your location may not be exact, and the ground in between may not be safe." The first is its main sentence.

- **About the user's location:** in the note on the map, only after a tap on "Show my location". On opening, once location is allowed, only the blue dot appears. The note has **Open Settings** where that is offered now, and a cross to close it. Whenever there is a position it says how old it is, as now, starting with "Last updated just now". Choosing a run, lift, start or end also closes it. At large text sizes, and on small phones, it is in the sheet. Large means over 1.3 times the normal size, and a small phone is about 320 by 569.
- **About a route that can't be shown:** in the sheet, in place of the steps. **Update route** is there only when no route was found or the end is too close, because in the other cases the app already tries again by itself. Messages about the user's location have **Open Settings** where the note would.
- **"My location" as the start, with no end yet:** nothing is shown until an end is chosen. Choosing it closes the note, as for any start. Tapping "Show my location" opens the note again.
- **On a route that was found:** "Starts on…", its distance and **Update route** come after the steps. When "You've moved" shows, **Update route** is beside that instead. What a screen reader announces for the new route includes the start and its distance.
- **An old position:** once it is over 60 seconds old, the dot becomes a hollow grey ring with a small grey dot in the middle. Colour then isn't the only sign, and it can't be taken for the rings that mark a route. The location button tells screen readers its age in today's words, such as "Last updated 2 minutes ago".
- **If the map can't be shown,** "Show my location" stays on the screen, so that the note can still be opened.
- **"You've moved":** above the warning, with **Update route**.

### Large text

Text over the map, including the credit, stops growing at 1.3 times. The words "From" and "To" leave the bar at the top, but screen readers still say them. The limit moves below the steps.

### Controls

Buttons are the normal size for each platform. Each can be touched over at least 44 points on iPhone and 48 dp on Android. They aren't made larger for gloves, because people take their gloves off to use a phone.

### What must stay true

- The warning on a route from "My location" comes first in the list, so it is in view without a tap when a route opens. It scrolls with the steps at every text size. At low height it shows under the heading, with only its main sentence at large text sizes.
- The other runs and lifts, and the route, are drawn on the map as they are now.
- The credit is always in view, in full, because the data licences need it.
- Difficulty is always given in words, never by colour alone.
- Everything works with VoiceOver and TalkBack, without dragging, and at the largest text size.
- Every message in features [004](004-plot-route.md), [005](005-difficulty-limits.md), [006](006-my-location.md) and [026](026-route-from-my-location.md) still has a place.
- No journey times or run lengths. The routing speeds are still placeholders.

## Effect on other features

| Feature | Effect |
|---|---|
| [002](002-resort-map.md) | The key moves behind a button |
| [003](003-search.md) | Search shows the full list before anything is typed, instead of only "Type the name of a run or lift." The "Selected" section becomes the sheet |
| [004](004-plot-route.md), [026](026-route-from-my-location.md) | The Route section becomes the sheet. **Clear route** becomes a cross beside the start and end. **Update route** goes from messages where the app already tries again by itself. The start and its distance move below the steps, so in 026's criterion 8 they are heard in the announcement, and the warning is first in the list. The warning's sentences swap places |
| [006](006-my-location.md) | The "Your location" section becomes a note on the map, and no longer appears by itself on later openings, or on choosing "My location" as the start. An old position is a ring with a dot in the middle, as well as grey, and the button gives its age to screen readers. The button stays when the map can't be shown |
| [033](033-screen-reader-after-clearing.md) | Closing a selected item still announces "Selection cleared." The screen reader goes to the steps' heading if a route comes back, otherwise to "Search runs and lifts". The cross that clears the route still announces "Route cleared." and goes to "From, Choose a start" in the sheet |
| [038](038-route-behind-button.md) | Its fixed margins no longer fit. The map has to fit a route into the part that the sheet and buttons leave uncovered |
| [039](039-back-loses-route.md) | Back still keeps the route. With a run or lift selected, Back now closes it instead of leaving the app |
| [040](040-keep-map-position.md) | Turning the phone still keeps the map's centre and zoom |
| [041](041-credit-at-large-text.md) | The credit moves onto the map. Its size limit still applies |
| [091](091-order-the-list.md) | Still needed, for the list in search. In Verbier 198 named runs share 93 names, because one run is often several lines, so sorting alone leaves repeats |
| [092](092-whole-resort-map-polish.md) | A taller map shows more ground to the north and south, so its plain strips may appear there too. Feature 114 leaves run and lift names off the opening map, which may settle its first point |
