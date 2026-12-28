---
status: ready
release: first
---

# Steps and a route line that are easy to follow

Every route step looks the same, and the route on the map doesn't show which way it goes. Red-blind people could hardly tell its pink from a blue run. Someone should see at a glance what is a lift, what is a run and how hard it is.

**Prototype:** [`prototypes/declutter/option-1.html`](../../prototypes/declutter/option-1.html), which opens in a browser. Don't copy its code. It shows the chosen route line, "R1. Lift and piste". It needs feature [151](151-one-thing-in-the-sheet.md) first. It can be built before or after feature [112](112-tap-to-show-on-map.md). Whichever comes second makes a row of joined walks one button, which marks the row, highlights all its walks and fits them all in view. The prototype shows only the first.

## Design

### Steps

- Each has a symbol for a lift, run or walk. A run's symbol has its difficulty colour, and the difficulty is still given in words.
- Walks are smaller, and walks in a row share one line, such as "2–3 Walk about 50 metres, then 40 metres".

### The route on the map

| Part | How it is drawn |
|---|---|
| Run | Its own colour, thicker, with a white edge |
| Lift | Navy, `#12304f`, with a white line down the middle, so it can't be taken for a black run |
| Walk | A line of navy dots |
| Where each lift or run starts | A small white ring with a navy edge |
| Direction | Small white arrows, spaced well apart. When they were close together, the line looked dashed |

- Other runs and lifts fade while a route is showing.
- The key has "Lift on your route" and "Walk on your route". They replace the single "Route" entry, and this route line replaces the present one, in features [002](002-resort-map.md), [004](004-plot-route.md) and [005](005-difficulty-limits.md).

### Check

- Look at a route with a black run beside a lift. The prototype's two routes have none.
