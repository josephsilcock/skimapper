---
status: ready
release: first
---

# Show either planning or the route in the sheet

Once there is a route, someone should see where it starts and ends, and its steps, without the controls that they used to plan it.

This follows [feature 150](150-full-list-in-search.md). The approved design is in [feature 110](110-map-with-a-sheet.md#design), which lists [what each part builds](110-map-with-a-sheet.md#which-feature-builds-what). Follow it, and its "Controls" and "What must stay true". Features [113](113-steps-and-route-line.md) and [114](114-planning-shortcuts.md) need this one.

The limit's button beside the number of steps, its choices in the sheet, and the counts of lifts, runs and walks are in [feature 170](170-limit-beside-the-steps.md), which follows this one. Until then, the limit of a route is changed in **Change route**, with today's menu.

## What this covers

- **With no route,** the sheet has only planning: "Plan a route", From, To and Hardest runs. It fits its content.
- **With both ends chosen,** the start and end take the place of search at the top, with a cross that clears the route. Search joins the location button in one small control on the map, which hides at high.
- **The sheet then has only the steps,** at the three heights from feature 110. Everything else fits its content, up to just over half the screen, and then scrolls.
- **Changing a route:** tapping the start and end, or **Change route** on a message, opens planning in the sheet, headed "Change route", with a cross. Closing it leaves the route as it was, at the same height and scroll position.
- **Messages about a route that can't be shown** take the place of the steps, with **Change route**.
- **At large text sizes,** the words "From" and "To" leave the bar at the top.
- **Back on Android** closes **Change route**. It never clears a route.

"Selected" and "Your location" stay above planning, the steps or the message, until features [152](152-selected-item-in-the-sheet.md) and [153](153-location-note.md).

## Spec

Sizes are in points on iPhone and dp on Android.

### Problem

A skier with a route has its planning controls in the same list as its steps. A new route hides From, To and **Clear route** above the steps, with nothing to show that they are there. Scrolling up to them pushes the steps out of view.

### What the sheet shows

One of these at a time. "Selected" and then "Your location" come first in all but the last two, when there is something in them.

| Content | When | Heading | Height |
|---|---|---|---|
| **Planning** | Neither or only one end is chosen | "Plan a route" | Fits |
| **Steps** | A route is found, or being found | "8 steps" or "Finding a route…" | Low, middle and high |
| **Message** | Both ends are chosen, and there is no route to show | None | Fits |
| **Change route** | It was opened, and both ends are chosen | "Change route", with a cross | Fits |
| **Key** | It was opened, over any of the others | "Key", with a cross, as now | Fits, as now |

- **Fits** means as high as its content, up to 55% of the screen, and less if under 120 of the map would be uncovered. What doesn't fit scrolls. This is the key's present rule. The sheet grows and shrinks as the content does, such as when "Your location" appears.
- **Only the steps' heading** is a button, has a handle and can be dragged. The other headings are plain, and don't say a height.
- **The "Route" heading in the list goes.** If "Selected" or "Your location" is above, a line divides them from what follows.
- **In landscape,** the panel is the full height of the screen whatever it shows.

**Planning** has From, To and Hardest runs, as they look now. With exactly one end chosen, **Clear route** is below them, as now.

**The steps** are, in order: "You've moved…" with **Update route**, the warning, the steps, then "Starts on…", its distance and **Update route**. These, and what shows at low, stay as they are in [feature 110](110-map-with-a-sheet.md#the-list). While a first route is being found, the sheet is at middle, with nothing for the route below the heading.

**A message** has, in order:

1. Today's words, such as "No route found. Try another start or end."
2. "You've moved…" with **Update route**, when it shows now
3. The warning, with "The end is only about 10 metres away, in a straight line."
4. **Change route**, always
5. **Update route**, beside **Change route** if there is room and otherwise below it. It is there only if the start is "My location", the message is that no route was found or that the end is too close, and it isn't already in 2

The app finds the route again by itself after the other messages about the user's location, so **Update route** goes from those.

**Change route** has From, To and Hardest runs. It has no **Clear route**, because the bar has the cross.

### The bar at the top

With both ends chosen, the bar takes the place of "Search runs and lifts", in landscape too. It stays while a route is being found, with a message, at every height, and with **Change route** or the key open.

- **The start and end** are one button with two lines, such as "From Bottom of Médran 2" and "To Bottom of Mayentzet". An open dot marks the start, and a filled one the end. Each line is cut short with "…" if it doesn't fit, so that the bar never grows over the map. **Change route** has the full names.
- **A tap** opens **Change route**. Another closes it.
- **A cross** at the right clears the route.
- **Text** stops growing at 1.3 times the normal size. Over that, "From" and "To" aren't shown.

### Search and location on the map

- **With both ends chosen,** search is a magnifying glass above "Show my location", in one small control with a line between them. It is where the location button is now, and hides at high in portrait, as that does. It shows while **Change route** or the key is open, whatever height they were opened from.
- **Otherwise** search is at the top and the location button is by itself, as now.
- **If the map can't be loaded,** the control has only search, because there is no location button then. Feature 153 changes that.
- Each half can be touched over at least 44 by 44 on iPhone and 48 by 48 on Android. The whole control must fit in 120 of uncovered map without touching the bar or the credit.

### What happens

| What happens | What the sheet shows | Height and place in the list |
|---|---|---|
| The app opens | Planning | At its top |
| One end is chosen without the other | Planning | Scrolls to that end if it is out of view, as now |
| An end is chosen that completes a route, in planning or **Change route** | "Finding a route…", then the steps or a message | Middle, with what follows "Your location" at the top, as now. A message is brought into view |
| A route is found by itself after a message, or by **Update route** on one | The same | The same |
| A new limit in **Change route** | The same. **Change route** closes | If a route was showing, its height is kept, and its place as now. After a message, as in the row above |
| **Update route** with a route showing | "Finding a route…", then the steps or a message | The height and place are kept, as now |
| **Change route** is closed with its cross, the bar or Back | What was there before | The same height and place. The map doesn't move |
| The cross in the bar | Planning, with both ends empty | All of From is in view |
| A run or lift is chosen from search | "Selected", above what was there. **Change route** closes | Steps go to middle. The list is at its top |
| "Show my location" is tapped | "Your location", above what was there. **Change route** closes | The same |
| **Clear**, under "Selected" | What was there, without "Selected" | As now |
| The phone is turned, the app is left and opened again, or Android restarts its screen | The same, with **Change route** still open | Kept, as in [feature 165](165-sheet-talkback-and-reopening.md) |
| Android or the user closes the app | Planning | At its top, as now |

While **Change route** is open:

- Tapping From or To opens search over it. **Cancel** or Back returns to it.
- Choosing the limit that is already chosen changes nothing, and it stays open.
- The key opens over it, and closing the key returns to it. Tapping the bar while the key is open closes the key and shows **Change route**.
- If a route or a "no route" message arrives by itself, **Change route** closes, as the key does, so that a route's warning is never hidden when it opens. If search is open, it stays open.

**Back on Android** closes search, then the key, then **Change route**. Otherwise it leaves the app with everything kept.

### The map

- **Everything that moves the map aims at what is really uncovered.** Above planning or a message, that is more than now. So the resort opens a little larger or higher than today.
- **A move waits until the new content has been measured.** Otherwise "Show my location" could put the dot where "Your location" then covers it.
- **The map takes no notice of Change route,** as with the key. It goes by the height that the sheet will return to.
- Nothing else moves the map: not a change of content, the bar taking the place of search, or opening or closing **Change route**.
- "Route covered" counts the whole of the joined control.

### States

| State | What the user sees |
|---|---|
| Offline | No difference, and no message |
| Slow phone | "Finding a route…" in the heading. The bar, its cross, **Change route**, search and the key all work meanwhile |
| Map still loading | The sheet, the bar and search work straight away |
| "Couldn't load the map." | The same, with the message in the middle of the uncovered map's place, as now |
| Location refused, turned off, approximate, inaccurate, old or outside the map | Today's words, in the message, with **Change route**. **Open Settings** stays in "Your location" until feature 153 |
| Loading, "Couldn't load this resort." or "This resort has no runs or lifts." | As now, with no sheet or bar |

### Accessibility

**Order,** at every height and in landscape:

| | Neither or one end chosen | Both ends chosen |
|---|---|---|
| 1 | Search | The bar's start and end, then its cross |
| 2 | The map | The map |
| 3 | "Show my location" | Search, then "Show my location", except at high in portrait |
| 4 | The credit, then the Key button | The same |
| 5 | The sheet's heading | The heading, then its cross if it has one. A message has no heading |
| 6 | What is under it | The same |

- What the sheet covers can't be reached. With **Change route** or the key open, that includes what they replaced.
- **The bar** is read as "Change route. From Bottom of Médran 2, Lift, to Bottom of Mayentzet, Lift", with every word at any text size. While **Change route** is open it is "Close Change route. From…". Its cross is "Clear route", and the one in the sheet is "Close".
- **The magnifying glass** is read as "Search runs and lifts".

| What happens | Where the screen reader goes |
|---|---|
| **Change route** opens | The heading "Change route" |
| It closes with its cross, the bar or Back | The start and end in the bar |
| An end or a new limit is chosen, and a route is to be found | The sheet's heading, and to the message if that is the answer, as now after choosing an end. The result is announced as now |
| The cross in the bar | "Route cleared." is announced, then "From, Choose a start", with the whole button in view |
| **Clear**, under "Selected" | "Selection cleared." is announced. It goes to the steps' heading if the steps are showing, because search may be hidden. Otherwise to "Search runs and lifts" |
| Anything else | As now |

With less motion chosen in the phone's settings, the sheet changes without sliding.

### Technical limits

- **Core, with tests:** which content the sheet shows, its heading, whether it has heights, what opens and closes **Change route**, the height and list move after each row of "What happens", the buttons with a message, the bar's words, whether the small control shows and what is in it, and where the screen reader goes. The apps measure, draw and pass on what the user does.
- **Keep it in `SearchState`,** with the key's state. Don't store **Change route** or fitting as more heights. `ScreenLayout.keyHeight` already works out a height that fits.
- **A new `ScreenShape` makes the map fit its surroundings again,** and the shape has the height of the search control. The bar can be taller than search. So make sure that swapping them doesn't move the map by itself. The next move takes the new height.
- **`areasToKeepRouteOut` takes a square corner.** The joined control is twice as tall as it is wide.
- **Keep the steps' own list and its place** while **Change route** covers it, as the key does. Planning and messages are short, so they don't need a lazy list, which can't say how high its content is.
- **On Android,** TalkBack ignores a move to a control that it hasn't been told is on the screen, as feature 165 found.
- **Feature [166](166-from-cut-off-at-large-text.md):** the cross is outside the list, so the cause may be gone. Repeat its steps with the cross and record what happens in the pull request. It must be no worse. Don't add work to fix it.
- **Identifiers,** the same in both apps: `route-bar` for the start and end, `change-route` for the button on a message, and `change-route-close`. `clear-route` is the cross, or the button in planning, which are never there together. `search`, `my-location`, `sheet-heading` and `route-status` keep their names wherever they are.
- No new library, and no change to `style.json`, the resort file or the packages.

**Diagnostics:** the row for the screen's middle ends with the sheet's height. When the sheet fits its content, it says "fitted height" instead. With **Change route** or the key open, it is for what the sheet will return to.

### Acceptance criteria

Check each one on both apps with `resort` set to `trial` and the network blocked. "The route" is "Bottom of Médran 2" to "Bottom of Mayentzet" with no limit.

1. **Planning.** On opening, the sheet has only "Plan a route", From, To and Hardest runs, with no empty space below them apart from what the system covers. Every run and lift is above it. After choosing only an end, **Clear route** appears and empties it.
2. **A route.** The route gives "8 steps" at middle, with at least the first four steps in view on a phone about 400 by 870. From, To, Hardest runs and **Clear route** aren't in the sheet. The bar has both ends and the cross. Search is above the location button, and both go at high. The three heights work by tapping and dragging, without moving the map. "Route covered" says no.
3. **From "My location"** at 46.0931, 7.2508 to "Bottom of Mayentzet", the whole warning is in view at middle without a tap. At low it is under the heading. After moving to 46.0936, 7.2336, "You've moved…" and **Update route** are above the warning, and **Update route** gives 8 steps at the same height.
4. **Change route.** From low, middle and high, with the steps scrolled part of the way at middle, the bar opens "Change route". Its cross, the bar and Back each bring back the same height and place, and the map's zoom, centre and screen middle never change. Choosing another end there gives a new route at middle. A limit of Red (intermediate) there gives 7 steps at the height from before. The key and search opened from there return to it.
5. **Messages.** A limit of Blue (easy) on the route shows "No route without runs harder than Blue (easy). There is one if you choose Red (intermediate).", with **Change route** and no steps. Choosing Red (intermediate) there gives 7 steps at middle. **Update route** is there with "No route found…" or "The end is only…" from "My location". It isn't there with the same messages from another start, "The start and end are the same place.", or the messages about finding, refusing or being outside the map.
6. **Clearing.** The cross clears the route from each height, from a message, with **Change route** open, and while a route is being found. Each time the sheet shows planning with all of From in view, the map returns to the opening view, and no route appears later. Back never clears a route.
7. **Landscape, small phones and large text.** In landscape the bar is at the top of the panel, and a new route fits beside it. On a phone 320 by 569 at the largest text size, at least 120 of the map is uncovered with planning, a message, **Change route**, low and middle. The credit is in full, the small control covers neither it nor the bar, and every row and button can be reached and read. "From" and "To" aren't in the bar, but are still read out.
8. **VoiceOver and TalkBack.** The order is as in the table, by swiping both ways, for planning, each height, a message and **Change route**, and in landscape. Without dragging, someone can choose both ends, hear the result, change the end, hear the new result, and clear the route. The screen reader goes where the table says each time.

### Tests

- **Core:** every row of the two tables of what happens, from each height, with and without "Selected"; closing **Change route** over steps and over a message; the key and search over it; an answer that arrives while it is open, with and without search; which messages have **Update route**, and never twice; the bar's words; what the small control has, with and without a map; where the map aims for each content, including at 120; and the joined control's corner.
- **By hand:** criteria 4, 6, 7 and 8, and "Show my location" from planning at the largest text size, where the dot must stay in view. Attach screenshots from each app of planning, the steps, **Change route**, a message, large text and landscape, without a real location in them.
- **Screen readers:** use TalkBack really running, with touches that go through it. For VoiceOver, say what the simulator can't show, and leave that for a real iPhone. Check only what this feature changes. Put every phone setting back afterwards.

**App tests (`maestro/`)**

| Files | Change |
|---|---|
| New `steps/open-change-route.yaml` | Taps `route-bar` if both ends are chosen and "Change route" isn't open. Otherwise does nothing |
| New `steps/check-change-route.yaml` | Opens it from each height, and closes it with the cross, the bar and, on Android, Back. Checks the height, first step in view, zoom, centre and screen middle each time |
| `choose-end`, `pick-end`, `choose-my-location`, `open-limits` | Run `open-change-route` instead of raising the sheet and scrolling. With both ends chosen, look for the new end in `route-bar` |
| `choose-limit`, `check-limit-choices` | With a route, the limit's button goes once a new limit is chosen, so open **Change route** again to read it |
| `raise-sheet`, `set-sheet`, `scroll-down-to`, `flick-to-top` | Only for steps, because planning and messages have no heights. `flick-to-top` can't look for the "Route" heading or `route-start` any more |
| `check-opening`, `check-no-route-shown`, `packaged-resort`, `routes` | "Plan a route" has no height in it. A message has no `sheet-heading` and shows `route-status`. With a message, compare only the map's centre with the opening one, because the zoom can differ |
| `check-route-ends`, `check-limit`, `check-route-from-location` | Clear with the cross. The checks that scrolled until From was partly hidden go, because the list no longer has it. Add clearing from **Change route** and from a message. Check that `search` and `my-location` go at high |
| `check-route-from-location`, `update-route` | **Update route** with only the two messages. Its check after refusing now expects it not to be there |
| `check-location`, `copy-screen-middle` | "fitted height" when there is no route |

Prove that the new checks fail on a broken build. The whole flow has to pass on both apps on the commit to be merged, as `docs/development.md` says. It should take no longer than on `main`, because planning no longer has to be scrolled to. Record both times.

### Non-functional needs

- **Speed.** The steps still appear within half a second of choosing the second end. The sheet follows the finger with no visible lag. The opening limits in feature [002](002-resort-map.md) still apply.
- **Privacy and network.** Nothing new is stored, logged or sent. No requests and no new permission.
- **Analytics.** No events, because analytics arrives with feature [009](009-analytics-and-errors.md).
- **Cost.** None.

### Documents to update

- `docs/development.md`: "Parts of the app test", for scrolling, the heading and `route-status`; "Debug builds", for "fitted height"; and the steps for real phones, if they no longer match.
- [Feature 110](110-map-with-a-sheet.md#which-feature-builds-what)'s table, which gives this feature the limit and the counts that are now in 170.

### Effect on other features

As [the design's table](110-map-with-a-sheet.md#effect-on-other-features) says, for features [004](004-plot-route.md), [005](005-difficulty-limits.md), [026](026-route-from-my-location.md), [033](033-screen-reader-after-clearing.md) and [038](038-route-behind-button.md). In 005, a new limit no longer leaves the screen reader on the limit's button when there is a route, because that button goes.

### Out of scope

- The limit's button beside the number of steps, its choices in the sheet, and the counts in the heading (feature [170](170-limit-beside-the-steps.md)).
- Changes to "Selected" (152), or to "Your location" and **Open Settings** (153).
- Keeping "You've moved" and **Update route** in view while the steps are scrolled. That is a separate question for the maintainer.
- A button that chooses the suggested limit, or keeping the map on the ends when there is no route (feature [114](114-planning-shortcuts.md)).
- New colours, which are feature 185, and symbols on steps (feature [113](113-steps-and-route-line.md)).

### Assumptions

- **Split in two.** The bar, **Change route** and the messages can't be separated, because the bar takes over from the controls that leave the sheet. The limit's button can, because the limit still works from **Change route**.
- **Clear route stays below Hardest runs with one end chosen.** That is where it is today, and it is needed only then.
- **A message has no heading,** as in the prototype. "Plan a route" would be wrong there, and the message is the first thing to read.
- **A route that follows a message opens at middle,** even after a new limit. A message has no height to keep, and the warning must be in view.
- **A new limit closes Change route,** as a new end does, so that the result can be seen.
- **An empty middle sheet while a first route is found** lasts a moment on most phones. Shrinking to the heading and growing again would look worse.
- **Change route leaves out "Selected" and "Your location",** because it is open only briefly, and closing it brings them back.
- **The bar closes Change route too,** as the Key button closes the key. A button that does nothing would be confusing.
