---
status: built
release: first
---

# A clearer, better-looking map

The map should look like snowy mountains and let the runs stand out.

**Prototype:** [`prototypes/declutter/option-1.html`](../../prototypes/declutter/option-1.html), which opens in a browser. Don't copy its code. [`map-and-themes.html`](../../prototypes/declutter/map-and-themes.html) has the contrast checks and what else was tried.

This was one feature with three parts. The other two now have their own files, and can be built in any order:

- [Feature 185](185-app-colours.md): the app's own colours, "Pale sky", for buttons, words, panels, fields, the start and end bar and the warning.
- [Feature 186](186-peaks-on-the-map.md): the names and heights of peaks.

## Design

**Quiet snow:** pale snow, rock, ice and forest, so that the runs are the strongest colours. The rock, glaciers, scrub, villages and cliffs are already in the base map, but aren't drawn.

| Part | Colour |
|---|---|
| Snow, the background | `#fbfcfd` |
| Forest | `#d0e1d7` |
| Scrub | `#e4eee7` |
| Rock | `#dde2e9` |
| Cliffs | `#c2cad3` |
| Glaciers | `#d3ecf8` |
| Villages | `#eeecea` |
| Lakes | `#b5d8ea` |
| Streams | `#d3e6ef` |
| Roads | `#d6d8da` |
| Lifts | `#46566a`, dotted when zoomed in |
| Place names | `#33475b`, with a white edge |
| Names of runs and lifts | `#13202b`, with a white edge |
| Buildings | As now, `#d5d2cc` from zoom 13 |

**Runs keep their colours,** because they show difficulty. They get a thin white edge.

### What must stay true

- Words have a contrast of at least 4.5 to 1.
- The map still works offline, with no new service.
- The blue location dot keeps its colour.

## Spec

### Problem

A skier looks at the map to find runs. Today the ground is one flat grey-green with forest and roads on it, so it doesn't look like a mountain, and rock and glaciers look the same as a meadow. Roads compete with the runs, and the names of places are pale.

### Behaviour

- The ground has the colours in the design, at every zoom, offline.
- Each run has the same colour and width as now, with a white edge on both sides.
- Lifts are slate instead of dark grey. They are dashed below zoom 12, as now, and dotted from zoom 12, where every lift's icon shows.
- The key's lift sample has the new colour, with dashes. Its background is the new snow colour.
- **Past the edge of the detailed map,** forest, scrub, rock, glaciers, villages, lakes and roads carry on in the same colours, with rougher shapes. No line shows where the detailed map ends.
- Nothing else changes: the route, the highlight, the start and end markers, the location dot and its circle, lift icons, which names show, text sizes, the opening view, and the app's own controls.

| State | What happens |
|---|---|
| Offline | No difference. Everything comes from the package |
| Slow phone | Snow, or the rougher map, shows until the detailed map is drawn |
| "Couldn't load the map.", or the package can't be loaded | As now |
| No location, or an old one | As now |

### The change

`resorts/trial/style.json` has the style for every resort. **The apps' own code doesn't change.**

**Ground.** The new layers are fills, except cliffs. Each has the filter on `kind` given here.

| Layer | Source layer | `kind` | Notes |
|---|---|---|---|
| `basemap-scrub` | `landuse` | `scrub` | |
| `basemap-rock` | `landuse` | `bare_rock` | |
| `basemap-glaciers` | `landuse` | `glacier` | |
| `basemap-villages` | `landuse` | `residential` | |
| `basemap-cliffs` | `earth` | `cliff` | A line, 1.2 wide. The base map has them only from zoom 12 |

- **Order of the detailed map,** from the bottom: earth, scrub, rock, glaciers, villages, forest, water, streams, cliffs, buildings, roads.
- **Snow** is the colour of `background`, `basemap-under-wide` and all four `earth` layers.

**The copies past the edge.** The sources stay as [feature 160](160-plain-strips-closer-in.md) left them, and each copy keeps its zooms. The names follow the same pattern, such as `basemap-wide-9-rock`.

| Copy | Its layers, in the order above |
|---|---|
| `basemap-wide` | Earth, rock, glaciers, villages, forest, water and roads |
| `basemap-wide-9` and `basemap-wide-11` | The same, with scrub and streams |

- `basemap-wide` has no scrub, because the base map has none at zoom 7. That is so for Verbier, Crans-Montana and Arolla.
- None of the copies has cliffs, because their zooms have none. Cliffs end at the edge of the detailed map, as small roads and buildings do.
- Keep `basemap-under-wide` straight below `basemap-wide`. iPhone needs it there.

**Smoothing.** Every fill of the base map has `"fill-antialias": false`. Smoothing draws each fill twice, which made dragging on Android fail criterion 8. Without it, the edges of the ground are very slightly rougher.

**Runs.** A new layer, `runs-edge`, draws every run in `#ffffff`, 2.9 wide at zoom 11 and 7.6 at zoom 16, with the same filter, caps and joins as `runs`. It goes straight above `route` and below `location-accuracy-edge`. So an edge never covers another run, or the dashes of the location circle.

**Lifts.** Both layers are 2 wide, in `#46566a`:

| Layer | Zoom | `line-dasharray` |
|---|---|---|
| `lifts-overview`, new, straight below `lifts` | `maxzoom` 12 | `[3, 2]`, as now |
| `lifts` | `minzoom` 12 | `[1, 1.5]`, which gives dots of 2 with gaps of 3 |

**Names.** Only the colour changes, in `basemap-places`, `run-labels`, `lift-overview` and `lift-labels`. Their white edges are there already.

**The core:**

- `KeyLine.BACKGROUND` is `0xfbfcfd`, and `KeyLine.LIFT` is `0x46566a`.
- `MapPart.LIFTS` looks for both lift layers, so that diagnostics still say "Lifts: drawn" at every zoom.

**The trial's manifest** needs a new version and checksum, from `tools/update-manifest.sh`.

### Contrast

Worked out from the design's colours. All pass, so none was changed.

| Words or line | Lowest contrast with any ground | Where |
|---|---|---|
| Names of runs and lifts | 10.0 | Cliffs |
| Place names | 5.8 | Cliffs |
| Lifts | 4.5 | Cliffs |
| Blue, red and black runs | 3.0 | Cliffs, for blue |
| Green runs | 2.6 on cliffs, and 2.8 on lakes and buildings | The white edge gives 4.3 beside the run |

The 4.5 rule is for words. Runs aren't words, and their difficulty is always given in words too.

### Telling runs apart

- **Difficulties** keep today's colours, from the core's `RunColour`. Runs whose difficulty isn't known, and those marked or named as closed, aren't in the resort files, so they aren't on the map. This doesn't change that.
- **Freeride runs** aren't drawn yet. [Feature 140](140-show-freeride-runs.md) will draw them dashed, in a colour such as `#b45309`. That has a contrast of at least 3.0 with every ground here. From zoom 12, dotted lifts also differ from its dashes. Below zoom 12, lifts are still dashed, so 140 has to check the two together.

### Acceptance criteria

Check each on both iPhone and Android, with the packaged Verbier and the network blocked, unless it says otherwise. The easy way to a place is to set the phone's location there and tap "Show my location".

1. **The ground.** On the opening map and at about zoom 13 and 15, snow, forest, scrub, rock, glaciers, villages, lakes, streams and roads have the design's colours. Cliffs show from zoom 12, and buildings from 13.
2. **Runs.** Each has today's colour and width with a white edge. Where runs cross or lie close together, no edge cuts across a run. All four colours can be told apart, on snow, forest and rock, and beside a lift. With `country` set to `US`, the colours are that country's.
3. **Lifts and the key.** Lifts are slate, dashed below zoom 12 and dotted above. None is missing or drawn twice at zoom 12. The key's sample is the same slate, and dashed, on snow.
4. **Names.** Places, runs and lifts are easy to read on every ground. Below zoom 12, a lift's name still shows only beside its icon.
5. **The edge of the map.** No plain strip, and no straight line where a colour starts or stops, apart from cliffs, small roads, thin streams and buildings. Check with the sheet low and in landscape:
   - At about zoom 12.4, at 46.0278, 7.1503 and 46.0278, 7.184
   - At about zoom 13, at 46.168, 7.4197
   - At about zoom 15, at 46.0278, 7.319
   - Dragged to each side and corner at about zoom 9, 10, 11, 12, 14 and 16, with the northern corners in landscape on iPhone
6. **What is on top.** With `resort` set to `trial`, a route from "Bottom of Médran 2" to "Bottom of Mayentzet" shows pink on both sides of every run. A selected run's yellow band and dark edge are as clear as on `main`. The blue dot, its circle and the dashes round it look the same.
7. **Nothing moves.** The opening view, a selected run and a route have the same zoom and centre as on `main`. The warning on a route from "My location" is in view, as now. Diagnostics say that the same parts are drawn, and "Network requests: 0".
8. **Speed.** Opening and dragging are no slower than [the limits below](#non-functional-needs).

### Tests

- **Core, style** (`VerbierPackageTest`):
  - `aWideMapIsDrawnUnderTheDetailedOne` checks all the new layers in each copy, in order, against the detailed ones.
  - `theKeyMatchesTheStyle` compares the sample with `lifts-overview`. It also checks that `lifts` has the same colour and width, and that the two meet at zoom 12 with no gap or overlap.
  - `runs-edge` has the same filter as `runs`, is wider at each zoom, and is above `route` and below every run. The route shows at least 2 past the edge on each side.
  - The other checks of the order of layers stay as they are.
- **Resort job and server:** no new tests. The existing ones have to pass, because every package gets this style.
- **App tests:** nothing new, because Maestro can't see colours. The whole flow has to pass on both apps on the commit to be merged.
- **By hand:** every criterion. Attach before and after screenshots from each app of the opening map, zoom 13 around Attelas, the route in criterion 6, and two of the edges in criterion 5. Use only made-up positions.

### Non-functional needs

- **Speed.** There are 18 more layers, which read the same tiles. Compare with `main` on the same phone, with the same kind of build, and put the numbers in the pull request:
  - **Opening:** from launch until the map is drawn, over 10 starts each. The median is at most 100 milliseconds more.
  - **Dragging:** screen recordings of the same drags at about zoom 10.5 and 13. No pause is more than 50 milliseconds longer than the longest on `main`.
- **Size and cost.** The style grows by a few kilobytes. No new files, downloads, libraries, services or cost.
- **Accessibility.** Contrast is above. Labels, buttons, the reading order and text sizes don't change.
- **Analytics and privacy.** No events, and nothing new is stored or sent.

### Publishing

Say this in the pull request too:

- **Nothing has to be published** for the apps to change. Their builds take the style from this repository, so the new look is in the next build, with the package that is live now.
- **A package made before this change** gets the new look in a new build. Every ground here is already in its base map.
- **A package made after it** changes nothing in a build made before it, which keeps the old look.
- **Automatic updates** hold back every resort until someone publishes by hand, because the style has changed. Features 092 and 160 already caused that, so one hand run covers all of them. Don't start it.

### Documents to update

`docs/development.md`:

- "The camera's limit": the kinds of ground in each copy, and that a new kind has to go in every copy whose zoom has it.
- "The trial", where it describes the lift layers: `lifts-overview` and `lifts`.

### Out of scope

- The app's own colours (feature [185](185-app-colours.md)) and peaks (feature [186](186-peaks-on-the-map.md)).
- The route line (feature [113](113-steps-and-route-line.md)), the highlight ([112](112-tap-to-show-on-map.md)), fewer names on the opening map ([114](114-planning-shortcuts.md)) and shading ([115](115-mountain-shading.md)).
- The prototype's new lift icon, larger place names, thicker runs, and fewer and thinner roads. The approved table has none of them.

### Assumptions

- **Runs keep their widths.** The prototype's are thicker, but with a white edge they would hide too much of today's route band.
- **The edge's width** is the prototype's: 0.7 on each side when zoomed out, and 1.3 close in.
- **"Dotted when zoomed in" starts at zoom 12,** because the lift icons change there too. The dots are square, but at this size they look round.
- **The key's sample is dashed at every zoom,** as in the prototype, because it doesn't follow the map's zoom.
- **Villages are the base map's `residential` areas.** Farmland, meadows, industry and parks stay the colour of snow.
- **"Start" and "End" keep their colour,** because the design doesn't name them. They are part of the route.
- **A shape can be slightly out of line** where the detailed map and a copy meet, as feature 160 accepted.
