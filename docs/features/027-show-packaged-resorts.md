---
status: idea
release: first
---

# Show the packaged Verbier in the apps

Show the resort job's Verbier in both apps, in place of the trial format and hand-made files from feature 017. Skiers then see the whole linked ski area, from Bruson to Thyon, instead of a small part of it.

This follows [feature 023](023-package-resorts.md), which makes the package, [feature 028](028-resort-names.md), which gives each run its own name, and [feature 031](031-name-characters.md), which adds the characters that the map's font doesn't have. Until it is done, both apps keep using the hand-made files.

Things to settle:

- The apps hold the base map's area in code (`BaseMap` in the core). It has to come from the package's manifest instead.
- The smallest zoom is also fixed in code. At that zoom the whole of Verbier is about 620 points wide, which doesn't fit on a phone.
- Finding a route must still be quick on a phone, with about seven times as many runs and lifts. The core finds routes for the trial in under 100 milliseconds.
- How the package gets into the apps. Feature 023 doesn't commit packages, because the base map is 12 MB and this is a public Git repository, but CI and anyone building the apps need Verbier's. [Feature 021](021-deliver-resort-data.md) will put packages online.
- Where the shared style, fonts and icons live once the hand-made files are gone. The Android app includes everything in `resorts/`, and the job reads them from `resorts/verbier/`.
- The core's and Maestro's tests expect the trial's area, names and route.
