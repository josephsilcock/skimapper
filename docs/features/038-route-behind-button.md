---
status: ready
release: first
fixes: "004"
---

# Keep the whole route clear of the location button

When a route is shown, no part of it should be hidden behind the "Show my location" button.

This also fixes [feature 026](026-route-from-my-location.md), which failed QA for the same reason.

**Severity: low.** The route and steps are right, and moving the map uncovers the hidden part. But when starting from "My location", the hidden part is the start, which is what a skier looks for first.

**Where:** Android and iPhone, in portrait at the normal text size. On a small iPhone the button hid much less.

**Steps, for feature 004's criterion 4**

1. Choose "Bottom of Médran 2" as the start and "Bottom of Mayentzet" as the end, with no limit.
2. Look at the bottom right of the map.

- **Expected:** the whole line is in view.
- **Actual:** the button covers the line where it leaves the top of Médran 2 and follows Mix.

**Steps, for feature 026's criterion 2**

1. Put the phone at 46.0931, 7.2508 and allow location.
2. Choose "My location" as the start and "Bottom of Mayentzet" as the end.

- **Expected:** all of the line is in view, starting beside the blue dot.
- **Actual:** the button partly covers the Start marker and the blue dot.
