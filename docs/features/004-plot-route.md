---
status: qa-passed
release: first
---

# Plot a route

Choose a start and an end, and get a route between them using runs and lifts, with a clear list of what to take in order. This is the heart of the app: Citymapper's A to B, for skiing.

## Spec

### Problem

A skier knows where they are and where they want to be, such as the bottom of a certain lift, but not which runs and lifts join the two. Piste maps leave them to work it out. The app can already find a route, but shows only one fixed example that nobody chose.

### Behaviour

**The Route section** replaces the fixed example. It is above the key, and below "Selected" when there is one. It has two buttons:

- **From**, showing "Choose a start" until one is chosen
- **To**, showing "Choose an end" until one is chosen

They can be filled in either order. Nothing is chosen when the app opens, so the map shows no route and the key has no "Route" entry.

**Choosing a start or end.** Tapping either button opens feature 003's search, with the same matching, order, messages and **Cancel**. Two things differ:

- The empty text field reads "Choose a start" or "Choose an end".
- Each lift or run found gives two results, one for each end of it: "Bottom of Médran 2" then "Top of Médran 2" for a lift, and "Top of Combe" then "Bottom of Combe" for a run. The line below is the same as in search, such as "Lift" or "Run, Red (intermediate)". The count is of these results.

Choosing one closes search and shows its name and details in the button. Tapping a filled button searches again from an empty field, and a new choice replaces the old one. **Cancel**, or Back on Android, changes nothing. The "Search runs and lifts" control works as before.

**Which point is the top or bottom.** A lift's are its two stations. A run can be several pieces, which may branch. Its top and bottom are a piece's first point and a piece's last point, chosen like this: take the shortest way to ski between each such pair using only that result's pieces, and use the pair where that distance is longest. If two pairs tie, use the first in file order.

**Finding the route.** Once both ends are chosen, the app finds the quickest route with the core's existing rules. It does so again whenever either end changes. The route is one-way: runs only go down and lifts only go up.

**What to take.** Below the buttons is a status line, such as "8 steps", then the steps in order. Each is numbered:

- "1. Médran 2", with "Lift" below
- "2. Walk", with "About 40 metres" below. The distance is rounded up to the next 10 metres
- "3. Mix", with "Run, Red (intermediate)" below

A run or lift without a name is "Unnamed run" or "Unnamed lift", as now.

**On the map,** the route is drawn as now. A round marker at each end is labelled "Start" or "End". When a route is found, the map moves straight to show all of it with a small margin, zooming in no further than level 16. The key gains its "Route" entry.

**With a selected item.** Choosing a start or end removes the "Selected" section and its highlight. Searching for a run or lift afterwards selects it as before, and the route stays on the map and in the list. The "Selected" section's **Clear** then returns the map to the whole route if there is one, or to the opening view.

**Clear route** is a button below the status line and above the steps, shown once either end is chosen. It empties both ends and removes the route. The map returns to the opening view, or stays where it is if something is selected.

**After a choice** the list scrolls to the top. If the chosen end's button, or the status line once both ends are chosen, is out of view there, the list scrolls on to it, so that it can be seen and a screen reader can move to it. Rotating the phone keeps both ends, the route and the search text. Closing the app forgets them.

| State | What the user sees |
|---|---|
| Neither or only one end chosen | The two buttons. No status line, steps, line or markers, and the map doesn't move unless a route or selected item was removed, when it returns to the opening view |
| Finding the route, or slow | The status line says "Finding a route…". The screen still responds. If an end changes meanwhile, only the newest choice's route is ever shown |
| Route found | The status line, steps, line, markers and key entry |
| No route | "No route found. Try another start or end." Any earlier route goes from the list, map and key, and the map returns to the opening view |
| Both ends are the same point, even if they have different names | "The start and end are the same place." Otherwise as for no route |
| Offline | No difference from online, and no message |
| Map still loading | Choosing works. The map shows the route once it is ready |
| Map fails to load | Choosing and the steps work, and the map's message stays |
| Resort loading, can't be read, or has no runs or lifts | No Route section. The screens are as now |

### Technical limits

- **Core.** The two results for each run or lift, which points they mean, the route, all wording and what the map shows are decided in the shared core. The apps draw the state and pass on what the user does.
- **Reuse.** Use feature 003's search, not a second copy of it. Use the existing `RouteFinder`, and don't change its speeds or rules.
- **In the background.** Finding a route must not run on the thread that draws the screen.
- **Resort file.** The format doesn't change. Its `route` field stays, because the resort job and the core's tests use it as an example, but the apps no longer show it.
- **Map style.** The markers and their labels are new layers in `style.json`, filled with the core's GeoJSON. The words must be drawn even where they overlap other labels. Update the package's version and checksums.
- **Identifiers,** the same in both apps: `route-start`, `route-end`, `route-status`, `clear-route`, and `step-1` onwards. A result's is as in search, with `-top` or `-bottom` added, such as `result-lift-medran-2-bottom`. `route-status` replaces `no-route`.
- **Diagnostics.** Add a "Route ends: drawn" or "not drawn" row, `drawn-route-ends`.
- **Documents.** Update what `README.md` and `docs/development.md` say about the fixed route. The check on real phones must now choose the bottom of Médran 2 and the bottom of Mayentzet before looking for the route. The `no-route` launch option stays, and its description should say that most routes can't be found with it.

### Acceptance criteria

Check each one on both the iOS Simulator and the Android emulator, with the Verbier package.

1. On opening, the Route section shows "Choose a start" and "Choose an end". There are no steps, no route on the map and no "Route" in the key, and the map shows the whole resort.
2. Tapping From and typing `medran` gives 6 results in this order: Top of Medran, Bottom of Medran, Bottom of Médran 2, Top of Médran 2, Bottom of Médran 4, Top of Médran 4. Cancel changes nothing. In the ordinary search, `medran` still gives 3 results.
3. From "Bottom of Médran 2" to "Bottom of Mayentzet" gives "8 steps": 1. Médran 2 (lift), 2. Walk (about 40 metres), 3. Mix, 4. Route des Ruinettes, 5. Les Profs, 6. Combe, 7. Unnamed run, 8. Walk (about 20 metres). Each run shows its difficulty. Choosing the end first gives the same.
4. For that route, the whole line is in view with a marker labelled "Start" at the bottom of Médran 2 and one labelled "End" at the bottom of Mayentzet. The line follows the steps with no gaps, and "Route" is in the key.
5. Changing the end to "Top of Médran 2" replaces the route with "1 step", the Médran 2 lift. Changing it to "Top of Médran 4" shows "No route found. Try another start or end.", with no steps, line or markers. From "Top of Rouge" to "Top of Le Rouge" shows "The start and end are the same place."
6. With a route shown, searching for Combe highlights it and keeps the route. Clear returns the map to the whole route. Clear route then empties both ends and returns the map to the opening view.
7. With `breakPackage` set to `broken-style`, both ends can be chosen and the steps appear. After rotating the phone, the ends and steps are still there.
8. With VoiceOver and TalkBack, someone can choose both ends, hear the result, and hear each step's number, name, kind and difficulty in order. At the largest system text size, and in landscape, both buttons, Clear route and every step can be reached and nothing is cut off.

The Maestro flow covers criteria 1 to 7 on both apps with the network blocked, still passes its existing checks, and finds 0 network requests. In it, rotation may be checked by hand instead. The map's appearance in criterion 4 is checked from a screenshot of each app, attached to the pull request.

Core tests cover the expected route above, the order and wording of the two results, and the top and bottom of a run in one piece, in several joined pieces, in separate pieces, branching, and in a loop. They also cover choosing in either order, every state in the table that the core decides, a newer choice arriving while an older route is being found, singular and plural steps, rounding walks, and each rule about "Selected" and the two Clear buttons.

### Non-functional needs

- **Performance.** On a simulator or emulator that is already running, the steps appear within half a second of choosing the second end. Finding a route in the Verbier package still takes under 100 milliseconds in a core test. Feature 017's opening times still apply.
- **Accessibility.** Each button is read as one item, such as "From, Bottom of Médran 2, Lift". After the first end is chosen, the screen reader moves to that end's button. Once both are chosen, it moves to the status line, and "Finding a route…" isn't left as the last thing heard. Controls are at least 44 points on iPhone and 48 dp on Android. The screen works in light and dark mode.
- **Privacy and network.** Routes are found on the phone. The start, end and route aren't sent, stored or logged. No new permissions.
- **Analytics.** No events. Analytics arrives with feature 009.
- **Cost.** None. No new library or service.

### Out of scope

- Limiting difficulty (005), starting from the phone's location (006 and 026), comparing routes (010) and live guidance (011)
- Journey times, distances for runs and lifts, and lengths of routes. The routing speeds are placeholders, so any time would be a guess
- Places as a start or end (025), and unnamed runs and lifts, which search doesn't find
- Choosing a point on the map or part way along a run
- Swapping the start and end, stops on the way, and starting a route from the "Selected" section
- Saved and recent routes (015), sharing (016), and lift opening and queues (012 to 014)
- Better joins between runs and lifts. Features 020 and 023 bring those

### Assumptions

- The user says which end of a run or lift they mean, because guessing could send them to the wrong end of the mountain. Showing both ends as results takes one tap and needs no extra screen.
- **Many pairs have no route in the trial package.** Between the ends of its named runs and lifts, about one pair in five does. Its area is small, it has only two walking links, and many of its lifts don't join a run. That is a limit of the data, which feature 023 replaces, so the message doesn't blame the user's choice.
- The quickest route can use a harder run than the user expects. From the top to the bottom of Combe, a red run, it takes Les Profs, a black one, because it is shorter. Each step shows its difficulty, and feature 005 adds limits.
- The start is the exact point chosen. The app doesn't check that the user is there.
- IDs can change when a resort is updated, so nothing about a route is stored.
- If feature 006 merges first, its "Your location" section goes between "Selected" and "Route". Tapping its button doesn't change the route.

## QA

Checked on 27 December 2026 from `main` at 7115803, using debug builds with the network blocked: the Android emulator (Android 17) and the iOS Simulator (iOS 27). No real phone was used. TalkBack was checked by reading its log, not by listening.

**Result: passed.** Criterion 4 failed on 26 December at a187a98, and [feature 038](038-route-behind-button.md) fixed it. The part of criterion 8 marked "carried over" was tested on 26 December and not repeated, because nothing merged since then changes it.

| Criterion | Android | iPhone | What was seen |
|---|---|---|---|
| 1. Opening | Pass | Pass | |
| 2. `medran` as a start | Pass | Pass | 6 results in the right order, and 3 in the ordinary search |
| 3. Médran 2 to Mayentzet | Pass | Pass | 8 steps. Choosing the end first gives the same |
| 4. Route on the map | Pass | Pass | The whole line, both markers and their labels are clear of the "Show my location" button |
| 5. Other routes and messages | Pass | Pass | |
| 6. Clear and Clear route | Pass | Pass | |
| 7. `broken-style` and rotation | Pass | Pass | On iPhone, rotating with `broken-style` is carried over. Rotating with a working map was tested again |
| 8. Screen reader, large text, landscape | Pass | Pass | Choosing both ends and hearing every step with a screen reader is carried over. Large text and landscape were tested again |

The faults found outside the criteria last time: going Back now keeps the route ([feature 039](039-back-loses-route.md)). Turning the phone sideways can still leave the end of the route out of view, now on Android too ([feature 042](042-small-polish.md)).
