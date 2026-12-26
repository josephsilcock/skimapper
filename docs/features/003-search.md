---
status: qa-passed
release: first
---

# Search

Find a run or lift in the resort by name, so that I can see where it is. [Feature 004](004-plot-route.md) will use the same search to choose the start and end of a route, and [feature 025](025-search-places.md) adds places to it.

## Spec

### Problem

A skier hears or reads a name, such as "meet at the top of Médran 2", and wants to know where it is. Today they have to pan around the map until its name appears, or scroll through a list of 60 items that doesn't show where anything is.

### Behaviour

**Opening search.** A search control reading "Search runs and lifts" is fixed above the map. Tapping it opens search over the whole screen, with an empty text field, the keyboard up and a **Cancel** button. Results update as the user types.

**Matching.**

- Only names are searched. Runs and lifts without a name stay in the list below the map, but search doesn't find them.
- Capitals and accents don't matter, in the name or in what is typed: `medran` finds "Médran 2". Letters such as ø, æ, œ, ß and ł match o, ae, oe, ss and l.
- Anything that isn't a letter or digit only separates words.
- Every typed word must appear somewhere in the name, in any order: `route ruin` finds "Route des Ruinettes".

**Order.** The best matches come first:

1. The whole name is what was typed
2. The name starts with what was typed
3. Every typed word starts a word in the name
4. Any other match

Within each group, shorter names come first, then alphabetical order ignoring accents, then lifts before runs.

**One result for each run or lift.** The data often splits one run into several pieces with the same name. Pieces of the same kind with exactly the same name become one result if each is within 100 metres of another piece in the group. Pieces further away are a separate result.

**What a result shows.** The name, then "Lift", or "Run" and its difficulty in the resort's own words, as in the list. If the pieces differ, it gives each difficulty once, easiest first: "Run, Blue (easy), Red (intermediate)".

**Choosing a result** closes search and shows the main screen, where:

- The map moves straight to the run or lift, without animation. All its pieces are in view with a small margin, but the map zooms in no further than level 16, so that very short runs keep some surroundings.
- It is highlighted by a yellow band with a dark edge. The band is drawn underneath the route, runs and lifts, and is wide enough to show on both sides of them. Every piece is highlighted.
- A section headed "Selected" appears at the top of the list, above the key, with the same words as the result and a **Clear** button. The list scrolls to the top to show it.

**Clear** removes the highlight and the section, and returns the map to its opening view.

**Searching again** starts with an empty field. Choosing another result replaces the selected one. **Cancel**, or Back on Android, closes search and leaves the map and any selected item as they were. The keyboard's search key hides the keyboard and keeps the results.

Rotating the phone keeps the search text, the results and the selected item. Closing the app forgets them.

| State | What the user sees |
|---|---|
| Nothing typed, or only spaces or punctuation | "Type the name of a run or lift." |
| Results | "1 result" or "12 results", then the results |
| No match | "No runs or lifts match “xyz”.", with what was typed |
| Resort loading, can't be read, or has no runs or lifts | No search control. The screens are as now |
| Map still loading | Search works. The map shows the chosen item once it is ready |
| Map fails to load | Search works. Choosing a result shows the "Selected" section, and the map's message stays |
| Offline | No difference from online, and no message |
| Slow | No loading state, because results come from memory |

### Technical limits

- **Core.** Matching, order, grouping, wording and what is selected are decided in the shared core. The apps draw the state and pass on what the user does.
- **Reuse.** The search logic takes a resort and some text and returns results. It knows nothing about the screen, the map or what a result is for. Each result says which runs or lifts it stands for, so that feature 004 can use it to choose a start or end. Don't build anything else for feature 004 here.
- **Map style.** The highlight is a new source and layers in `style.json`, filled by the apps with the core's GeoJSON. Update the package's version and checksums. `resort.json` doesn't change.
- **Tests.** Matching controls have the same identifier in both apps. A result's is `result-` and the ID of its first piece in the resort file, such as `result-run-combe-1`. Add a "Highlight: drawn" or "not drawn" row, `drawn-highlight`, to the diagnostics section, and mention it in `docs/development.md`.

### Acceptance criteria

Check each one on both the iOS Simulator and the Android emulator, with the Verbier package.

1. The search control is above the map on opening. Tapping it shows the prompt, a focused text field and the keyboard. Cancel returns to the map where it was.
2. `medran` gives 3 results in this order: "Medran, Run, Red (intermediate)", "Médran 2, Lift", "Médran 4, Lift". `MÉDRAN` gives the same.
3. `rouge` gives Rouge (a lift), Le Rouge and Esserts-Le Rouge, in that order. `route ruin` gives only Route des Ruinettes.
4. `combe` gives one result. `hattey` gives one result: "Hattey, Run, Blue (easy), Red (intermediate)". With `country` set to `US`, it says "Hattey, Run, Green (easy), Blue (intermediate)".
5. Choosing Combe closes search, moves the map so that all three pieces are in view and highlighted, and shows "Combe, Run, Red (intermediate)" under "Selected". Its red line is still visible on the highlight. Choosing the lift Médran 2 works the same way.
6. Clear removes the section and highlight, and the map's zoom and centre are the same as on opening.
7. `xyz` shows "No runs or lifts match “xyz”." With `breakPackage` set to `broken-style`, search still works and a chosen result appears under "Selected".
8. With VoiceOver and TalkBack, someone can search, hear how many results there are, choose one, hear what was selected, and clear it. At the largest system text size, and in landscape with the keyboard up, every result can be reached and none is cut off.

The Maestro flow covers criteria 1 to 7 on both apps with the network blocked, still passes its existing checks, and finds 0 network requests. The map's appearance in criterion 5 is checked from a screenshot of each app, attached to the pull request.

Core tests cover the matching rules, each step of the order, grouping (including pieces of one name that are far apart, and a run and lift with the same name), names in a non-Latin script, and a resort where nothing has a name. One checks that every named run and lift in the Verbier package can be found by its full name.

### Non-functional needs

- **Performance.** Results appear within 100 milliseconds of typing a letter on a simulator or emulator that is already running. A core test searches a made-up resort of 1,000 runs and lifts, and the search itself takes under 50 milliseconds once warmed up. Feature 017's opening times still apply.
- **Accessibility.** Each result is read as one item, and the number of results or the "no match" message is announced when it changes. After choosing a result, the screen reader moves to the "Selected" section. Controls are at least 44 points on iPhone and 48 dp on Android. The screen works in light and dark mode.
- **Privacy and network.** Search runs on the phone. What is typed isn't sent, stored or logged. No new permissions.
- **Analytics.** No events. Analytics arrives with feature 009.
- **Cost.** None. No new library or service.

### Out of scope

- Places, such as villages and restaurants (025)
- Choosing a start and end (004), and the phone's location (006)
- Searching other resorts (001), or addresses
- Recent searches and saved places (015)
- Correcting spelling mistakes, voice search, and searching by difficulty or type
- Tapping a run or lift on the map or in the list to select it
- Finding unnamed runs and lifts
- Telling apart two results with the same name and details

### Assumptions

- Full-screen search with results as you type follows Citymapper.
- Every set of same-named pieces in the Verbier package is joined by gaps of 8 metres or less, so 100 metres groups them all and leaves room for less tidy data. The package has no far-apart runs with the same name.
- The trial route stays on the map, as in feature 002, until feature 004 replaces it.
- The highlight has no entry in the key, because the "Selected" section names it.
- Clear returns to the opening view because there is no other way back to it.
- IDs can change when a resort is updated, so nothing about a search or selection is stored.
- The resort file has no places, and the base map's place names can't be searched reliably because the map loads only the part in view. That is why places are a separate feature.

## QA

Checked on 26 December 2026 from `main` at a187a98, using debug builds with the network blocked: the Android emulator (Android 17) and the iOS Simulator (iOS 27). No real phone was used, and screen readers were checked by reading their captions or logs, not by listening.

**Result: passed.**

| Criterion | Android | iPhone | What was seen |
|---|---|---|---|
| 1. Opening and cancelling search | Pass | Pass | |
| 2. `medran` and `MÉDRAN` | Pass | Pass | 3 results in the right order. By hand on Android, `medran` and `médran` were typed. The Maestro flow in CI typed the capitals there |
| 3. `rouge` and `route ruin` | Pass | Pass | |
| 4. `combe` and `hattey` | Pass | Pass | The `US` wording was seen by hand on Android, and checked by the Maestro flow on both |
| 5. Choosing a result | Pass | Pass | Combe's three pieces and Médran 2 were in view and highlighted, with their own colours still visible |
| 6. Clear | Pass | Pass | Same zoom and centre as before |
| 7. No match, and `broken-style` | Pass | Pass | |
| 8. Screen reader, large text, landscape | Pass | Pass | With the keyboard up in landscape at the largest text, a result may be hidden at first, but it can be scrolled into view, and the keyboard's search key hides the keyboard |

Also tried: one letter (21 results), punctuation, very long text, repeated taps and rotating with text typed. Emoji were tried on iPhone only. All were handled well.
