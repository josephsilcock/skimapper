---
status: ready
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

[Feature 110](110-map-with-a-sheet.md) is now built, and keeps at least 120 points of map clear in portrait. In landscape, the uncovered map is the full height above the credit. That should settle this, so repeat the steps before changing anything for it. If the run is in view, leave this out.
