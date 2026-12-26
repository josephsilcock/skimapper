---
status: idea
release: first
---

# Keep resort data out of Git

Keep the resort data that the job makes in GitHub releases instead of Git, so that we can have many resorts and update them often. Git keeps every version of a file for good, and each update needs a pull request.

- **Stays in Git:** each resort's `settings.json`, which is small and written by hand.
- **Leaves Git:** `resort.json`, `ids.json` and `report.txt`. `resort.json` is already in each published package.
- **Published versions:** keep the latest two of each resort, not all of them. The older one is for undoing a publish, and for phones partway through downloading it.

GitHub releases are enough for now, because a release can hold 1,000 files. Move to Cloudflare R2 only if there are several hundred resorts, or if publishing gets too slow. The addresses that phones use wouldn't change.

This changes [feature 024](024-stable-resort-ids.md), which keeps the ID lists in Git, and [feature 029](029-publish-resorts.md), which keeps every published version.

**First, separate the publishing code from the Worker.** `server/src/` holds both today, although only `worker.ts` runs on Cloudflare. Move the Worker to `server/worker/` and the code that runs on GitHub to `server/publish/`. Keep one `server/` project, with shared packages and tests. This moves files and updates the paths to them, and changes nothing about how they behave.

Things to settle:

- `ids.json` can't be made again, because it holds every ID a resort has ever had. Decide how many older copies to keep, and how to stop a failed or repeated run from losing or overwriting it.
- How a new resort, or a correction to `settings.json`, is built and checked before it is published. Today the results are reviewed in a pull request.
- Undoing a publish has to work with the ID list too, so that no ID is ever used for something else.
- Tests in CI use the three resorts' files in Git. They need something small that doesn't have to be downloaded, such as a made-up resort.
- Each package has its own copy of the fonts and icons. Sharing one copy would mean fewer files on the Worker, whose free plan allows 20,000.
- Whether to delete the old files from Git's history. They are small, so leaving them there is probably fine.
