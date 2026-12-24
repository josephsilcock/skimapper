---
status: needs-input
release: first
---

# Draw every character in names

Make sure the map can draw every character in the run, lift and place names it shows.

This follows [feature 028](028-resort-names.md), which gives each run its own name, and changes the resort job and its data. It also adds a font file to `resorts/verbier/`, which both apps include. It comes before [feature 027](027-show-packaged-resorts.md), so that the apps never show a name with a missing letter.

Things to settle:

- The packaged font has only characters 0 to 255. Three Verbier runs have "œ" in their names: one "Cœur inférieur" and two "Cœur supérieur". That needs the next file of the same font, characters 256 to 511.
- Resorts in other countries will need more characters, in place names as well as run and lift names. The job should find out which, include those font files, and fail if one is missing. Feature 023 only warns, and doesn't look at place names.
- Font files are kept in `resorts/verbier/`, which both apps include, so adding one changes the apps' package and needs its manifest updated.

## Questions

1. **May we download one more file of the font the project already uses?** It is Noto Sans Regular, characters 256 to 511 (`256-511.pbf`), from [protomaps/basemaps-assets](https://github.com/protomaps/basemaps-assets) at commit `028c18f`, the same source and version as the file already in the repository. It is needed to draw "œ". The present file is 76 KB, and this one is probably of a similar size, though that hasn't been checked. It is under the same SIL Open Font License, costs nothing, and would be committed to the repository.

   Recommended answer: yes, that one file now. Ask again when a resort needs others.
