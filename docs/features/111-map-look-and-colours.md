---
status: ready
release: first
---

# A clearer, better-looking map and app colours

The map should look like snowy mountains and let the runs stand out. The app should have a look of its own, instead of plain grey on iPhone and Android's default purple.

**Prototype:** [`prototypes/declutter/option-1.html`](../../prototypes/declutter/option-1.html), which opens in a browser. Don't copy its code. [`map-and-themes.html`](../../prototypes/declutter/map-and-themes.html) has the contrast checks and what else was tried.

This doesn't need the new layout in feature [110](110-map-with-a-sheet.md), but it is easier to check after it.

## Design

### The map: Quiet snow

Pale snow, rock, ice and forest, so that the runs are the strongest colours. The rock, glaciers, scrub, villages and cliffs are already in the base map, but aren't drawn.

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
| Peaks | `#3a4a5c`, with a white edge |
| Names of runs and lifts | `#13202b`, with a white edge |
| Buildings | As now, `#d5d2cc` from zoom 13 |

- **Runs keep their colours,** because they show difficulty. They get a thin white edge.
- **Peaks:** about four of the highest named peaks on the opening map, clear of the runs, with their heights, and more when zoomed in. The base map has almost none when zoomed out, so each resort's data needs a short list of them. The resort job can make it from the `pois` layer of the base map, which has named peaks at zooms 13 to 15, so no new source is needed. It reaches the apps when the resort data is next published.

### The app: Pale sky

| Part | Colour |
|---|---|
| Buttons, links and icons | `#00609f` |
| Words on buttons | `#ffffff` |
| Words | `#0b2740` |
| Second line of words | `#42596e` |
| Panels | `#ffffff` |
| Fields such as "From" | `#e3f2fd` |
| Start and end bar | `#cfe9fb`, with words in `#0b2740` |
| Dividing lines | `#d3e4f1` |
| Edges of controls | `#64809a` |
| Warning on a route from "My location" | `#231804` on `#ffe9a8`, with an edge in `#92400e`. Today it is a plain row |

Both apps stay light only. Android stops using its default purple.

### What must stay true

- Words have a contrast of at least 4.5 to 1, and the edges of controls at least 3 to 1.
- The map still works offline, with no new service.
- The blue location dot keeps its colour.
