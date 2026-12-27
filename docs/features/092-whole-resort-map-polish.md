---
status: ready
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
