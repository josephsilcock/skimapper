---
status: qa-passed
release: first
---

# Package resorts for the apps

Have the job from feature 020 make everything the app needs for a resort, not only its runs and lifts. That means the base map, style, fonts, icons and a manifest with checksums. The job checks that each package is complete, has no file too big to publish, and can be read by the shared core.

This follows features [020](020-prepare-resort-data.md) and [024](024-stable-resort-ids.md), and comes before [feature 021](021-deliver-resort-data.md). The apps don't change yet. [Feature 028](028-resort-names.md) makes the names fit to show, and then [feature 027](027-show-packaged-resorts.md) shows the job's Verbier in both apps, in place of the hand-made files from feature 017.

## Spec

### Problem

The job makes only `resort.json`. The other files the app needs exist for one small part of Verbier, and were put together by hand. The user of this feature is the maintainer, who needs a package for each resort before the apps can show it (027) or it can go online (021). Skiers see no change yet.

### What gets built

- **A command that cuts a resort's base map** from Protomaps' map of the world.
- **A command that makes and checks a resort's package.** It never uses the network.
- **One optional field in the package's manifest,** giving the area the base map covers.
- **Updated instructions** in `docs/development.md`.

### What a package contains

It has the same layout as `resorts/verbier/`, so the core can read it as it is:

| File | Where the job gets it |
|---|---|
| `resort.json` | The committed `resort-data/<resort>/resort.json`, unchanged |
| `basemap.pmtiles` | The base map command |
| `style.json`, `fonts/`, `sprites/` | `resorts/verbier/`, unchanged, including the licence files |
| `manifest.json` | Made by the job |

**One shared style.** The job reads the style, fonts and icons from `resorts/verbier/` each time it runs. Don't move them, or copy them anywhere that is committed. Features 003, 004 and 006 are changing `style.json` on their own branches, and this way their changes reach every package without anyone copying them.

**The manifest** has the `version` and `files` it has today, plus an optional `baseMapArea` with `west`, `south`, `east` and `north` in degrees.

- The version is worked out from the paths and checksums in `files` and from the area, so the same contents always give the same version, and any change gives a new one.
- The core must still accept a manifest without `baseMapArea`, because the apps' present one has none. The core's code for breaking a package on purpose (`FaultyPackageSource`) must keep the field.
- Nothing in the apps uses the field until feature 027. `BaseMap` in the core stays as it is.

### Where the files go

| Folder | Contents | In Git? |
|---|---|---|
| `resort-data/.base-maps/` | One base map for each resort | No |
| `resort-data/.packages/<resort>/` | The finished packages | No |

Packages aren't committed. The three base maps come to 19 MB, and everything else in a package is already in the repository. Git keeps every version of a file for good, compressed files like these barely shrink, and everyone who clones this public repository would download all of them. Anyone can make the packages again with two commands. Feature 021 will put them online, and feature 027 decides how Verbier's gets into the apps until then.

An option changes where the base maps are kept, so that several worktrees can share them.

### Commands

The names are up to the implementer. Each command takes one resort ID, or does every resort if none is given.

**1. Cut the base map.** This needs the network, and [go-pmtiles](https://github.com/protomaps/go-pmtiles), which is Protomaps' own tool.

- The person running it gives the path to the tool and the date of a Protomaps build. The job doesn't download or install the tool. `docs/development.md` says which version to get, currently 1.31.2, and how to check its checksum.
- The area is the one in the resort's settings, plus a margin of 0.02 degrees to the east and west and 0.015 degrees to the north and south. That is about 1.5 kilometres, so the edge of the resort isn't at the edge of the map.
- It keeps every zoom, 0 to 15, as the trial map does.
- The new file replaces the old one only after it passes the base map checks below.

**2. Make the package.** This uses only files already on the computer. It doesn't need OpenSkiData's files, so a package can be made without another download. The job builds the package in a separate folder, checks it, and then puts it in place of the old one.

At the end it prints each file's size, the total and the version.

### Checks

If a check fails, the job says which resort, file and problem, exits with an error, and leaves the last good package alone. When doing all resorts, it carries on with the others and fails at the end, as the build command does.

1. **The base map is right.** From the file's header: it is a PMTiles version 3 file of vector tiles with zooms 0 to 15, it is as long as the header says, and its area is the resort's area plus the margin. If the area is different, the message says to cut the base map again, because the settings have changed since.
2. **Nothing is missing.** The style is valid JSON. Every address in it is inside the package. The font, icon and base map files it asks for are there, and so are the licence files. For fonts, that means the folder of each font the style names, with characters 0 to 255.
3. **Every file is at most 25 MiB** (26,214,400 bytes), the Cloudflare Worker's limit.
4. **The core can use it.** The core's own `PackageStore` copies the package to a temporary folder, which checks every checksum. The core then reads the resort file, and finds the example route.

**Missing characters are a warning, not a failure.** The job lists each run or lift name with a character the packaged font doesn't have. Three Verbier runs are affected today, all called "Cœur" something, because the font has no "œ". The fix needs another font file, which is in feature 031.

### Other states

| State | What happens |
|---|---|
| No base map for the resort | The package command stops for that resort and gives the command that cuts one |
| Offline, or the download fails or is interrupted | The base map command says so, shows the tool's message, and keeps the old base map |
| The Protomaps build is no longer there | The same. The message says that Protomaps keeps daily builds for about a week, so to try a newer date |
| No tool at the path given, or it can't be run | It says so, and points to `docs/development.md` |
| No `resort.json`, or a damaged one | That resort fails, and the job says to build it or restore it from Git |
| Unknown resort ID | The job lists the ones it knows |
| Slow | It prints each stage as it starts |

### Acceptance criteria

Check these by running the job and its tests. Nothing changes in the apps.

1. With go-pmtiles, one command cuts base maps for Arolla, Crans-Montana and Verbier. With no network, a second command then makes all three packages, and every check passes. The pull request gives each package's file sizes.
2. Each package has every file in the table above, and `resort.json`, the style, fonts and icons are identical to their sources byte for byte. Making the packages again from the same files gives identical packages, with the same versions.
3. In a test, changing `style.json` in the shared folder changes the style in the next package and its version, with no other step.
4. In a test in CI, the job makes a package for a small made-up resort, using the base map already committed for the trial. The core stores it, reads the area from its manifest and finds its route. The core still reads the committed Verbier manifest, which has no area.
5. In tests, each of these fails with a clear message and leaves the last good package unchanged: a missing base map, one that is cut short, one for a different area, a missing font or icon file, a style with a web address, and a file one byte over 25 MiB.
6. In tests with a pretend go-pmtiles, the base map command asks for the right build and area, and a failure or an unusable file leaves the old base map in place.
7. The package command names the three "Cœur" runs in Verbier as needing a character the font doesn't have, and still makes the package.
8. After both commands, `git status` shows no base map or package. Someone can follow `docs/development.md` to get the tool, cut a base map, make a package and understand each failure. `androidApp/`, `iosApp/` and `resorts/` are unchanged, and CI passes.

### Non-functional needs

- **Speed.** Making all three packages takes under a minute on a laptop, once the base maps are there.
- **Downloading.** Cut only the area needed, never the whole planet file, which is over 100 GB. Cut a base map only when someone runs the command. CI never contacts Protomaps.
- **Security.** Run the tool directly with a list of arguments, not through a shell. Use HTTPS. Treat the base map and names as untrusted: check offsets and lengths before using them, never use a name as a file path, and remove control characters before printing it.
- **Privacy.** No personal details, machine names or local paths in a package.
- **Licences.** Each package keeps the font's and icon's licence files, and the credit in `resort.json`, which already names Protomaps and OpenStreetMap.
- **Libraries.** None added. go-pmtiles is a separate tool that only the person cutting a base map needs.
- **Cost.** Nothing.
- **Accessibility and analytics.** Not applicable, because no screen changes.

### Out of scope

- Any change to the apps, what they include, or `resorts/verbier/`: feature 027
- Using the base map's area in the apps, how far they can zoom out, and how quickly a phone finds a route: feature 027
- Tidying up joined names: feature 028
- Adding font files, and checking place names automatically: feature 031
- Putting packages online, the list of resorts, or a JSON Schema: feature 021
- Changing `resort.json`, `ids.json` or how they are built
- Making base maps smaller, unless one fails the 25 MiB check
- Replacing `tools/update-manifest.sh`, which the hand-made package still needs

### Assumptions

- **The sizes are known to fit.** Trial cuts from the build of 23 December 2026, with this margin and every zoom, came to 1.9 MB for Arolla, 4.7 MB for Crans-Montana and 12.2 MB for Verbier.
- **Place names are fine for these three.** In those cuts, every place name the style shows at zooms 11 to 15 uses only characters 0 to 255. This was checked by hand, so the first resort elsewhere needs feature 031.
- **A base map can't be made again exactly** once Protomaps removes that day's build. That is acceptable, because a newer one works as well.
- **The style belongs in `resorts/verbier/` for now.** It isn't specific to Verbier, but moving it would clash with three open branches and change what the apps include. Feature 027 can move it.
- **No released app reads the manifest,** so adding a field needs no new format version. An older core would refuse a manifest with the new field, but it only ever reads the one built into the same app.
- **The apps need the base map's area, not a minimum zoom.** The core can work that out from the area and the size of the screen, in feature 027.
- The folder names, the field's name and the margin are starting points. If the implementer changes one, they must update this spec.

## QA

Checked on 26 December 2026 from `main` at 350fcf1, by running the job on a Mac with copies of the real base maps. Criterion 7 was judged against [feature 031](031-name-characters.md), which replaced it.

**Result: passed.** go-pmtiles isn't on the Mac that was used, so the real cutting was read in the publish workflow's logs.

| Criterion | Result | What was seen |
|---|---|---|
| 1. Two commands | Pass | [Run 51961738459](https://github.com/josephsilcock/skimapper/actions/runs/51961738459) cut all three base maps (1.9, 4.7 and 12.2 MB). With all network access blocked, the second command made all three packages |
| 2. Same files, same version | Pass | Identical when made again. Packages made on the Mac from the published base maps had the published versions |
| 3. Changed style | Pass | One changed colour reached the next package and changed its version |
| 4. Made-up resort in CI | Pass | Automated test |
| 5. Failures | Pass | Each one failed clearly and left the last good package unchanged. So did a damaged base map and a missing licence. Exactly 25 MiB is accepted |
| 6. Pretend go-pmtiles | Pass | It was asked for the right build and area. After an error, an unusable file, no file and a killed run, the old base map was still there |
| 7. "Cœur" | Pass, as changed by feature 031 | The font now has the character. Without it, the package stops and names the three runs |
| 8. Git and instructions | Pass | `git status` showed nothing. The apps and `resorts/` didn't change in the pull request |
