---
status: qa-passed
release: first
fixes: "092"
---

# Fill the plain strips that are left when zoomed in

[Feature 092](092-whole-resort-map-polish.md) filled the plain strips beside the map when zoomed right out. Zoomed in, there are still places where the map stops at a straight line and the rest of the screen is plain. This is its criterion 6.

**Severity: low.** No run or lift is hidden, and nobody needs to go there to plan a route. But it looks like the fault that 092 was meant to fix, and a strip can cover a quarter of the map.

## 1. Plain strips from about zoom 12

The strips have the colour of open ground now, instead of blue-grey. But forests, roads, rivers and a lake stop at a straight line, with little or nothing past it.

**Steps**

1. Open the packaged Verbier, and double-tap the map three times, to about zoom 12.4.
2. Drag the map as far as it goes to the west and south.
3. Turn the phone to landscape.

- **Expected:** no plain strip. The shapes past the detailed map may be rougher.
- **Actual:** the left 23% of the map is plain, apart from a small corner of forest. The forest near Champex and its lake are cut off at a straight line.

**Where it was seen**

These strips, and the measurements below, were taken on the smaller map from before [feature 110](110-map-with-a-sheet.md). The map now fills the screen, so look for them again first.

On the Android emulator, whose map is 411 points wide in portrait and 914 in landscape, and on an iPhone 18 Pro simulator:

| App | Zoom | Where | Plain part |
|---|---|---|---|
| Android | 12.4 | Landscape, at the south-west corner, and at 3 of 9 places along the west edge | The left 23% |
| Android | 14.5 | Landscape, at the east edge, level with Les Masses | The right 25% |
| Android | 15.4 | Portrait and landscape, at the south edge | The bottom half, with two road lines at its west end and nothing at its east end |
| iPhone | 12.0 | Landscape, at the south-west corner | The left 26%, apart from a corner of forest. The lake is cut off |
| iPhone | 12.0 | Landscape, at the north-east corner | About 10% at the right, partly filled |
| iPhone | 12.0 | Portrait, at the west edge | About 5% at the left |
| iPhone | 15.0 | Portrait and landscape, at the south edge | The bottom half, with roads at its west end only |
| iPhone | 15.0 | Landscape, at the north-east corner | The right 8% |

At zoom 9 and 9.4 there were no strips on any side.

**Likely cause, from the package:** the only thing drawn past the detailed map is the zoom 7 map, stretched. It leaves out much of what is there. In the strip at the south-west corner, forest covers 5% at zoom 7, and 57% at zoom 8. The lake and the roads are there from zoom 9. The strip at the east edge is empty at zoom 7 and 8, and about a third of it is woodland from zoom 9. The package has all of those levels, but they aren't drawn there.

How far the detailed map reaches past the limit on the map's centre, in points, at the start of each zoom level. On the full-screen map, up to about 590 points can be below the centre, with the sheet low. In portrait about 200 are on each side. In landscape, the left side is the panel's width plus half of the uncovered width. Where the number is smaller than that, only the zoom 7 map can fill the rest:

| Zoom | West | East | North | South |
|---|---|---|---|---|
| 12 | 180 | 295 | 344 | 128 |
| 13 | 360 | 79 | 176 | 256 |
| 14 | 207 | 157 | 352 | 1 |

These grow to twice as much just before the next level.

## 2. "Show my location" can still show an empty map in landscape

The button keeps the nearest run or lift within 50 points of the user, because 092 assumed that a map is at least about 100 points high. On an Android phone 360 dp wide, which is a common size, it is 90 dp high in landscape. So a place straight above or below the user can be just off the screen.

**Steps**

1. Use an Android phone or emulator with a screen of 360 by 780 dp, such as 1080 by 2340 at 480 dpi.
2. Put it at 46.0385, 7.1860, turn it to landscape and tap **Show my location** on the opening map.

- **Expected:** the run named in "Nearest" is in view.
- **Actual:** "Nearest" says "Grand tsai, Run, Red (intermediate)", about 460 metres away. The map has no run or lift on it.

Criterion 3's own place, 46.16, 7.36, works on this screen. On the usual emulator, whose map is 107 dp high in landscape, the run is just in view at the top edge. On the iPhone simulator it is just in view too.

[Feature 110](110-map-with-a-sheet.md) is now built, and keeps at least 120 points of map clear in portrait. In landscape, the uncovered map is the full height above the credit. The steps were repeated and the run is now in view, so there is nothing to change. [What was measured](#what-was-measured) has the result.

## Spec

### Problem

A skier who has zoomed in and drags the map to the edge of the resort sees forests, roads and rivers stop at a straight line, with plain ground past it. It looks as if the map is broken or didn't load. It happens most with the sheet low, which is how someone with a route looks at the map.

### What was measured

Both sections were repeated on 28 December 2026 on `main` at 11da8e9, with the packaged Verbier and the network blocked. The iPhone was an iPhone 18 Pro simulator, and the Android phone was the usual emulator.

**1. The strips are still there, and the taller map makes them bigger.** The share is of the map in view, without the panel and the credit.

| Where the middle of the map is | iPhone | Android |
|---|---|---|
| 46.0278, 7.319 (south edge), sheet low | Zoom 15.0: the bottom 61% is plain | Zoom 15.4: the bottom 63% is plain |
| The same, landscape | Zoom 15.0: the bottom 44% | Zoom 15.4: the bottom 39% |
| 46.168, 7.4197 (east edge, near Les Masses), landscape | Zoom 13.0: the right 39% is plain, apart from a corner of forest | Zoom 13.4: the right 29%, the same |
| 46.0278, 7.184 (south edge), sheet low | Zoom 12.4: forest stops at a straight line, and most of the lower half is plain | The same |
| 46.0275, 7.15 (south-west corner), sheet low | Zoom 12.0: forest, the lake at Champex and roads stop at a straight line on the left and below | Not checked |

At zoom 10.6, on the iPhone, there was no strip at either southern corner with the sheet low. Zoom 9 wasn't repeated.

**2. "Show my location" is settled by feature 110, so nothing changes for it.** On a screen of 360 by 780 dp in landscape, at 46.0385, 7.1860, the zoom is 12.53. The blue dot is in the middle, and the lift Grand-Tsai and the red runs beside it are in view above it.

### Behaviour

Past the edge of the detailed map, the map carries on with the same forests, lakes, rivers and main roads, in the same colours and with rougher shapes. It reaches every edge of the screen, at every zoom, with the sheet at any height and in landscape. Everything else about the map stays the same.

Some ground really is plain. Above the tree line the map has nothing to draw, so a large plain area there is right. A **plain strip** is one that starts at a straight line where forest, water or a main road is cut off.

These are expected past the detailed map, and aren't strips:

- Small roads, some thin streams, buildings and place names end there, because the rougher map doesn't have them.
- A shape can be slightly out of line where the two maps meet, most of all from zoom 15.

### The change

Only `resorts/trial/style.json` changes what is drawn. The package already has the missing map, at zooms that aren't drawn there. Add two more sources that read the same `basemap.pmtiles`, as `basemap-wide` does:

| Source | `maxzoom` | Its layers are drawn | What it fills |
|---|---|---|---|
| `basemap-wide`, as now | 7 | At every zoom | Everything that the others don't reach |
| `basemap-wide-9`, new | 9 | From zoom 10 to 12 (`minzoom` 10, `maxzoom` 12) | The edges at zoom 10 to 12 |
| `basemap-wide-11`, new | 11 | From zoom 12 (`minzoom` 12) | The edges from zoom 12 |

- **Each new source has five layers,** in this order: earth, forest, water, streams and roads, named `basemap-wide-9-earth` and so on. Each is a copy of the detailed layer, such as `basemap-earth`, with only the ID, the source and the zooms changed. `basemap-wide` has no streams, and doesn't need them.
- **Order:** `background`, `basemap-under-wide`, the `basemap-wide-…` layers as now, those of `basemap-wide-9`, those of `basemap-wide-11`, then the detailed map. Each earth layer covers the rougher map below it.
- **No names** come from the new sources, so no font file is needed.
- Below zoom 10, neither new source is drawn, so zoom 9 stays as feature 092 left it.
- **Name the two numbers** beside `WIDE_ZOOM` in `BaseMap.kt`, as the tests need them.
- **The trial's manifest** needs a new version and checksum, from `tools/update-manifest.sh`.

The apps' code, the resort job, the limits on the map's centre and zoom, and the packages' other files don't change.

### Why this way

It was tried in both apps, at the places in the table above, and no strip was left. The iPhone's northern corners in landscape were also fine, from zoom 10.6 to 15. That is where MapLibre once left the wide map out.

The options were also compared by calculation, at 32 places around the edge of Verbier's base map, for a phone of 411 by 914. The number is the largest share of the map, at any of those places, where forest is missing or drawn where there is none:

| Zoom | Now | Adding zoom 9 only | Adding zoom 10 only | Adding zoom 11 only |
|---|---|---|---|---|
| 12 | 15% | 3% | 2% | 0% |
| 13 | 14% | 5% | 4% | 1% |
| 14 | 17% | 17% | 10% | 4% |
| 15 | 18% | 18% | 15% | 6% |
| 16 | 24% | 24% | 24% | 7% |

- **Zoom 11 is the best single level.** From zoom 12 it reaches at least 640 points past Verbier's base map on every side, and a phone needs about 590. But it can't help below zoom 12.
- **Zoom 9 is for zoom 10 to 12.** With the sheet low, the detailed map ends 320 points below the middle at zoom 11, and forest is cut off there too. That was seen in the calculation, and not in the apps. The two sources are never drawn at the same time, so the second costs little.
- **A tighter limit on the map's centre isn't enough.** Stopping it at the outermost runs and lifts moves it by only about 125 points at zoom 12, and the south needs about 460. A limit tight enough would keep the outermost runs, and a route's end at Les Masses, from being brought to the middle. It would also need code in both apps.

With this change, the same calculation gives at most 7% for Verbier, 5% for Crans-Montana and 2% for Arolla. It is up to 28% now.

### States

| State | What happens |
|---|---|
| Offline | No difference. Everything comes from the package, with 0 network requests |
| Slow phone | Plain ground, or the rougher map, shows until the tiles are drawn, as now |
| Map or package can't be loaded | The same messages as now |
| No location, or outside the map | The same messages as now |

### Acceptance criteria

Check each on both iPhone and Android, with the packaged Verbier and the network blocked. The easy way to a place is to set the phone's location there and tap "Show my location". From the opening map that gives about zoom 12.4. For a closer zoom, zoom in first. The sheet can only be low when there is a route.

1. At about zoom 12.4, with the middle of the map at 46.0278, 7.1503 and at 46.0278, 7.184, there is no plain strip. Check with the sheet low and in landscape. Zoomed to about 12.0 and dragged to the south-west corner, the lake at Champex is whole or runs off the screen.
2. At about zoom 13, at 46.168, 7.4197 in landscape and with the sheet low, forest and the river carry on to the right edge.
3. At about zoom 15, at 46.0278, 7.319 with the sheet low and in landscape, forest, the main road and the river carry on below the middle.
4. Dragged to each side and corner at about zoom 10, 11, 12, 14 and 16, there is no plain strip, with the sheet low and in landscape. On iPhone, include the northern corners in landscape.
5. At zoom 9, the map looks the same as on `main` at every edge, with no strip.
6. The opening view, a chosen run and a route have the same zoom and centre as on `main`. Lift names below zoom 12 are still beside their icons. Away from the edge, the map looks the same.
7. The map's centre still stops at the edge of `baseMapArea`: 7.15, 7.42, 46.0275 and 46.215. The outermost runs and lifts, and the end of a route at Les Masses, can each be brought into the uncovered map, with the sheet low and in landscape.
8. Diagnostics say "Base map: drawn" and "Network requests: 0". Opening Verbier and dragging the map aren't noticeably slower than on `main`.

### Tests

- **Core, style:** extend `aWideMapIsDrawnUnderTheDetailedOne` to all three sources. Each uses the same file as `basemap` with its own `maxzoom`. The layers are in the order above, match the detailed ones apart from the ID, source and zooms, and show no text. The zooms of the two new sources meet at 12, with no gap or overlap. `aLayerOfTheDetailedMapIsUnderTheWideOne` stays as it is.
- **Resort job and server:** no new tests. The existing ones have to pass, because every package gets this style.
- **Maestro:** nothing new, because it can't see strips. The whole flow has to pass on both apps on the commit to be merged.
- **By hand:** all the criteria. Attach before and after screenshots of criteria 1 to 3 from each app. Use only the made-up positions above, so that no real location is shown.

### Non-functional needs

- **Speed:** at any zoom, at most one more source is drawn, usually one to four tiles of 50 to 370 KB each once unpacked. In a first try on the Android emulator, the app's first screen took 1.03 to 1.22 seconds on `main` and 1.05 to 1.22 with this change, over 10 starts each. Memory was about the same, at 138 to 149 MB. The time until the map is drawn, and dragging, haven't been measured. Compare both on each app, on the same phone, and record them in the pull request.
- **Size and cost:** the style grows from 7.8 to about 10.5 KB. The base map, at 12 MB, doesn't change. No new files, downloads, libraries or cost.
- **Accessibility:** labels, buttons and the list don't change.
- **Analytics and privacy:** no new events, and nothing new is saved or sent.

### Publishing

Say this in the pull request too:

- **The apps don't need a new package.** Their builds take the style from this repository, so the fix is in the next build, with the package that is live now.
- **A package made before this change** works in a new build, and gets the fix. The sources read zooms that every package's base map already has.
- **A package made after it** works in an older build, which still uses the style that it was built with, and so still has the strips.
- **Automatic updates** hold back every resort until someone publishes by hand, because the style has changed. Feature 092 already caused that, so one hand run covers both. Don't start it.

### Documents to update

In `docs/development.md`, "The camera's limit" under "Things to know about MapLibre": the two new sources, what each fills, and that the colours of all of them change together.

### Out of scope

- "Show my location", because section 2 is settled.
- Changing the limits on the map's centre or zoom.
- Cutting new base maps, or adding tiles to them.
- Drawing small roads, thin streams, buildings or names past the detailed map.
- A warning from the resort job when these two levels are short for a resort. It still warns about zoom 7.

### Assumptions

- **Rougher shapes are fine past the edge,** as the feature says. Nobody plans a route there.
- **Some edges still have only the zoom 7 map.** Past the west side of Verbier, zooms 8 to 11 all end at the same line. From zoom 10 to about 10.7, up to about 110 points past it come from zoom 7. That looked right in the calculation, because forests and rivers carry on there. Arolla's north side is the same until about zoom 13. It isn't in the apps yet, so look at it when it is. A wider base map at low zooms would fix it, but needs a new download.
- **MapLibre draws the detailed map from the zoom just below the map's own,** so the detailed map changes level at 10, 11 and 12. The strips seen in both apps fit that.
- **[Feature 111](111-map-look-and-colours.md) changes the map's colours.** Whichever is built second has to give all the copies of a layer the same look. The core test fails if one is missed.

## QA

Checked on 29 December 2026 from `main` at f4125af, using debug builds with the packaged Verbier and the network blocked. On the Android emulator (Android 17, 411 by 914) and an iPhone simulator (iOS 27, 402 by 874). No real phone was used. "Before" is a build of 795e082, the version before this change.

**Result: all eight criteria pass on both apps.** The build from before shows the strips on both at zoom 12, in the south-west corner, and this one doesn't.

| Criterion | Android | iPhone | What was seen |
|---|---|---|---|
| 1. Zoom 12.4, south-west | Pass | Pass | No strip at either place, with the sheet low and in landscape. In the corner at about 12.0, the lake at Champex is whole or runs off the screen |
| 2. Zoom 13, east | Pass | Pass | Forest and the river reach the right edge, both ways up |
| 3. Zoom 15, south | Pass | Pass | Forest, the main road and the river carry on below the middle, both ways up |
| 4. Every side and corner | Pass | Pass | No strip at about zoom 10, 11, 12, 14 and 16, with the sheet low and in landscape, including the northern corners. On iPhone at 10 to 12, some of the "side" views ended up at or near a corner, so the middles of the sides were seen less |
| 5. Zoom 9 | Pass | Pass | No strip at any edge, both ways up. In portrait on iPhone, four of the eight views are identical to before, and the others differ only in which lift names and icons show. On Android, the two corners compared at full size are identical, and the corners compared by eye look the same both ways up |
| 6. Same views as before | Pass | Pass | The opening map, Mont-Fort and an 8-step route have the same zoom and centre, and the pictures are identical. So are two closer views of the route on iPhone. Names below zoom 12 are beside their icons |
| 7. Limits on the centre | Pass | Pass | It stops at 7.15, 7.42, 46.0275 and 46.215. Grand-Tsai, Piste de l'Ours and a route's end at Les Masses can be brought into the uncovered map, both ways up |
| 8. Diagnostics and speed | Pass | Pass | "Base map: drawn" and "Network requests: 0". Opening takes the same time, and pauses in dragging are no longer, from the figures below |

**Speed**

Measured from screen recordings, with nothing else heavy running. The Mac's load was 2 to 5 for Android and 4 to 8 for iPhone.

| | Before | This change |
|---|---|---|
| Android, first screen, 10 starts each | 0.91 to 1.07 s | 0.96 to 1.09 s |
| Android, from the first change on the screen until the map stops changing | 2.4 to 2.6 s | 2.4 to 2.6 s |
| Android, longest pause in a drag, zoom 10.6 to 14 | 0.08 to 0.15 s | 0.08 to 0.15 s |
| Android, new pictures in the same drag at zoom 10.6, 12.0, 13.0 and 14.0 | 131, 135, 101 and 138 | 113, 110, 92 and 137 |
| Android, memory, two readings each | 149 and 156 MB | 158 and 168 MB |
| iPhone, from the first change on the screen until the map stops changing | 1.67 to 1.73 s (10 starts) | 1.72 to 1.75 s (5 starts) |
| iPhone, 95% of the gaps between pictures in a drag, zoom 11 and 13 | up to 0.02 to 0.03 s | up to 0.02 to 0.03 s |

On the emulator, dragging at the south-west corner shows up to a fifth fewer pictures from zoom 10.6 to 12. The pauses are no longer. This was judged from recordings, not by feel. A slow real Android phone would show whether it matters.

**Also tried**

- Zooming quickly in and out across 10 and 12 at the south-west corner, on both. No blank or plain frame in the recordings, looked at every 0.1 seconds on iPhone and every 0.2 on Android.
- Flicking into that corner, and turning the phone there and back, on both. No strip, and the map stays where it was. The zoom and centre were read on Android.
- Dark mode, on both. The apps stay light.
- A 7-step route that ends at Les Masses, with the sheet low, middle and high, on both. The route stays in the uncovered map at low and middle.
- A 320 by 569 screen with text at twice the size, on Android, at the west edge and both ways up. No strip.

**Not tested**

- A real phone, a smaller iPhone, or large text on iPhone.
- A comparison with the build from before at zoom 9 in landscape on iPhone. This build shows no strip there.
- The whole app test wasn't run again. The builder and CI ran it.

**Passed, but could be better**

1. Buildings, small roads and place names stop at a straight line, for example at Orsières at zoom 14 and near Euseigne at 13.5. That is out of scope here.
2. Some small lakes past the edge have a rough, angular shape.
3. On Android, turning dark mode on while the app is open moves the map back to the route. It wasn't checked on the build from before.
