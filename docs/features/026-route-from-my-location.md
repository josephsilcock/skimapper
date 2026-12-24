---
status: idea
release: first
---

# Plot a route from my location

Use where I am as the start of a route, so that I don't have to work out which run or lift I'm nearest to and choose it myself.

This follows [feature 006](006-my-location.md), which shows my position and finds the runs and lifts I could start from, and [feature 004](004-plot-route.md), which plots routes between two chosen ends. Today I have to choose the start from search, and it can only be the top or bottom of a named run or lift.

Things to settle:

- Whether my location is the start unless I choose another, as in Citymapper, and how the **From** button offers it. Today it says "Choose a start" and opens [search](003-search.md).
- How to choose between several nearby places to start. The closest may not give the best route, and a route may need to join a run partway down. Starting places can be unnamed runs and lifts, which search doesn't find.
- Whether the [limit on difficulty](005-difficulty-limits.md) rules out starting places. In feature 005 it covers what a route skis, not where it begins, but someone who is partway down a harder run has to ski the rest of it.
- Whether the route changes as I move, or stays as it was found until I ask again.
- Where the map looks. In feature 006 the location button centres on me, and a new route moves the map to show all of it.
- What to do when my location is unknown, inaccurate, or too far from any run or lift.
