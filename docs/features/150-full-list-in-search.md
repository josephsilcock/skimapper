---
status: built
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

## Effect on other features and tests

- It changes features [002](002-resort-map.md) and [003](003-search.md), as [the design's table](110-map-with-a-sheet.md#effect-on-other-features) says.
- The app tests that look for `key-…`, `lift-…` and `run-…` rows in the sheet need to open the key or search first: `opening`, `check-opening`, `check-route`, `check-limit`, `check-no-route-shown`, `check-location`, `check-route-from-location` and `check-search`.

## Spec

This covers only this feature's row in [the design's table](110-map-with-a-sheet.md#which-feature-builds-what). Sizes are in points on iPhone and dp on Android.

### Problem

A skier who scrolls past the steps of their route reaches a key and then, in Verbier, 428 runs and lifts. That makes the sheet hard to use for what it is for. Someone who does want the list, or wants to know what a colour means, has to scroll a long way to it. Choosing a row there does nothing, so a run with no name can't be shown on the map at all.

### Search

**Before anything is typed,** "Search runs and lifts" shows, from top to bottom:

1. The text field and **Cancel**, as now, with the keyboard up
2. "Type the name of a run or lift.", as now
3. The heading "Lifts" and every lift, then "Runs" and every run: the same rows, words and order as in the sheet today
4. The credit, in full, fixed at the bottom of the screen

- The list also shows when the text has no letters or digits, as the prompt does today. Typing a letter or digit replaces it with today's results, and deleting that brings it back, at its top.
- A heading with no rows under it is left out.
- **Choosing a row does the same as choosing its search result.** A run in several pieces is highlighted as a whole, and "Selected" has the result's words. So the row "Hattey, Run, Blue (easy)" selects "Hattey, Run, Blue (easy), Red (intermediate)".
- **A row with no name selects only that piece,** with the row's own words, such as "Unnamed run, Green (novice)".
- Everything after a choice is as now: search closes, the sheet goes to middle, the map moves, and the screen reader goes to "Selected".
- **Dragging the list hides the keyboard,** for results too, because it covers half the list. Tapping the text field brings it back.
- **The credit** stops growing at 1.3 times the normal text size, as on the map. The keyboard covers it instead of pushing it up, so that it takes no room from the list. The last row can always be scrolled clear of it.

**Choosing a start or end** has no list. It shows today's prompt, with "My location" for the start only, and today's results. The credit is there too, because it is the same screen.

### The sheet

Selected, Your location and Route stay as they are, in that order. Key, Lifts and Runs go. The three heights stay as they are until feature [151](151-one-thing-in-the-sheet.md), even where that leaves empty space below the list.

**The list is now short, so it can't always scroll as far as it did.** When a new route opens, what follows **Clear route** goes to the top if the list is long enough. Otherwise the list stops at its end, and some of what is above stays in view. Everything after **Clear route** is then in view anyway, including the warning. Don't add blank space, and never leave the list scrolled past its end.

### The key

**The Key button** is at the right of the credit, in the same bar, at every height and in landscape. It says "Key" and stops growing at 1.3 times the normal text size. It can be touched over at least 44 by 44 on iPhone and 48 by 48 on Android, without covering the credit's words. The bar grows if it has to, and the map allows for that as it does now. The button is there when the map can't be loaded too.

**Tapping it** puts the key in the sheet, in place of the heading and everything below it:

- A heading, "Key", with a cross at its right. It has no handle, can't be dragged, and isn't a button.
- The same entries, samples and layout as in the list today, including "Route" only while a route shows.
- **Its height** fits that, up to 55% of the screen, and less if under 120 of the map would be uncovered. What doesn't fit scrolls. In landscape it fills the panel below search.
- **The map doesn't move,** and can be used as normal. "Show my location" is there, even if the sheet was high.

**Closing it,** with the cross, the Key button again, or Back on Android, brings back what was there, at the same height and place in the list. The map still doesn't move.

| What happens while the key is open | Result |
|---|---|
| "Search runs and lifts" is tapped | Search opens over it. **Cancel** or Back closes only search, and the key is still open |
| A run or lift is chosen from search | The key closes, and the choice shows as now |
| "Show my location" is tapped | The key closes, and the sheet goes to middle with the list at its top, as now |
| "Finding a route…" ends, in a route or a message | The key closes, and the result shows as now. A route's warning is then never hidden when it opens |
| The user moves, or a message about their location changes | The key stays open. The change, such as "You've moved", is there on closing it |
| The phone is turned, the app is left and opened again, or Android restarts its screen | The key stays open. It may go back to its own top. What is behind it is kept |
| The app is closed, by the user or by Android | It opens as it does the first time, without the key |

**Back on Android** closes search first, then the key. Otherwise it leaves the app with everything kept, as now.

### States

| State | What the user sees |
|---|---|
| Offline | No difference, and no message |
| Slow phone, or the map still loading | The list and the key work straight away. There is no loading state, because both are in memory |
| "Couldn't load the map." | Search, the list, the credit and the key all work, as now |
| Loading, "Couldn't load this resort." or "This resort has no runs or lifts." | As now, with no search, credit or Key button |

### Accessibility

**Order,** at every height, and in landscape:

| | Key closed | Key open |
|---|---|---|
| 1 | Search | Search |
| 2 | The map | The map |
| 3 | "Show my location", except at high in portrait | "Show my location" |
| 4 | The credit | The credit |
| 5 | **The Key button** | The Key button |
| 6 | The sheet's heading | The heading "Key", then its cross |
| 7 | What is under it: the list, or at low the warning | The entries |

- What the sheet or the key covers can't be reached. That includes the list and the sheet's own heading while the key is open.
- **The Key button** is read as "Key to the map", or "Close the key to the map" while it is open. The cross is read as "Close".
- **Opening the key** moves the screen reader to the heading "Key". **Closing it** by the cross, the button or Back moves it to the Key button. When something else closes the key, the screen reader goes where that sends it now. If a route or message closes it, that is the sheet's heading or the message, and the result is announced as now.
- **In search,** the order is the text field, **Cancel**, the prompt, the list, then the credit. "Lifts" and "Runs" are headings. Each row is one button, such as "Combe, Run, Red (intermediate)", and at least 44 high on iPhone and 48 on Android. When the text is deleted, the prompt is announced, as now.
- **With less motion** chosen in the phone's settings, the key opens and closes without sliding.

### Technical limits

- **Core, with tests:** which rows the list has and when, what a row selects, whether the key is open and what opens and closes it, the heading, the words for screen readers, where the screen reader goes, and the key's height from the measured size of its content. The apps measure, draw and pass on what the user does.
- **Keep the key's state in `SearchState`,** with the sheet's height, so that it lasts as long as the route. Keep the sheet's own height as it was, and don't store the key as a fourth height.
- **The map takes no notice of the key.** Its padding, and what counts as drawn or covered in diagnostics, go by the height that the sheet will return to. The exception is the area where VoiceOver can touch the map, which has to stop at the top of the key.
- **Build the rows once,** and find a row's search result without searching all the names for each row. Create only the rows near the screen, with `LazyColumn` and `List` as now, and with IDs that stay the same. Don't put the rows in a container that lays them all out.
- **On Android,** TalkBack ignores a move to a control that it hasn't been told is on the screen, as [feature 165](165-sheet-talkback-and-reopening.md) found. Moving to "Key" and back may need the same care.
- **On iPhone,** the app sets the list's place itself after a new route (`RowPosition`), which can now go past the end. Limit it there.
- **Identifiers,** the same in both apps: `key-button`, `key-close` and `search-credit`. `sheet-heading` says "Key" while it is open. The list's rows keep `lift-…` and `run-…`, and the key's entries keep `key-…`.
- No new library, and no change to `style.json`, the resort file or the packages.

### Diagnostics in debug builds

The rows for people move to the end of the key, under their "Diagnostics" heading, with the same `list-…` identifiers. The key's height is worked out without them, so that it is the same size as in a release build, and they are reached by scrolling. The elements on the map for tests stay as they are.

### Acceptance criteria

Check each one on both apps with `resort` set to `trial` and the network blocked, unless it says otherwise.

1. **The sheet.** On opening, the list has only From, To and Hardest runs. With "Bottom of Médran 2" to "Bottom of Mayentzet", nothing comes after step 8. With a route from "My location" at 46.0931, 7.2508 to "Bottom of Mayentzet", the whole warning is in view at middle without a tap, and the list isn't scrolled past its end.
2. **The full list.** Search shows the prompt, "Lifts" with 10 lifts, then "Runs" with 50 runs, down to "Unnamed run, Blue (easy)", which can be scrolled clear of the credit. The credit is in full once the keyboard is hidden, which dragging the list does. Typing `medran` gives today's 3 results, and deleting it brings the list back at its top. With the packaged Verbier, every lift and run is in the list.
3. **Choosing a row.** Any of the three Combe rows gives the same "Selected" words, highlight, zoom and centre as its search result. The row "Hattey, Run, Blue (easy)" selects "Hattey, Run, Blue (easy), Red (intermediate)". "Unnamed run, Green (novice)" selects and highlights that run alone. **Clear** works as now after each.
4. **A start or end.** Choosing a start shows the prompt and "My location" only. Choosing an end shows the prompt only. Neither has the list.
5. **The key.** From low, middle and high, with the steps scrolled part of the way at middle, the Key button opens the key with the right entries, including "Route". The sheet fits it, with at least 120 of the map uncovered. The cross brings back the same height and place in the list each time. The map's zoom, centre and screen middle never change.
6. **Other ways out of the key.** The Key button closes it. On Android, so does Back, and the next Back leaves the app with the route kept. Search and **Cancel** leave it open. Choosing a run, "Show my location", and a route that is found while it is open all close it, and show what they do now. Turning the phone keeps it open.
7. **Landscape, small phones and large text.** In landscape, the key fills the panel, and the credit and the button are both in view. On a phone 320 by 569 at the largest text size, the credit is in full on the map and in search, at least 120 of the map is uncovered with the key open and closed, and every entry, row and button can be reached and read. In landscape at that size with the keyboard up, every row can still be reached.
8. **VoiceOver and TalkBack.** The order is as in the table, by swiping both ways, at each height, with the key open and closed, and in landscape. Without dragging, someone can open the key, hear its entries, close it and be on the Key button, then open search and choose a run with no name. **Clear route** still goes to "From, Choose a start", with the whole button in view.

### Tests

- **Core:** the list only for a run or lift, and only with no letters or digits typed; every row of both resorts selecting something; a named piece selecting its whole result, a piece of the same name far away selecting its own, and an unnamed one selecting itself; the same rows object after typing and cancelling; every row of the table of what happens while the key is open, from each height; the heading and the words for screen readers; where the screen reader goes; and the key's height when it fits, at 55%, with 120 left, and in landscape.
- **By hand:** criteria 5 to 8, the speed below, and the warning in criterion 1. Attach screenshots from each app of the list, an unnamed run that was chosen, the key from middle, and the key in landscape, without a real location in them.
- **Screen readers:** use TalkBack really running, with touches that go through it. For VoiceOver, say what the simulator can't show, and leave that for a real iPhone. Put every phone setting back afterwards.

**App tests (`maestro/`)**

| Files | Change |
|---|---|
| New `steps/check-key.yaml` | Opens the key, checks the entries it is given, and closes it with the cross. Checks that `sheet-heading` is as it was before |
| `check-opening`, `check-route`, `check-limit`, `check-no-route-shown`, and `opening` with `country` set to `US` | Use that instead of scrolling to `key-…` |
| `opening`, where it scrolls to `lift-…` and `run-…` | Open search and hide the keyboard first, then scroll there. Choose an unnamed run and a piece of Combe. Do the same once for `no-route` and `broken-style` |
| `check-search` | The list before typing and after deleting, `search-credit`, and that a start or end has no list |
| `check-location`, `check-route-from-location` | Where they scroll to `key-novice` to get far down the list, use the last row of a route. The list needs a route to be long enough |
| `check-heights` | The key from each height, with the same zoom, centre and screen middle. On Android, close one with Back |
| `check-route-ends` | It drags the list so that From is partly hidden before **Clear route**. The list may now be too short at high, so check that From really is partly hidden first |
| `packaged-resort` | Choose the first `lift-…` row from the list, whatever it is |

The whole flow has to pass on both apps on the commit to be merged, as `docs/development.md` says. It may take up to 2 minutes longer than on `main`, because the key and the full list were already on the screen there, and the test now has to open and close them. Record both times.

### Non-functional needs

- **Speed of opening search.** The full list must not slow it down. On an emulator and simulator that are already running, with the packaged Verbier, the text field and the first rows show within half a second of the tap. The median of 10 tries is at most 100 milliseconds more than on `main`. Use screen recordings, with the same kind of build for both, and record the numbers.
- **On a slow phone.** Neither the simulator nor the emulator can stand in for one, so also count the rows created on opening, with a temporary log. It must depend on the size of the screen, not of the resort: no more than about three screens of rows. Scrolling the whole list is smooth, and typing still gives results within 100 milliseconds.
- **Privacy and network.** Nothing new is stored, logged or sent. No requests and no new permission.
- **Analytics.** No events, because analytics arrives with feature [009](009-analytics-and-errors.md).
- **Cost.** None.

### Documents to update

`docs/development.md`: "Debug builds", for where people find the diagnostics; step 3 of the check on real phones, which scrolls to the end of the list for them; and "Parts of the app test", for the key and the list.

### Out of scope

- Sorting the list (feature [091](091-order-the-list.md)), and joining rows with the same name. Until then the first rows can be unnamed lifts.
- Changes to Selected, Your location, Route, or the sheet's heights (features [151](151-one-thing-in-the-sheet.md) to [153](153-location-note.md)).
- New colours, symbols, samples or entries in the key, and tapping things on the map.
- Showing the full list when choosing a start or end.

### Assumptions

- **One pull request.** The list and the key leave the same part of the sheet and change the same tests, so splitting them would repeat the long app tests for little gain.
- **A row selects its whole run,** because someone who taps "Combe" wants Combe, not a third of it. It also means that one name never gives two answers.
- **The prompt stays above the list.** The prototype leaves it out, but it tells screen reader users that they can type, and what has happened when the text is deleted.
- **The headings have no counts,** unlike the prototype, because they are today's headings.
- **The Key button stays when the map can't be loaded,** unlike the prototype. The key works then today, and still explains the words for difficulty.
- **The Key button also closes the key,** because a button that does nothing would be confusing, and hiding it would move the credit.
- **The warning and "You've moved" are out of view while the key is open.** The user opened it, the steps are hidden too, and closing it brings all of them back. Today they are also out of view when someone scrolls to the key. A new route closes the key, so its warning is always seen first.
- **Dragging hides the keyboard** is new. Without it, a list this long would be read through half a screen.
- **55%** is the prototype's "just over half".
