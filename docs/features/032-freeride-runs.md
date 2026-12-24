---
status: idea
release: first
---

# Freeride runs

Let me choose to use freeride runs, which are marked on the piste map but not groomed. They are off by default, so that a route never sends me down one I didn't ask for.

Without them, some resorts are partly cut off. In Verbier they are the only ways down to Tortin and Nendaz, so the app can find a route from Nendaz to Verbier but not back. In Crans-Montana, the only way down from the top of Toula is one.

This follows [feature 005](005-difficulty-limits.md), which adds the difficulty limit, and [feature 027](027-show-packaged-resorts.md), which shows the full resorts in the apps.

Things to settle:

- When there is no route without a freeride run, but there is one with it, the app should say so and not turn them on by itself.
- How this works with the difficulty limit. OpenSkiData gives these runs the difficulty `freeride` in place of an ordinary one, so the app can't say how hard they are.
- Whether to show them on the map when they are off, and how to draw them so that nobody mistakes them for groomed runs.
- What to warn people about, such as avalanche risk.
- The resort file format has no value for freeride. [Feature 020](020-prepare-resort-data.md) leaves these runs out, together with those marked `extreme`. Decide separately whether `extreme` runs stay out.
- The lower limits set for Verbier and Crans-Montana in `resort-data/` may no longer be needed.
