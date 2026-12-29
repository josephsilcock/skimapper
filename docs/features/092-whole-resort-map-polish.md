---
status: qa-failed
release: first
---

# Small polish for the map of a whole resort

Small points from testing [feature 027](027-show-packaged-resorts.md) on both apps. None stops anyone using the app.

**Severity: low.**

The new main screen affects two of these. Feature [114](114-planning-shortcuts.md) takes run and lift names off the opening map, which may settle point 1. Feature [110](110-map-with-a-sheet.md) makes the map taller, so point 3 may also show at the top and bottom.

1. **A name beside the wrong run.** On the opening map, "Mont-Fort" is next to a black run further east, which has no name and joins nothing. The real Mont-Fort lift and runs are mostly hidden by other names.
2. **"Show my location" can show an empty map.** At 46.16, 7.36 the nearest run is about 300 metres away, which is off the screen at the zoom that the button uses.
3. **Plain strips beside the map.** Zoomed right out, the base map ends before the left edge on iPhone, and before both sides in landscape on both apps.

   Dragging makes it worse, but only on the left. On a real OnePlus 9 Pro at zoom 9, dragged as far left as it goes, a plain strip covered about a quarter of the map. Dragged the other way, there was none. No runs or lifts are hidden.

   Both apps stop the map's centre at the edge of `baseMapArea` (longitudes 7.15 to 7.42 for Verbier), so half of the screen can go past it. What is drawn there depends on the map tiles, which are whole squares and so reach further than that area. At zoom 9 they cover 7.03 to 7.73, which is much further past the east edge than the west. The fix should work for any resort, on every side.

## Spec

### Problem

A skier who opens the map of a whole resort, or drags it to its edge, sees three things that look like faults: a name that seems to belong to the wrong run, a location button that can lead to an empty map, and blank strips where the map should be. The strips were seen on a real phone, so they matter most.

### 1. Names of lifts beside their icons

"Mont-Fort" on the opening map is the lift's name. It is drawn beside the middle of the lift, but the lift's icon was hidden for lack of room, so the name seems to belong to the run next to it.

- **Zoomed out further than zoom 12:** a lift's name is only shown together with its icon. If the icon doesn't fit, neither is shown. If only the name doesn't fit, the icon is shown alone, as now.
- **From zoom 12:** icons, runs, the base map and the look of names don't change. After zooming in from further out, a lift's name may be on a different side of its icon, which can move or hide a few names near it. The likely cause, which isn't proved, is that MapLibre keeps a name on the side it was last on, and fewer names are now drawn when zoomed out.

In `style.json`, a new layer called `lift-overview`, with `maxzoom` 12, draws the icon and name as one symbol, with `text-optional` true and `icon-optional` false. It looks the same as `lift-icons` and `lift-labels`, and goes where `lift-labels` is in the order. Those two get `minzoom` 12, and `lift-icons` no longer needs its step at zoom 12. In diagnostics, `lift-overview` counts for "Icons". "Labels" still needs `run-labels` and `lift-labels`, so it says "not drawn" below zoom 12.

### 2. "Show my location" keeps the nearest run or lift in view

The button zooms in to 15, where about 300 metres can be further than the edge of the map. With an accurate position, it now zooms in to the closest zoom, up to 15, that draws the place named in "Nearest" no more than 50 points from the user. Maps on phones are at least about 100 points high, even in landscape, so that place is in view.

| Distance to the nearest run or lift | Zoom at Verbier's latitude |
|---|---|
| Up to about 80 metres | 15, as now |
| 300 metres | About 13.1 |
| 500 metres, or nothing within 500 metres | About 12.4 |

Everything else about the button stays as [feature 006](006-my-location.md) has it: the user is in the middle, a map that is already closer keeps its zoom, and an inaccurate or approximate position doesn't change the zoom.

This is one rule in `LocationState` in the core. The world is 512 × 2^zoom points wide, and distances shrink with the cosine of the latitude. The apps don't change.

### 3. No plain strips beside the map

The package already holds the map for a much larger area at low zooms, because its tiles are whole squares. One zoom 7 tile covers 5.63 to 8.44 degrees east, and has forests, lakes and main roads. So the strips can be filled with that, instead of limiting where the map can go.

- **In `style.json`,** add a second source, `basemap-wide`, for the same `basemap.pmtiles` with `"maxzoom": 7`. MapLibre then stretches the zoom 7 tiles at every closer zoom.
- **Draw it under the detailed map,** after `background` and `basemap-under-wide`: earth, forest, water and roads, in layers named `basemap-wide-…` that look the same as the detailed ones. The detailed earth covers them wherever there is a detailed tile. No names come from this source, so no font file is needed.
- **Straight after `background`, just below the wide map,** add `basemap-under-wide`, a copy of the detailed earth layer that can't be seen. Without it, MapLibre on iPhone leaves the wide map out when only one tile of the detailed map is in view. [Things to know about MapLibre](../development.md#things-to-know-about-maplibre) has the details.
- **The background** takes the colour of the earth layer, `#f6f7f5`. If a later resort has a gap, it looks like open ground.
- **The limits on the map's centre and zoom don't change.** Everything that can be brought to the middle of the map today still can be.

How far the zoom 7 tiles reach past each base map, in points at zoom 9, where the most is visible. A large iPhone in landscape needs about 480 at the sides. A map is never more than about 400 points high, so it needs about 200 at the top and bottom.

| Resort | West | East | North | South |
|---|---|---|---|---|
| Verbier | 1110 | 741 | 875 | 976 |
| Crans-Montana | 1314 | 624 | 675 | 1246 |
| Arolla | 1307 | 661 | 1043 | 921 |

**For other resorts,** one that lies close to the edge of a zoom 7 tile could still have a gap. When the resort job makes a package, it works out these four numbers from the base map's area. If any is under 480, it prints which side and how far the map reaches. It doesn't stop, because the resort is still usable. Nothing is printed for the three resorts we have.

### States

| State | What happens |
|---|---|
| Offline | No difference. Everything comes from the package, with 0 network requests |
| Slow phone | The background shows until tiles are drawn, as now, in a slightly different colour |
| Map or package can't be loaded | The same messages as now |
| No location, or outside the map | The same messages as now, and the map doesn't move |

### Acceptance criteria

Check each on both iPhone and Android with the packaged Verbier and the network blocked, unless it says otherwise.

1. On the opening map, every lift name has its lift icon beside it. If "Mont-Fort" is shown, it is beside the icon on the Mont-Fort lift. Other lift names are still shown.
2. Zoomed in past 12, icons, runs, the base map and the look of names are the same as on `main`. After zooming in from further out, a lift's name may be on a different side of its icon, which can move or hide a few names near it.
3. With an accurate location at 46.16, 7.36, tapping "Show my location" on the opening map puts the blue dot in the middle, with the run or lift named in "Nearest" in view. This works in portrait and landscape.
4. On the trial at 46.0931, 7.2508, the button still gives zoom 15.0. A map that is already closer keeps its zoom.
5. At zoom 9, dragged as far as it goes to the west, east, north and south, the map shows forests and valleys right to every edge of the screen, with no plain strip. Check in portrait and landscape.
6. The same is true at about zoom 12 and 15. The shapes past the detailed map are rougher there, which is expected.
7. The map's centre still stops at the edge of `baseMapArea`, such as longitude 7.42 in the east. The westernmost, easternmost, northernmost and southernmost runs or lifts, and the end of a route to one of them, can each be dragged clear of the location button, in portrait and landscape.
8. The opening view, a chosen run and a route have the same zoom and centre as on `main`. Diagnostics say "Base map: drawn" and "Network requests: 0".

### Tests

- **Core, location:** the zoom at 10, 300 and 500 metres, with nothing within 500 metres, and with an inaccurate position. At 300 and 500 metres, the nearest place is 50 points from the user at that zoom.
- **Core, style:** `basemap-wide` uses the same file as `basemap` with a `maxzoom` of 7. Its layers are below every detailed one, match them in filter and paint, and show no text. The background matches the earth. `lift-overview` ends where `lift-icons` and `lift-labels` start, and shows no name without an icon. Replace the existing test of the step at zoom 12.
- **Resort job:** nothing is printed for the areas of the three resorts, and an area just inside a zoom 7 tile's edge names the right side.
- **Maestro:** one new check, that `packaged-resort.yaml` finds "Icons: drawn" on the opening map, because `lift-overview` is the only layer that draws lift icons below zoom 12. Nothing else is added, because Maestro can't see strips or which name is beside which icon. Both existing flows have to pass on both apps on the commit to be merged.
- **By hand:** criteria 1 to 7. Attach before and after screenshots of the opening map and of zoom 9 dragged fully west, in portrait and landscape, without a real location in them.

### Non-functional needs

- **Speed:** one more tile, about 0.5 MB once unpacked, is drawn. Panning should feel the same, and a stored resort should still open within 3 seconds on the simulator and emulator.
- **Size and cost:** the style grows by about 1 KB. No new files, downloads, libraries or cost.
- **Accessibility:** labels, buttons and the list don't change.
- **Analytics and privacy:** no new events. The user's position is still never saved, logged or sent.

### Publishing

The app builds take the style from this repository, so both apps get all three fixes from their next build, with the package that is live now. No new package is needed, and no new base map.

A changed style does affect automatic updates: by the rules in `docs/development.md`, resorts wait for a publish by hand first. Say so in the pull request. Don't start that publish.

### Documents to update

In `docs/development.md`: "The camera's limit" under "Things to know about MapLibre", what "Icons" and "Labels" mean in diagnostics, the note on when lift icons are hidden, and the new message from the resort job.

### Out of scope

- Changing the main screen, its buttons or the list.
- Limiting the map by the edge of the screen instead of its centre.
- Cutting new base maps, or place names outside the detailed map.
- Making every run's name fit on the opening map.

### Assumptions

- **Filling the strips is better than stopping the map sooner.** A limit on the screen's edge would need code in both apps, could move a route behind the location button, and couldn't remove the strips in landscape, where the screen is wider than the detailed map at zoom 9.
- **Zoom 7 is the best level to stretch.** Zoom 8 ends 86 points west of Verbier's base map at zoom 9, which is too close. Zoom 6 reaches further, but has almost no forest.
- **`maxzoom` on a source works in both apps.** The code of the pinned versions, MapLibre Android 13.8.1 and iOS 7.1.0, uses it in place of the one in the file. It hasn't been tried in the running apps, so try it first. If it doesn't work, stop and report it.
- **50 points** suits the smallest maps. It is one number to change later.
- "Nearest" names the place that is easiest to start from, which can be up to 20 metres further than another. That place is the one kept in view.

## QA

Checked on 28 December 2026 from `main` at 624ab40, using debug builds with the network blocked. On the Android emulator (Android 17) and an iPhone 18 Pro simulator (iOS 27). No real phone or smaller iPhone was used. "Before" is a build from before this change.

**Result: criterion 6 fails on both apps.** [Feature 160](160-plain-strips-closer-in.md) has the steps and the fix.

**Update, 29 December 2026:** feature 160 is in `main` and passed QA. Criterion 6 is now met on both apps. The rest of this section is from the first check.

| Criterion | Android | iPhone | What was seen |
|---|---|---|---|
| 1. Lift names beside their icons | Pass | Pass | Every name on the opening map in portrait (11 on Android, 9 on iPhone) is beside the icon at the middle of its own lift, checked against the resort's data. "Mont-Fort" isn't shown there. On Android at zoom 10.4 it is, beside its lift |
| 2. The same from zoom 12 | Pass | Pass | Icons, runs and the base map match the build from before, at zoom 12.4, 13.4 and 15.4 on Android, 12.0 on iPhone, and with Mont-Fort chosen on both. A few names moved, appeared or went, which the criterion allows. For example, Mont-Fort's name now hides that of the run "Course Ancienne Speedski" |
| 3. "Show my location" at 46.16, 7.36 | Pass | Pass | Zoom 13.17, with the dot in the middle and Tsa in view, both ways up |
| 4. Trial, and a closer map | Pass | Pass | Zoom 15.0 on the trial. A map at 16.4 on Android and 16.0 on iPhone stayed there |
| 5. No strips at zoom 9 | Pass | Pass | Dragged to the edges and corners at 9.0, both ways up |
| 6. No strips at about zoom 12 and 15 | **Fail** | **Fail** | Forests, roads and a lake stop at a straight line, with up to a quarter of the map plain past it at about zoom 12 in landscape, and half of it at about 15 at the south edge |
| 7. Limits on the centre | Pass | Pass | On Android it stops at 7.15, 7.42, 46.0275 and 46.215. On iPhone only 7.15 and 46.0275 were read as numbers. On both, the outermost places, and a route's end at Les Masses, can be moved clear of the button |
| 8. Same opening view, choice and route | Pass | Pass | The zooms and centres are the same as before for the opening map, Mont-Fort and an 8-step route: 9.44, 13.87 and 11.9 on Android, and 9.36, 13.83 and 11.84 on iPhone. "Network requests: 0" was read by hand on Android only. "Base map: drawn", and the iPhone's 0 requests, come from the app tests on the same code |

**Also tried on Android**

- "Show my location" 10, 160 and 460 metres from a run or lift, well outside the map, and with an inaccurate position. The first three zoomed to 15.0, 14.1 and 12.5, and the others gave the right message.
- Text at twice the size, a 320 dp wide screen, and both together. The dot and the Tsa lift stayed in view.
- A 360 dp wide screen in landscape. 460 metres south of the nearest run, the map has no run or lift in view. That is also in feature 160.

**Also tried on iPhone**

- "Show my location" 10 and 460 metres from a run or lift, and well outside the map. The first two zoomed to 15.0 and 12.5, with the nearest place in view, though only just in landscape. The last gave the right message and left the map alone.
- The largest accessibility text size, both ways up. The dot and the Tsa lift stayed in view.

**Passed, but could be better**

1. The opening map has 11 lift names on Android and 9 on iPhone, instead of 21, and a few icons have no name. Among those gone are Mont-Fort, Tzoumaz, Esserts and Bambino 2.
2. Below zoom 12, a route can cross a lift with neither a name nor an icon. From Médran 2 to the top of Lac des Vaux 2, at zoom 11.9, Funispace and Lac des Vaux 2 had their names before, and now don't. It is the same on both apps. The steps in the list still name them.
