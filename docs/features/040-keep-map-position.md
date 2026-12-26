---
status: ready
release: first
---

# Keep the map's position when an Android phone is rotated

On Android, rotating the phone should leave the map where the user put it, as it does on iPhone.

Found while testing [feature 002](002-resort-map.md) and [feature 006](006-my-location.md). It isn't one of their criteria.

**Severity: medium.** Someone who has zoomed in on where they are loses their place when they turn the phone.

**Where:** Android only.

**Steps**

1. Allow location at 46.0931, 7.2508 and tap "Show my location". The map moves to zoom 15 on the blue dot. Moving the map by hand instead gives the same result.
2. Rotate the phone.

- **Expected:** the map stays centred on the same place at the same zoom. On iPhone it does.
- **Actual:** the map goes back to the view of the whole resort, at about zoom 11.9.
