---
status: idea
release: first
---

# Mountain shading

Shading the slopes makes the map look like mountains, so that people can match it to what they see around them. The maintainer wants it soft for the whole resort and smoothly stronger when zoomed in.

**Prototype:** [`prototypes/declutter/option-1.html`](../../prototypes/declutter/option-1.html), which opens in a browser. Don't copy its code. Its shading is made from real terrain. It follows feature [111](111-map-look-and-colours.md).

## To settle before building

1. **Offline on iPhone.** The map library's documentation shows this kind of terrain file working offline on Android, but doesn't confirm it for iPhone. This needs a short test on both.
2. **Size.** About 5 MB for Verbier at the prototype's detail, or 17 MB for finer detail, on top of a 12 MB base map. These are estimates from the size of the terrain images.
3. **Credit.** The terrain would probably come from [Mapterhorn](https://mapterhorn.com/data-access), which combines several countries' data. Check the wording that each source needs. It could make the map's credit longer.

## Design

- The light comes from the top left. Shadows are blue-grey, `#345482`, and lit slopes are white.
- The shading goes over the ground colours, and under streams, roads, runs, lifts and names.
- Runs and names must stay as easy to read as without it.
