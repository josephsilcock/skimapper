---
status: qa-failed
release: first
---

# A full map, with the list in a sheet

Someone glancing at their phone on a lift should see the map and the next few steps of their route at once, without scrolling past things they don't need.

The app was tried on an Android phone and found cluttered and hard to navigate. A review of the iPhone app found the main cause: one long page does every job, and nothing goes away when it stops being useful. With a 10-step route, only the first step is in view.

This feature makes the map fill the screen and puts today's list in a **sheet**, a panel at the bottom that can be made taller or shorter. A new route opens with its first steps in view. Later features take things out of the list until the sheet shows one thing at a time.

**Prototype:** [`prototypes/declutter/option-1.html`](../../prototypes/declutter/option-1.html), which opens in a browser. [`index.html`](../../prototypes/declutter/index.html) beside it compares this with the current screen and two other options. The prototype shows the layout and flow of the finished design. Don't copy its code. Where it differs from this file, follow this file. The prototype shows an old position as a solid grey dot, has no location button when the map fails, and leaves "Last updated just now" out of the note.

## Which feature builds what

The [design](#design) below is the whole new layout, approved by the maintainer. It is too big for one pull request, so it is built in five parts, in this order. This file keeps the design for all of them. The app must be usable after each one, and keep everything it can do.

| Feature | Parts of the design |
|---|---|
| **110, this one** | **What is where:** the full map, search at the top, the credit. **Sheet behaviour:** the three heights, for the whole list; a new route; changing the height; landscape. **Messages:** the warning's new sentence order, a route that was found, "You've moved". **Large text:** search and the credit |
| [150](150-full-list-in-search.md) | **What is where:** the full list of runs and lifts in search, and the key behind its button. **Back:** the key |
| [151](151-one-thing-in-the-sheet.md) | **What is where:** the start and end in the bar at the top, search joined to the location button, planning or steps in the sheet. **Sheet behaviour:** three heights for steps only, everything else fitting its content, and **Change route**. **Messages:** those about a route that can't be shown. **Large text:** "From" and "To", and the limit. **Back:** the limit choices and **Change route** |
| [152](152-selected-item-in-the-sheet.md) | **What is where:** the selected run or lift. **Sheet behaviour:** choosing from search with a route showing. **Back:** a selected item |
| [153](153-location-note.md) | **What is where:** the note about the user's location. **Sheet behaviour:** the steps stay on "Show my location". **Messages:** those about the user's location, "My location" with no end, **Open Settings** beside route messages, an old position, and the button when the map can't be shown. **Large text:** the note |

"Controls" and "What must stay true" apply to all five.

These add the rest of what the prototype shows:

| Feature | What it adds | Needs |
|---|---|---|
| [111](111-map-look-and-colours.md) | The map's look | Nothing, but it is easier to check after 110 |
| [112](112-tap-to-show-on-map.md) | Tapping a step, run or lift | 152 |
| [113](113-steps-and-route-line.md) | Symbols on steps, and the route line | 151 |
| [114](114-planning-shortcuts.md) | The "Use" button, the start marker, names on zooming and the key | 151 |
| [115](115-mountain-shading.md) | Mountain shading | 111 |
| [185](185-app-colours.md) | The app's colours | Nothing |
| [186](186-peaks-on-the-map.md) | Peaks and their heights | Nothing |

Until features 111 to 115, 185 and 186 are built, the map, colours, steps and route line stay as they are now, inside the new layout.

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
| [092](092-whole-resort-map-polish.md) | A taller map shows more ground to the north and south. The wide map that 092 added also has to fill that |

## Spec

This covers only this feature's row in [the table above](#which-feature-builds-what). It builds on [feature 092](092-whole-resort-map-polish.md), which has merged. Sizes are in points on iPhone and dp on Android.

### Problem

A skier with a route has to choose between a small map and a list that shows one step. Every other job shares that list, so the step they need is usually out of view.

### Layout

From the back to the front, in portrait:

| Part | Where |
|---|---|
| Map | The whole screen, including under the status bar, which gets a pale see-through strip so that it can be read |
| "Search runs and lifts" | At the top, below the status bar, as now. It stays at every height |
| "Show my location" | Bottom right of the uncovered map, just above the credit |
| Credit | In full, across the map, straight above the sheet at every height. It has a nearly solid background |
| Sheet | At the bottom. It has a heading that is always in view, and today's list below it |

The **uncovered map** is the part between the search control and the credit. In landscape, it is the part beside the panel and above the credit.

**In landscape** (the window is wider than it is tall), the sheet is a panel down the left side with one height, the full screen. It takes 45% of the width, but at least 296 and at most 400, including any room for a camera cut-out. Search is at the top of the panel. The credit runs along the bottom of the map beside it.

Loading, "Couldn't load this resort." and "This resort has no runs or lifts." stay as they are, with no map or sheet. Search still covers the whole screen, and its keyboard doesn't move anything behind it.

### The sheet's heights

| Height | Size | What it shows |
|---|---|---|
| Low | Fits its content. Only when a route has been found, or is being found again | The heading, then "You've moved." with **Update route** if that applies, then the warning if there is one. With text over 1.3 times the normal size, the warning comes first. No list |
| Middle | 46% of the screen, or less so that at least 120 of uncovered map is left | The heading and the list |
| High | Up to 64 below the search control, not counting the credit | The heading and the list. "Show my location" is hidden, for screen readers too |

- **The heading** says "Plan a route", "Finding a route…" while one is being found, or the number of steps, such as "8 steps". It is one button. A tap goes from low to middle to high and back to low. Without a low height, it goes between middle and high.
- **Dragging the heading** moves the sheet with the finger. On release it settles at the nearest height. Dragging the list only scrolls it.
- **Changing the height never moves the map.**

What the app does to the height by itself:

| What happens | Height | List |
|---|---|---|
| The app opens | Middle | At its top |
| A new route is found, after choosing an end or once a position arrives | Middle | Scrolls so that what follows **Clear route** is at the top |
| A new limit, or **Update route**, gives a route | Stays | Stays |
| A route is replaced by a message, or can't be found | Low becomes middle | Scrolls to the message if it is out of view |
| A run or lift is chosen from search, or one end of a route without the other | Middle | As now: to the top, then on to what was chosen if it is out of view |
| "Show my location" is tapped | Middle | To the top, where "Your location" is, as now |
| **Clear** or **Clear route** | Stays, but low becomes middle | As now, in feature [033](033-screen-reader-after-clearing.md) |
| Search is opened and cancelled, the phone is turned, or the app is left and opened again | Stays | Stays |

Closing the app forgets the height.

### The list

It has the same sections, in the same order: Selected, Your location, Route, Key, Lifts, Runs. Only the Route section changes. Its order is now:

1. **From**, **To** and **Hardest runs**
2. **Clear route**, when either end is chosen
3. The message, if there is no route to show, such as "No route found. Try another start or end." With "The end is only about 10 metres away, in a straight line." the warning is below it. The number of steps and "Finding a route…" are no longer here, because the heading says them
4. "You've moved. Update the route to start from where you are now.", with **Update route** beside or below it. This also shows when there is a message
5. The warning, on a route from "My location"
6. The steps
7. "Starts on…" or "Starts at…", its distance, and **Update route**, unless it is already beside "You've moved"

If "My location" is the start and there is a message, **Update route** is below the message, as now. It is never on the screen twice.

**The warning** now reads: "Check where you are before you set off. Your location may not be exact, and the ground in between may not be safe." At low height with text over 1.3 times the normal size, only the first sentence shows.

At low height the line is only "You've moved." At the other heights it is in full.

### The map

- **Everything that moves the map aims at the uncovered map:** the opening view, a route, a selected run or lift, and "Show my location", which puts the user in the middle of it. The size of the uncovered map is taken when the map moves. At high, the size at middle is used, because there is almost no uncovered map.
- **"Show my location" keeps feature 092's zoom,** which draws the nearest run or lift no more than 50 from the user. With at least 120 uncovered, that place is still in view.
- **Margins** stay as in feature [038](038-route-behind-button.md): 32 on every side, and 84 at the left and right of a route. When the uncovered map is under 160 high, the top and bottom margins are a fifth of its height. The closest and furthest zooms don't change.
- **At the furthest zoom,** a whole resort may still not fit in a very small uncovered map, such as at the largest text on a small phone. Its middle is then in the middle.
- **Turning the phone** keeps the zoom, and keeps the same place in the middle of the uncovered map.
- **The limit on the map's centre** applies to the middle of the uncovered map, so every run and lift can still be brought there.

### States

| State | What the user sees |
|---|---|
| Neither or only one end chosen | "Plan a route" at middle or high |
| Offline | No difference, and no message |
| Slow phone, or the map still loading | The plain background where the map will be. Search, the sheet and the credit work straight away |
| Finding a route is slow | "Finding a route…" in the heading. Everything can still be used |
| "Couldn't load the map." | The message is in the middle of the uncovered map's place, with no location button, as now. Search, the sheet and the credit work |
| No route, or a message about the user's location | In the list, as above, with the same words as now. The sheet is never low |
| Refused, old, inaccurate or no position | The same words, rows and **Open Settings** as now, in "Your location" |

### Accessibility

- **The heading** is read as, for example, "8 steps, middle height", as a button. It has two more actions, "Make taller" and "Make shorter", and leaves out one that would do nothing. After a change, the new height is heard. In landscape it is a plain heading with no height.
- **Order:** search, the map, "Show my location", the credit, the sheet's heading, then the list. What the sheet covers can't be reached behind it.
- **After choosing an end** that starts to find a route, the screen reader goes to the sheet's heading. If the answer is a message, it goes to the message.
- **The result** is announced when it is today. For a route from "My location", it includes the start and its distance: "3 steps. Starts on Combe, Run, Red (intermediate). About 10 metres away when this route was found."
- **Text over the map,** which is search and the credit, stops growing at 1.3 times the normal size. iPhone text grows in fixed steps, so there it stops at `xxLarge`, and "over 1.3 times" means anything larger. Everything in the sheet keeps growing.
- **Controls** can be touched over at least 44 on iPhone and 48 on Android. That includes the full width of the heading.
- **With less motion** chosen in the phone's settings, the height changes without sliding.

### Technical limits

- **Core.** The heights, their sizes, what changes them, the heading's words, what low shows, the order of the Route section, the margins, and the announcements are decided in the core, with tests. The apps measure the screen, the search control, the credit and the text, pass them on, and draw the result.
- **The sheet is the apps' own view.** Neither platform's sheet can meet the design. Material 3's has only one height between hidden and full. SwiftUI's has several, but always comes from the bottom, so it can't be a panel at the side in landscape. Only the heading drags, so a plain container is enough. Use each platform's own drag, animation and accessibility features, and no new library.
- **Map padding.** Give MapLibre the covered parts as padding (`contentInset` on iPhone, the camera's padding on Android), and change it only when the map moves or the screen's shape changes. A change of padding by itself moves the map. Try this first, with the limit on the map's centre. If it doesn't work on one platform, work out the offset in the core instead. Record what each platform did in the pull request.
- **Keep the sheet's state** where the search state is kept, so that Android restarting the screen doesn't lose it.
- **Wide map.** The map is now taller. At low height on the tallest phones, about 590 of it can be below its centre, by estimate. The wide map from feature 092 reaches at least 624 on every side of the first three resorts, so nothing plain shows. Raise `REACH_NEEDED` in `BaseMaps.kt` from 480 to 600, so that the resort job checks later resorts for this. `BaseMapTest.kt` tests the old number and its message, so change those too. Nothing is printed for the first three resorts, because their shortest side is 624.
- **Style and package.** No change to `style.json`, the resort file or the packages.
- **Identifiers,** the same in both apps: `sheet-heading` for the heading. `route-status` is now only the message in the list. All others stay.

### Diagnostics in debug builds

The rows at the end of the list stay, for people. The app tests can't scroll to them quickly any more, so the same words are also on the map:

- Each row is a tiny element with no visible text, near the left edge of the uncovered map. It takes no touches. These have the `diagnostic-…` and `drawn-…` identifiers, and the rows in the list no longer do.
- Check first that Maestro can read them on both apps. If it can't, use the smallest visible text that it can read. Record the result in the pull request.
- **What counts as drawn** is only what is in the uncovered map. Today the apps ask about the whole map, which would now include what is hidden under the sheet. At high, use the uncovered map at middle, as when the map moves.
- "Centre" is the middle of the part that was uncovered when the app last moved the map, such as for a new route. Dragging the map or changing the sheet's height doesn't change which part that is.
- "Screen middle" is the place in the middle of the whole screen, and the sheet's height when the app asked, `diagnostic-screen-middle`. It doesn't depend on the map's padding, so it shows if a new height has moved the map, which "Centre" might not.
- "Route behind button" becomes "Route covered: yes" or "Route covered: no", `diagnostic-route-covered`. It is "yes" if any of the route, its markers or their labels is drawn outside that same uncovered map, or under the location button.

### Acceptance criteria

Check each one on both apps, with `resort` set to `trial` and the network blocked. Positions are latitude, longitude.

1. **Opening, in portrait.** The map fills the screen from the very top to the sheet. The sheet is at middle and says "Plan a route", with From, To and Hardest runs in view. Every run and lift is in the uncovered map. The credit is in full just above the sheet. With the packaged Verbier, the whole resort is in the uncovered map too.
2. **A route.** "Bottom of Médran 2" to "Bottom of Mayentzet" gives "8 steps" in the heading at middle, with at least the first four steps in view without scrolling, on a phone about 400 by 870. The line, both markers and their labels are all in the uncovered map, and diagnostics say "Route covered: no".
3. **Changing the height.** Tapping the heading goes to high, low, then middle. Dragging it reaches each height too, and dragging the steps scrolls them. The map's zoom and centre never change. The credit is in full above the sheet each time. At middle, at least 120 of the map is uncovered. At high the location button is gone, and a strip of map is in view.
4. **A route from "My location".** At 46.0931, 7.2508 to "Bottom of Mayentzet", the heading says "3 steps" and the first thing in view below it is the warning, in its new order. Steps 1 to 3 follow, then "Starts on Combe, Run, Red (intermediate)", its distance and **Update route**. At low, the warning is under the heading. After moving to 46.0936, 7.2336, "You've moved…" and **Update route** are above the warning at every height, and only there. The exception is at low with text over 1.3 times the normal size, where they are below it. **Update route** then gives 8 steps at the same height.
5. **No route.** With that route at low, a change that ends in a message brings the sheet to middle with the message in view. A limit of Blue (easy) on the route in criterion 2 shows "No route without runs harder than Blue (easy). There is one if you choose Red (intermediate).", and the heading says "Plan a route".
6. **Everything else still works from the sheet:** selecting Combe from search and **Clear**, "Show my location" with its section and every message in feature [006](006-my-location.md), the limit, **Clear route**, the key and the full list. "Show my location" puts the blue dot in the middle of the uncovered map. On Android, Back does what it does now.
7. **Landscape, small phones and large text.** In landscape, the sheet is a panel on the left, a new route fits beside it, and everything in the list can be reached. Turning the phone keeps the zoom, the centre, the route and the portrait height. On a phone 320 by 569 at the largest text size, portrait keeps 120 of the map uncovered at low and middle, the credit is in full, and every row and button can be reached and read.
8. **VoiceOver and TalkBack.** Without dragging, someone can hear and change the height, choose both ends, hear the result with the start and its distance, then the warning, then the steps. Nothing behind the sheet is reached. **Clear** and **Clear route** behave as in feature 033.

### Tests

- **Core:** the size of each height on a normal phone, a small one, at large text and in landscape, with 120 always left; every row of the table of height changes; tapping, dragging and settling, with and without low; the heading's words; the order of the Route section for a found route, a message, "The end is only…" and "You've moved"; **Update route** never twice; what low shows at normal and large text; the warning's words; the announcement with and without a start; the margins, including under 160; and where the map aims when it is at high.
- **By hand:** criteria 3, 7 and 8, dragging the map to every edge at zoom 9 with the sheet at low, and "Finding a route…" followed by a message. Attach screenshots from each app of criteria 1, 2 and 4, each height, and landscape, without a real location in them.
- **iPhone:** the core and both apps change, so the iPhone checks in `docs/development.md` have to pass on the commit to be merged.

**App tests (`maestro/`).** `scrollUntilVisible` always swipes from the middle of the screen, which is now the map or the edge of the sheet. A swipe or double tap on `map` starts at the middle of the map, which is there too. So:

| Files | Change |
|---|---|
| New `steps/raise-sheet.yaml` | Taps the heading until the sheet is at high. Every step that scrolls the list needs this first, because high covers the middle of the screen |
| New `steps/pan-map.yaml` | Drags across the uncovered map between fixed points, in place of the swipes on `map` in `opening`, `packaged-resort`, `check-search` and `check-location` |
| `copy-view`, `check-diagnostics`, `check-drawn-location`, `check-no-route-shown`, `zoom-in`, and each other place that looks for a diagnostics row | Read the elements on the map, with no scrolling. `zoom-in` taps a fixed point of the uncovered map |
| `choose-end`, `choose-route`, `check-route`, `check-limited-route`, `check-limit`, `check-route-ends`, `check-route-from-combe`, `check-route-from-location`, `check-location`, `opening`, `routes`, `packaged-resort` | Look for the number of steps in `sheet-heading`, not `route-status` |
| `check-route-from-combe`, `check-route-from-location`, `update-route` | The new order, the warning's new words, and **Update route** in its new places |
| `open-limits`, `check-limit`, `check-route-ends` | Their swipes and taps at fixed heights of the screen |
| `flick-to-top`, `scroll-down-to` | Keep, but only with the sheet at high |

Add checks for criterion 2's "Route covered: no", the three heights by tapping, with the map's view the same after each, and criterion 5's return from low. Record how long the whole flow takes on each app before and after. It must not be longer than on `main`. Reading diagnostics without scrolling should make it much shorter.

### Non-functional needs

- **Speed.** The opening limits in feature [002](002-resort-map.md) still apply: the list within 3 seconds and the map within 10. The sheet follows the finger with no visible lag while a route is drawn. The steps still appear within half a second of choosing the second end.
- **Privacy and network.** Nothing new is stored, logged or sent. There are no network requests and no new permission.
- **Analytics.** No events, because analytics arrives with feature [009](009-analytics-and-errors.md).
- **Cost.** None. No new library or service.

### Documents to update

- `docs/development.md`: "Debug builds", for where diagnostics are and what "Route covered" means; the steps for checking real phones, which look below the map; the notes on writing app tests; the camera's limit under "Things to know about MapLibre"; and what "drawn" counts.
- What features 091, 112, 113 and 114 say about this one, which was written before it was split. [112](112-tap-to-show-on-map.md) needs feature 152. [113](113-steps-and-route-line.md) and [114](114-planning-shortcuts.md) need feature 151. In [091](091-order-the-list.md), it is feature 150 that moves the list into search.
- `README.md` only if what it says is no longer true.

### Out of scope

- Everything in the other rows of [the table above](#which-feature-builds-what), including a sheet that shows one thing at a time.
- New colours, symbols or shapes, and the order of the list (feature [091](091-order-the-list.md)).
- Dragging the sheet by its list, or closing it completely.
- Tablets. They get the same layout, unchecked.

### Assumptions

- **This is the smallest useful part.** It puts the map and the steps on the screen together, and moves everything else without changing it. So the riskiest work, which is the sheet and fitting the map around it, is reviewed by itself.
- **Three heights for the whole list are temporary.** The design keeps them for steps only. Until 150 and 151, the sheet also holds planning and 60 or more rows, which need the high height.
- **There is no low height without a route,** because it would hide planning and messages. This also fits the finished design.
- **"You've moved" shows at low,** though the design's table lists only the steps and the warning there. The map stays on the old start, so hiding it could mislead someone.
- **The sizes** of 46%, 64, 296, 400 and 45% come from the prototype, rounded. The prototype stops high at 68% of the screen. This goes higher, because the design says "as many steps as fit".
- **The status strip and the credit's background** follow the prototype, in today's colours.
- **The location button keeps its round shape** until 151 joins search to it.
- **While the heading is dragged,** the sheet already shows what it would settle at, so that nothing jumps when it is let go. If two heights are the same size, it settles at the taller one, because low shows less.
- **While a route from "My location" is found again at low,** the warning stays under the heading, so that the sheet doesn't shrink and grow.
- **At low, what doesn't fit scrolls,** which can happen with the largest text on a small phone. So that the warning is never what is out of view, it comes before "You've moved." and **Update route** there when text is over 1.3 times the normal size.

## QA

Checked on 28 December 2026 from `main` at 11da8e9, using debug builds with the network blocked. On the Android emulator (Android 17, 411 by 914) and an iPhone simulator (iOS 27, 402 by 874). No real phone was used. TalkBack was checked with touches that go through it, by reading its captions and focus outline, not by listening.

**Result: criteria 1 and 8 fail on Android.** [Feature 165](165-sheet-talkback-and-reopening.md) has the steps. Nobody loses a route or misses a warning on the screen because of them. On both apps, the warning, "You've moved", the route messages and the credit were in the right place at every height, both ways up.

| Criterion | Android | iPhone | What was seen |
|---|---|---|---|
| 1. Opening | **Fail** | Pass | Right on a normal opening, with the trial and Verbier. After Android has closed the app in the background, it opens on the key and the lifts, with From and To out of view |
| 2. A route | Pass | Pass | "8 steps" at middle. Six steps are fully in view on Android and four on iPhone. The line, markers and labels are in the uncovered map, with "Route covered: no" read on Android |
| 3. Changing the height | Pass | Pass | By tapping and dragging, with the same zoom, centre and screen middle each time. Dragging the steps scrolls them |
| 4. A route from "My location" | Pass | Pass | The right order at all three heights, before and after moving, and in landscape. **Update route** at low gave 8 steps, still at low |
| 5. No route | Pass | Pass | **Update route** from outside the area brought low back to middle, with the message in view. The Blue (easy) message was seen too |
| 6. Everything else | Pass | Pass | Combe and **Clear**, "Show my location", the limits, **Clear route** and the key. Location refused and turned off were seen on Android, and an old position on iPhone. Back on Android closes the limits and search, and otherwise leaves the app with the route kept |
| 7. Landscape, small phones, large text | Pass | Partly tested | Turning keeps the height, zoom and centre. On Android at 320 by 569 with the largest text, 139 of the map is uncovered at middle, and every kind of row and button was reached. The iPhone was checked at the largest text on its normal size only |
| 8. Screen readers | **Fail** | Not tested | At middle, TalkBack does everything in the criterion, and **Make taller** works. At low, the warning comes in the wrong place, and **Clear route** can leave TalkBack on a lift. On iPhone only the order of the elements at low was read, and it is right. Nothing was tried with VoiceOver |

**Also tried**

- Quick, half-finished, repeated and cancelled drags, fast taps, dragging while a route was being found, and turning the phone in the middle of a drag, on Android. Quick and repeated drags on iPhone. The sheet always settled at a height, and the map stayed.
- Moving while in landscape, then turning back at low. "You've moved", **Update route** and the whole warning were there on both.
- Dark mode. The app stays light, as before, and everything can be read.
- Leaving the app and coming back at low. The route and height stay on both.
- "Couldn't load the map" on Android.
- Section 2 of [feature 160](160-plain-strips-closer-in.md), at 46.0385, 7.1860 in landscape. The nearest run is now well in view on a 360 by 780 Android screen, and on the iPhone simulator.

**From earlier runs, not repeated:** the whole app test on both apps, the core tests, an iPhone at 320 by 569, and dragging the map to every edge at zoom 9 with the sheet at low. They are in pull request 58. CI passed on its final commit, whose files are the same as `main`.

**Not tested by anyone:** changing the height with VoiceOver. It needs a real iPhone.

**Passed, but awkward**

1. If the steps have been scrolled when the user moves, "You've moved" appears above them, out of view. **Update route** also goes from below the steps to beside it, so it seems to vanish. At low height both are in view.
2. With location allowed, "Your location" is first in the list, so the app opens with part of the planning controls out of view. Feature [153](153-location-note.md) moves it.
3. A new route hides From, To and **Clear route** above the steps, with nothing to show that they are there. "Show my location" or choosing a run puts the steps out of view. Features [151](151-one-thing-in-the-sheet.md) to 153 cover both.
4. At 320 by 569 with the largest text, the warning fills the sheet at middle, so no step is in view until the list is scrolled. In landscape, "You've moved" fills the panel and the warning is below it. The start's label touches the credit, and "Route covered" says yes.
5. At high, "Couldn't load the map." is behind the sheet, so the strip above it is blank.
