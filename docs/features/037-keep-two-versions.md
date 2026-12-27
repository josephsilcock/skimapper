---
status: qa-passed
release: first
---

# Keep only the latest two versions of each resort

Delete old published versions, so that resorts can be updated often without filling the GitHub releases, which hold 1,000 files each, or the Worker, whose free plan allows 20,000. Keep the latest two versions of each resort's package: the new one, and the one before it for undoing a publish and for phones partway through downloading it.

This follows [feature 035](035-resort-data-out-of-git.md), which never deletes anything, and comes before [feature 036](036-automatic-resort-updates.md), which would otherwise add versions every week. It changes [feature 029](029-publish-resorts.md), which keeps every version.

Already decided:

- Keep two versions of each package, both online and in the `resort-packages` release.
- Keep the data archives of those two versions. Also keep enough others to have the newest five for each resort, because the ID lists in them can't be made again.

The [spec](#spec) settles the rest.

## Spec

### Problem

Every publish adds a package and a data archive for each resort that changed, and nothing is ever deleted. A GitHub release holds 1,000 files and the Worker's free plan 20,000, so frequent updates would fill them and publishing would stop.

The user is the maintainer, who publishes resorts and undoes mistakes. Skiers see no change.

The main risk is deleting too much: a package that is live or needed for an undo, or the last list that has an ID. ID lists can't be made again.

### What is kept

In this spec, the **new version** is the one in a run's new list, and the **previous version** is the one that was live when the run was prepared. That is read from the live list, so it is right after an undo too. Newest and newer go by when an archive was added to its release, as the code does today. An archive that the run is about to add counts as the newest.

**Packages.** For each resort, keep the new version and the previous version. If that is fewer than two, because the resort didn't change, is new or isn't offered, add the newest others to make two. Drop the rest, both online and from `resort-packages`.

**Data archives.** For each resort, keep:

- every archive of a package version that is kept
- the newest five, whichever versions they are for

These can overlap, so a resort usually has five and sometimes a few more. Any other archive may be deleted, but only if a newer archive for the same resort, which is itself being kept, has every ID in it. If none has, keep it.

| Case | Packages kept |
|---|---|
| A is live, and B is published | B and A |
| B was undone, so A is live, and C is published | C and A. B goes, although it is newer than A |
| The resort didn't change in this publish | The live version and the newest other |
| The resort is no longer offered | Its last live version and the newest other, in this publish. After that, its newest two |

A resort that is no longer offered follows the same rule for good, so its newest ID list always stays.

### How a publish works

1. **Prepare** restores everything, as now. Once it knows the new list, it works out what to delete, saves that **deletion list** with what it passes to the publish job, and takes the dropped packages out of the site to deploy. Both deployments use that site. It has every version that the old and new lists name.
2. **The summary** has a section, "Will be deleted after publishing", which names every package and data archive on the deletion list by resort, or says "Nothing". It also names any data archive that is kept only because no newer one has all its IDs. The maintainer reads this before approving. The counts of versions, data archives and files are those after deletion.
3. **Publish** keeps the new archives, deploys and checks, as now.
4. **Delete old versions** is a new last step, after "Check the whole site at the real address" has passed. It can't run if an earlier step failed.

A run with nothing to publish, or one that is rejected, deletes nothing.

### The delete step

It makes every check before it deletes anything. If one fails, it stops and deletes nothing.

1. Read the live list again. It must be exactly this run's new list.
2. Read both releases again. Each new and previous version must have its package and a data archive there.
3. Nothing on the deletion list may be a new or previous version's package or data archive.
4. For each data archive to delete, download again the newer archive that has its IDs. Check it as [feature 035](035-resort-data-out-of-git.md) does: the checksum in its name, its three files and its list's format. Then check that it has every ID in the archive to delete, which can be read from the run's own checked copy.

Then it deletes the packages, then the data archives, one at a time, and prints each name. It deletes only what is on the deletion list, so never more than the maintainer approved. An archive that has already gone is skipped.

### Running it again

- **Re-run failed jobs** is safe after a failure at any point, including partway through deleting. It finishes what is left.
- `keep` runs again in that case, so it has to accept a release that lacks archives on this run's deletion list. It still stops if a release has an archive that is neither in the run nor on its deletion list, which means another run added it. It still stops if a data archive is missing that isn't on the deletion list.
- If the job isn't run again, the next publish works out the list afresh from everything in the releases, so it clears what was left.

### Undoing a publish

The steps in Cloudflare don't change: roll back to the latest publish's "files, old list" version. Everything that it lists is still in both releases, so the next publish works.

**Only the latest publish can be undone this way.** Cloudflare can roll back to any of its last 100 versions, and an older one still works for phones, because each has its own files. But the next publish then stops, because a live version isn't in the release. `docs/development.md` says to correct the settings and publish again instead. If an older version is really needed, it says to roll back, then do both of these before publishing:

- [Repair the package](../development.md#repair-a-kept-version) from the files that are online.
- If its data archive has gone too, [put it back](../development.md#repair-a-data-archive) from a run's `resort-data` artifact. Each has every archive from before that run's deletions, and lasts 90 days. After that, ask for help, as now.

### If something goes wrong

| Problem | What happens |
|---|---|
| The list online isn't this run's new list, for example after an undo | The delete step stops and deletes nothing |
| A newer data archive can't be downloaded, is damaged or lacks an ID | The same. The message names both archives |
| GitHub refuses a deletion, is slow or can't be reached | The step stops. What is left is only extra |
| The delete step fails or is cancelled | The run's summary says that the new list is live and passed its checks, that some old versions may be left, and that they do no harm. It says to choose **Re-run failed jobs**, or leave them for the next publish. If the publish has been undone, start a new run instead, because running this one again would publish it again |
| There would be over 1,000 packages or data archives before deleting | Stops before approval, as now. Deletion comes last, so both old and new have to fit |
| A phone is partway through downloading a version that is dropped | It gets a 404 and reads the list again, which rule 3 in [Rules for the app](../development.md#rules-for-the-app) already requires |
| A phone is offline | No change |

### Changes outside the code

- **`docs/development.md`:** what is kept, the delete step, how far an undo can go, and the messages above. It no longer says that every version is kept. It still says not to delete anything by hand, except to repair it.
- **`docs/decisions/001-tech-stack.md`:** the two lines that say the releases keep every version. The stack doesn't change.
- **The releases' own text,** in `server/publish/release.ts`, says that the workflow deletes old versions and nobody else should. The code uses it only to make a release, so the pull request gives the maintainer the new text to paste into the two that exist.

### Acceptance criteria

**Before merging.** All are tested against local stand-ins for GitHub and the site, with made-up resorts. Nobody publishes, or changes a real release.

1. After each of several publishes in a row, each resort that has had two versions or more has exactly two packages, in the release and in the deployed site: the new version and the one live just before. One that didn't change, and one no longer offered, also keep two.
2. A is live, B is published and undone, and C is published. C and A are kept, B's package is deleted, and B's IDs are still in the newest list. Undoing C then brings back A, and another publish works.
3. After seven publishes of one resort, the newest five data archives are left. A kept version's archive stays even if it isn't one of those. The newest list has every ID that any deleted list had. A resort that is no longer offered still has its newest archive after more publishes of the others.
4. A data archive isn't deleted unless a newer one has all its IDs. If that is known when preparing, the archive is left off the deletion list and the summary says so. If the newer one is damaged, missing or lacks an ID when it is downloaded again, the step stops and nothing is deleted from either release.
5. The summary names exactly what the delete step then deletes, or says "Nothing". A run that is rejected or has nothing to publish deletes nothing.
6. In the workflow, the delete step comes after the check of the whole site, has no condition that lets it run after a failure, and is the last step that changes anything. It deletes nothing if the live list isn't the run's new list. Only it and the step that keeps new versions get a token that can write.
7. If deleting fails after any number of archives, running the publish job again finishes it, loses nothing that should stay and duplicates nothing. The job still stops for an archive that another run added, or a missing data archive that isn't on its deletion list. The failure summary says what the table above does.
8. The documents and release text are changed as described, and the server's tests and type check pass in CI.

**After merging,** the maintainer pastes the new text into both releases. At the next real publish, they check that the summary's list is right before approving, and that each release then has what it should. Don't set `qa-passed` until that has been done.

### Non-functional needs

- **Cost.** Nothing. No new service, library or stored record.
- **Security.** The prepare job's token stays read-only. The delete step gets the job's own token and no Cloudflare secret.
- **Speed.** The publish job stays within its 20 minutes.
- **Failures are shown.** No new retries.
- **Accessibility and analytics.** Not applicable, because no screen changes.

### Out of scope

- Cloudflare R2, and going past 1,000 files in a release. Five data archives each fills `resort-data` at about 200 resorts, so R2 or a smaller number is needed before then.
- Automatic updates: [feature 036](036-automatic-resort-updates.md).
- Deleting when there is nothing to publish, or a separate clean-up workflow.
- Deleting old versions in Cloudflare, or workflow artifacts. Both expire by themselves.
- Any change to the apps, the core, the formats or the addresses that phones use.

### Assumptions

- **Dropped packages go offline with the first deployment,** before they are deleted from the release. Each deployment replaces the whole site, and neither list names them.
- **"The newest five" is as well as the two versions' archives,** not a limit of five in all. Keeping one too many does no harm.
- **A resort that is no longer offered keeps two packages.** One rule for every resort is simpler, and it can be offered again.
- **For a resort that didn't change, the second package is the newest other,** which may be one that never went live. No record is kept of what was live before, and an undo doesn't need it.
- **Limits are still checked before anything is dropped.** With three versions of a resort during a publish, the release's 1,000 files run out before the Worker's 20,000 do, so the check of the site's files needn't change.
- **A rollback brings back that version's files,** as feature 029 assumes.
- **Names** of the step, command and saved file are up to the implementer.

## QA

Checked on 27 December 2026 from `main` at 20517b0, with a real publish ([run 52095269737](https://github.com/josephsilcock/skimapper/actions/runs/52095269737)) and the server's tests.

**Result: passed.**

The publish had every option empty. A new map style gave all three resorts a new version, the third for each.

- **The summary was right.** It named the oldest package of each resort and no data archives, which the maintainer checked before approving.
- **Only those were deleted.** The `resort-packages` release now has two versions of each resort: the new one and the one that was live before. `resort-data` has all nine of its archives, because no resort has more than five.
- **The site agrees.** The live list has the three new versions. The manifests of the six kept versions can be downloaded, and those of the three deleted ones give 404.
- **Both releases have the new text.**

| Criterion | Result | How it was checked |
|---|---|---|
| 1. Two packages for each resort | Pass | The real publish. Tests cover several publishes, and resorts that didn't change or were withdrawn |
| 2. After an undone publish | Pass | Tests only |
| 3. Newest five data archives | Pass | Tests only |
| 4. No ID is lost | Pass | Tests only |
| 5. The summary is what gets deleted | Pass | The real publish and tests |
| 6. The delete step's place and access | Pass | It ran last in the real publish. Tests cover its conditions and token |
| 7. Finishing a failed deletion | Pass | Tests only |
| 8. Documents, text and checks | Pass | The type check and all 231 tests passed |

"Tests only" means with local stand-ins for GitHub and the site. No data archive has been deleted from the real release yet. That first happens when a resort gets its sixth version.
