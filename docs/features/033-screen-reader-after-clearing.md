---
status: qa-passed
release: first
---

# Tell screen reader users what clearing did

After **Clear** or **Clear route**, tell someone using VoiceOver or TalkBack that it worked, and put the screen reader somewhere sensible.

This follows [feature 003](003-search.md), which adds **Clear**, and [feature 004](004-plot-route.md), which adds **Clear route**. Both clear what they should, but on iPhone a VoiceOver user can't tell:

- After **Clear route**, nothing is announced. VoiceOver stays where the button was, which is now around "Key".
- After **Clear**, VoiceOver jumps to the last row of the list.

## Spec

### Problem

Someone using VoiceOver or TalkBack presses **Clear** or **Clear route**, and the button they are on disappears. They aren't told whether it worked, and the screen reader ends up somewhere unrelated, such as the last row of a long list. They have to explore the screen to find out what happened and to carry on.

### Behaviour

| Button | What is announced | Where the screen reader goes |
|---|---|---|
| **Clear** | "Selection cleared." | The "Search runs and lifts" control above the map |
| **Clear route** | "Route cleared." | The "From" button, which now reads "From, Choose a start" |

- The announcement and the label of the control it moves to are both heard in full. Either can come first.
- The screen reader settles there within two seconds and stays until the user moves it.
- This is the same on both apps, with or without a "Selected" section, a route or a "Your location" section on the screen.
- Pressing the same button again later announces the same words again.

**Scrolling.** After **Clear route**, if the whole "From" button isn't in view, the list scrolls until it is. This happens for everyone, whether or not a screen reader is on. If the button is taller than the list, its top is shown. After **Clear**, the app doesn't scroll the list, because the search control is always on the screen.

**Everything else stays as it is.** What each button clears, and how the map moves, are as in features [003](003-search.md) and [004](004-plot-route.md). Without a screen reader, nothing else looks or sounds different. In particular, the control isn't left highlighted and the keyboard doesn't open.

| State | What happens |
|---|---|
| Only one end chosen, no route found, or the ends are the same place | **Clear route** behaves as above |
| Cleared while the app is finding a route | As above. The route's result is never announced |
| Clear, while a route is shown | As for **Clear** above. The route isn't announced again |
| The user opens search, or chooses something, straight after clearing | The newer action wins. The screen reader isn't pulled back |
| A tap on "Show my location" is still waiting | Its result is still announced when it arrives, as in [feature 006](006-my-location.md). It doesn't move the screen reader |
| Map loading or failed, offline, or a slow phone | No difference, because nothing here uses the map or network |

### Technical limits

- **Core.** The words, and the identifier of the control to go to, are decided in the shared core. The apps announce them and move the screen reader.
- **Reuse.** Both apps already move the screen reader after a search result is chosen, and already make announcements. Extend those instead of adding a second way. No new library.
- **Once only.** Rotating the phone, or coming back to the app, doesn't repeat an announcement or move the screen reader.
- No change to the resort package, the visible words or the identifiers.

### Acceptance criteria

Check each one on both the iOS Simulator with VoiceOver and the Android emulator with TalkBack, using the Verbier package. Reading the screen reader's on-screen captions is enough. On Android, use touches that go through TalkBack, not injected taps that skip it.

1. Choose Combe from search, then activate **Clear**. "Selection cleared." is announced, and the screen reader ends on "Search runs and lifts".
2. Choose "Bottom of Médran 2" as the start and "Bottom of Mayentzet" as the end, then activate **Clear route**. "Route cleared." is announced, and the screen reader ends on "From, Choose a start".
3. With only an end chosen, **Clear route** does the same as in criterion 2.
4. With that route shown and Combe selected, **Clear** does the same as in criterion 1 and the route stays. With both again, **Clear route** does the same as in criterion 2, and "Selected" stays.
5. Doing criterion 1 twice in a row, and then criterion 2 twice in a row, gives the announcement every time.
6. In landscape at the largest system text size, scroll until "From" is out of view and **Clear route** is in view, then activate it. The "From" button is scrolled into view and the screen reader ends on it.
7. After criterion 2, rotating the phone doesn't announce "Route cleared." again.
8. With the screen reader off, both buttons work as before: no keyboard opens, and no control is left highlighted.

Core tests cover the words and the control for each button, that clearing twice counts as two separate events, and that opening or cancelling search, typing, or changing the limit doesn't count as one.

The Maestro flow still passes on both apps with 0 network requests. It can't hear a screen reader, so criteria 1 to 7 are checked by hand, with the captions recorded in the pull request. If criterion 6 can't be done with VoiceOver because the simulator ignores its double tap in landscape, check it in portrait at the largest text size and say so.

### Non-functional needs

- **Accessibility.** This is the whole feature. The announcement isn't the only sign of success: the "Selected" section or the ends still visibly go.
- **Performance.** Clearing is as fast as now for everyone. Any wait needed by the screen reader delays only the announcement and the move.
- **Privacy, network and permissions.** Nothing is sent, stored or logged. No new permissions.
- **Analytics.** No events. Analytics arrives with feature 009.
- **Cost.** None.

### Out of scope

- Where the screen reader goes after **Cancel** in search, "Show my location", or a new limit
- Undoing a clear, or asking before clearing
- Showing a visible message after clearing
- Braille displays, Switch Control, Switch Access and moving around with a keyboard, beyond not making them worse

### Assumptions

- **Android needed this too.** Before this feature, TalkBack went to "Search runs and lifts" after both buttons and announced nothing.
- After **Clear**, the search control is the best place because it is where the selection was made, and it is always on the screen. After **Clear route**, "From" is the first thing to fill in for another route.
- An announcement is needed as well as the move. Reading "From, Choose a start" alone doesn't show that a chosen end was cleared, and reading "Search runs and lifts" says nothing about the selection.
- The announcement doesn't describe where the map went, to keep it short.
- The words are in English only, like the rest of the app.
- Checks on real phones by listening should follow, but don't hold up this feature.

## QA

Checked on 26 December 2026 from `main` at a187a98, using debug builds with the network blocked: the Android emulator (Android 17) and the iOS Simulator (iOS 27). No real phone was used, and screen readers were checked by reading their captions or logs, not by listening.

**Result: passed.**

| Criterion | Android | iPhone | What was seen |
|---|---|---|---|
| 1. Clear | Pass | Pass | "Selection cleared.", then "Search runs and lifts" |
| 2. Clear route | Pass | Pass | "Route cleared.", then "From, Choose a start". On iPhone this was done with the red limit |
| 3. Only an end chosen | Pass | Pass | |
| 4. Route and selection together | Pass | Pass | Each button clears only its own part |
| 5. Twice in a row | Pass | Pass | Announced every time |
| 6. Largest text | Pass | Pass | "From" is scrolled fully into view. Landscape on Android. Portrait on iPhone, as the spec allows |
| 7. Rotating afterwards | Pass | Pass | Not announced again |
| 8. Screen reader off | Pass | Pass | No keyboard opens and nothing stays highlighted |
