---
status: idea
release: first
---

# Plot a route with freeride runs

Let me choose to use freeride runs in routes, such as to get from Verbier to Nendaz. They are off by default, so that a route never sends me down one I didn't ask for.

This follows [feature 140](140-show-freeride-runs.md), which shows them on the map, and extends the limit in [feature 005](005-difficulty-limits.md).

Already decided, on the side of safety:

- **What counts.** Every run in the freeride part of the resort file, including those named "itinéraire", such as Jean Blanc in Verbier. A limit of Red never allows Jean Blanc, although the source calls it intermediate.
- **Where to choose it.** "Hardest runs" gets one more choice at the end: "No limit, with freeride runs". In the new layout of [feature 110](110-map-with-a-sheet.md#design), those choices open in the sheet, from planning and from the limit's button in the steps' heading (part 151). Before that part is built, they are in today's menu. Nothing is added to the main screen. It can't be combined with a limit such as Red, because the app doesn't know how hard a freeride run is.
- **It asks first.** Choosing it shows a warning that freeride runs aren't groomed, that they may not be marked, patrolled or made safe from avalanches, and that routes may then use runs of any difficulty. Nothing changes unless I confirm. The warning is in the sheet, in place of the choices, and closing it or going Back on Android means no. This can't be skipped or turned off.
- **It is never remembered.** After the app is closed, or after the route is cleared (**Clear route**, or the cross that replaces it), the limit goes back to the one chosen before. Conditions change from day to day.
- **When only a freeride run would give a route,** the app says so and doesn't turn them on: "No route without freeride runs, which aren't groomed and may not be safe from avalanches. There is one if you choose No limit, with freeride runs." This message is in the sheet, in place of the steps. [Feature 114](114-planning-shortcuts.md) adds a button that chooses the limit that would help. Here it has to show the same warning first, or be left out.
- **Only when needed.** If there is a route without them, that is the route, even if a freeride run would be quicker. If not, it is the quickest route with time on freeride runs counted ten times over.
- **Walking links from the freeride part** of the resort file are used only when this is chosen.
- **The route says so.** The sheet's heading says "5 steps, with freeride runs" at every height and text size, so a screen reader announces it. If the heading also counts lifts, runs and walks by then, freeride runs are counted by themselves. Above the steps is a warning with how many metres are freeride, and advice to check that they are open and to read the avalanche bulletin. The warning's first sentence also shows at the sheet's low height. On a route from "My location", that warning comes first and this one second, and both show at low. Each such step says "Freeride run, not groomed". A freeride step never merges with an ordinary one of the same name, and stays dashed on the map.
- **As a start or end.** The top and bottom of a freeride run can now be chosen, and are named as freeride. Choosing one doesn't allow the route to use it.

Why "only when needed", from the OpenSkiData files of 23 December 2026, for routes between the ends of named runs and lifts:

| | Verbier | Crans-Montana |
|---|---|---|
| Routes that need a freeride run | 28,518 of 154,056 | 3,034 of 14,762 |
| Routes that don't, but would be quicker with one | 27,942 | 808 |
| Of those that need one, the quickest has over 100 metres more freeride than it has to | 21,558 | 2,581 |
| The same, when freeride time counts ten times over | 692 | 3 |
| What that costs in the middle case, at the rough speeds that routes use now | 8 minutes | 38 seconds |

These count Jean Blanc as freeride. It is why so many of Verbier's routes would be quicker with one: they used it as a red run before feature 032. No route between other places needs it. With "only when needed", they keep the ordinary way, which is up to about 11 minutes longer at those rough speeds.

Things to settle:

- An example for the tests. On the trial with Creblet added, "Top of Creblet" to "Bottom of Mayentzet" should have no route without it, and 5 steps with it: Creblet, Route des Ruinettes, Combe, Unnamed run and Walk (about 20 metres).
- An app left open in the background overnight keeps the choice. Decide whether it should end each day too.
- Someone who wants to ski a freeride run for its own sake gets the ordinary way down if there is one. Decide whether that matters. Jean Blanc is the clearest case, because a route would never use it.
- [Feature 113](113-steps-and-route-line.md) draws each step in its run's own colour, with a symbol, and walks as dots. A freeride step needs its own line and symbol, which can't be mistaken for a walk, a lift or a piste.
