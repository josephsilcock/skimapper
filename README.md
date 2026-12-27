# SkiMapper

Citymapper, but for skiing: pick a resort, see its runs and lifts, and plot a route from one place to another.

An Android and iOS app. So far each shows one resort, Verbier. It can search the resort's runs and lifts, and plot a route from one end of a run or lift to another, using no runs harder than a limit you choose. It can also show where you are and the nearest run or lift, and plot a route from there. [Development](docs/development.md) explains how to build and run them. The [tech stack](docs/decisions/001-tech-stack.md) is native Swift and Kotlin apps that share a Kotlin core, with MapLibre for maps.

## Requirements

- New resorts can be added without an app release.
- Analytics and observability.
- Everything runs on free or cheap tiers.
- Optional: rough lift queue times, where that data is available.

Where a requirement doesn't say otherwise, behaviour follows Citymapper.
