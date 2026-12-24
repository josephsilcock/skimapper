---
status: idea
release: first
---

# Keep resort IDs the same between builds

When a resort is built again from newer data, give each run and lift the same ID it had before, even if someone has edited it in OpenStreetMap. Saved places, shared routes and live lift data all depend on this.

OpenSkiData's own IDs change when a run is edited, so the job has to recognise a run or lift from the last build in other ways, such as its line and name. It should say which ones are new, gone or uncertain, and never give an old ID to something else.

This follows [feature 023](023-package-resorts.md) and comes before [feature 021](021-deliver-resort-data.md), so that the IDs are stable before anything is published.
