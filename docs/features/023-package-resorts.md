---
status: idea
release: first
---

# Package resorts for the apps

Have the job from feature 020 make everything the app needs for a resort, not only its runs and lifts. That means the base map, style, fonts, icons and a manifest with checksums. Then show the job's Verbier in both apps, in place of the trial format and hand-made files from feature 017.

This follows [feature 020](020-prepare-resort-data.md) and comes before [feature 021](021-deliver-resort-data.md).

Things to settle:

- The apps hold the base map's area in code (`BaseMap` in the core). It has to come from the resort's files instead.
- Verbier's whole ski area is much bigger than the trial one. Its base map must stay under the Worker's 25 MiB limit for one file, and finding a route must still be quick on a phone.
- Place, run and lift names may need characters that the packaged font doesn't have.
- OpenSkiData can give one run several names joined together. The hand-made file kept only the run's own name.
- Each resort file needs the `country` field from feature 002, if feature 020 was merged without it.
