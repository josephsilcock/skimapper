---
status: idea
release: first
---

# Know when I'm on a freeride run

When I'm on a freeride run, tell me so, and let a route from "My location" start there if I have chosen to use freeride runs.

This follows [feature 141](141-routes-with-freeride-runs.md). Until this is built, "Nearest" names the nearest ordinary run or lift, as in [feature 006](006-my-location.md), and a route from "My location" starts at one, as in [feature 026](026-route-from-my-location.md). The ground in between may not be safe, which the app already says.

This matters most for someone on "Jean Blanc (itineraire)" in Verbier. Before feature 032, the app knew it as a red run, named it as the nearest, and started routes on it.

Already decided, on the side of safety:

- "Nearest" can name a freeride run, always with "Freeride run, not groomed". That includes runs named "itinéraire". In the new layout of [feature 110](110-map-with-a-sheet.md#design), this is in the note on the map (part 153), and before that part is built, in "Your location" in the sheet. The words "not groomed" are never cut off, in the note or at large text sizes.
- A route starts on one only when "No limit, with freeride runs" is chosen, and then has the same warnings as any other route that uses one, in the same places. The "My location" warning comes first.
- When it isn't chosen, the route starts at an ordinary run or lift, as now. If only a freeride run would give a route, the message from feature 141 appears in the sheet.

Things to settle:

- What to say to someone who is on a freeride run with the choice off. Walking to an ordinary run could be more dangerous than skiing down.
- Whether an ordinary run or lift that is almost as close comes first, as lifts do now.
