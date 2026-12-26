---
status: ready
release: first
---

# Keep the route after going Back out of the Android app

On Android, leaving the app with Back should keep the chosen start, end and route, as leaving with Home does.

Found while testing [feature 004](004-plot-route.md). It isn't one of that feature's criteria.

**Severity: medium.** A skier has to choose the route again, perhaps with gloves on and in the cold. It is easy to do by accident, because dragging the map from the left edge of the screen counts as Back.

**Where:** Android only. iPhone has no Back.

**Steps**

1. Choose "Bottom of Médran 2" as the start and "Bottom of Mayentzet" as the end.
2. Press Back, or drag inwards from the left edge of the map.
3. Open SkiMapper again from the home screen.

- **Expected:** the route is still there, as it is after pressing Home.
- **Actual:** the section says "Choose a start" and "Choose an end". Android still had the app running, but its screen had been closed.

The limit is kept, because it is stored. Losing the route after the app itself is closed is by design.
