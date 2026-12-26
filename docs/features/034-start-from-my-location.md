---
status: idea
release: first
---

# Start from my location unless I choose another start

Have a new route start from where I am without my choosing it, as Citymapper does, so that I only have to say where I'm going.

This follows [feature 026](026-route-from-my-location.md), which adds "My location" to the choices for the start and finds a route from it. After that feature, **From** still says "Choose a start" until I choose.

Things to settle:

- When **From** is filled in. Location may not be allowed yet, and [feature 006](006-my-location.md) never asks for it when the app opens.
- What happens if my location is unknown, inaccurate, or too far from any run or lift. A start that can't work shouldn't get in the way of choosing another.
- What **Clear route** leaves in **From**. [Feature 033](033-screen-reader-after-clearing.md) moves the screen reader there, and expects it to say "Choose a start".
- Whether a start that I chose myself stays when I choose a new end, and how I get back to my location.
