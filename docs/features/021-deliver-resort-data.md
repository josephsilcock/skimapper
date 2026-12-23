---
status: idea
release: first
---

# Deliver resort data

Put the files from feature 020 online, with a list of the resorts available, so that the app can download a resort instead of having it built in. This is the resort files part of the Cloudflare Worker in the [tech stack](../decisions/001-tech-stack.md). Live lift data comes later, with features 012 and 013.

Publishing a new or corrected resort shouldn't need an app release. Choosing a resort (001), downloading it (007) and updating it (008) are the app's side of this.

The Worker needs its own CI job, which runs only when the Worker changes, like the app jobs.

The maintainer has to create the Cloudflare account.
