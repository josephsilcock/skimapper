---
status: idea
release: first
---

# Show run and place names properly

Give each run its own name, and make sure the map can draw every character in the names it shows.

This follows [feature 023](023-package-resorts.md) and changes only the resort job and its data. It comes before [feature 027](027-show-packaged-resorts.md), so that the apps never show the names as they are now.

Things to settle:

- OpenSkiData can give one run several names joined with commas, such as "skitour: Arolla - Verbier, randonnée à ski: Arolla - Verbier, Les Profs". The hand-made file kept only the run's own name, "Les Profs". The own name is often last, but not always marked, and some runs have only the name of a ski touring route.
- The packaged font has only characters 0 to 255. Three Verbier runs have "œ" in their names, which needs the next file of the same font. It has to be downloaded, so ask the maintainer first.
- Resorts in other countries will need more characters, in place names as well as run and lift names. The job should find out which, include those font files, and fail if one is missing. Feature 023 only warns, and doesn't look at place names.
- Changing names must not change any run's ID. The ID list from [feature 024](024-stable-resort-ids.md) uses names to recognise runs.
