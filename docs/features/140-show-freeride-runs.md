---
status: idea
release: first
---

# Show freeride runs on the map

Let me see where a resort's freeride runs are, and tell at a glance that they aren't ordinary runs. Routes don't use them yet.

This follows [feature 032](032-freeride-runs.md), which puts them in the resort files, and comes before [feature 141](141-routes-with-freeride-runs.md).

Already decided, on the side of safety:

- **Always shown, never like an ordinary run.** They are dashed, in a colour that no ordinary run, lift, walk or route uses, such as `#b45309`. The dashes matter most, because someone who can't tell the colours apart has to see the difference too. Check it in greyscale, and beside lifts, which are dashed as well.
- **Their own kind in the map's data,** never `run`. A style that doesn't know it draws nothing, instead of drawing an ordinary run.
- **Named as freeride everywhere.** On the map the name ends in "(freeride)". The key says "Freeride (not groomed)". In the list and search the detail is "Freeride run, not groomed", with no difficulty or piste colour.
- **A warning when one is selected:** "Freeride runs aren't groomed. They may not be marked, patrolled or made safe from avalanches." The app never says that one is marked, patrolled, open or safe, because the data doesn't tell us.
- **Kept apart in search.** Pieces with the same name are joined only if all are freeride or none is. Verbier has both kinds of "Gentianes-Tortin".
- **Not offered as a start or end** until feature 141, and "Nearest" ignores them until [feature 142](142-start-on-freeride-run.md).
- **Nothing is added to the main screen** except the key's entry and the rows in the list. The opening view stays the same, so it is worked out from ordinary runs and lifts only.
- **A resort without freeride runs** looks the same as now, with no entry in the key.

Things to settle:

- The app test needs one in [the trial](../development.md#the-trial). Creblet would do. Its bottom is on Route des Ruinettes, and all of it is on the trial's base map. Add only that, and leave the rest of the trial's file as it is.
- What the diagnostics say about them.
- Changing the style means that automatic updates hold every resort back until the next hand run.
- If the main screen has been redesigned by then, how they look on its new map colours.
