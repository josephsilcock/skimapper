---
status: idea
release: first
---

# Keep only the latest two versions of each resort

Delete old published versions, so that resorts can be updated often without filling the GitHub releases, which hold 1,000 files each, or the Worker, whose free plan allows 20,000. Keep the latest two versions of each resort's package: the new one, and the one before it for undoing a publish and for phones partway through downloading it.

This follows [feature 035](035-resort-data-out-of-git.md), which never deletes anything, and comes before [feature 036](036-automatic-resort-updates.md), which would otherwise add versions every week. It changes [feature 029](029-publish-resorts.md), which keeps every version.

Already decided:

- Keep two versions of each package, both online and in the `resort-packages` release.
- Keep the data archives of those two versions. Also keep enough others to have the newest five for each resort, because the ID lists in them can't be made again.

Things to settle:

- Which two to keep after an undo. The version that was live just before a publish has to stay, even if it isn't the newest.
- When to delete. It should be the last step, after the check of the real address has passed, and safe to repeat after a failure.
- How to prove that no ID is lost. A data archive may be deleted only if a newer one, downloaded again and checked, has every ID in it.
- `keep` stops today if the release has a version that the run's site doesn't. It has to tell a version left out on purpose from one that another run added.
- How far back an undo can go in Cloudflare once older packages have been deleted from the release.
- What to keep for a resort that is no longer offered. Its newest ID list must stay for good.
