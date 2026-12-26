---
status: qa-passed
release: first
---

# Draw every character in names

Make sure the map can draw every character in the run, lift and place names it shows.

This follows [feature 028](028-resort-names.md), which gives each run its own name, and changes the resort job and its data. It also adds a font file to `resorts/verbier/`, which both apps include. It comes before [feature 027](027-show-packaged-resorts.md), so that the apps never show a name with a missing letter.

## Spec

### Problem

The map draws letters from font files in the package. Each file holds 256 characters, and the package has only the first, 0 to 255. "œ" is character 339, so the map can't draw it. Three Verbier runs need it: one "Cœur inférieur" and two "Cœur supérieur".

The job only warns about this, and doesn't look at place names on the base map at all. The next resort, perhaps in another country, could reach skiers with letters missing.

Skiers see no change yet, because the apps' present Verbier has none of these names. The first person to notice is the maintainer, who gets a complete package or a clear failure.

### What gets built

1. **One more font file**, in the shared folder that both apps and every package use.
2. **A check in the job's `package` command** that stops if the font can't draw a run, lift or place name. It replaces today's warning.
3. **Updated instructions** in `docs/development.md`.

### The font file

The maintainer has approved downloading this one file, and committing it:

| | |
|---|---|
| Font | Noto Sans Regular, characters 256 to 511, under the SIL Open Font License |
| Source | `fonts/Noto Sans Regular/256-511.pbf` in [protomaps/basemaps-assets](https://github.com/protomaps/basemaps-assets), commit `028c18f713baecad011301ff7a69acc39bcc2ae7` |
| Goes in | `resorts/verbier/fonts/NotoSansRegular/256-511.pbf` |
| Size | 127,726 bytes |
| `git hash-object` gives | `f0302889321b2fb9f83e13b5df1a9a6b0b10e6f3` |

Check the size and hash before committing it. Then give `resorts/verbier/` a new version with `tools/update-manifest.sh`. The licence file is already there, and the style needs no change.

**Any other font file needs the maintainer's approval first.** The job never downloads one.

### Which names are checked

| Names | Where the job finds them |
|---|---|
| Runs and lifts | Every name in the package's `resort.json` |
| Places | The text that the style's layers show from the base map. Today that is `name` in the `places` layer |

**Find the place names from the style**, so that a later change to it is checked too. For each layer that shows text from the base map, read its `source-layer` and `text-field`. If `text-field` isn't a plain `["get", "<field>"]`, stop and say that the job can't tell what the layer shows. Don't apply the layer's `filter`: check the names of everything in that source layer. That is slightly too strict, but simple and safe.

**Check the tiles from zoom 7 to 15.** The apps can't zoom out past `BaseMap.MIN_ZOOM`, which is 11, but MapLibre also loads tiles four zooms lower to have something to show quickly. Work the 7 out from `MIN_ZOOM`, so that it follows when feature 027 changes that. Tiles further out hold names from all over the world, such as "Москва" and "日本", which the apps never show.

### What counts as drawable

For every character in those names, and every font that the style names:

1. The font file for the character's range must be in the package.
2. The file must have a drawing for that character. A font file can exist without having every character in its range. Spaces, control characters and invisible formatting characters don't need a drawing, but still need rule 1.

Characters above 65,535 count as missing, because the font files stop there.

### When something is missing

The job stops for that resort, exits with an error and leaves the last good package alone. With several resorts, it carries on with the others and fails at the end, as it does for other checks. It reports everything that is missing at once:

- each missing character, with its code, such as "œ (U+0153)"
- the font file to add, such as `fonts/NotoSansRegular/256-511.pbf`, or that the font has no drawing for the character, so another file of this font won't help
- the names that need it: a run or lift as the job describes it now, and a place by its name and the lowest zoom checked where it appears. List each place name once, show at most 20 names for each character, and say how many more there are

It points to `docs/development.md`, which says where font files come from, to ask the maintainer before downloading one, and to update the manifest afterwards.

### Other states

| State | What happens |
|---|---|
| Every character can be drawn | No message. The package is made as now |
| A run, lift or place has no name | Nothing to check |
| No layer shows text from the base map | Only run and lift names are checked |
| The base map's header is right, but its contents can't be read | The job says the base map is damaged and gives the command that cuts it again |
| A font file can't be read | The job names the file and says to restore it from Git |
| Offline | No change. The `package` command never uses the network |
| Slow | The existing "checking" message covers it |
| In the apps | No new states or screens |

### Acceptance criteria

1. The font file is in `resorts/verbier/` with the size and hash above, and the manifest has a new version and the right checksums. No other font file is added.
2. With the existing base maps and no network, `package` makes all three resorts with no warning about characters. Each package has both font files. The pull request gives their sizes.
3. With the new font file removed from a copy of the shared folder, packaging Verbier fails. It names "œ (U+0153)", `256-511.pbf` and the three "Cœur" runs, and leaves the last good package unchanged. Arolla and Crans-Montana are still made.
4. In tests, each of these stops the package with a clear message: a place name at zoom 7 or closer that needs a missing file, a character whose file is there but has no drawing for it, a base-map text layer whose `text-field` the job can't follow, a base map with damaged contents, and a damaged font file.
5. In tests, a place name found only at zoom 6 or further out doesn't stop the package. Neither does a control or invisible character whose font file is there.
6. Tests in CI check every run and lift name in the committed `resort-data/` files, and every place name in the trial base map, against the committed font.
7. Both apps still pass the existing Maestro test with the new package. As a check that isn't committed, one run in the trial package is renamed "Cœur supérieur". Both the iPhone and Android apps then draw "œ" in its label on the map. The pull request has a screenshot from each.
8. `docs/development.md` describes the check, both font files and how to add another. It no longer says that this is only a warning or that place names are checked by hand. CI passes.

### Non-functional needs

- **Speed and memory.** Making all three packages still takes under a minute on a laptop, with 2 GB of memory.
- **App size.** Both apps and every package grow by 128 KB. Font files are read only when a name needs them, so opening the map shouldn't get slower.
- **Security.** Treat the base map, font files and names as untrusted. Check offsets and lengths before using them, limit how much a compressed tile can expand to, and remove control characters before printing a name.
- **Privacy.** No personal details, machine names or local paths in committed files or packages.
- **Libraries.** None added. Reading names from the base map and characters from a font file needs only a small reader for their format, Protocol Buffers, and Java's own gzip.
- **Cost.** Nothing.
- **Accessibility.** No screen changes. Screen readers already read these names, because they don't use the map's font.
- **Analytics.** None.

### Out of scope

- Showing the job's Verbier in the apps, changing the minimum zoom, or moving the shared style and fonts: feature 027
- Font files for any other characters
- Downloading font files automatically
- Leaving out font files that a resort doesn't need
- Languages that need more than the right characters, such as Arabic or Hindi, where letters join or change shape, and Chinese, Japanese and Korean, which MapLibre may draw with the phone's own fonts. The first resort that needs one has to settle this
- Translating place names, or changing any name to avoid a character

### Assumptions

- **This is enough for the first three resorts.** Their base maps and resort files were scanned for this spec. From zoom 6 to 15, no place name needs a character above 255. In the run and lift names, only the three "Cœur" runs do.
- **Every package gets every shared font file.** Only Verbier needs the new one today, but 128 KB is little beside base maps of 2 to 12 MB, and choosing files for each resort adds code. Change this if the fonts grow a lot.
- **The new file is larger than the question guessed.** The question said it was probably about 76 KB, and it is 128 KB. The maintainer approved this exact file, so this doesn't need asking again.
- **A missing font file is treated as serious.** It might hide more than one letter, because MapLibre asks for a whole file at a time. This wasn't tested, and is another reason to stop rather than warn.
- **MapLibre's four zooms** are the default in its [Android documentation](https://maplibre.org/maplibre-native/android/api/-map-libre%20-native%20-android/org.maplibre.android.maps/-map-libre-map/set-prefetch-zoom-delta.html), and neither app changes it. The iPhone app is assumed to do the same.
- **A far-off place can stop a package.** A zoom 7 tile covers a few hundred kilometres, so a name outside the resort may need another font file. That is acceptable, because the phone may load that tile too.
- **The words "Start" and "End" on a route** come from the core, not the data, and need only characters 0 to 255.

## QA

Checked on 26 December 2026 from `main` at a187a98, using debug builds with the network blocked: the Android emulator (Android 17) and the iOS Simulator (iOS 27). No real phone was used, and screen readers were checked by reading their captions or logs, not by listening.

**Result: passed.**

| Criterion | Result | What was checked |
|---|---|---|
| 1. Font file | Pass | Right size and hash |
| 2. Packaging | Pass | All three resorts are made with both font files and no warning about characters |
| 3. Missing font file | Pass | In a copy without it, Verbier fails and names "œ (U+0153)", `256-511.pbf` and the three "Cœur" runs. The last good package is unchanged and the other two resorts are made |
| 4 to 6. Tests | Pass | The job's 170 tests pass |
| 7. "œ" in the apps | Pass | With Combe renamed "Cœur supérieur" in builds that weren't kept, both apps draw the "œ" on the map, and searching for `coeur` finds the run. The Maestro flow passes on Android in CI, and on iPhone when run again for this check |
| 8. Documents and CI | Pass | |
