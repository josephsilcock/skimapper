---
status: qa-passed
release: first
---

# Put the resorts online

Publish the first three resorts from the Worker in [feature 021](021-deliver-resort-data.md), so that a phone can download them. A GitHub Actions workflow makes the packages and deploys them to Cloudflare, once the maintainer has started it and approved it. This follows features 020, 021, 023 and 024. It comes before the app's downloads can work outside a computer, in features 001, 007 and 008.

## Spec

### Problem

The packages can be made and served only on one computer. The user of this feature is the maintainer, who needs to publish a resort, correct it and undo a mistake, without installing or signing in to anything on a computer. Skiers see no change yet, but features 001, 007 and 008 need a real address to download from.

### Already settled

The maintainer confirmed on 25 December 2026:

- The Cloudflare account exists, on the free plan. It didn't need a payment card.
- Its subdomain is `skimapper-app.workers.dev`. The Worker is called `skimapper` in `server/wrangler.jsonc`, so its address is `https://skimapper.skimapper-app.workers.dev`.
- Deployment and similar work goes through GitHub Actions where possible.

### What gets built

- **A publish workflow**, `.github/workflows/publish.yml`.
- **Commands in `server/`** for what the workflow needs beyond `prepare-site`: restoring the kept versions, and checking a running site. They can be run and tested on a computer, so the workflow file holds little logic.
- **Updated instructions** in `docs/development.md`, replacing the untried deploy steps. They include the maintainer's steps below.
- **Updates to `docs/decisions/001-tech-stack.md`:** Cloudflare needed no payment card, while Sentry's requirement is still unknown. Add where published packages are kept.

The apps, `core/`, `resorts/` and the addresses and formats from feature 021 don't change. A small change to the resort job is fine if the workflow needs one.

**Nothing goes live in this work.** The implementer doesn't start the workflow, deploy, sign in to Cloudflare, or create tokens, secrets, environments or releases.

### Where packages are kept

Each deployment replaces everything online, so every published version has to be kept somewhere else. They go in **one GitHub release** in this repository, with the tag `resort-packages`. It has one archive for each version of each resort, named `<resort>-<version>.tar.gz`.

- It is free, with no limit on total size or downloads. A release can hold [1,000 files](https://docs.github.com/en/repositories/releasing-projects-on-github/about-releases).
- An archive is never replaced or deleted. Every version stays in the site.
- The release isn't marked as the latest. Its text gives the credit and says that the resort files are under the [ODbL](https://opendatacommons.org/licenses/odbl/1-0/).
- The workflow creates the release the first time it publishes.

This replaces `server/site/` on someone's computer as the only copy of old versions.

### Starting a publish

The workflow has only the `workflow_dispatch` trigger, and its jobs run only on `main`. It never starts from a push, pull request, merge or schedule. Only one run can be in progress, and a new one waits instead of cancelling it.

| Input | Meaning |
|---|---|
| `base_map_date` | The date of a [Protomaps build](https://maps.protomaps.com/builds/), such as `20261223`. Needed only to cut a base map. Empty by default |
| `recut_all` | Cut every resort's base map again, not only those that need it. Off by default |
| `first_publish` | Nothing has been published yet, so don't expect a list online. Off by default |

### Job 1: prepare

This job has a read-only token and no secrets. It changes nothing outside its own run.

1. **Check the uncertain IDs.** Read each resort's committed `report.txt`. If it lists an uncertain pair, or that section can't be found, the run stops. See [Uncertain IDs](#uncertain-ids).
2. **Read the live list** from the real address, and keep its exact bytes.
   - Without `first_publish`, stop if the list can't be read or doesn't match its schema. Otherwise a brief fault could look like an empty site.
   - With `first_publish`, stop if there is a valid list, because something has been published.
3. **Restore every kept version** from the release into the site folder. Check each file against that version's own manifest, and that the version and resort match the archive's name. Stop if any is damaged, or if a version named by the live list is missing.
4. **Get the base maps.** Use the one in the version that the live list names. Cut a new one with go-pmtiles if there is none, if the resort's area has changed, or for every resort with `recut_all`. If one has to be cut and there is no date, stop and name the resorts.
5. **Make the packages** from the committed `resort.json` files, then run `prepare-site`. The resort job stops instead of giving a warning, such as when the font can't draw a name.
6. **Write a summary** on the run's page for the maintainer to read before approving. For each resort, give the live version, the new version, whether it changes, the package's size and the number of uncertain IDs, with a link to its report. Include any resort that would leave the list, the number of versions kept, and the total files against the limit of 20,000.
7. **Upload the result** for the next job, kept for 31 days, because an approval can wait for 30.

If nothing would change, say so in the summary and don't ask for approval.

This job never contacts OpenSkiData, so publishing can't break its limit of one download a day. go-pmtiles is version 1.31.2 for Linux, checked against this SHA-256 checksum before it is unpacked: `3ed7dbf4ec2e6dfe5e25b6f70d1ffc932729f93c86db353bf514dd71010a312f`.

### Job 2: publish

This job uses the GitHub environment `production`, so it waits for the maintainer's approval. After that:

1. Stop if the Cloudflare token or account ID is missing. GitHub creates a missing environment with no approval rule, so this also stops a run that was started before the setup.
2. Read the live list again. Stop if it is neither the one that job 1 saw nor the new one, because the site changed while the run waited.
3. Keep the new versions in the release. If a version is already there, check that its contents are the same and leave it.
4. **Deploy the files with the old list.** On the first publish, there is no list yet.
5. Check that every file of the new versions can be downloaded from the real address.
6. **Deploy the same files with the new list.**
7. Check the whole site at the real address.

Steps 4 and 6 are separate so that a phone doesn't see the new list before the files it names. Give each deployment a message with the run number, such as "Publish 12: files, old list" and "Publish 12: new list", so that they can be told apart in Cloudflare.

If a step fails, the run fails and says which step it was and what is live. **Re-run failed jobs** must be safe after a failure at any step.

### Checking a site

One command compares a folder prepared for publishing with an address, and prints every difference. It works on the local Worker and the real address. It checks that:

- the list has the right contents, and phones have to check for a newer one each time
- every file of every version, old and new, downloads with the right checksum and the one-year caching header, following redirects
- an unknown address, and an unknown file in a real package, give status 404

Cloudflare can take a short time to update everywhere, so it tries again for up to five minutes before failing.

### Uncertain IDs

An uncertain ID is a run or lift that may be an old one redrawn. Phones may store IDs once they are published, so these have to be settled first. **All three resorts' reports list none today**, so the maintainer has nothing to decide unless a resort is built again from newer data before the first publish.

If there are any, the summary lists each pair with a link to each place on OpenSkiMap, and the `sameAs` entry to copy into `settings.json`. The entry leaves `same` and `reason` for the maintainer to fill in. The workflow never suggests an answer.

### Undoing a bad publish

In Cloudflare's dashboard, roll back to the "files, old list" deployment from the same publish. It has the old list and every version, so downloads under way still work. This is the quickest way, and needs no computer.

Then correct the resort on `main` before publishing again, because the next publish uses what is there. If the base map was at fault, a new publish uses the one from the version that is live after the rollback.

After a bad first publish, that deployment has no list, so the site offers no resorts. Tick `first_publish` again next time.

### What the maintainer does

Put these steps in `docs/development.md` too. The menu names are from Cloudflare's and GitHub's documentation on 25 December 2026.

**Once, in Cloudflare:**

1. Check that two-factor sign-in is on for the account.
2. Check the account's name, because the workflow's logs are public and could show it. Go to **Manage account > Configurations**. By default the name has your email address in it. If **Account Name** has an email address or a personal name, select **Change Name**, enter something neutral such as `SkiMapper` and select **Save**.
3. Create an empty Worker, so that the token can be limited to it. Go to **Workers & Pages > Create application**, choose the **Hello World** option, name it exactly `skimapper` and select **Deploy**. Don't connect a Git provider. The first publish replaces it.
4. Copy the account ID from **Workers & Pages > Account Details > Account ID**.
5. Create the token. Go to **Manage account > Account API tokens > Create token**, and select **Start from scratch**. Set the scope to **Specified Workers**, choose `skimapper`, and give it the **Editor** role. Under **Token expiration**, choose **1 year**. Then select **Review token** and **Create token**. This token can deploy to that Worker, but can't delete it or reach anything else in the account.

**Once, in GitHub:**

6. Go to **Settings > Environments > New environment**, name it `production` and select **Configure environment**.
7. Select **Required reviewers** and add yourself. Leave **Prevent self-review** off, or you couldn't approve your own runs. Deselect **Allow administrators to bypass configured protection rules**. Select **Save protection rules**.
8. Under **Deployment branches**, choose **Selected branches and tags**, then add a rule for the branch `main`.
9. Under **Environment secrets**, add `CLOUDFLARE_API_TOKEN` with the token. Don't add it as a repository secret, because those don't wait for approval.
10. Add `CLOUDFLARE_ACCOUNT_ID` there too, with the account ID. It isn't a password, but as a secret it is hidden in the public logs.

**For each publish:**

11. Go to **Actions > Publish resorts > Run workflow**, on `main`. The first time, tick `first_publish` and give a recent `base_map_date`.
12. Read the summary. If it is right, select **Review deployments**, choose `production` and select **Approve and deploy**. **Reject** publishes nothing.

**To undo one:** in Cloudflare, go to **Workers & Pages > skimapper > Deployments**. Open the three-dot menu beside the version and select **Rollback**.

### If something goes wrong

| Problem | What happens |
|---|---|
| Uncertain IDs, a damaged or missing kept version, or a package that fails its checks | Job 1 stops before asking for approval, and says what to fix |
| The live list can't be read | Job 1 stops. Try again, or tick `first_publish` if nothing has been published |
| A base map is needed and there is no date, or that build is gone | Job 1 stops and says to give a newer date. Protomaps keeps daily builds for about a week |
| The token is missing | Job 2 stops before it changes anything |
| The token has expired or has too little access | Job 2 stops at the first deployment. The old site stays live |
| The new files can't be downloaded after the first deployment | The new list isn't deployed, so phones keep using the old versions |
| The last check fails | The run fails with each difference. The new list is live, so the message says how to undo it |

### Acceptance criteria

**Before merging**, checked on a computer and in the pull request, without publishing:

1. The workflow can be started only by hand, and its jobs run only on `main`. It uses only GitHub-owned actions pinned to a full commit SHA and listed in `actions.lock`. Its token is read-only by default, and only job 2 can write. The Cloudflare token is given only to the deploy steps, in the job that uses the `production` environment. Inputs reach shell commands only through environment variables, and the date is checked to be eight digits first.
2. The preparation steps, run on a computer with the existing base maps, make a site with Arolla, Crans-Montana and Verbier. The check command passes against it on the local Worker, and `wrangler deploy --dry-run` accepts it without an account.
3. In a test, a second publish with a corrected resort still has every file of the old version. The files-only site has the old list byte for byte, and the final one has the new list. A first publish has no list in its files-only site.
4. Tests show that preparation stops with a clear message for each of these: an uncertain ID, a report without that section, a damaged kept version, a version in the live list that isn't kept, an unreadable live list, and `first_publish` when there is a valid list.
5. Tests show that the check command fails for a changed file, a missing file, a wrong caching header, a wrong list and an unknown address that doesn't give 404.
6. `docs/development.md` has the maintainer's steps, how to publish and how to undo. It no longer tells anyone to sign in to Wrangler or keep `server/site/`. The tech stack file is corrected as described above. The pull request lists what is left for the maintainer.

**After the first publish**, on the real address:

7. The workflow waits for approval, then finishes with its check of the real address passing. All three resorts can be downloaded from `https://skimapper.skimapper-app.workers.dev/v1/resorts.json`.
8. After a second publish that changes at least one resort, the list gives its new version and every file of its old version still downloads. Rolling back as described brings back the old list, and both versions still download. The instructions match what the maintainer saw.

The code can merge once 1 to 6 pass, with the status `built`. Don't set `qa-passed` until 7 and 8 have passed too. For the second publish, `recut_all` with a newer date is enough.

### Non-functional needs

- **Cost.** Nothing. Cloudflare doesn't charge for static files, GitHub Actions is free for public repositories, and so are releases. Don't add R2, a paid plan or another service.
- **Security.** As in criterion 1. Checkout doesn't keep its credentials. Only the step that writes to the release gets GitHub's token in job 2. Use the Wrangler version in `server/package-lock.json`, installed with `npm ci`, and not `cloudflare/wrangler-action`. Treat kept archives as untrusted: refuse links and paths that leave the folder. Keep the account ID out of the repository. The workflow's logs are public, so show only the error lines from Wrangler's output, which can include the account's name.
- **Speed.** Each job takes under 15 minutes for three resorts, not counting the wait for approval, and has a time limit.
- **Privacy.** Wrangler's usage reporting and the Worker's request logging stay off. Set `workers_dev` to true and `preview_urls` to false in `server/wrangler.jsonc`, so that there is only one public address.
- **Licences.** Each package keeps its licence files and credit, both online and in the release.
- **Analytics and accessibility.** None, because no screen changes.

### Out of scope

- Downloading resorts in the apps: features 001, 007 and 008.
- Building resorts from newer OpenSkiData files in Actions. That stays on a computer, and its results reach `main` through a pull request.
- Publishing automatically, or on a schedule.
- A domain of our own. The free address is enough for testing, but buy a domain before the first app store release, because installed apps can't change the address they use.
- Removing old versions. The release has room for 1,000, which is fewer than Cloudflare's limit allows at today's sizes.
- Live lift data, and fixing characters that the font doesn't have ([feature 031](031-name-characters.md)).

### Assumptions

- **A GitHub release is the simplest place for packages.** Actions artifacts expire, and committing base maps would add about 19 MB to the repository for each full set. Moving them later wouldn't affect phones.
- **Undo is in Cloudflare's dashboard**, not a second workflow, because it is one click and works when GitHub doesn't. Cloudflare can roll back to the last 100 versions.
- **The Editor role is enough** for Wrangler to deploy static files to a Worker that exists. Cloudflare says it covers `wrangler deploy`, but doesn't mention static files or the `workers.dev` setting. If the first deployment is refused, nothing changes online. Then give the token the next smallest access that works, and correct the instructions.
- **A rollback brings back that version's static files.** Cloudflare's documentation implies this, and criterion 8 checks it.
- **The first publish cuts new base maps**, because the ones made for feature 023 are only on a computer. If the font can't draw one of their place names, job 1 stops, because of [feature 031](031-name-characters.md).
- **One approval covers both deployments** and the release, because they are one publish.
- **Checking every old version each time is fine** while there are few. If it gets slow, check only their manifests.

## QA

Checked on 26 December 2026 from `main` at 350fcf1, from the logs of the three publish runs, the real address, and copies of the releases behind a pretend GitHub and site. Nothing was published, deployed or rolled back. Features [035](035-resort-data-out-of-git.md) and [037](037-keep-two-versions.md) have since changed what is kept, so it was judged against those.

**Result: passed.** The maintainer did the rollback in criterion 8 and confirmed it.

| Criterion | Result | What was seen |
|---|---|---|
| 1. Workflow safety | Pass | Started by hand, only on `main`, with pinned GitHub actions. Only the publish job can write, and only the two deploy steps get the token |
| 2. Preparing on a computer | Pass | The check passed on the local Worker, and the dry run accepted the site |
| 3. Second publish | Pass | The old version stayed, and the list changed only in the last deployment |
| 4. Preparation stops | Pass | Each case gave a clear message, as did a list that is a web page and a site that doesn't answer |
| 5. Check command | Pass | It failed for a changed file, a missing file, a wrong list and wrong caching. The unknown address is covered by a test |
| 6. Instructions | Pass | One out-of-date sentence is in [feature 045](045-small-data-polish.md) |
| 7. First publish | Pass | GitHub records the maintainer's approval of all three runs, and each one's check of the real address passed. All three resorts download, with the right checksums |
| 8. Second publish and rollback | Pass | The rollback is described below. After [run 51961738459](https://github.com/josephsilcock/skimapper/actions/runs/51961738459), the list has the new versions, and every file of the old ones still downloads |

**Rolling back and forward:** the maintainer did both in Cloudflare on 26 December 2026. Pull request 30 says that every file that should have been online downloaded after each. The maintainer reported one difference: for going forward, the menu says **Promote version**, not **Rollback**. The guide didn't cover going forward, and now does.

Also tried, with the pretend GitHub: failures at each upload, at the deletions and between the deployments. Running the job again always finished correctly. An older run that was approved late stopped without changing anything.
