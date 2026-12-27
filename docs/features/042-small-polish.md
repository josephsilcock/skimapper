---
status: ready
release: first
---

# Small polish from QA of the first features

Small points from testing features [004](004-plot-route.md) and [006](006-my-location.md). None stops anyone using the app.

**Severity: low.**

1. **Buttons that don't look like buttons (iPhone).** **Clear** and **Open Settings** are plain black text, like the rows around them. **Clear route** and **Update route** are blue.
2. **The end of a route can go out of view (iPhone and Android).** Show the route from "Bottom of Médran 2" to "Bottom of Mayentzet", then turn the phone sideways. The map keeps its centre and zoom, so the End marker is off the top. Android has done this since [feature 040](040-keep-map-position.md), by design.
3. **The list jumps when "Last updated" comes or goes (seen on iPhone).** Everything below it moves by a row. At the largest text size, the button VoiceOver was on slid under the "Route" heading.
4. **An approximate position tints the map (seen on iPhone).** Its circle covers most of the resort and dulls the colours of the runs, which show how hard they are.
5. **A small accuracy circle is hard to see (seen on Android).** With the whole resort in view, a circle of 150 metres is nearly invisible.
6. **"Unnamed run, Run, Blue (easy)"** says "run" twice. Seen in the list and the steps.
7. **TalkBack can lose its place when the phone is turned (Android).** If it is on a step that goes out of view in landscape, it jumps to the result line, such as "8 steps". Found while testing [feature 040](040-keep-map-position.md).
