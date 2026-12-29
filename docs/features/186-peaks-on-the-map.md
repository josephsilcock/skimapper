---
status: ready
release: first
---

# Show peaks and their heights on the map

Peaks help people match the map to the mountains around them. Show the names and heights of a few when the whole resort is in view, and more when zoomed in.

**Prototype:** [`prototypes/declutter/option-1.html`](../../prototypes/declutter/option-1.html), which opens in a browser. Don't copy its code.

This was part of [feature 111](111-map-look-and-colours.md), which has the map's other colours. It follows that one, but doesn't need it.

## Design

- Peaks are `#3a4a5c`, with a white edge.
- About four of the highest named peaks show on the opening map, clear of the runs, with their heights. More show when zoomed in.
- The base map has almost no peaks when zoomed out, so each resort needs a short list of them. The resort job can make it from the `pois` layer of the base map, which has named peaks at zooms 13 to 15. So no new source is needed.

### What must stay true

- Words have a contrast of at least 4.5 to 1.
- The map still works offline, with no new service.

## Spec

### Problem

A skier at the top of a lift looks round and wants to know which mountain is which, and so which way they are facing. The map has no mountains on it: only runs, lifts and villages.

### Behaviour

A peak's name is centred on its summit, with its height on a second line, such as "Mont Fort" over "3329 m".

| Zoom | Peaks shown |
|---|---|
| Below 12, which includes the opening map of Verbier | Up to four, chosen as below |
| From 12 | Every named peak that fits, highest first |

- **Names of runs, lifts and the route's ends come first.** A peak never hides one, or a lift's icon. A peak comes before a village.
- **A peak that doesn't fit is left out,** and shows on zooming in.
- **A peak with no height** in the data shows only its name, and only from zoom 12. One with no name is never shown.
- Peaks can't be tapped, and aren't in the list, in search or in the map's key.

**Choosing the peaks for the whole resort.** Picture the resort on a phone as it opens: a map 390 points wide and 330 high, with the runs and lifts in its middle, as large as fits with 32 points left on all four sides. Round each peak, picture a box 110 points wide and 32 high, which is the room that its words need. A peak can be chosen if:

1. it has a name and a height,
2. its box is wholly on that map, and
3. its box has no run or lift in it.

Take the highest, then the next highest whose box doesn't overlap one already taken, until there are four or no more. The choice is made once and is the same on every phone.

| Resort | Peaks that this chose, in a try with the present data |
|---|---|
| Verbier | Pointe des Chamois, Le Métailler, Bec Termin, Sommet de l'Ardève |
| Crans-Montana | Les Faverges |
| Arolla | Mont Guitsa. Its runs fit on a phone at about zoom 12.6, so the opening map shows more |

Mont Fort isn't one of Verbier's four, because runs and lifts reach almost to its summit. It shows from zoom 12.

| State | What happens |
|---|---|
| Offline | No difference. Everything is in the package |
| A resort with no named peaks, or a package with no list | The map without peaks, and no message |
| The list can't be read | The same. A list of peaks must never stop a resort opening |
| "Couldn't load the map." | As now |

### The change

**A new file in each package, `peaks.json`,** made from the package's own base map:

```json
{ "formatVersion": 1, "peaks": [{ "name": "Mont Fort", "height": 3329, "point": [7.31867, 46.08096] }] }
```

**The resort job:**

- Reads each feature with `kind` `peak` and a `name` from the `pois` layer at zooms 13 to 15, with `elevation` as its height in whole metres if there is one.
- Keeps those inside the base map's area. The same name and height is one peak, placed as in its closest zoom.
- Sorts them by height, highest first, then name, longitude and latitude, so that the same base map always gives the same file. Points have five decimal places.
- Writes the file when it puts a package together, in `Packager.assemble`. That serves both the packages to be published and the one that the apps' builds make. A base map with no peaks gives an empty list.
- Checks that the font can draw every name, as it does for places. All the names in the three resorts can be drawn now.

**The core** reads the file if the manifest lists it, in the background with the rest of the resort. It chooses the peaks for the whole resort, and adds every peak to the `resort` source as a point with the kind `peak`, or `main-peak` for the chosen ones, a ready-made label and its height. The opening view still comes from runs and lifts only. The apps' own code doesn't change.

**The style** has two new layers, straight above `basemap-places`, so that all other names come first:

| Layer | Zoom | Shows |
|---|---|---|
| `peaks-overview` | `maxzoom` 12 | `main-peak` |
| `peaks` | `minzoom` 12 | Both kinds, highest first (`symbol-sort-key`), and those with no height last |

Both use the packaged font at size 12, in `#3a4a5c`, with a white edge 1.5 wide.

**Diagnostics** get a part called "Peaks", with the identifier `drawn-peaks`, which looks for either layer.

**The trial** gets a `peaks.json` made from its own base map, and a new manifest. Its resort file and base map don't change.

### Why a file of its own

`resort.json` would be the obvious place, but the job makes that before it has a base map, and publishing checks that the packaged copy is the same. An app build also refuses a resort file with a field that it doesn't know. A separate file avoids both. The apps' builds can make it from a package that is already published, so peaks don't have to wait for a publish.

### Acceptance criteria

Check each on both iPhone and Android, with the packaged Verbier and the network blocked, unless it says otherwise.

1. **The opening map** shows up to four peaks with their heights, and at least two on each app. Each is clear of the runs and lifts.
2. **Zoomed in** to about 13 at 46.081, 7.3187, "Mont Fort" and "3329 m" are at its summit. More peaks show round it than at zoom 11, and more still at zoom 15.
3. **Other names.** At the same place and zoom, every name of a run or lift that shows on `main` still shows, and so does every lift icon. Lift names below zoom 12 are beside their icons.
4. **Reading them.** Peaks are easy to read on snow, rock, glaciers and forest, and can't be taken for a village or a run.
5. **A route.** Peaks never cover "Start", "End" or the blue dot.
6. **No list.** With `peaks.json` taken out of the trial's package and manifest, and again with it damaged but its checksum right, the trial opens as normal without peaks.
7. **Nothing moves.** The opening view, a selected run and a route have the same zoom and centre as on `main`. Diagnostics say "Peaks: drawn" on the opening map, and "Network requests: 0".
8. **Speed.** Opening and dragging are within [the limits below](#non-functional-needs).

### Tests

- **Resort job:** reading names, heights and places from a small base map; the same peak in several tiles and zooms; a peak with no name, with no height, and outside the area; the order; no peaks at all; a name that the font can't draw; and the same bytes each time. The trial's `peaks.json` is what the job makes from its base map.
- **Core:** a list that is missing, damaged or in an unknown format; the choice of peaks, with one too near a run, two that overlap, one whose box is partly off the map, more than four, and none; the label with and without a height; and the layers, their order and where their zooms meet. The existing test that the opening view comes from runs and lifts only has to pass.
- **Formats and server:** a schema and examples for `peaks.json`, as [Change a format](../development.md#change-a-format) says, and a test that a package with one can be prepared, published and downloaded.
- **App tests:** no changes. The trial opens at about zoom 12, where the layers change, and none of its peaks is clear of the runs, so whether it says "Peaks: drawn" depends on the phone. The packaged resort can change with each publish. The whole flow has to pass on both apps on the commit to be merged.
- **By hand:** every criterion, with screenshots of 1 and 2 from each app.

### Non-functional needs

- **Speed.** [Feature 111](111-map-look-and-colours.md) left dragging on Android at the limit of what is smooth, so measure both of these. Compare with `main` on the same phone, with the same kind of build and nothing else running, and put the numbers in the pull request:
  - **Opening:** from launch until the map is drawn, over 10 starts each. The median is at most 100 milliseconds more.
  - **Dragging:** six screen recordings of the same drags for each build, at about zoom 10.5 and 13. Include Mont Fort at 13, where there are many peaks. No pause is more than 50 milliseconds longer than the longest on `main`, and the median frames a second is no lower than the lowest of `main`'s six.
  - **If dragging fails,** find the cause first. If it is the number of names, the core may leave out the lowest peaks, as long as every criterion still passes. Record how many it keeps here.
- **Size and cost.** About 5 KB for Verbier's 70 peaks. No download, service or cost.
- **Accessibility.** The peaks' colour has a contrast of at least 5.4 with every ground colour in feature 111. Like other names on the map, peaks aren't read by screen readers and don't grow with the phone's text size.
- **Credit.** Peaks come from OpenStreetMap through the base map, which the credit already names.
- **Analytics and privacy.** No events, and nothing new is stored about the user or sent.

### Publishing

Say this in the pull request too:

- **Nothing has to be published** for the apps to show peaks. Their builds make `peaks.json` from the base map in the package that is live now.
- **A package made before this change** gets peaks in a new build. If a later app downloads one, it shows no peaks, because the file isn't there.
- **A package made after it** has the file. A build made before this change ignores it.
- **Automatic updates** hold back every resort until someone publishes by hand, because the style has changed and there is a new file. If that hasn't been done since features 092, 160 and 111, one hand run covers all of them. Don't start it.

### Documents to update

`docs/development.md`: `peaks.json` in "Make a package", "Names and fonts" and "The trial", and the schema in "Change a format".

### Out of scope

- The prototype's triangle, which needs a new image.
- Passes, huts, and peaks outside the base map's area.
- Searching for a peak, or tapping one.
- The sheet, the key and the app tests, which [feature 151](151-one-thing-in-the-sheet.md) is changing.
- Settings to add, remove or correct a peak. Correct it in OpenStreetMap.

### Assumptions

- **Height decides which peaks matter,** because the base map has nothing better. A famous but lower peak shows on zooming in.
- **Fewer than four is fine,** and better than a name over the runs.
- **The pictured map is about the size that a phone shows today** with the sheet at its middle height. On a larger map the runs are further apart, so the names stay clear. On a much smaller one, or with a name wider than the box, a name could touch a run.
- **The key doesn't explain peaks,** because a name with a height explains itself.
- **From zoom 12, peaks can be near runs.** The design asks for them to be clear only on the opening map.
- **Zoom 12 is the change** because lift icons and names change there too.
- **Heights have no comma,** as in the prototype and on Swiss maps.
