---
status: built
release: first
---

# See where I am

See where I am on the map, and which run or lift I'm nearest to, so that I don't have to work it out myself.

[Feature 026](026-route-from-my-location.md) adds plotting a route from there with [feature 004](004-plot-route.md).

## Spec

### Problem

A skier who has stopped on the mountain wants to know where they are. Signs are often out of sight, and pistes look alike. Without this, the map shows the resort but not the skier, so they have to match what they see to the map.

### Behaviour

**The button.** A round button with the platform's usual location symbol sits over the bottom right corner of the map. Its label for screen readers is "Show my location". It is there whenever the map is.

**Permission.** The app asks only when the user taps the button or chooses "My location" as the start of a route ([feature 026](026-route-from-my-location.md)), never on opening. It asks for precise location while the app is in use. On iPhone, the prompt gives this reason: "Shows where you are on the map and the nearest run or lift, and finds routes from there. Your location stays on this iPhone."

**Tapping the button** when location is allowed:

- Shows the user's position, and moves the map once to centre on it. The map zooms in to level 15, or less if the nearest run or lift would otherwise be out of view (since [feature 092](092-whole-resort-map-polish.md)), or stays as it is if it is already closer.
- Scrolls the list to the top, where the "Your location" section is, below any "Selected" section.
- Leaves the selected item, the route, its ends and the limit as they are.
- Doesn't make the map follow the user. Tapping again centres it again. If there is no position yet, the map moves when the first one arrives, unless the user has done something else with the map since tapping, as described below. If the precise position is over 60 seconds old, the map moves to it at once, and once more when a new position arrives, with the same exception.

**What moves the map.** Search, the route and this button can all move it, and the latest one wins:

- A tap that is still waiting for a position no longer moves the map once the user moves the map or chooses a search result, including a start or end. The same goes once the map moves to a new route, or back to the opening view or the whole route after **Clear** or **Clear route**. The section still updates, and the result of the tap is still announced.
- Opening search, typing, **Cancel**, or a new limit that leaves the map alone doesn't affect a waiting tap.
- A tap while a route is being found moves the map to the user, and then the route moves it again once it is found, as in feature 004.
- After a tap, **Clear** and **Clear route** move the map as they do in features 003 and 004, not back to the user.
- New positions never move the map without a tap.

**On later openings,** if location is already allowed, the position and section appear without a tap. The map still opens on the whole resort, and doesn't move until the user taps the button.

**On the map,** the position is a blue dot with a white edge, above everything else, including the route's "Start" and "End" markers. A pale blue circle around it, with a dashed blue edge, shows how accurate it is. The circle and its edge are drawn under the runs and lifts. If the accuracy is worse than 100 metres, only the circle is drawn, and tapping the button centres the map without zooming.

**The "Your location" section** is above the "Route" section, and below feature 003's "Selected" section when there is one. It appears only once location is allowed, or after a tap that couldn't show it. It says, for example, "Nearest: Combe, Run, Red (intermediate)" and "About 10 metres away". It updates as the user moves. It can leave little room for the "Route" section on a small screen. After a start or end is chosen, the list then scrolls on to it, as in feature 004.

**The nearest run or lift** is worked out in the core, as the most sensible place to start from:

- For a lift, distance is measured to its bottom station, because nobody can get on halfway. Passing under a lift doesn't count.
- For a run, it is measured to the closest place anywhere along it. A run doesn't count if that place is its very end, because there is nothing left to ski.
- The bottom of a lift counts as 20 metres closer than it is, because runs often end or pass beside it. If two still tie, a lift comes before a run, then the lower ID.
- Only places within 500 metres, measured without the 20 metre allowance, count.

The distance shown is a straight line, rounded up to the next 10 metres, and at least 10. It has no direction, line or instruction, because the ground between may not be safe to ski.

**States.** All of these are in the "Your location" section, except the first.

| State | What the user sees |
|---|---|
| Never asked, or refused earlier and not tapped since opening | Only the button. No section and no message |
| Refused, or not allowed by the phone | After a tap: "SkiMapper can't see your location. You can allow it in Settings." and **Open Settings**. If the system can still ask, a tap shows its prompt first |
| Location turned off for the whole phone | After a tap: "Location is turned off on this phone. You can turn it on in Settings." Android has **Open Settings**, which opens the location settings. iPhone has no button, because apps can't open that page |
| Waiting for the first position | "Finding your location…" After 30 seconds: "Still finding your location. This can take longer indoors." It keeps trying |
| Only approximate location allowed | The circle, and "Your location is approximate. Allow precise location in Settings to see the nearest run or lift." and **Open Settings** |
| Precise location allowed, but accuracy worse than 100 metres | The circle, and "Your location isn't accurate enough yet to show the nearest run or lift." |
| Nothing within 500 metres | The dot, and "No runs or lifts within 500 metres." |
| Outside the base map's area | "You're outside the area of this map." Nothing is drawn, and tapping doesn't move the map |
| No update for over 60 seconds | The dot turns grey, and "Last updated just now" changes to "Last updated 1 minute ago" and so on, until a new position arrives. The row is there whenever there is a position, since [feature 042](042-small-polish.md) |
| Offline | No difference from online, except that the first position can take longer |
| Map fails to load | No button. If location is already allowed, the section still works, and so do search and the route |
| Resort loading, can't be read, or empty | No button or section, and location isn't used |

After **Open Settings**, the app checks again when the user comes back, and shows the right state without another tap. If permission has been taken away, the position disappears.

### Technical limits

- **Platform only.** Use Core Location on iPhone and `LocationManager` on Android. Don't use Google Play services, a new library, or MapLibre's own location display, which would ask for permission by itself on iPhone.
- **Core.** The apps pass the core each position, its accuracy and time, and whether location is allowed. The core decides the state, words, nearest place and what to draw. Permission prompts and location updates stay in the apps.
- **For feature 026,** the core's search returns every run or lift that qualifies, best first, each with its ID, its distance, and the place on its line, including which two points of the line it falls between. The screen uses only the first. Don't build anything else for routing here.
- **Drawing.** The dot and circle are a new source and layers in `style.json`, filled with the core's GeoJSON. Update the package's version and checksums. `resort.json` doesn't change.
- **Privacy.** A position is kept only in memory. Don't log it, save it with the screen's state, add it to diagnostics, or put it in a request or error message.
- **Battery.** Updates run only while the app is on screen, and stop when it goes to the background or the phone is locked. No background location permission or mode.
- **Android manifest.** It currently removes both location permissions. Declare them instead, and correct its comment and the one in `docs/development.md`. Ask for both together, as Android requires. Support Android 8 onwards, where there may be no combined ("fused") source and the app has to use GPS and network positions itself.
- **With search and the route.** The core decides whether a change to search or the route cancels a waiting tap. The apps tell it about each change.

**Tests**

- Matching controls have the same identifier in both apps: `my-location`, `location-nearest`, `location-message` and `open-settings`.
- Add a "Location: drawn" or "not drawn" row, `drawn-location`, to the diagnostics section, and describe it in `docs/development.md`.
- Maestro allows every permission unless told otherwise, so existing flows must launch with location denied. Set positions with its `setLocation`. If it can't deliver one to `LocationManager` or the simulator, add a debug launch option that supplies a position, and describe it with the others. Release builds must ignore it.

### Acceptance criteria

Check each one on both the iOS Simulator and the Android emulator, with the Verbier package. Positions are latitude, longitude.

1. On first opening there is no permission prompt and no "Your location" section, and the button is on the map. Tapping it shows the system's prompt, which offers use only while the app is open, not all the time.
2. At 46.0931, 7.2508, allowing location and tapping the button centres the map on a blue dot on the Combe run. The section says "Nearest: Combe, Run, Red (intermediate)" and "About 10 metres away".
3. At 46.0936, 7.2336 the nearest is "Médran 2, Lift". At 46.0923, 7.2432, almost under the middle of the Médran 4 lift, it is "Hattey, Run, Red (intermediate)". The section changes between them without a tap.
4. At 46.0950, 7.2200 the dot is drawn and the section says "No runs or lifts within 500 metres." At 46.2044, 6.1432 it says "You're outside the area of this map.", and tapping the button doesn't move the map.
5. After refusing, the section says "SkiMapper can't see your location. You can allow it in Settings." **Open Settings** opens the app's settings. After allowing it there and returning, the position appears. The map, search, route, key and list work throughout.
6. With only approximate location allowed, the section says so, offers **Open Settings**, and names no run or lift.
7. After closing and reopening with location allowed, the position appears without a tap or prompt, and the map opens on the same view as before this feature. After panning away, the map stays there as positions arrive, until the button is tapped. The same goes for choosing Combe from search, or a route: the map stays there as positions arrive, and tapping the button centres it on the user and keeps the selected run or the route.
8. With VoiceOver and TalkBack, someone can find the button, use it, and hear the nearest run or lift. At the largest system text size, and in landscape, the button and the whole section can be reached and nothing is cut off.

The Maestro flow covers criteria 1 to 4, the refusal message in 5, and 7 on both apps with the network blocked, still passes its existing checks, and finds 0 network requests. Check the rest by hand and record the results in the pull request, with a screenshot of the dot from each app.

Core tests cover every state in the table, the 30 and 60 second changes, accuracy at and just over 100 metres, and each rule for the nearest place: under a lift, at the end of a run, a run beside a lift's bottom station, ties, 500 metres exactly, and a place between two points of a line. They also cover each rule for what cancels a waiting tap. One checks the order of the full list for feature 026.

### Non-functional needs

- **Performance.** Once the phone has a position, it is on the map within a second. Finding the nearest place takes under 50 milliseconds in a core test with a made-up resort of 1,000 runs and lifts, once warmed up. Feature 017's opening times still apply, and opening never waits for a position.
- **Accessibility.** The first result or message after a tap is announced. If that came from a precise position over 60 seconds old, its age is announced too, and so is the next up-to-date result. Later movement isn't, so that a screen reader doesn't talk constantly. The button is at least 44 points on iPhone and 48 dp on Android. Grey and blue dots are also told apart by the words in the section.
- **Privacy and network.** One new permission, location while in use. Nothing leaves the phone, and there are no network requests.
- **Analytics.** No events. Feature 009 must not collect positions or the nearest run or lift without its own decision.
- **Cost.** None. No new library or service.

### Out of scope

- Plotting a route from the user's position (026)
- Following the user, showing which way they face, and guidance on a route (011)
- Knowing that the user is riding a lift
- Location in the background, history, and sharing a position
- Showing people outside the map which way the resort is
- A switch in the app to hide the position. The phone's settings do this
- Allowing for height or the terrain between the user and a run

### Assumptions

- A button that centres the map once, a position that appears by itself once allowed, and asking only when needed follow Citymapper.
- The numbers are starting points, to be adjusted after use on a mountain: 100 metres accuracy, 500 metres reach, a 20 metre allowance, and the 30 and 60 second waits.
- Someone riding a lift may be told about a run underneath it. That is acceptable until guidance (011).
- Two runs side by side can be closer together than the position is accurate, so the nearest one can be wrong. The circle on the map shows this.
- `BaseMap.AREA` decides what is outside the map, as it already limits the camera.
- The positions in the criteria suit the current Verbier package. Feature 023 replaces it, and may need new ones.
- Google Play requires Android's new [location button](https://developer.android.com/guide/topics/permissions/private-alternatives/location-button) in apps that target Android 17 and need precise location only for a moment. This app shows it continuously, so the ordinary prompt should be right. The button also needs an experimental library. Check the policy again before the first store release.
- Simulators can't show real accuracy or battery use. A check on real phones outdoors should follow, but doesn't hold up this feature.

## QA

Checked on 26 December 2026 from `main` at a187a98, using debug builds with the network blocked: the Android emulator (Android 17) and the iOS Simulator (iOS 27). No real phone was used, and screen readers were checked by reading their captions or logs, not by listening.

**Result: not fully tested.** Nothing failed. The status stays `built` because one part of criterion 5 couldn't be tested on iPhone.

| Criterion | Android | iPhone | What was seen |
|---|---|---|---|
| 1. First opening and prompt | Pass | Pass | The prompt doesn't offer "all the time" |
| 2. On Combe | Pass | Pass | |
| 3. Nearest changes | Pass | Pass | Médran 2, then Hattey, without a tap |
| 4. Far from a run, and off the map | Pass | Pass | |
| 5. Refusing, then allowing | Pass | **Not fully tested** | See below |
| 6. Approximate location | Pass | Pass | |
| 7. Reopening, panning, selecting | Pass | Pass | The map stays put until the button is tapped |
| 8. Screen reader, large text, landscape | Pass | Pass | The nearest run is announced |

**Not tested:** that **Open Settings** opens SkiMapper's own page on iPhone. On the simulator it opened the main Settings list every time, including after a restart. A small test app that does nothing but make the same standard iOS call landed there too, so this looks like the simulator and not SkiMapper. To check it, refuse location on a real iPhone and tap **Open Settings**. The rest of criterion 5 passed on iPhone: the message is right, the app works while refused, and after allowing location in Settings and returning, the position appeared.

Also tried: a position over a minute old turns grey with "Last updated 1 minute ago" and recovers, on both. On Android only: location switched off for the whole phone, and accuracy just over 100 metres.

Found outside these criteria: on Android, rotating the phone after tapping the button returns to the whole resort ([feature 040](040-keep-map-position.md)). Small points are in [feature 042](042-small-polish.md).
