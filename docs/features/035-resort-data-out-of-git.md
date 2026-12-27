---
status: qa-passed
release: first
---

# Keep resort data out of Git

Keep the resort data that the job makes in GitHub releases instead of Git, so that we can have many resorts and update them often. Git keeps every version of a file for good, and each update needs a pull request.

- **Stays in Git:** each resort's `settings.json`, which is small and written by hand.
- **Leaves Git:** `resort.json`, `ids.json` and `report.txt`. `resort.json` is already in each published package.

GitHub releases are enough for now. Move to Cloudflare R2 only if there are several hundred resorts, or if publishing gets too slow. The addresses that phones use wouldn't change.

This changes [feature 024](024-stable-resort-ids.md), which keeps the ID lists in Git, and [feature 029](029-publish-resorts.md), which publishes what is in Git. [Feature 037](037-keep-two-versions.md) then deletes old versions, so that only the latest two of each resort are kept. [Feature 036](036-automatic-resort-updates.md) makes the updates automatic.

**First, separate the publishing code from the Worker.** `server/src/` holds both today, although only `worker.ts` runs on Cloudflare.

## Spec

### Problem

Each change to a resort adds large generated files to Git for good, and needs a build on a computer and a pull request. That doesn't work for many resorts, or for frequent updates.

The user is the maintainer, who adds, corrects and publishes resorts. Skiers see no change.

The main risk is losing `ids.json`. It holds every run and lift ID a resort has ever had, and Git protects it today. If it were lost, an old ID could be given to a different run, and a saved place or shared route would then point at the wrong one.

### Part 1: separate the server's code

Do this first, in its own commit.

| Folder | Contents |
|---|---|
| `server/worker/` | `worker.ts` only |
| `server/publish/` | Everything else from `server/src/` |
| `server/test/` | All the tests, as now |

There is still one `server/` project, with one `package.json`, lockfile and `wrangler.jsonc`. This commit only moves files and updates the paths to them, in the code, tests, workflows and documents. The npm commands keep their names. Finished features' files aren't changed.

### Part 2: where the data goes

| What | Where |
|---|---|
| `settings.json` | Git, as now |
| `resort.json` | In each package, in the `resort-packages` release, as now |
| `ids.json`, `report.txt`, and a copy of the `settings.json` they were built with | A **data archive** in a new release, `resort-data` |

- Each published version of a package has a data archive, named `<resort>-<package version>-<checksum>.tar.gz`. The checksum is the first 16 digits of the SHA-256 of the files inside, so an archive with different contents always has a different name.
- It is a separate release because `resort-packages` will have old files deleted from it, and because each release can hold 1,000 files.
- The release isn't marked as the latest. Its text gives the credit and the ODbL licence, and says not to change or delete anything in it.
- `resort-data/*/resort.json`, `ids.json` and `report.txt` are removed from Git and ignored by it. **Git's history isn't rewritten.** The old files are small, and are one more copy of the first ID lists.

### Protecting the ID lists

These rules matter more than anything else here. If one can't be met, the run stops before it changes anything online, and never carries on with less.

1. **Nothing is overwritten or deleted.** The workflow only adds data archives. The one exception is removing its own incomplete upload, as it does for packages today.
2. **Kept before it is used.** A data archive is uploaded before its package, and both before anything is deployed. After uploading, the workflow downloads the data archive again and compares it. So an ID can't be online without being in a kept list.
3. **A list only grows.** Just before uploading, the workflow checks that the new list has every ID from every kept list for that resort, and every run and lift ID in the new `resort.json`. This check is separate from the resort job's own code.
4. **A list is never started again by accident.** A resort counts as new only if it isn't in the live list and has nothing in either release. Otherwise it must have a data archive, and a live version must have its own.
5. **Damage stops the run.** Each archive is checked against the checksum in its name. It must have exactly the three files, and an ID list whose format is known.
6. **Runs can't cross.** Only one runs at a time, as now. The publish job also stops if `resort-data` has an archive that the run hadn't seen when it was prepared, unless the run added it.
7. **A second copy.** The prepare job also saves every data archive, old and new, as a workflow artifact for 90 days, the longest GitHub allows. This helps if someone deletes the release.

Running a failed job again is safe: an archive that is already there with the same name and contents is left alone.

### Which list a publish starts from

Normally, the list that belongs to the live version. Any ID found only in another kept list for that resort is then added to it as gone, with the details it had there, or as replaced if it was. Entries already in the live version's list aren't changed. If there is nothing to add, the file stays the same byte for byte.

If a resort isn't in the live list, because it was withdrawn or because the first publish was undone, start from its newest archive in the same way.

This is what makes **undoing a publish** safe. The steps in Cloudflare don't change. After a rollback:

- the list from before the bad publish is used again, so any wrong matches in the bad one are forgotten
- IDs first given out by the bad publish stay reserved. The same run or lift can get its ID back, but nothing else can

A publish that failed or was rejected can leave an archive that never went live. Its IDs are reserved in the same way, which does no harm.

### Building in the workflow

The results can no longer reach `main` through a pull request, so the publish workflow builds them. It still starts only by hand, and still changes nothing until it is approved.

The prepare job works in this order:

1. Read the live list, and restore the kept packages and data archives. Put each resort's files where the job expects them, in `resort-data/<resort>/`.
2. Decide which resorts to build: those that are new, those whose `settings.json` differs from the copy in the data archive they start from, or all of them with a new input, `build_all`. That is off by default, and is for newer source data or a change to the job itself.
3. If any need building, get OpenSkiData's files and build those resorts. The rest keep the files they have.
4. Stop if any resort has uncertain IDs. This check moves here, because the reports don't exist earlier.
5. Get the base maps, make the packages and prepare the site, as now.
6. Make the data archives, write the summary, and pass everything to the publish job.

If no package changes, there is nothing to publish and no new data is kept, even if a resort was built. Its IDs are the same, so nothing is lost.

**OpenSkiData's limit of one download a day still holds.** The downloaded files and the record of the last attempt are kept in GitHub's Actions cache, using GitHub's own `actions/cache`. Files less than 24 hours old are used again. The record is saved after a failed attempt too, so running the workflow again can't download twice. If the last attempt failed within 24 hours, the run stops and says when to try again. It doesn't fall back to older files. Runs that build nothing never contact OpenSkiData.

### Checking before approval

The summary replaces the pull request as the place to review results. As well as what it has now, it shows for each resort that was built:

- why it was built
- the number of runs and lifts, and how many were added and removed since the live version
- the name and ID of each run and lift added or removed
- the full report, folded away. If they don't all fit in GitHub's 1 MB limit for a summary, it says which are only in the run's artifact

Names come from OpenSkiData, so they are shown as plain text that can't add links or formatting. The links to reports in Git are removed.

Approving is the review. **Reject** keeps nothing.

### Adding or correcting a resort

1. Change `settings.json`. To try it first, build on a computer as now, which is quicker than using the workflow for each attempt.
2. Merge it through a pull request. CI checks that every `settings.json` can be read.
3. Start the publish workflow, read the summary and approve it.

For an existing resort, a new command, `npm run get-data` in `server/`, first downloads the live `resort.json`, `ids.json` and `report.txt` into `resort-data/`. It prepares the list as described above, needs no sign-in and changes nothing online. Files built on a computer are only for looking at, and are never published.

**Uncertain IDs.** The workflow stops without keeping the build, so the new ID in a `sameAs` entry isn't in the kept list yet. Today the job would refuse that entry. Change the job so that a `sameAs` entry can name an ID given out in the same build, with the same result as building twice today. If the source has changed since and neither the list nor the build has the ID, it still fails with a clear message.

The job's advice to restore files from Git changes to say how to get them now.

### Moving the existing data

This is one step for the maintainer, after the pull request is approved and before it is merged. The implementer adds the command and the instructions, but doesn't run them against the real release.

A new command, `npm run pack-data`, makes the data archives from a folder of the old files. It reads the live list and each live `resort.json`. It refuses if a `resort.json` isn't identical to the live one, or if the ID list lacks any of its IDs. It uploads nothing.

1. Check that feature 029's second publish and rollback test are finished, and that the version you want is live.
2. On a computer, on this feature's branch, copy the old files out of `main` with `git archive`, and run `pack-data` on them. The instructions give the exact commands.
3. On GitHub, go to **Releases > Draft a new release**. Create the tag `resort-data` on `main`, attach the archives, paste in the text that the command prints, clear **Set as the latest release**, and select **Publish release**.
4. Merge the pull request.
5. Start the publish workflow with no options. It should restore everything, build nothing and say that there is nothing to publish.

If someone publishes with the old workflow between steps 2 and 4, repeat steps 2 and 3. If this is forgotten, the first run stops and changes nothing, because the live versions have no data archives. Don't run old workflow runs again after merging, because they use the old code.

### If something goes wrong

| Problem | What happens |
|---|---|
| The `resort-data` release, or a live version's data archive, is missing | Stops before building. The message names the archive and links to the repair steps |
| A data archive is damaged | The same |
| A new list lacks an ID that a kept one has | Stops before uploading. This would be a fault in the code, so the message says not to work around it |
| The download fails | Stops, and says when it can be tried again |
| A resort can't be built, or fails its checks | Stops, and names every resort that failed and why |
| An upload fails, or the copy downloaded again differs | Stops before deploying. The site hasn't changed |
| `resort-data` would have more than 1,000 files | Stops before asking for approval |
| A phone is offline or slow | No change, because the app isn't affected |

`docs/development.md` explains how to repair a data archive. Get it from the latest run's artifact and attach it to the release again. If that has expired, a damaged archive that isn't for a live version can be deleted only if another kept list has all its IDs. For the first three resorts, Git's history has the first list.

### Tests without the real data

- CI uses a small **made-up resort**, committed with the tests: its source data, settings, and the `resort.json`, `ids.json` and `report.txt` the job makes from it. It has lifts and runs side by side, runs that share a way, an unnamed run, a gone ID and an uncertain pair.
- A resort job test builds it and compares the results byte for byte. The server's tests read the same files, so a change to the format of the report or the list can't break the publish step unnoticed.
- The tests that use the three real resorts move to the made-up one, or to `resorts/verbier/`, which stays in Git. The checks on real names, routes and sizes already happen when each package is made.

### Acceptance criteria

**Before merging**, checked on a computer and in the pull request, without publishing or changing a release:

1. The first commit only moves the server's files and updates paths. `server/worker/` has only `worker.ts`, `server/src/` is gone, and the types, all the server's tests and `wrangler deploy --dry-run` pass at that commit.
2. Git no longer has `resort.json`, `ids.json` or `report.txt` in `resort-data/`, and ignores them there. CI passes from a clean checkout without downloading any resort data.
3. In a test against local stand-ins, a publish keeps the data archive before the package, and both before the first deployment. Running the job again after a failure at each step loses, replaces and duplicates nothing.
4. Tests show that a run stops, without changing any release or the site, for each of these: no `resort-data` release, a live version without data, a published resort without data, a damaged archive, a new list that lacks a kept ID, and an archive added by another run.
5. In a test, a publish adds a run and is then undone. The next publish starts from the earlier list and keeps the added run's ID reserved. If the same run is still in the source, it gets that ID back. A different run never does.
6. Tests show that only a new resort, one with changed settings, or all of them with `build_all` are built. A second run within 24 hours doesn't download again, whether the first download worked or failed. A run that builds nothing doesn't contact OpenSkiData.
7. In a test, an uncertain pair stops the run. Adding the `sameAs` entry from the summary then works in the next run with the same source, both for `true` and for `false`.
8. The summary shows what is listed under [Checking before approval](#checking-before-approval), and a name with Markdown in it appears as plain text.
9. With the three resorts' old files from Git and a local copy of the live site, `pack-data` makes three archives. A prepare run that uses them builds nothing and finds nothing to publish. `docs/development.md` has the steps for moving, adding, correcting, undoing and repairing, and no longer says to commit or restore these files. The tech stack file describes both releases.

**After merging**, by the maintainer:

10. Step 5 of [Moving the existing data](#moving-the-existing-data) gives the expected result. A later run with `build_all` downloads, builds and shows its summary, and if approved, adds one data archive for each version that changed.

The pull request can be ready once 1 to 9 pass. It must not merge until the maintainer has finished feature 029's second publish and rollback test, moved the data, and said that it may. Don't set `qa-passed` until 10 has passed.

### Non-functional needs

- **Cost.** Nothing. Releases, Actions and its 10 GB cache are free for a public repository. No new service or library.
- **Speed.** Without a download, preparing three resorts still takes under 15 minutes. With one it should take under 30. Raise the job's time limit to 60 minutes, because the download alone is allowed 30.
- **Security.** As in feature 029. The prepare job's token stays read-only and it has no secrets. Only the step that writes to the releases gets a token that can. Treat archives, cached files and OpenSkiData's text as untrusted. `actions/cache` is pinned to a full commit SHA and listed in `actions.lock`.
- **Failures are shown.** Don't add retries. The existing wait of up to five minutes for Cloudflare stays.
- **Privacy.** No personal details, machine names or local paths in any archive.
- **Licences.** The ID lists are under the ODbL, and keep their licence and credit.
- **Accessibility and analytics.** Not applicable, because no screen changes.

### Out of scope

- Deleting old versions: [feature 037](037-keep-two-versions.md). Until then, everything is kept.
- Running on a schedule, publishing without approval, holding back one resort while others go ahead, and judging whether changes look wrong: [feature 036](036-automatic-resort-updates.md).
- Cloudflare R2.
- Sharing one copy of the fonts and icons between packages. Two versions of 500 resorts, at about 12 files each, is 12,000 files, which is under the Worker's limit. It would also change the package format.
- Any change to the apps, the core, the package format, the resort file's format or the addresses that phones use.

### Assumptions

- **Building in Actions, with approval as the review, is the right replacement for the pull request.** The maintainer prefers work to go through Actions, and feature 036 needs it. Uploading from a computer would need someone to sign in there, and could publish something that nobody else can check.
- **OpenSkiData can be downloaded from GitHub's computers.** This hasn't been tried. If it is refused, the run stops, and resorts that don't need building can still be published.
- **The cache is dependable enough for the daily limit.** GitHub removes entries not used for 7 days, which is longer than the limit needs. An entry could go early if the cache fills up, but that is unlikely at this size.
- **A correction can bring in newer source data too,** because the workflow uses files up to 24 hours old. The summary shows everything that changed.
- **The data archive has its own copy of the settings,** so that the workflow can tell when they have changed without looking through Git.
- **Someone with write access could still delete a release.** Artifacts and Git's history cover that for now. A copy outside GitHub isn't worth another service yet.
- **Deleting old versions is a separate feature,** so that the code that protects the ID lists is reviewed and used before any code that deletes them.
- **The names** of the release, commands, input and files are suggestions, apart from the folders in part 1. The implementer can choose others.

## QA

Checked on 26 December 2026 from `main` at 350fcf1, from the logs of the publish runs, and by running the publish commands on copies of the 12 real archives behind a pretend GitHub and site. No release was changed.

**Result: passed.** The maintainer finished criterion 10 with a run on GitHub later that day.

| Criterion | Result | What was seen |
|---|---|---|
| 1. Files moved first | Pass | Commit f50a79f moves files and updates paths. Its types and 136 tests pass. The dry run was done only on today's `main` |
| 2. Out of Git | Pass | Git has only `settings.json`, and CI passes without the data |
| 3. Order, and running again | Pass | Data, then package, then deployment. After a failure at each step, nothing was lost, replaced or duplicated |
| 4. Stops | Pass | All six cases, and damaged, empty, swapped and extra archives. No release changed |
| 5. Undo | Pass | Automated tests. After an undo, preparing started from the earlier list |
| 6. What is built | Pass | Changed settings built only that resort, and `build_all` built all three. Downloads are covered by tests |
| 7. Uncertain pair | Pass | The entry from the summary worked in the next run, both as `true` and as `false` |
| 8. Summary | Pass | A run renamed with Markdown, HTML and a mention appeared as plain text |
| 9. `pack-data` and instructions | Pass | It made three archives from the old files, and refused a changed one. A run with the real archives built nothing and found nothing to publish |
| 10. After merging | Pass | See below |

**Criterion 10, with newer data:** [run 51961738459](https://github.com/josephsilcock/skimapper/actions/runs/51961738459), with `build_all`, restored all three resorts, built them from the files that [run 51960333185](https://github.com/josephsilcock/skimapper/actions/runs/51960333185) had downloaded less than a day before, and added one data archive for each new version. All 12 archives match GitHub's checksums, and the packages match the files online.

**Criterion 10, with nothing to publish:** the maintainer started [run 52019007249](https://github.com/josephsilcock/skimapper/actions/runs/52019007249) with every box unticked and no resorts named. It restored all three resorts, reported "No resort has to be built", and finished without running the publish job, so it didn't ask for approval. A base map date was filled in, which had no effect because no base map had to be cut. It ran on f978570, which includes feature 036's changes to the workflow. The run's summary page wasn't looked at.
