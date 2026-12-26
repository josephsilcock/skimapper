---
status: ready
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
