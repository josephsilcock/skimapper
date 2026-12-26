---
status: idea
release: first
---

# Update resorts automatically

Keep every resort up to date with OpenSkiData without anyone having to start it. A scheduled GitHub Actions workflow would:

1. Download OpenSkiData once.
2. Build every resort again, and skip those that haven't changed.
3. Hold back any resort whose changes look wrong, and tell the maintainer why. Its published version stays online.
4. Publish the rest.

This follows [feature 035](035-resort-data-out-of-git.md), which moves the data out of Git, so that an update doesn't need a pull request. It builds on [feature 029](029-publish-resorts.md), whose workflow starts only by hand and always waits for approval.

Things to settle:

- **For the maintainer:** whether changes that pass every check can go live without approval.
- What counts as looking wrong. Examples are many runs or lifts missing, an uncertain ID, the example route failing, or a name that the map's font can't draw. These checks replace a person reading the changes, and people follow the routes on a mountain.
- How often to run. OpenSkiData allows one automated download a day, and weekly is probably enough.
- How the maintainer hears about a resort that was held back or a run that failed, and how they let a change through.
- One resort's problem mustn't stop the others from being updated.
- How often to cut new base maps, which come from Protomaps and not OpenSkiData.
- GitHub turns off scheduled workflows in a public repository after 60 days without activity.
