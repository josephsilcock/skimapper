---
status: qa-passed
release: first
---

# Small polish from QA of the resort data

Small points from testing features [020](020-prepare-resort-data.md), [029](029-publish-resorts.md) and [035](035-resort-data-out-of-git.md). They affect only the maintainer.

**Severity: low.**

1. **A bad resort ID is found late.** `docs/development.md` asks for an ID in lower case, such as `crans-montana`. A folder and ID of `Les Arcs` build, and pass the resort job's and server's tests that CI runs. Only preparing the site refuses it, so the mistake could be merged and then stop a publish.
2. **The packages release is marked "Latest" on GitHub.** Features 029 and 035 say that neither release should be. The workflow asks for this, but `resort-packages` has the label anyway.
3. **An out-of-date sentence.** Under "Resort server", `docs/development.md` says "nothing is online until the first publish". The resorts are online now.
4. **Two unclear failures in the resort job.** A `downloads.json` with a date that can't be read, and a folder named `settings.json`, print a stack trace instead of a message. Nothing is damaged.
5. **Extra text after the end of a source file is ignored.** Every other kind of damage that was tried stops the build.

## Spec

### Problem

The user is the maintainer, who adds resorts and publishes them. Each point costs them time or could mislead them. None puts wrong data online, and skiers see no difference.

### Behaviour

#### 1. A bad resort ID stops the resort job

The resort job refuses a `settings.json` whose `id` isn't in the form that the server requires: lower-case letters `a` to `z` and digits, with single hyphens between words. The pattern is the one for `id` in `formats/resort-list.schema.json`, `^[a-z0-9]+(-[a-z0-9]+)*$`.

- The message names the file and says what an ID must look like, with an example such as `crans-montana`.
- The check is in `readSettings`, so it covers `build`, `base-map` and `package`. CI's existing test of every `settings.json` in the repository then fails for a bad ID, before it can be merged.
- As with other mistakes in the settings, one bad resort doesn't stop the job building the others, but the command still fails.
- The server keeps its own checks.

#### 2. Neither release is marked "Latest"

`make_latest: "false"` isn't enough. GitHub gives the label to a full release by itself when none has been chosen, and both releases are full ones. It never gives it to a pre-release.

- When the publishing code makes a release, it makes it a pre-release, with `prerelease: true`, and still sends `make_latest: "false"`. This applies to `resort-packages` and `resort-data`.
- GitHub then shows "Pre-release" beside them. That is accepted, because neither is a version of the app.
- Reading a release, and adding or deleting files, work as before, because the code finds each release by its tag.
- The instructions in `docs/development.md` for making the `resort-data` release again by hand say to mark it as a pre-release, instead of only clearing the "latest" box.

The code only sets this when it makes a release, and both already exist. So the maintainer changes them once by hand, as described under [Step for the maintainer](#step-for-the-maintainer).

#### 3. The guide says that the resorts are online

Under "Resort server", `docs/development.md` gives the server's address as the one in use, and no longer says that nothing is online.

#### 4. Two failures get a message

| Problem | What the job does |
|---|---|
| The `lastAttempt` in `downloads.json` isn't a date and time | Prints the message it already has for a damaged `downloads.json`, for `download` and `build`. It downloads nothing, and leaves the file as it was |
| `settings.json` is a folder, or can't be read for another reason | Prints that the file can't be read, with its path. This counts as a fault, like other files that can't be read, so `--hold-back` doesn't allow it |

Both end with exit code 1 and no stack trace.

#### 5. Extra text after a source file stops the build

After the bracket that closes the feature collection, only spaces, tabs and line breaks may follow in `runs.geojson` and `lifts.geojson`. Anything else, including a second collection, stops the build. The message names the file and says that something follows the end. The resort's files stay as they were.

### Empty, offline and slow states

Nothing changes. None of these checks uses the network.

### Acceptance criteria

1. With a folder and ID of `Les Arcs`, and otherwise good settings, `build`, `base-map` and `package` each fail with a message that names the file and says what an ID must look like. The same goes for `Verbier`, `les_arcs`, `les--arcs`, `-arcs` and `arcs-`.
2. The IDs `verbier`, `crans-montana` and `4-vallees` are accepted. CI's test of the repository's settings passes, and fails if a folder with a bad ID is added to `resort-data/`.
3. In the server's tests, the first publish makes both releases with `prerelease` as `true` and `make_latest` as `"false"`. Later publishes still find both and add to them.
4. `docs/development.md` no longer says that nothing is online, and its steps for making the `resort-data` release again say to mark it as a pre-release.
5. With a `downloads.json` whose `lastAttempt` is `yesterday`, `download`, `download --if-needed` and `build` each print that the file is damaged and exit with code 1. There is no stack trace, no request is sent, and the file doesn't change.
6. With a folder named `settings.json` in a resort's folder, `build` and `package` each print that it can't be read, with its path, and exit with code 1. There is no stack trace. With `--hold-back` they still fail.
7. A build stops with a message that names the file if `runs.geojson` or `lifts.geojson` has a word, a `}` or a second feature collection after its end. The resort's files don't change.
8. A source file that ends with its last bracket, or with spaces and line breaks after it, still builds. The three resorts build from the real files of 23 December 2026 with the same `resort.json` as before this change.

### Step for the maintainer

Do this once, at any time. Do it for **both** releases: if only `resort-packages` is changed, GitHub can move the label to `resort-data`.

1. On GitHub, open the repository's main page and select **Releases**, to the right of the list of files.
2. Beside **Resort packages**, select the pencil icon.
3. Tick the pre-release box below the description. GitHub's guide calls it **This is a pre-release**, and the page may say **Set as a pre-release**. Change nothing else, and don't touch the attached files.
4. Select **Update release**.
5. Do the same for **Resort data**.

To check, open **Releases** again. Both should say "Pre-release", and neither should say "Latest".

The pull request repeats these steps. The implementer doesn't edit the releases. QA can pass criterion 3 from the tests, and should note whether this step has been done.

### Non-functional needs

- **Speed and memory:** reading the source files takes no noticeably longer. They are still read as a stream, one feature at a time.
- **Tests:** each criterion except 4 and the real files in 8 has an automated test with made-up data. CI doesn't download anything.
- **Cost, analytics and accessibility:** no change. There is no new service, library or download.
- **Apps:** no change, so no iPhone, Android or Maestro check is needed. The change touches only `resortJob/`, `server/` and `docs/`, which CI's path rules don't count as app changes.

### Out of scope

- Editing the existing releases from code, or starting a publish
- Changing the workflows, the formats or any resort's data
- Checking the ID's form in `npm run get-data` or other server commands that don't already do it
- Other problems in `downloads.json`, such as a wrong date for one file, which is only printed or copied and doesn't cause a failure

### Assumptions

- "Pre-release" is a better label than "Latest" for a store of data, and it is easy to change back. The other choice, code that corrects existing releases on every publish, would be permanent code for something done once.
- GitHub's own documentation supports point 2: the [API](https://docs.github.com/en/rest/releases/releases) says that a pre-release can't be the latest, and the [guide](https://docs.github.com/en/repositories/releasing-projects-on-github/managing-releases-in-a-repository) says that the label is assigned automatically if nobody chooses. On 26 December 2026, both releases were full ones and `resort-packages` was the latest.
- A `downloads.json` with a bad date stops `build` too, although `build` doesn't use that date. A damaged record can't be trusted for the versions of the source files either.
- The real files of 23 December 2026 end with a bracket and a line break, so the new check accepts them.
- The five points stay in one feature, because each is a few lines and they can be reviewed together.

## QA

Checked on 26 December 2026 from `main` at 032c327, by running the resort job and the publish commands on a computer, with a pretend GitHub and site. Nothing was published, and no release was changed.

**Result: passed. The [step for the maintainer](#step-for-the-maintainer) hasn't been done yet**, so `resort-packages` is still marked "Latest". No criterion depends on it.

| Criterion | Result | What was seen |
|---|---|---|
| 1. Bad IDs | Pass | `build`, `base-map` and `package` each refused all six IDs, with the file's name and what an ID must look like. They also refused an empty ID, `zermätt`, `../arolla`, and `arolla` with a space or a line break after it. One bad resort among good ones didn't stop the others being built, but the command failed |
| 2. Good IDs | Pass | `verbier`, `crans-montana` and `4-vallees` were accepted. CI's test of the settings passed, and failed when a `Les Arcs` folder was added to a copy of the repository |
| 3. Pre-releases | Pass | The first publish made both releases with `prerelease` as `true` and `make_latest` as `"false"`. A second publish found both and added to them, without making another |
| 4. The guide | Pass | It no longer says that nothing is online, and its steps for making the release again say to mark it as a pre-release |
| 5. A damaged `downloads.json` | Pass | With `yesterday`, all three commands said that the file is damaged and ended with code 1. There was no stack trace, no connection was made, and the file didn't change. An empty date, one with no time and one that doesn't exist gave the same |
| 6. A folder named `settings.json` | Pass | `build` and `package` said that it can't be read, with its path, and ended with code 1 and no stack trace, with `--hold-back` too. So did `build` with a file that it had no permission to read |
| 7. Text after the end | Pass | A word, a `}` and a second collection each stopped the build, for both files, and the message named the file. So did a comma, a `]` and unusual spaces. The resorts' files didn't change |
| 8. Good endings | Pass | Files that end with the bracket, or with spaces and line breaks after it, built. From the whole files of 23 December 2026, all three `resort.json` files are the same as with the code from before this change (98da4a9). So are the ID lists and reports |

**The maintainer's step** matches [GitHub's guide](https://docs.github.com/en/repositories/releasing-projects-on-github/managing-releases-in-a-repository) as it was on this date: **Releases**, the pencil icon, then **Update release**. The guide names the box **This is a pre-release** in its steps for making a release, but doesn't mention it in those for editing one. GitHub's [API documentation](https://docs.github.com/en/rest/releases/releases) says that a pre-release can't be the latest. On this date both releases were full ones.

**Not tested:** the edit page itself, because it needs the maintainer's sign-in, and the new request against the real GitHub, because both releases already exist.
