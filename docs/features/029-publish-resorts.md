---
status: idea
release: first
---

# Put the resorts online

Deploy the Worker from [feature 021](021-deliver-resort-data.md) to Cloudflare and publish the first three resorts, so that a phone can download them. This follows features 020, 021, 023 and 024. It comes before the app's downloads can work outside a computer, in features 001, 007 and 008.

The maintainer has to:

1. Create a Cloudflare account on the free plan, with two-factor sign-in. Note whether it asks for a payment card, because the [tech stack](../decisions/001-tech-stack.md#costs) lists that as unknown.
2. Choose the address. Cloudflare's free `workers.dev` address is enough for testing. Buy a domain before the first app store release, because installed apps can't change the address they use.
3. Look at each resort's report and settle its uncertain IDs, because phones may store the IDs once they are published.
4. Sign in to Wrangler, Cloudflare's command line tool, on the computer that will publish.
5. Approve the first publish.

Things to settle:

- **Where the site folder is kept.** It has the only copy of old versions, and each deployment replaces everything online. Publishing from a computer without them would break downloads under way. Before deploying, check that the site still has every version that the live list names.
- **The order of a publish.** For a short time, some of Cloudflare's servers can have the new list and others not yet have the new files. Deploying the files first and the list second would avoid that.
- **How to undo a bad publish** without removing the versions that phones are downloading.
- **By hand or from GitHub Actions.** Actions would need a Cloudflare token with as little access as possible, and somewhere to get the packages from.

To check afterwards, on the real address: the list and every file download with the right checksums and caching headers, unknown addresses give "not found", an old version still downloads after a second publish, and the instructions in `docs/development.md` are right.
