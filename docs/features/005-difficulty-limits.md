---
status: qa-passed
release: first
---

# Limit routes by difficulty

Set the hardest runs I'm willing to ski, such as "no blacks", and only get routes that respect it. If no such route exists, the app should say so instead of quietly breaking the limit.

## Spec

### Problem

[Feature 004](004-plot-route.md) finds the quickest route, whatever it takes. From the top to the bottom of Combe, a red run, it sends the skier down Les Profs, a black one, because that is shorter. Someone who doesn't ski blacks has to spot this in the steps, and then has no way to ask for another route.

### Behaviour

**The control.** The Route section gets a third button, below "To" and above the status line. Its heading is "Hardest runs" and it shows the current limit. It is always there when the Route section is, even before a start or end is chosen.

Tapping it offers five choices, with the current one marked:

| Choice | Runs that routes may use |
|---|---|
| No limit | All |
| Green (novice) | Novice |
| Blue (easy) | Novice and easy |
| Red (intermediate) | Novice, easy and intermediate |
| Black (advanced) | All except expert |

- One tap chooses and closes the choices. Closing them any other way changes nothing. Choosing the current one again changes nothing either.
- The words are the ones that the resort's country uses, from the core's `signFor`. In the United States, for example, the choices after "No limit" are "Green (novice)", "Green (easy)", "Blue (intermediate)" and "Black diamond (advanced)".
- The same five are offered in every resort, even if it has no runs of some difficulties.
- It starts as "No limit".

**The rule.** A route found with a limit never uses any part of a harder run. Among the routes that are left, it is the quickest by the existing rules. Lifts and walks are never limited. A run can have pieces of different difficulties, such as Hattey, and each piece is judged by its own.

**Changing the limit** when both ends are chosen finds the route again, exactly as changing an end does: the old route goes, the status line says "Finding a route…", and only the newest choice's answer is ever shown. Two things differ from changing an end:

- The "Selected" section stays if there is one, and the map then stays where it is. Otherwise the map moves to the new route, or to the opening view if there isn't one.
- The list doesn't scroll. The screen reader stays on the limit's button.

**No route within the limit.** The app never shows a route that breaks the limit. It checks whether a higher limit would help, and says which is the lowest that would:

- "No route without runs harder than Blue (easy). There is one if you choose Red (intermediate)."
- If only "No limit" would help, the second sentence is "There is one if you choose No limit."
- If nothing would help, the message is feature 004's: "No route found. Try another start or end."

It doesn't change the limit itself.

**Remembering it.** The limit stays when an end changes, after **Clear route**, on rotation, and after the app is closed and opened again. It applies to every resort. It is a difficulty, not a colour, so an intermediate limit set in Switzerland reads "Red (intermediate)" there and "Blue (intermediate)" in the United States.

| State | What the user sees |
|---|---|
| Neither or only one end chosen | The button, which can be used. Nothing else changes |
| Route found | As in feature 004: steps, line, markers and key entry. The limit is still shown above them |
| No route within the limit | The message above, with no steps, line, markers or "Route" in the key |
| Start and end are the same place | "The start and end are the same place.", whatever the limit is |
| Finding the route, or slow | "Finding a route…", until the app knows both that there is no route and which limit would help. The limit can be changed meanwhile |
| Offline | No difference from online, and no message |
| Map still loading, or failed | The limit works. The map is as in feature 004 |
| The saved limit is missing or can't be read | "No limit", which the button shows. No error |
| The limit can't be saved | It works until the app is closed. No error |
| Resort loading, can't be read, or has no runs or lifts | No Route section, so no button |

### Technical limits

- **Core.** The choices, their words, the rule, the messages, and saving and reading the limit are in the shared core. The apps draw the state and pass on what the user does.
- **Finding routes.** Extend the existing `RouteFinder` to leave out harder runs. Don't filter a finished route, and don't change its speeds or how it settles ties. With no limit, every route is the same as now.
- **Saving.** Keep one small file in the core's storage folder, holding the difficulty's name as written in the resort file, not its words or colour. It must survive the resort package being copied again. Read and write it off the thread that draws the screen. When the limit changes twice quickly, the last choice is the one saved.
- **The choices** use each platform's own menu or picker, which must work with the screen reader and at the largest text size.
- **Resort package.** No change to the resort file, the map style or the package's version.
- **Identifiers,** the same in both apps: `route-limit` for the button, and `limit-none`, `limit-novice`, `limit-easy`, `limit-intermediate` and `limit-advanced` for the choices. If the iPhone's own menu can't carry identifiers, tests there can find choices by their words.
- **Documents.** Update `README.md` and `docs/development.md` where they describe what the apps can do. The check on real phones must say to use "No limit".

### Acceptance criteria

Check each one on both the iOS Simulator and the Android emulator, with the Verbier package.

1. On a first launch, the Route section shows "Hardest runs" with "No limit". Tapping it offers No limit, Green (novice), Blue (easy), Red (intermediate) and Black (advanced), in that order, with No limit marked. Closing it without choosing changes nothing.
2. From "Bottom of Médran 2" to "Bottom of Mayentzet" with no limit gives the 8 steps in feature 004, including Les Profs. Changing the limit to Red (intermediate) gives "7 steps" without choosing the ends again: 1. Médran 2, 2. Walk (about 40 metres), 3. Mix, 4. Route des Ruinettes, 5. Combe, 6. Unnamed run, 7. Walk (about 20 metres). The map shows the new line, and it doesn't follow Les Profs.
3. With the same ends, Blue (easy) shows "No route without runs harder than Blue (easy). There is one if you choose Red (intermediate)." There are no steps, line, markers or "Route" in the key. Choosing Red (intermediate) brings back the 7 steps.
4. From "Top of Combe" to "Bottom of Combe", No limit gives Les Profs then Combe, Red (intermediate) gives Combe alone, and Blue (easy) gives Route des Ruinettes, Etiértses, then Chemin de Daboné.
5. With Red (intermediate), "Top of FIS" to "Bottom of FIS" shows "No route without runs harder than Red (intermediate). There is one if you choose Black (advanced)." "Bottom of Médran 2" to "Top of Médran 4", which has no route at all, shows "No route found. Try another start or end."
6. With Red (intermediate) chosen, **Clear route** empties both ends and keeps the limit. After closing and reopening the app, the button still says Red (intermediate), and the ends in criterion 2 give 7 steps. Opened with `country` set to `US`, it says Blue (intermediate).
7. With a route shown and Combe selected from search, changing the limit changes the steps, keeps "Selected" and doesn't move the map. After rotating the phone, the limit, ends and steps are still there.
8. With VoiceOver and TalkBack, someone can hear the limit, change it, know which choice is current, and hear the new result without moving to it. At the largest system text size, and in landscape, the button, every choice and both sentences of the message can be reached and nothing is cut off.

The Maestro flow covers criteria 1 to 6, and 7 except rotation, which may be checked by hand. It runs with the network blocked, still passes its existing checks, and finds 0 network requests. It sets the limit back to "No limit" before checks that expect feature 004's routes, because the limit is remembered. Attach a screenshot of the route in criterion 2 with the red limit, from each app, to the pull request.

Core tests cover:

- the routes and messages in criteria 2 to 5
- in Verbier, for every pair of ends of its named runs and lifts and every limit, that no step is harder than the limit, and that a limit named in a message does give a route
- each limit against each difficulty, including expert runs, which Verbier doesn't have, and the message that names "No limit"
- a run with pieces of different difficulties
- the choices' words for each of the three colour schemes
- saving, reading, a missing or damaged file, a failed save, and a package copied again
- a limit changed while an older route is being found, and each rule about "Selected", the map and **Clear route**

### Non-functional needs

- **Performance.** On a simulator or emulator that is already running, the new steps or message appear within half a second of choosing a limit. In a core test, finding that there is no route in Verbier and which limit would help takes under 200 milliseconds. Feature 017's opening times still apply.
- **Accessibility.** The button is read as one item, such as "Hardest runs, Red (intermediate)". Difficulty is always given in words, never by colour alone. After a change, the result is announced, and "Finding a route…" isn't left as the last thing heard. Controls are at least 44 points on iPhone and 48 dp on Android. The screen works in light and dark mode.
- **Privacy and network.** The limit is stored only on the phone, and is never sent or logged. No network requests or new permissions.
- **Analytics.** No events. Analytics arrives with feature 009.
- **Cost.** None. No new library or service.

### Out of scope

- Comparing routes, or preferring easier runs without a limit (010)
- Closed runs and lifts (012), and starting from the phone's location (006 and 026)
- Limits on lifts, walks, or how steep, long or groomed a run is
- Fading or hiding harder runs on the map, in the lists or in search
- A button in the message that changes the limit
- Warning that the end is a place from which every way down breaks the limit
- Different limits for different people or resorts, and a settings screen
- Adding runs with no known difficulty, or freeride runs, to the resort files

### Assumptions

- **Runs with no known difficulty** can't be in a resort file today: the format requires a difficulty, and feature 020 leaves out runs without one, and freeride ones. So nothing needs building for them now. If a later feature adds them, they must count as harder than every limit, and only "No limit" may use them.
- **There is no "Black (expert)" choice,** because today it would mean the same as "No limit". A feature that adds runs beyond expert, or with no known difficulty, should add it.
- In Europe and Japan, advanced and expert runs are both black on the map. "Black (advanced)" leaves out the expert ones, and the words in brackets show the difference.
- "No blacks" is chosen as "Red (intermediate)" in Europe. Naming the hardest run allowed works in every country, and "no blacks" doesn't.
- The limit is remembered because forgetting it would quietly bring back harder runs. It is shown next to every route, so that nobody forgets that it is on.
- One limit applies everywhere, although a red in one resort can be harder than in another.
- A start or end may be on a run that is harder than the limit. The limit is about what the route skis, not where it begins or ends.
- Naming the limit that would help isn't breaking it. The user still has to choose it.
- The limit is only as good as the difficulties in OpenStreetMap, which can be wrong or out of date.
- The expected routes above were worked out from the Verbier package with the same rules and speeds as `RouteFinder`. If the core gives a different answer, find out why before changing this spec.

## QA

Checked on 26 December 2026 from `main` at a187a98, using debug builds with the network blocked: the Android emulator (Android 17) and the iOS Simulator (iOS 27). No real phone was used, and screen readers were checked by reading their captions or logs, not by listening.

**Result: passed.**

| Criterion | Android | iPhone | What was seen |
|---|---|---|---|
| 1. Choices | Pass | Pass | |
| 2. Red limit | Pass | Pass | 7 steps, and the line avoids Les Profs |
| 3. Blue limit | Pass | Pass | Right message, with nothing left on the map |
| 4. Top to bottom of Combe | Pass | Pass | On iPhone, "No limit" was checked by hand and the other two by the Maestro flow |
| 5. FIS, and a pair with no route | Pass | Pass | |
| 6. Remembered after closing | Pass | Pass | Says Green (easy) and Blue (intermediate) in the `US`, as it should |
| 7. With Combe selected, and rotation | Pass | Pass | The map stayed still |
| 8. Screen reader, large text, landscape | Pass | Pass | The current choice is read as selected, and the new result is announced |
