---
status: idea
release: first
---

# Show freeride runs on the map

Let me see where a resort's freeride runs are, and tell at a glance that they aren't ordinary runs. Routes don't use them yet.

This includes runs named "itinéraire", which feature 032 counts as freeride whatever difficulty the source gives them. In Verbier the two pieces of "Jean Blanc (itineraire)" were red runs in the apps before that. They are missing from any app built with a package made after feature 032, until this brings them back as freeride runs.

This follows [feature 032](032-freeride-runs.md), which puts them in the resort files, and comes before [feature 141](141-routes-with-freeride-runs.md).

Already decided, on the side of safety:

- **Always shown, never like an ordinary run.** They are dashed, in a colour that no ordinary run, lift, walk or route uses, such as `#b45309`. The dashes matter most, because someone who can't tell the colours apart has to see the difference too. Check it in greyscale, and beside lifts, which are dashed as well, or dotted once [feature 111](111-map-look-and-colours.md) is built. Check it on that feature's snow, rock and glacier colours too.
- **Their own kind in the map's data,** never `run`. A style that doesn't know it draws nothing, instead of drawing an ordinary run.
- **Named as freeride everywhere.** On the map the name ends in "(freeride)". The key says "Freeride (not groomed)". In the list and search the detail is "Freeride run, not groomed", with no difficulty or piste colour. That is also true of Jean Blanc: never say that the source calls it intermediate.
- **A warning when one is selected,** with its name and detail, in view without scrolling: "Freeride runs aren't groomed. They may not be marked, patrolled or made safe from avalanches." The app never says that one is marked, patrolled, open or safe, because the data doesn't tell us.
- **Kept apart in search.** Pieces with the same name are joined only if all are freeride or none is. Verbier has both kinds of "Gentianes-Tortin".
- **Not offered as a start or end** until feature 141, and "Nearest" ignores them until [feature 142](142-start-on-freeride-run.md).
- **Nothing is added to the main screen.** The opening view stays the same, so it is worked out from ordinary runs and lifts only.
- **Where things go in the new layout** of [feature 110](110-map-with-a-sheet.md#design) and the parts that follow it (150 to 153):

| Part | Place |
|---|---|
| The key's entry | In the key, which opens in the sheet from the **Key** button beside the credit |
| The rows for freeride runs | In the full list, which "Search runs and lifts" shows before anything is typed |
| A selected freeride run, with the warning | In the sheet, until **Close** |

  If one of those parts isn't built yet, use the same section of today's list in the sheet. The warning must be in view at the sheet's middle height.
- **Tapping one on the map** selects it like any other run, if [feature 112](112-tap-to-show-on-map.md) is built, and shows the same warning. The highlight goes under the dashes, so that they still show.
- **A resort without freeride runs** looks the same as now, with no entry in the key.

Things to settle:

- The app test needs one in [the trial](../development.md#the-trial). Creblet would do. Its bottom is on Route des Ruinettes, and all of it is on the trial's base map. Add only that, and leave the rest of the trial's file as it is.
- What the diagnostics say about them. In debug builds, feature 110 puts these on the map as well as in the rows.
- Changing the style means that automatic updates hold every resort back until the next hand run.
- Whether their names wait for zooming in, as other names do in [feature 114](114-planning-shortcuts.md). The dashes must show at every zoom.
- Whether they fade with the other runs while a route is showing, as in [feature 113](113-steps-and-route-line.md). They must still be told apart from ordinary runs.
