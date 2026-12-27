---
status: idea
release: first
---

# Plot a route with freeride runs

Let me choose to use freeride runs in routes, such as to get from Verbier to Nendaz. They are off by default, so that a route never sends me down one I didn't ask for.

This follows [feature 140](140-show-freeride-runs.md), which shows them on the map, and extends the limit in [feature 005](005-difficulty-limits.md).

Already decided, on the side of safety:

- **Where to choose it.** The menu behind "Hardest runs" gets one more choice at the end: "No limit, with freeride runs". Nothing is added to the main screen. It can't be combined with a limit such as Red, because the app doesn't know how hard a freeride run is.
- **It asks first.** Choosing it shows a warning that freeride runs aren't groomed, that they may not be marked, patrolled or made safe from avalanches, and that routes may then use runs of any difficulty. Nothing changes unless I confirm. This can't be skipped or turned off.
- **It is never remembered.** After the app is closed, or after **Clear route**, the limit goes back to the one chosen before. Conditions change from day to day.
- **When only a freeride run would give a route,** the app says so and doesn't turn them on: "No route without freeride runs, which aren't groomed and may not be safe from avalanches. There is one if you choose No limit, with freeride runs." A button that chooses it for me, if there is one by then, has to show the same warning first.
- **Only when needed.** If there is a route without them, that is the route, even if a freeride run would be quicker. If not, it is the quickest route with time on freeride runs counted ten times over.
- **Walking links from the freeride part** of the resort file are used only when this is chosen.
- **The route says so.** The status line says "5 steps, with freeride runs", so a screen reader announces it. Above the steps is a warning with how many metres are freeride, and advice to check that they are open and to read the avalanche bulletin. Each such step says "Freeride run, not groomed". A freeride step never merges with an ordinary one of the same name, and stays dashed on the map.
- **As a start or end.** The top and bottom of a freeride run can now be chosen, and are named as freeride. Choosing one doesn't allow the route to use it.

Why "only when needed", from the OpenSkiData files of 23 December 2026, for routes between the ends of named runs and lifts:

| | Verbier | Crans-Montana |
|---|---|---|
| Routes that need a freeride run | 29,170 of 157,212 | 3,034 of 14,762 |
| Routes that don't, but would be quicker with one | 8,133 | 808 |
| Of those that need one, the quickest has over 100 metres more freeride than it has to | 22,010 | 2,581 |
| The same, when freeride time counts ten times over | 708 | 3 |
| What that costs in the middle case, at the rough speeds that routes use now | 8 minutes | 38 seconds |

Things to settle:

- An example for the tests. On the trial with Creblet added, "Top of Creblet" to "Bottom of Mayentzet" should have no route without it, and 5 steps with it: Creblet, Route des Ruinettes, Combe, Unnamed run and Walk (about 20 metres).
- An app left open in the background overnight keeps the choice. Decide whether it should end each day too.
- Someone who wants to ski a freeride run for its own sake gets the ordinary way down if there is one. Decide whether that matters.
- If routes are drawn in each run's own colour by then, freeride steps need their own look, which can't be mistaken for a walk.
