---
status: qa-passed
release: first
---

# Deliver resort data

Serve the packages from [feature 023](023-package-resorts.md), with a list of the resorts available, so that the app can download a resort instead of having it built in. This is the resort files part of the Cloudflare Worker in the [tech stack](../decisions/001-tech-stack.md).

Publishing a new or corrected resort shouldn't need an app release. Installed apps will depend on the addresses and file formats, so these have to allow for new versions of a resort, a download that is under way during a publish, and later changes to the formats.

This feature runs only on a computer. [Feature 029](029-publish-resorts.md) puts it online, once there is a Cloudflare account.

## Spec

### Problem

The job makes packages, but nothing can serve them. The user of this feature is the maintainer, who needs to put resorts online. Features 001, 007 and 008 also need fixed addresses and formats to build against. Skiers see no change yet.

### What gets built

- **A Worker in TypeScript**, in `server/`. It uses Cloudflare's static assets, which serve files without running any of our code. Our code only answers requests that match no file.
- **A command that prepares the site**, the folder of files that the Worker serves, from the job's packages.
- **JSON Schemas** in `formats/` for the resort list, the package manifest and the resort file, with examples that both the server's and the resort job's tests use.
- **A CI job** for the server.
- **Instructions** in `docs/development.md` for running it on a computer and for deploying it.

`core/`, `androidApp/`, `iosApp/` and `resorts/` don't change.

### Addresses

| Address | Contents | Caching |
|---|---|---|
| `/v1/resorts.json` | The resort list | Cloudflare's default: a copy can be kept, but must be checked with the server before each use |
| `/v1/packages/<resort>/<version>/<path>` | One file of a package, such as `manifest.json` or `fonts/NotoSansRegular/0-255.pbf` | `public, max-age=31536000, immutable` |

- **A version's files never change** once they are in the site. A corrected resort has a new version, so it has new addresses.
- **Old versions stay.** Each Cloudflare deployment replaces the whole set of files, so the site has to keep every version ever added. A phone that started downloading the old version can then finish it.
- Every file is sent with `X-Content-Type-Options: nosniff`.

### The resort list

```json
{
  "formatVersion": 1,
  "resorts": [
    {
      "id": "verbier",
      "name": "Verbier",
      "country": "CH",
      "area": { "west": 7.15, "south": 46.0275, "east": 7.42, "north": 46.215 },
      "version": "0626f5fa2a5d10e3",
      "size": 12533086,
      "package": "packages/verbier/0626f5fa2a5d10e3/"
    }
  ]
}
```

- `name` and `country` come from the package's `resort.json`, and `area` from `baseMapArea` in its manifest.
- `size` is the total bytes of every file in the package, including the manifest, before any compression.
- `package` is the address of the package's folder, relative to the list's own address. The app uses this and doesn't work out the address itself, so packages can move later, even to another host, without an app release.
- Resorts are in order of ID. The same packages always give the same list.

### Changing the formats later

`v1` covers everything an app reads: the addresses, the list, the manifest, the resort file and the style.

| Change | What to do |
|---|---|
| A new optional field | Stay on `v1`. Add it to the schema and an example |
| A field removed, renamed, now required or with a new meaning, or a style that needs a newer map library | Publish it under `/v2/` beside `/v1/`. Keep serving `/v1/` while installed apps use it |

This works only if the app keeps to these rules, which go in `docs/development.md` for features 001, 007 and 008:

1. **Ignore fields it doesn't know.** The core refuses them today. That is safe while it only reads the package built into the app, but it must change before an app that downloads resorts is released.
2. **Resolve `package`** against the list's address, as a browser does with a link.
3. **If a package file isn't found, read the list again** and start with the version it gives. For a short time after a publish, some of Cloudflare's servers can have the new list and others not yet have the new files.
4. **Check every file against the manifest's checksums**, after any decompression.
5. **Download whole files.** Cloudflare's static assets ignore requests for part of a file, so an interrupted file starts again. The largest is 12 MB today. Files already downloaded, and those whose checksum matches the stored package, needn't be downloaded again.

### Schemas and examples

The schemas use JSON Schema 2020-12. They describe the formats as they are now, and allow unknown fields, because rule 1 depends on that.

- **Valid examples** cover every field, with and without the optional ones.
- **Invalid examples** each have one mistake, such as an unknown difficulty, a line with one point, a missing field or an unknown `formatVersion`. Use mistakes that the core refuses too.

| Tests | What they check |
|---|---|
| Server | Each example passes or fails its schema as it should. The committed `resort-data/*/resort.json`, `resorts/verbier/resort.json` and `resorts/verbier/manifest.json` pass |
| Resort job | The core reads each valid manifest and resort file, and writes back the same JSON values. It refuses each invalid one |

The core can't read the list yet, so only the server's tests cover it. Feature 001 adds the core's side, using the same examples.

### Preparing the site

One command, run with npm in `server/`, adds the packages in `resort-data/.packages/` to the site and writes the list. It never uses the network. Options change the folders it reads and writes, so that worktrees can share them and tests can use temporary ones. The site's default folder is `server/site/`, which Git ignores.

The list has exactly the resorts that have a `settings.json` in `resort-data/`. To stop offering a resort, remove its folder there. Its old versions stay in the site.

The command checks every resort before it changes anything:

1. The resort has a package, and its `resort.json` is identical to the committed one. If not, the message says to make the package again.
2. The manifest, the resort file and the new list match their schemas, and the manifest has a `baseMapArea`.
3. The package has exactly the files in the manifest, and every checksum is right.
4. Every path is safe: relative, using only letters, digits, `.`, `_`, `-`, `@` and `/`, and with no part that is empty or starts with a dot. Links to other files aren't followed.
5. Every file is at most 25 MiB (26,214,400 bytes), and the site has at most 20,000 files. These are Cloudflare's limits.
6. If the site already has that version, its files are identical. An existing version is never overwritten.

It then copies in the new versions and replaces the list last, each in one step, so that stopping halfway leaves a site that still works. Running it again finishes the job. At the end it prints each resort's version and size, whether the version is new, and the number of files in the site.

### Other states

| State | What happens |
|---|---|
| A check fails | It names the resort, file and problem, exits with an error, and leaves the site unchanged. It reports a problem with every resort that has one, not only the first |
| No packages at all | The same, with the command that makes them |
| Packages unchanged since last time | Nothing in the site changes |
| The site's list is missing or damaged | It writes a new one, because the list comes only from the packages |
| The site is empty when the Worker starts | Every address gives "not found". The instructions say to prepare the site first |
| An address that matches no file, including `/`, a folder, an unknown resort or an unknown version | Status 404 with a short JSON message and `Cache-Control: no-store`, so that "not found" isn't remembered after a publish |
| A method other than GET or HEAD | Refused with status 405 |
| Offline | Preparing, running and testing all work once the npm packages are installed |
| Slow or interrupted downloads, and an app with no connection | The app's side, in feature 007 |

### Acceptance criteria

Check these on a computer, with the Worker running locally. Nothing changes in the apps.

1. With the three real packages, one command prepares the site and another starts the Worker on `127.0.0.1`. `/v1/resorts.json` lists Arolla, Crans-Montana and Verbier. Following each `package` address downloads every file in its manifest with the right checksum, including `sprites/sprite@2x.png` with the `@` written as it is and as `%40`.
2. The list and package files have the caching headers above. Asking for the list again with its `ETag` gives status 304. Unknown addresses and other methods answer as in the table.
3. In a test, a resort is corrected and the site prepared again. The list gives the new version, and every file of the old version is still served unchanged. Preparing it once more changes no file.
4. In tests, each check above fails with a clear message and leaves the site unchanged. That includes a changed file under an existing version, a path that leaves the package, and a file one byte over 25 MiB.
5. Schemas exist for the list, manifest and resort file. The server's and resort job's tests check them as in the table above, using the same example files. Changing an example so that the two sides disagree fails a test.
6. The server has its own CI job, which installs from the lockfile, checks the types and runs the tests. It runs when a pull request changes `server/`, `formats/`, `resorts/`, `resort-data/` or `.github/workflows/`, or if finding the changes failed. It is skipped otherwise. The pull request shows the result for a path that should run it and one that shouldn't.
7. Someone can follow `docs/development.md` to install, test, prepare the site, run the Worker and fetch a resort from it. It also has the steps for deploying, marked as not tried yet, the rules for the app, and how to change a format. `git status` shows nothing from the site afterwards.
8. `core/`, `androidApp/`, `iosApp/` and `resorts/` are unchanged, and CI passes.

### Non-functional needs

- **Cost.** Nothing. Cloudflare doesn't charge for static asset requests or storage, on any plan. Don't set `run_worker_first`, because then every download would count towards the free plan's 100,000 requests a day.
- **Speed.** Preparing the three resorts takes under 30 seconds on a laptop, and the server's CI job under 5 minutes.
- **Libraries.** Only Wrangler, TypeScript, Ajv and type definitions, all as development dependencies with exact versions and a committed lockfile. Use Node's own test runner. The Worker itself has no dependencies. Check at the source that each is current and not deprecated.
- **Security.** Treat packages as untrusted input, as the checks do. The Worker needs no secrets. The CI job has a read-only token and no Cloudflare access. Any new GitHub Action is GitHub-owned, pinned to a full commit SHA and added to `actions.lock`.
- **Network and privacy.** Turn off Wrangler's usage reporting in its committed settings. Local runs and tests listen only on `127.0.0.1`, need no Cloudflare account, and don't contact Cloudflare. Wrangler normally fetches sample request details from there when it starts, so turn that off too. Don't turn on request logging. No personal details, machine names or local paths go in the site.
- **Licences.** Each package already holds its licence files and credit, and the site keeps them.
- **Analytics.** None. Cloudflare counts requests itself.
- **Accessibility.** Not applicable, because no screen changes.

### Out of scope

- Creating the Cloudflare account, choosing the address, deploying, and publishing from CI: feature 029
- Choosing, downloading and updating a resort in the app: features 001, 007 and 008
- Live lift data: features 012 and 013
- R2, KV or any other Cloudflare service
- Serving part of a file, so that a download can resume. The Worker can add this later without changing the addresses or the app's rules
- Deleting old versions, or serving two format versions at once
- Changing how packages are made
- Scanning the TypeScript with CodeQL: feature 022

### Assumptions

- **Shared examples are how both sides are tested against the schema.** Kotlin has no JSON Schema support built in, and checking there would need another library. The examples, and checking the core's own committed files against the schemas, cover both directions.
- **Preparing the site belongs in the server, not the Kotlin job,** because the schema checks are there. Every real package is then checked against the schemas before it can be published.
- **Keeping every version is affordable.** A package has 11 files, so 20,000 files is about 1,800 versions. The limit check says when old ones have to go, and that can be designed then.
- **The site can't be fully made again,** because base maps can't be cut from old Protomaps builds. Nothing is published yet, so losing it does no harm. Feature 029 has to keep it safe.
- **The list has no licence field.** Its names, countries and areas come from our own settings, not from OpenSkiData. The data that does is in `resort.json`, which has its licence and credit.
- **Cloudflare's limits and behaviour** were checked in its documentation in December 2026: 25 MiB for each file, 20,000 files on the free plan, and no partial downloads from static assets.
- The names of commands, and the folders `server/`, `formats/` and `server/site/`, are starting points. The addresses and the list's fields are not: if the implementer has to change one, they must update this spec.

## QA

Checked on 26 December 2026 from `main` at 350fcf1, with the Worker on a Mac, copies of the real packages, and the real address after [feature 029](029-publish-resorts.md)'s publishes.

**Result: passed.**

| Criterion | Result | What was seen |
|---|---|---|
| 1. Two commands, every file | Pass | All 39 addresses matched on the Mac. Online, all 66 files of both versions of each resort matched their checksums. `@` works through one redirect, and `%40` directly |
| 2. Caching and other addresses | Pass | Both caching headers are right and the `ETag` gives 304. Unknown addresses give 404, and other methods 405 |
| 3. A corrected resort | Pass | The new version was listed, and the old one was still served unchanged. Preparing again changed nothing |
| 4. Checks | Pass | 16 kinds of bad package stopped with a clear message and left the site unchanged. One byte over 25 MiB fails |
| 5. Schemas | Pass | Marking a bad example as valid failed the tests on both sides |
| 6. CI job | Pass | It ran for server changes and was skipped for two pull requests that changed only documents |
| 7. Instructions | Pass | Followed from a clean copy. `git status` showed nothing. The deploying steps have since been replaced by feature 029's |
| 8. Other folders unchanged | Pass | None of the four changed in the pull request |

Also tried: killing the command partway. The site stayed usable and the next run finished it, leaving a `site.partial-` folder that Git ignores.

Online, Cloudflare answers a few addresses itself: `/robots.txt` gives its own text, and a 405 for a file that exists has no body. A request for part of a file gets the whole file. None of this affects an app that follows the rules in `docs/development.md`.
