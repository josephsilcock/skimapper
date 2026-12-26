---
status: built
release: first
---

# Update resorts automatically

Keep every resort up to date with OpenSkiData without anyone having to start it. A scheduled GitHub Actions workflow would:

1. Download OpenSkiData once.
2. Build every resort again, and skip those that haven't changed.
3. Hold back any resort whose changes look wrong, and tell the maintainer why. Its published version stays online.
4. Publish the rest.

This follows [feature 035](035-resort-data-out-of-git.md), which moves the data out of Git, so that an update doesn't need a pull request, and [feature 037](037-keep-two-versions.md), which deletes old versions. It builds on [feature 029](029-publish-resorts.md), whose workflow starts only by hand and always waits for approval.

**Decided by the maintainer on 26 December 2026:** resorts that pass every check go live by themselves, without approval. The automatic checks are then the only thing between bad source data and skiers, and old versions are deleted without anyone reading the list first.

## Spec

### Problem

Resorts get newer data only when the maintainer starts a publish, reads it and approves it. That is easy to forget, and doesn't work for many resorts.

The user is the maintainer. Skiers get newer runs and lifts.

The main risk is publishing something wrong that people then follow on a mountain. So **when it isn't clear that a change is right, hold it back**. The published version stays online.

### Words used here

- **Automatic run:** a run that the schedule started, including when someone runs it again.
- **Hand run:** a run started with **Run workflow**.
- **Held back:** the resort keeps the version that is live, and nothing from the new build is published or kept.

### When it runs

Weekly, on Wednesdays at 03:17 UTC, all year. It is a `schedule` in the existing `publish.yml`, so both kinds of run share the same steps.

It is **off until the maintainer turns it on**. Automatic runs do nothing unless the repository variable `AUTOMATIC_UPDATES` is exactly `on`. Both the prepare job and the publish job check it, so turning it off also stops a publish job that hasn't started.

Only one run goes at a time, as now. Set the concurrency group's `queue` to `max`, so that a waiting automatic run and a waiting hand run can't cancel each other. An automatic run waits while a hand run is waiting for approval.

### What an automatic run does

1. **Restore** the kept versions and their data, as now.
2. **Download** OpenSkiData's files with the existing step, which never tries twice in 24 hours and uses files less than 24 hours old again.
3. **Build** every resort that has settings, starting from its live version. One resort that can't be built doesn't stop the others.
4. **Check** each one as described below, make its package with the base map that is live, and compare that with the live package.
5. **Sort** the resorts into unchanged, held back and to publish.
6. **Publish** the last group with the existing publish job. If that group is empty, nothing is deployed, kept or deleted.
7. **Tell the maintainer** if anything was held back.

A resort that is held back keeps exactly its entry in the live list. Its live package and data archives follow the [rules for a resort that didn't change](037-keep-two-versions.md#what-is-kept).

An automatic run never cuts a base map, and never adds a resort to the list or removes one.

### What is held back

Compare each new build with the live version. A resort is **unchanged** if its new `resort.json` and package are the same as the live ones and the area in its settings hasn't changed. Otherwise, hold it back if any of these is true.

**It couldn't be made safely:**

| Check | Exists today |
|---|---|
| The build fails, such as too few lifts or runs joining up, or no example route | Yes |
| It has uncertain IDs | Yes |
| The package fails, such as a name that the font can't draw, or a file over the limit | Yes |

**The data changed in a way that looks wrong:**

| Check | Why |
|---|---|
| Any lift was added or removed | Lifts seldom change, and a wrong one breaks many routes |
| More runs were added than the larger of 2 and 2% of the live runs. The same for runs removed, and for runs whose name changed | A mapping mistake or vandalism is often large. The limit is 2 runs for Arolla and Crans-Montana, and 7 for Verbier |
| Any run became easier | It could send someone down a run that is too hard for them |
| Any run or lift now goes the other way. Its new start is nearer to its old end, and its new end nearer to its old start | A route could send someone the wrong way |
| For any run or lift, under 80% of its old line is covered by the new one, or the other way round. Use the job's own `covered` | It was moved, or is now something else |
| Any lift was in the resort's main part and no longer is | Part of the resort was cut off |
| Any run is newly in one of the report's lists "Runs that can't be reached from the main part" and "Runs with no way back to a lift" | Someone could be stranded |

**A person hasn't published it before:**

| Check | Why |
|---|---|
| It is a new resort, or its folder has been removed from `resort-data/` | Adding and removing resorts stay as deliberate steps |
| Its settings differ from those that the live version was built with | Settings can loosen the checks, such as `lowerLimits` |
| Any file in the package, apart from `resort.json` and `manifest.json`, differs from the live one | A new style, font, icon or base map hasn't been approved |

If several are true, give every reason. Keep the limits together in one place, as named constants. The checks on the data belong in the resort job, which already has the live `resort.json` and can work out what can be reached.

### What still stops the whole run

These aren't one resort's problem, so the run fails and nothing changes online:

- the live list, a release or any archive is missing or damaged
- OpenSkiData can't be downloaded or read
- a new ID list lacks an ID, which is a fault in the code
- a limit on the number of files or archives would be passed
- a tool crashes, or fails without saying which resort was at fault

All the promises of features 029, 035 and 037 hold for automatic runs too. IDs are never lost or used again, what is live and what was live just before are never deleted, and deletion comes last.

### How the maintainer hears

If a resort was held back, a last job **fails on purpose**, after the rest have been published. GitHub then emails the maintainer, as it does when any run fails. No issue is opened and no new service or permission is needed.

The run's summary starts with what was held back. For each resort it gives every reason, naming the runs and lifts with their IDs and places, and what to do next. For uncertain IDs it has the entry to copy, as now. It also has the list of changes and the report for each resort that was built. The rest is as now, but doesn't say that it is waiting for approval.

A resort is held back again each week until it is dealt with or the source is corrected, so the email comes each week too. A run with nothing held back and nothing to publish succeeds, and sends nothing.

### Letting a change through

The way through is always a hand run, with approval.

| Reason | What to do |
|---|---|
| The data looks wrong, but it is right | Start a hand run with the resort's ID in a new input, `resorts`. Read the summary and approve it |
| The data is wrong | Correct it in OpenStreetMap or in the settings. Until then, do nothing |
| Uncertain IDs, or a check that needs a setting | Change the settings, merge, then start a hand run |
| A new or removed resort, changed settings, or new style, fonts or icons | Start a hand run. A new resort or a larger area also needs a base map date |

`resorts` takes one or more IDs with spaces between them, and builds those as well as any that are new or have changed settings. An unknown ID stops the run before it downloads or builds anything. The input is checked and passed as an environment variable, never put into a shell command.

Hand runs otherwise work as now. They always wait for approval through `production`, and one failure stops them. They hold nothing back, but the summary says, for each resort that was built, why an automatic run would have held back its data. Approving lets it through.

### Undoing an automatic update

Turn automatic updates off first. If not, the next run would publish the same data again, because it passed the checks. Then [undo it in Cloudflare](../development.md#undo-a-publish) as now, and don't run the old run again. Turn updates back on once the data has been corrected.

### If something goes wrong

| Problem | What happens |
|---|---|
| The download fails, or was tried and failed within 24 hours | The run fails and GitHub emails. The next week's run tries again |
| Deploying or deleting fails | As now. **Re-run failed jobs** is safe, and still needs no approval |
| The new environment isn't set up | The publish job stops at its first step and changes nothing |
| Updates are turned off while a run is going | A publish job that hasn't started is skipped. To stop one that has, cancel the run |
| GitHub is busy and misses a run | Nothing. The next week's run catches up |
| The repository has no activity for 60 days | GitHub turns off the workflow, including hand runs. What is online stays. To turn it on, go to **Actions > Publish resorts > Enable workflow** |
| A phone is offline or slow | No change, because the app isn't affected |

### What the maintainer sets up

The implementer writes these steps in `docs/development.md`, but doesn't do any of them.

**To turn it on:**

1. **Check that deletion works.** Start a hand run with `recut_all` ticked and a newer `base_map_date` than last time, so that every resort gets a new version. Check what the summary says will be deleted, then approve it. **Delete old versions** should pass, and `resort-packages` should then have two versions of each resort. Don't go on until this has worked.
2. **Make a second Cloudflare token**, so that it can be withdrawn without affecting hand runs. In Cloudflare, go to **Manage account > Account API tokens > Create token**, and use the same choices as step 5 of [Set up publishing](../development.md#set-up-publishing).
3. **Make the environment.** In GitHub, go to **Settings > Environments > New environment** and name it `production-automatic`. Don't add required reviewers. Under **Deployment branches**, choose **Selected branches and tags** and add `main`. Under **Environment secrets**, add `CLOUDFLARE_API_TOKEN` with the new token, and `CLOUDFLARE_ACCOUNT_ID`. Don't change `production`.
4. **Check that failures are emailed to you.** In your own GitHub settings, go to **Notifications** and look at **Actions**.
5. **Turn it on.** Go to **Settings > Secrets and variables > Actions > Variables > New repository variable**. Name it `AUTOMATIC_UPDATES`, with the value `on`.

**To turn it off:** change that variable to `off`. Hand runs still work. To withdraw its access too, delete the second token in Cloudflare.

### Acceptance criteria

**Before merging.** All are tested against local stand-ins for GitHub, OpenSkiData and the site, with made-up resorts. Nobody publishes, or changes a real release or setting.

1. **Off by default.** An automatic run does nothing unless `AUTOMATIC_UPDATES` is `on`. Workflow tests show that both jobs check it.
2. **Hand runs still wait for approval.** Only a run that the schedule started uses `production-automatic`. Every other kind of run uses `production`. The prepare job's token stays read-only, and it has no secrets.
3. **One problem doesn't stop the others.** In one automatic run with several resorts, one fails to build, one has uncertain IDs, one can't be packaged, one has a suspicious change, one is unchanged and one has a small, safe change. Only the last is published. The entries of the others in the list are exactly as they were, and neither release gets anything from their builds.
4. **Every check works.** For each row in the three tables under [What is held back](#what-is-held-back), a test shows a resort being held back with the right reason. For each limit, another shows a change just inside it going through.
5. **Faults that affect everything stop the run.** For each item under [What still stops the whole run](#what-still-stops-the-whole-run), no release or site changes.
6. **The maintainer is told.** If anything was held back, the run ends as failed, but only after the rest have been published. The summary gives each resort's reasons and what to do. If nothing was, the run succeeds. A name with Markdown, HTML or a workflow command in it appears as plain text and does nothing.
7. **A change can be let through.** A hand run with a held-back resort's ID in `resorts` builds it, says why it would have been held back, and publishes it once approved. The next automatic run finds it unchanged. An unknown or badly formed ID stops the run.
8. **The documents are right.** `docs/development.md` covers how to turn updates on and off, what is held back, letting a change through, undoing an automatic update and the 60-day limit. It no longer says that publishing starts only by hand or always waits for approval. CI passes, including the tests of features 029, 035 and 037.

**After merging,** the maintainer does the [setup](#what-the-maintainer-sets-up), then checks the first automatic run: its summary, the list online and both releases. Don't set `qa-passed` until that run, and one that held something back and sent an email, have been seen.

### Non-functional needs

- **Cost.** Nothing. Actions is free for a public repository. No new service, library or action.
- **Security.** Text from OpenSkiData is untrusted in logs, summaries and shell commands. Only resort IDs that match the known pattern pass between jobs. The job that fails on purpose gets no permissions or secrets. Actions stay GitHub-owned and pinned.
- **A consequence to know about.** Code merged to `main` can use `production-automatic` without approval. That comes with going live automatically. Its token can only deploy to this one Worker.
- **Speed.** The jobs keep their time limits of 60 and 20 minutes. Preparing three resorts takes about three minutes today.
- **Failures are shown.** No new retries.
- **Accessibility and analytics.** Not applicable, because no screen changes.

### Out of scope

- Newer base maps on a schedule. They come from Protomaps and change slowly, so use a hand run with `recut_all` about twice a year.
- Approving or rejecting one resort within a run, or stopping updates for only one resort.
- Opening issues, or sending messages through another service.
- Keeping the schedule on after 60 days without activity. The known ways need another permission or an artificial commit.
- Undoing a bad update automatically.
- Any change to the apps, the core, the formats or the addresses that phones use.

### Assumptions

- **The limits are first guesses.** Between the source files of 23 and 26 December 2026, no run or lift changed in any of the three resorts, so there is no real change to measure against. They are strict on purpose. Look at them again after about two months of runs.
- **Weekly is often enough.** Resorts seldom change, and it is well inside OpenSkiData's limit.
- **Small wrong changes can still get through,** such as one badly drawn new run, or a few runs lost each week. The maintainer accepted that the checks are the only protection.
- **A change to the resort job's code can reach phones through an automatic run,** if its effect is within the limits. After merging one, start a hand run with `build_all` first.
- **The first hand run proves only that packages are deleted.** A data archive is first deleted when a resort gets its sixth version, and each has two now. That will probably be in an automatic run. Feature 037's checks still apply, and that run is worth looking at.
- **GitHub emails the right person.** Its documents say that it tells whoever last changed the schedule or turned the workflow back on. That is the maintainer, whose account merges the pull requests.
- **Names** of steps, commands and files are up to the implementer, apart from the variable, the environment and the input.

## QA

Checked on 26 December 2026 from `main` at b98d09d, by running the resort job and the publish commands on made-up resorts, up to 27 in one run, with a pretend GitHub and site. The server's 223 tests and the resort job's 198 also passed. Nothing was published, and no setting was changed.

**Result: criteria 1 to 8 passed, but the feature isn't finished.** The new workflow has never run on GitHub, by schedule or by hand. The status stays `built` until the maintainer has done the [setup](#what-the-maintainer-sets-up) and seen the runs listed below.

| Criterion | Result | What was seen |
|---|---|---|
| 1. Off by default | Pass | The variable isn't set, so both jobs would be skipped. Both jobs' own check accepts only `on`. With `ON`, the run would fail with a message and do nothing. With `off`, it would be skipped |
| 2. Hand runs wait | Pass | Read from the workflow. Only the schedule uses `production-automatic`. The prepare job can only read, and gets no secrets |
| 3. One problem doesn't stop the others | Pass | In one run, 5 resorts with small changes were published, 21 were held back and 1 was unchanged. The other entries in the list stayed the same, and the releases got files only for the 5 |
| 4. Every check | Pass | Each row held back a resort with the right reason. Two runs added, removed or renamed, a harder run and a line moved by 8 metres went through. The tests cover the 2% and 80% limits |
| 5. Faults that stop the run | Pass | Source files that were missing, cut short, a web page or had an unknown difficulty, a missing or damaged list, and missing or damaged archives. A failed download, tried without a network, also stopped. The tests cover the lost ID and the limits on files and archives |
| 6. The maintainer is told | Pass | The summary gave every reason and what to do. A name with Markdown, HTML and workflow commands appeared as plain text. The last job's script fails, and its condition runs it after publishing. The email can't be checked yet |
| 7. Letting a change through | Pass | A hand run that named the resort explained it and published it, and the next automatic run found it unchanged. Eight unknown or badly formed IDs stopped the run before anything was built |
| 8. Documents | Pass | `docs/development.md` matches the workflow and the code. CI passed on the final commit, 453d322 |
| After merging: the first automatic run, and one that holds something back and sends an email | Not tested | Only the maintainer can do these |

Also tried:

- **Failures part-way:** GitHub failing at each upload and each deletion. Running the publish job again always finished correctly, and running a finished one again changed nothing.
- **A late automatic run:** after a hand run had published something else, it stopped without changing anything. The next one caught up.
- **Eight updates in a row:** two packages and five data archives were left. A run that was closed for seven of them got its old ID back.
- **A rollback with updates still on:** the next run would publish the same data again, as the guide warns.

**What only the maintainer can confirm, after the setup:**

1. GitHub starts the workflow on a Wednesday, and skips it while the variable isn't set.
2. `production-automatic` publishes without asking, and a hand run still asks.
3. The second Cloudflare token works.
4. An automatic run and a hand run wait for each other.
5. A run that holds something back sends an email.

**Found, but not a failure of these criteria:**

1. **Low:** if a resort is held back both because it couldn't be built and because its data looks wrong, the summary also suggests a hand run that would fail. This is in [feature 080](080-held-back-advice.md).
2. **Low, now fixed:** the job ignored a run's status, which was already in [feature 044](044-check-source-status.md). In a made-up resort, a new run marked `abandoned` was published automatically. Feature 044 has since been merged, and leaves these runs out.
