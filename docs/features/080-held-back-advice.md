---
status: qa-passed
release: first
---

# Don't suggest a hand run that would fail

When an automatic run holds a resort back, its summary says what to do. It shouldn't suggest a hand run that can't work.

Found while testing [feature 036](036-automatic-resort-updates.md). It isn't one of its criteria.

**Severity: low.** Nothing wrong is published. The maintainer could start a hand run that stops after a few minutes, and then has to follow the other advice. It is likely in small resorts, where one new lift that no run joins is enough to fail the check that lifts join up.

**Where:** `NEXT` and `describeReasons` in `server/publish/held-back.ts`.

**Steps**

1. Take a made-up resort with three lifts that is live.
2. Add a lift to the source whose top doesn't join any run, and do an automatic run.
3. Follow the second piece of advice: do a hand run with that resort in `resorts`.

- **Expected:** the summary says only to correct the source or the settings, because the resort can't be built until then.
- **Actual:** the resort is held back for "It couldn't be built" and "Lifts were added". The summary gives that advice, but also says "If the changes are right, start a hand run". The hand run stops with "The resort doesn't join up: only 3 of 4 lifts are in its main part, under 90%".

The same applies when its package couldn't be made, or it has uncertain IDs.

## Spec

### Problem

The maintainer reads the summary of an automatic run to find out what to do about each resort that was held back. Each reason adds its own advice, without looking at the other reasons. So a resort that can't be made can also get advice to start a hand run, and that run stops after a few minutes.

Skiers aren't affected, because nothing wrong is published either way.

### Words used here

- **Hand run** and **held back** mean the same as in [feature 036](036-automatic-resort-updates.md#words-used-here).
- **Blocking reason:** one that stops a hand run until something is fixed. There are three: "It couldn't be built", "It has uncertain IDs" and "Its package couldn't be made". In the code they are the kinds `build`, `ids` and `package`.
- **Other reason:** one that a hand run can let through. For a resort that can also have a blocking reason, these are changed data, changed settings and changed files in the package: `data`, `settings` and `files`.

### Behaviour

Only the text under **What to do** changes. It is still one list for each resort, in the order of the reasons, with each piece of advice given once.

**With no blocking reason,** the advice is exactly as now.

**With a blocking reason,** that reason's advice is exactly as now, and the advice for the other reasons no longer says to start a hand run:

| Other reason | Advice when there is also a blocking reason |
|---|---|
| `data` | If the changes are wrong, correct them in OpenStreetMap or in the settings. If they are right, first fix what stops the resort being made, then include `one` in `resorts` in the hand run. |
| `settings` | Check the settings. If the area has changed, the hand run also needs `base_map_date`. |
| `files` | Check the new style, fonts, icons or base map before you approve the hand run. |

`one` stands for the resort's ID.

**With two or three blocking reasons,** the list ends with one more line, because fixing only one of them isn't enough: "Fix everything that stops the resort being made before you start the hand run. It stops if anything is left."

The wording can be improved while building, if it keeps the same meaning.

The same text goes in the summary and in `reports/held-back.md`. The advice depends only on the kinds of reason, never on the text of a problem or a name from OpenSkiData.

**Other states**

- **Nothing held back:** no change. There is no advice.
- **Very long lists:** no change. Runs and lifts are left out to fit GitHub's limit, but never a reason or its advice.
- **Errors, offline and slow:** no change. This is text made from results that the run already has.

### Acceptance criteria

All can be checked with the publish commands or the server's tests, using made-up resorts and a pretend GitHub and site. Nobody needs to publish.

1. **The case that was found.** A resort is held back for "It couldn't be built" and "Lifts were added". Its advice says to correct the source or the settings. It doesn't contain "If the changes are right, start a hand run".
2. **Every blocking reason.** The same is true of a resort with changed data and uncertain IDs, and of one with changed data whose package couldn't be made. Each still gets its blocking reason's advice exactly as now, including the entry to copy for uncertain IDs.
3. **Changed settings or files with a blocking reason.** The advice gives the text in the table, so it still mentions `base_map_date` for changed settings. Only the blocking reason's advice says to start a hand run.
4. **Several blocking reasons.** A resort with two or three has the extra last line once. A resort with one doesn't have it.
5. **No blocking reason.** For a resort with only changed data, settings or files, or that is new or removed, the advice is the same text as before this change.
6. **One resort doesn't affect another.** In one run, a resort that can't be built and another with only changed data each get the advice for their own reasons.
7. **The guide agrees.** Under **Let a change through**, `docs/development.md` says that if the resort also couldn't be made or has uncertain IDs, that has to be fixed first.

The server's type check and tests pass. The existing test "with every reason, if there are several" expects the old advice, so update it.

### Non-functional needs

- **Security.** Text from OpenSkiData still appears only as plain text, as in feature 036.
- **Cost, performance, accessibility and analytics.** Nothing changes. There is no new service, library, permission or screen.

### Out of scope

- What is held back, the limits, the order of the reasons and their wording.
- What a hand run builds, checks or publishes, and the messages it stops with.
- The advice for a resort with only one kind of reason.
- Predicting any other cause of a failed hand run, such as a download that fails.
- The apps, the core, the resort job, the formats and the workflow file.

### Assumptions

- **A blocking reason always stops a hand run until it is fixed.** A hand run doesn't use `--hold-back`, so it stops at the first step that fails. It also stops at its own check for uncertain IDs.
- **A new base map counts as a fix.** If the area in the settings changed, the package can't be made until a hand run cuts a new base map. That is why the advice about `base_map_date` stays.
- **The resort still has to be named in `resorts`.** Some fixes, such as a new font file, don't change the resort's settings. Without its ID, the hand run wouldn't build it from newer data, and the change would be held back again.
- **Advice about wrong data stays with a blocking reason.** It is useful even then, and doesn't suggest a run that would fail.
- **Changed settings and files are included,** although the report names only changed data. Their advice has the same fault.
- **The change belongs in `server/publish/held-back.ts`,** with tests in `server/test/automatic.test.ts`. How the code is arranged is up to the implementer.

## QA

Checked on 26 December 2026 from `main` at 032c327. The commands that the publish workflow runs were run on a computer in the same order, with a pretend GitHub and site, and Arolla and Crans-Montana as the live resorts. Nothing was published.

**Result: passed.**

| Criterion | Result | What was seen |
|---|---|---|
| 1. The case that was found | Pass | A lift that no run joins was added to Arolla. It was held back for "It couldn't be built" and "Lifts were added", and the advice was to correct the source or the settings, and to fix that before the hand run |
| 2. Every blocking reason | Pass | The same was true with uncertain IDs and with a package that couldn't be made. Each blocking reason's advice is the same text as before, and the entry to copy is still there |
| 3. Changed settings or files | Pass | The advice is the text in the table, with `base_map_date` for settings. Only the blocking reasons' advice says to start a hand run |
| 4. Several blocking reasons | Pass | The extra line is there once, and last, with two or three. It isn't there with one |
| 5. No blocking reason | Pass | The text is the same as the code from before this change (98da4a9) gives, for changed data, settings and files, alone and together, and for a new or removed resort |
| 6. One resort doesn't affect another | Pass | Each got the advice for its own reasons, even when the list was cut short to fit |
| 7. The guide agrees | Pass | **Let a change through** says to fix those problems first. The type check and all 225 of the server's tests pass |

Criteria 2 to 5 were checked with all 63 combinations of the six reasons that a live resort can have. The summary and `reports/held-back.md` had the same advice each time.

**Following the advice works.** In each case below, a hand run before the fix stopped, and one after it was ready to publish. Once that was published, the next automatic run held nothing back.

| Why it was held back | What was done | Where the hand run stopped before that |
|---|---|---|
| A new lift that no run joins | `lowerLimits` added to the settings, and `arolla` in `resorts` | Building |
| Uncertain IDs | The entry copied to `sameAs`, and `arolla` in `resorts` | The check for uncertain IDs |
| A name that the font can't draw, and a run that became easier | The name corrected in the source, and `arolla` in `resorts` | Making the package |
| A larger area, and a run that became easier | `base_map_date` and `arolla` in `resorts` | Cutting the base map |
| A new lift, uncertain IDs and a larger area together | All of the fixes above | Building |

With only a run that became easier, the hand run worked at once, as its advice says.

**Not tested:** a real automatic run on GitHub, because automatic updates are off. Base maps were cut by a stand-in for go-pmtiles, so that nothing was downloaded.
