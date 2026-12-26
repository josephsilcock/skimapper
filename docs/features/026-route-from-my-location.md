---
status: qa-failed
release: first
---

# Plot a route from my location

Choose where I am as the start of a route, so that I don't have to work out which run or lift I'm nearest to and search for it.

This follows [feature 006](006-my-location.md), which shows my position and finds the runs and lifts I could start from, and [feature 004](004-plot-route.md), which plots routes between two chosen ends. [Feature 034](034-start-from-my-location.md) then makes my location the start unless I choose another.

## Spec

### Problem

A skier who has stopped on the mountain wants a route from where they are. Today they have to look up the nearest run or lift, search for its name, and pick its top or bottom. That fails if it has no name, and gives a route that starts in the wrong place if they are partway down.

### Behaviour

**Choosing it.** Tapping **From** opens search as in feature 004. While nothing has been typed, one result is shown below "Type the name of a run or lift.": "My location". It goes as soon as something is typed. It is always offered, whatever the app knows about the position, but only for the start.

Choosing it closes search, and the button shows "My location". Otherwise it is like choosing any other start: the list, "Selected" section and screen reader do as in feature 004, and either end can be chosen first. It also counts as a tap on "Show my location" for permission and the "Your location" section, so the system's prompt appears if it hasn't been answered. On iPhone, the prompt's reason is now "Shows where you are on the map and the nearest run or lift, and finds routes from there. Your location stays on this iPhone." It doesn't move the map to the user.

**Where the route starts.** The core already lists the places someone could start from: the bottom of a lift, or the closest place along a run, within 500 metres. The app chooses between them like this:

1. Keep only places that are at most 50 metres further away than the closest one.
2. For each, find the quickest route that respects the [limit on difficulty](005-difficulty-limits.md). From a run, it starts by skiing the rest of that run, never by going back up it.
3. Add the time to walk to the place in a straight line, at the walking speed that `RouteFinder` already uses. The lowest total wins. If two tie, the one that comes first in feature 006's order wins.

If none of these has a route, the app says so. It doesn't try places further away, because that would send people across ground it knows nothing about.

**The limit covers the first run too.** Someone partway down a black run, with a limit of red, isn't given a route down it. If no other place is near enough, they see feature 005's message, such as "No route without runs harder than Red (intermediate). There is one if you choose Black (advanced)." The limit that it names is the lowest that would give a route from any of the places in step 1.

**What the user sees.** The status line, steps, line, markers and key entry are as in feature 004. Between the status line and **Clear route** there are also, in this order:

- **The start:** "Starts on Combe, Run, Red (intermediate)" or "Starts at Médran 4, Lift". Below it is "About 10 metres away when this route was found". The distance is a straight line, rounded as in feature 006.
- **A warning,** always there with the start: "Your location may not be exact, and the ground in between may not be safe. Check where you are before you set off."
- **Update route,** a button described below.

The gap between the user and the start isn't a step, has no direction, and has no line on the map. The "Start" marker is at the starting place, not at the user. The map moves to show the whole route and the position it was found from.

**As the user moves,** the route stays as it was found. Nothing changes the start by itself.

- Once they are more than 50 metres from the position that was used, a line appears straight below the status line: "You've moved. Update the route to start from where you are now." It stays until the route is found again or cleared. Only a precise position that is accurate to 100 metres and at most 60 seconds old counts. The same line appears if there was no route, or the end was too close.
- **Update route** finds the route again from the present position. It treats the "Selected" section, the map, the list and the screen reader as a new limit does in feature 005. The button is there whenever the start is "My location" and an end is chosen. Tapping it while a route is already being found changes nothing.
- Changing the end or the limit, or choosing "My location" again, also finds the route from the present position, never from an old one.

**Clear route** works as in features 004 and [033](033-screen-reader-after-clearing.md): both ends are emptied, "Route cleared." is announced, and the screen reader goes to "From, Choose a start", scrolled into view. Positions that arrive later don't fill the start in again, and nothing more is announced about the location that was chosen.

**When there is no route from the position.** These are in the status line, and only once an end is chosen too. There are then no steps, line, markers or "Route" in the key, and the map does as for "No route" in feature 004. In all of them except the last two, the app tries again by itself whenever something changes, such as a new position. When it can find a route, it does.

| State | Status line |
|---|---|
| The system's prompt is showing, there is no position yet, or the last one is over 60 seconds old | "Finding your location…" After 30 seconds: "Still finding your location. This can take longer indoors." |
| Location refused, or not allowed by the phone | "SkiMapper can't see your location. Allow it in Settings, or choose another start." |
| Location turned off for the whole phone | "Location is turned off on this phone. Turn it on in Settings, or choose another start." |
| Only approximate location allowed | "Your location is approximate. Allow precise location in Settings, or choose another start." |
| Accuracy worse than 100 metres | "Your location isn't accurate enough yet to start a route." |
| Outside the base map's area | "You're outside the area of this map. Choose another start." |
| No starting place within 500 metres | "There is nowhere to start within 500 metres. Choose another start." |
| The end is within 50 metres of the position, in a straight line | "The end is only about 10 metres away, in a straight line." The warning is shown below it, but not the start |
| No route from any of the places | Feature 005's message if a higher limit would help, otherwise feature 004's "No route found. Try another start or end." |

The "Your location" section, with its **Open Settings** button, is as in feature 006 and appears whether or not an end is chosen.

| Other state | What the user sees |
|---|---|
| Start chosen but no end | The "From" button says "My location". No status line, warning or **Update route** |
| Finding the route, or slow | "Finding a route…". Only the newest choice's route is ever shown |
| Position lost or permission removed after a route was found | The route, its start and the warning stay. The next time a route is looked for, the table above applies |
| Offline | No difference from online, except that the first position can take longer |
| Map loading, or failed | Choosing "My location", the start, the warning and the steps all work |
| Phone rotated | Everything stays, and nothing is announced again. Closing the app forgets it |
| Resort loading, can't be read, or empty | No Route section, as now |

### Technical limits

- **Core.** The choice of starting place, when to try again, every word and what the map shows are decided in the shared core. The apps pass on positions, access and taps as they do now.
- **Reuse.** Use `StartingPlaces` for the list and feature 006's tests of whether a position is good enough. Extend `RouteFinder` to start partway along a line. Don't change its speeds, its ties, or any route between two chosen ends.
- **In the background.** Finding the route must not run on the thread that draws the screen. New positions must not start another search once there is an answer.
- **Privacy.** The chosen position, and a route found from it, are kept only in memory. Don't save them with the screen's state, log them, or put them in diagnostics or error messages.
- **Resort package.** No change to the resort file, the map style or the package's version.
- **Identifiers,** the same in both apps: `result-my-location`, `route-starts-at`, `route-caution`, `route-moved` and `update-route`.
- **Documents.** Update `README.md` and `docs/development.md` where they describe what the apps can do.

### Acceptance criteria

Check each one on both the iOS Simulator and the Android emulator, with the Verbier package and no limit unless one is given. Positions are latitude, longitude.

1. Tapping From shows "My location" under "Type the name of a run or lift." Typing `medran` removes it, and To never offers it. If the phone hasn't asked yet, choosing it shows the system's prompt. After allowing, From says "My location", "Your location" appears, and the map hasn't moved.
2. At 46.0931, 7.2508, partway down Combe, from "My location" to "Bottom of Mayentzet" gives "3 steps": 1. Combe, 2. Unnamed run, 3. Walk (about 20 metres). Above them are "Starts on Combe, Run, Red (intermediate)", "About 10 metres away when this route was found", and the warning. The line starts beside the blue dot, not at the top of Combe, and all of it is in view.
3. At 46.0936, 7.2336, where the nearest is Médran 2, a route to "Top of Médran 4" gives "1 step", "Starts at Médran 4, Lift" and a distance of about 20 or 30 metres.
4. At 46.0923, 7.2432, a route to "Bottom of Combe" with Blue (easy) starts on Route des Ruinettes, and gives Route des Ruinettes, Etiértses, then Chemin de Daboné. At 46.0943, 7.2485, partway down the black run Les Profs, a route to "Bottom of Mayentzet" with Red (intermediate) shows "No route without runs harder than Red (intermediate). There is one if you choose Black (advanced)." and no steps.
5. At 46.0936, 7.2336, "Bottom of Médran 2" as the end shows "The end is only about 10 metres away, in a straight line." At 46.0950, 7.2200 the status is "There is nowhere to start within 500 metres. Choose another start.", and at 46.2044, 6.1432 it is "You're outside the area of this map. Choose another start." With "Bottom of Mayentzet" as the end instead, moving from there to 46.0931, 7.2508 gives the 3 steps in criterion 2 without a tap.
6. With the route in criterion 2, moving to 46.0936, 7.2336 leaves the steps and map as they are, and adds "You've moved. Update the route to start from where you are now." **Update route** then gives feature 004's 8 steps, starting at Médran 2, and that line goes.
7. After refusing location, "My location" with an end chosen shows "SkiMapper can't see your location. Allow it in Settings, or choose another start." Choosing "Bottom of Médran 2" as the start then works as before, without the start line, warning or **Update route**. After choosing "My location" again, **Clear route** empties both ends as in feature 033, and they stay empty when a new position arrives. With a route shown, rotating the phone keeps everything.
8. With VoiceOver and TalkBack, someone can choose "My location", hear the result, and then hear the start, its distance and the warning before the steps. After **Update route** the new result is announced. At the largest system text size, and in landscape, every new line and button can be reached and nothing is cut off.

The Maestro flow covers criteria 1 to 7 on both apps with the network blocked, except rotation, which may be checked by hand. It still passes its existing checks and finds 0 network requests. Attach a screenshot of the route in criterion 2 from each app to the pull request.

Core tests cover:

- the routes and messages in criteria 2 to 6, and every state in the tables that the core decides
- starting partway along a line, exactly at one of its points, and on the last stretch of a run, and that the route never uses the part of the run behind the user
- choosing between places: 50 metres further than the closest exactly and just over, the walking time deciding, ties, a closest place without a route, and the limit ruling out the closest place
- in Verbier, from a spread of positions, to every named end and with every limit, that no step is harder than the limit and that a limit named in a message does give a route
- the 50 metres for the end and for having moved, exactly and just over, and a poor or old position not counting as having moved
- waiting, then a position arriving, and one arriving after **Clear route**, a new end, a new limit or another start
- that a route is never found from a position over 60 seconds old, or less accurate than 100 metres
- that routes between two chosen ends are the same as before

### Non-functional needs

- **Performance.** On a simulator or emulator that is already running and has a position, the steps appear within half a second of choosing the second end. In a core test with Verbier, finding a route from a position takes under 100 milliseconds, and finding that there is none, and which limit would help, under 200.
- **Accessibility.** Each new line is read as one item. The result is announced as in features 004 and 005, and a waiting message isn't left as the last thing heard once there is a result. If only the start is chosen, the first result or message in "Your location" is announced, as after a tap on the location button. Later movement isn't announced. The new button is at least 44 points on iPhone and 48 dp on Android. The warning doesn't rely on colour. The screen works in light and dark mode.
- **Privacy and network.** Nothing leaves the phone. No network requests, and no new permission.
- **Analytics.** No events. Analytics arrives with feature 009.
- **Cost.** None. No new library or service.

### Out of scope

- Filling in the start without the user choosing it (034)
- Following the user along a route, finding a new one when they leave it, and showing which way they face (011)
- My location as the end of a route
- Choosing between starting places by hand, or a point on the map
- Directions or a line from the user to the starting place, and allowing for height or terrain
- Knowing that the user is riding a lift
- Times, and comparing routes (010)

### Assumptions

- **A wrong start is worse than no route,** because someone might ski the wrong way. So the app names the start, shows how far it is and always gives the warning, even when the position looks good. It never says "you are on" a run.
- **50 metres** is a guess at how far someone would walk to the next lift at the same station. It is less than the 60 metres over which the resort job adds walking links. Like feature 006's numbers, it should be adjusted after use on a mountain.
- Straight-line walking time is only a way to choose between places close together. It isn't shown.
- Two runs side by side can still be confused. The start's name and the warning are there so that the user can notice, and choose another start.
- Someone riding a lift may be given a route from a run underneath it. As in feature 006, that is acceptable until guidance (011), and the warning covers it.
- The route doesn't change as the user moves, because a list that changes by itself is hard to follow, and guidance (011) will do that properly.
- If the best place to start is the end itself, there is nothing to ski or ride. The app then says that the end is only about N metres away in a straight line, with the warning, even beyond 50 metres.
- Someone on a run is always taken at least to the next point where it meets something, even if the route then goes round by a lift and skis the run from the top.
- An approximate location keeps its own message when it is over 60 seconds old, because phones rarely refresh one. If several problems apply, the order is: no position or an old one, outside the map, approximate, inaccurate, then nowhere near.
- When a position becomes too old, "still finding" shows 30 seconds later, or 30 seconds after the app is opened again.
- If the user moves while a route is being found, "You've moved" is shown with the route.
- "My location" is hidden once something is typed, so that the results and their count stay as they are.
- Many positions have no route in the trial package, for the reason given in feature 004.
- The expected routes were worked out from the Verbier package with the same rules and speeds as `RouteFinder`. If the core gives a different answer, find out why before changing this spec.

## QA

Checked on 26 December 2026 from `main` at a187a98, using debug builds with the network blocked: the Android emulator (Android 17) and the iOS Simulator (iOS 27). No real phone was used, and screen readers were checked by reading their captions or logs, not by listening.

**Result: failed on criterion 2, on both.** The fix is [feature 038](038-route-behind-button.md), shared with feature 004.

| Criterion | Android | iPhone | What was seen |
|---|---|---|---|
| 1. Choosing "My location" | Pass | Pass | Shows the prompt if needed, and the map doesn't move |
| 2. From Combe | **Fail** | **Fail** | The steps, start and warning are right, but the "Show my location" button partly covers the Start marker and the user's dot |
| 3. From Médran 2 | Pass | Pass | |
| 4. With a limit | Pass | Pass | |
| 5. Very close, too far, off the map | Pass | Pass | Moving back onto Combe finds the route without a tap |
| 6. Moving, then Update route | Pass | Pass | |
| 7. Refused, cleared, rotated | Pass | Pass | |
| 8. Screen reader, large text, landscape | Pass | Pass | The result is announced, then the start, distance and warning can be read. **Update route** announces the new result |

Also tried: an old position (it says it is still finding the location, and doesn't use the old one) and approximate location, on both, and an inaccurate position on Android.
