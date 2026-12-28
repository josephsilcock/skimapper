---
status: qa-passed
release: first
---

# Keep resort IDs the same between builds

When a resort is built again from newer data, give each run and lift the same ID it had before, even if someone has edited it in OpenStreetMap. Saved places, shared routes and live lift data all depend on this.

OpenSkiData's own IDs change when a run is edited, so the job has to recognise a run or lift from the last build in other ways, such as its line and name. It should say which ones are new, gone or uncertain, and never give an old ID to something else.

This builds on [feature 020](020-prepare-resort-data.md). It changes only the resort job and its data, so [feature 023](023-package-resorts.md) can come before or after it. It comes before [feature 021](021-deliver-resort-data.md), so that the IDs are stable before anything is published.

## Spec

### Problem

The job works out our IDs from OpenSkiData's. When a mapper edits a run, OpenSkiData gives it a new ID, so ours changes too. Anything that stored the old ID, such as a saved place, would then point at nothing.

The user of this feature is the maintainer, who builds the resorts. Skiers see no change yet, but features 012, 013, 015 and 016 need these IDs.

### What gets built

- **An ID list for each resort**, `resort-data/<resort>/ids.json`. The job writes it and it is committed. It holds every run and lift ID the resort has ever had, including those no longer in use.
- **Matching** in the job's `build` command, which compares the downloaded data with that list.
- **A section in the report** saying what is new, gone and uncertain.
- **An optional setting** to settle an uncertain match by hand.
- **Updated instructions** in `docs/development.md`.

There is no new command. The resort file's format doesn't change.

### The ID list

For each ID, the list keeps what the job needs to recognise the run or lift later:

- whether it is a run or a lift, and whether it is in use or gone
- OpenSkiData's ID, including the part number for a lift in several parts
- its name
- its OpenStreetMap way IDs. A way is a line in OpenStreetMap, and its ID normally survives edits. OpenSkiData gives them in each feature's `sources`
- its line, as it was before the job joined it to others

It also keeps whatever the report needs to list changes, the version of the list's own format, and the same licence and credit as the resort file.

An entry is never deleted. An entry that is gone keeps its last known details, so that a run that comes back gets its old ID again.

### Recognising a run or lift

Runs are only compared with runs, and lifts with lifts. This happens before lines are joined.

**How much of a line is covered.** One line covers part of another if that part is within 20 metres of it. For short lines, use a quarter of the shorter line's length instead of 20 metres, but never less than 5 metres. Direction doesn't matter.

Go through these steps in order. Each ID and each run or lift is matched at most once.

| Step | Match if | If several fit |
|---|---|---|
| 1 | OpenSkiData's ID is the same | Not possible |
| 2 | They share at least one way ID, and the new line covers at least half of the old one | Take pairs with exactly the same set of way IDs first, then those where the greatest length of the old line is covered |
| 3 | They share no way ID, but have the same name, and each line covers at least 80% of the other | Match neither. They are uncertain |

Do steps 1 to 3 for IDs in use, then again for IDs that are gone, so that a returning run never takes an ID from one still in use. A run or lift left unmatched at step 3 because several fit can take a gone ID only at step 1. Settle any remaining tie by ID, so that the result is always the same.

[Freeride runs](032-freeride-runs.md#joining-them) are matched after all the others, to the IDs that are left.

Anything still unmatched is **new** and gets a new ID. It is also **uncertain** if there is an unmatched old ID of the same kind, and either:

- they share a way ID, or
- each line covers at least half of the other.

An ID in use that nothing matched is **gone**.

What this means in practice:

| Change in the source | Result |
|---|---|
| Name, difficulty or other details edited, or points moved slightly | Same ID |
| Run made longer | Same ID |
| Run split | The part covering most of the old run keeps the ID. Another part is new |
| Two runs merged | The longer one's ID is kept. The other is gone |
| Run becomes freeride, or stops being freeride | Same ID |
| Way deleted and drawn again in the same place, with the same name | Same ID |
| The same, but with no name or a different one | Uncertain |
| Run removed, or now left out, such as one changed to extreme | Gone. It gets the same ID if it returns |
| Lift removed, with another one beside it | Gone. The other lift keeps its own ID |

Only count IDs of type `way`. OpenSkiData also lists relations, which can cover hundreds of runs.

### New IDs

A new ID is made as it is now, from OpenSkiData's ID. If the list already has that ID, in use or gone, the job makes a different one, in a way that gives the same result each time.

Walking links aren't in the list. Their IDs come from their two ends, so they change only when an end moves, and nothing needs to store them.

### Uncertain matches

An uncertain run or lift gets a new ID, because losing an old ID is safer than giving it to the wrong thing. The build still passes. The report names both IDs and shows both names and starting points, on every build until someone settles it in the resort's `settings.json`:

```json
"sameAs": [
  { "old": "run-aaaaaaaaaaaa", "new": "run-bbbbbbbbbbbb", "same": true, "reason": "Redrawn from newer photos" }
]
```

- **`same` is true:** the run now called `new` gets its `old` ID back. The `new` ID is retired and never matched or used again.
- **`same` is false:** both IDs stay as they are, and the report stops listing the pair as uncertain.
- Every entry needs a reason. Entries can stay in the file, and applying one again changes nothing.
- The pair doesn't have to be one the report listed, because a run that moved a long way is listed only as new and gone.
- The resort fails with a clear message if an ID isn't in the list, if one is a run and the other a lift, or if `same` is true and `old` is in use by something else.

Settle these before publishing. Afterwards, phones may already have stored the new ID.

### The report

Add a section with:

- the number of IDs kept
- each new and each gone run and lift, with its ID, name and starting point
- each uncertain pair

"New" and "gone" compare with the last build from a *different* version of the source. Versions are told apart by the server's dates for the two files, or the download times if it gave none. Building again from the same source therefore gives the same report. The first build with a list says so, and doesn't list everything as new.

The job also prints the number of new, gone and uncertain items for each resort.

### Other states

| State | What happens |
|---|---|
| New resort, with no resort file or list | Every ID is new, and the job writes the list |
| Resort file but no list, as with the three resorts today | The job makes the list if every run and lift ID in the resort file would stay the same. Otherwise it fails and says to restore `ids.json` from Git |
| The list is damaged, or its format isn't known | The resort fails and its files aren't changed. The job never starts a new list by itself |
| The resort file has a run or lift ID that isn't in the list | The same |
| A check from feature 020 fails | The list isn't changed either |
| Stopped while writing files | The list is replaced before the resort file, so no ID in use can be missing from it. Building again puts everything right |
| `sources` is missing or isn't as expected | The build stops and names the file and problem, as for other fields |
| No way ID, only a relation | Not an error. Only steps 1 and 3 can match it |
| Offline | No change. Building never uses the network |

### Acceptance criteria

Check these by running the job and its tests. Only one version of the source exists, so changes between versions are tested with small made-up data. Nothing changes in the apps.

1. Building the three resorts from the source of 23 December 2026 leaves each `resort.json` identical byte for byte, and adds an `ids.json` with exactly its run and lift IDs. Building again changes no file.
2. In tests, a run and a lift keep their IDs when OpenSkiData's ID changes along with the name, the difficulty (of the run) or some points. They also do when a way is redrawn in the same place with the same name.
3. In tests, splitting a run, merging two runs and making a run longer give the results in the table above.
4. In tests, a run that is missing from one build and back in a later one gets its old ID. An ID that is gone is never given to a different run, even if OpenSkiData's ID would lead to the same code.
5. In a test, one of two lifts side by side is removed. The other keeps its own ID, and the removed one is gone. An unnamed run redrawn with a new way is uncertain and gets a new ID.
6. A test in CI takes the three committed lists and pretends that every OpenSkiData ID has changed. Every run and lift gets its own ID back. When the way IDs change too, each gets its own ID or a new one, never another's.
7. The report lists new, gone and uncertain items as described, and is the same when built again. In tests, `sameAs` gives an old ID back, dismisses a pair, and fails with a clear message for each mistake listed above.
8. In tests, a missing or damaged list, or a failed check, makes the resort fail as described and leaves all its files unchanged. `docs/development.md` explains the list, the new report section and `sameAs`, and no longer says not to store IDs.

### Non-functional needs

- **Speed.** Building all three resorts still takes under 5 minutes on a laptop.
- **Memory and size.** The build still works with 2 GB of memory. Each `ids.json` is under 5 MB.
- **Easy to review.** Write `ids.json` in a fixed order with one entry per line, so that a pull request shows only what changed.
- **Security.** Treat names and IDs from the source as untrusted, as feature 020 does. Never use them as a file path, and remove control characters before printing them.
- **Privacy.** No personal details, machine names or local paths in the list or report. OpenStreetMap way IDs identify map lines, not people.
- **Licence.** The list comes from the same data as the resort file, so it is also published under the ODbL.
- **Libraries.** None added.
- **Cost.** Nothing.
- **Accessibility and analytics.** Not applicable, because no screen changes.

### Out of scope

- Any change to the apps, the core, the resort file's format, the base map or packaging
- Sending `ids.json` to phones, or telling the app that an ID was replaced
- Stable IDs for walking links
- Keeping an ID when a run or lift moves from one resort's file to another's. IDs are unique only within a resort
- Using OpenStreetMap's edit history, or any other source
- Building on a schedule

### Assumptions

- The committed files were built from the same source as today's copy, so their IDs can be kept. Nothing has been published, but keeping them makes the change easy to check.
- Way IDs are good evidence but not proof, so step 2 also looks at the line. In the 23 December data, every lift has exactly one way ID that no other lift has. All but 4 of the 479 runs in the three resorts have at least one, though some share one with a neighbour.
- The 20 metre, 50% and 80% limits are starting points. A trial on the three resorts changed every OpenSkiData ID and moved lines by up to 10 metres, and nothing got another's ID. The implementer can change a limit if tests show a clear reason, and must then update this spec.
- A lift replaced by a new one on the same line, with the same name or the same way, counts as the same lift. For a skier it is the same place.
- Uncertain matches don't fail the build, because the maintainer sees them in the pull request before anything is published. Feature 021 can be stricter.
- The names of the file and setting are suggestions. The implementer can choose others.

## QA

Checked on 26 December 2026 from `main` at 350fcf1, by running the job on edited copies of the real source files, as well as its tests. [Feature 035](035-resort-data-out-of-git.md) has since moved the lists out of Git, and an uncertain ID now stops a publish.

**Result: passed.**

| Criterion | Result | What was seen |
|---|---|---|
| 1. Same source | Pass | All three `resort.json` files were identical, and building again changed nothing |
| 2. Edited or redrawn | Pass | With every OpenSkiData ID changed, all 601 runs and lifts kept theirs |
| 3. Split, merged, longer | Pass | Tried on real Verbier runs. The larger part of a split and the longer of two merged runs kept the ID |
| 4. Gone and back | Pass | A removed run got its old ID back. No ID left the list |
| 5. Lifts side by side | Pass | With Médran 4 removed, Médran 2, 22 metres away, kept its own ID |
| 6. Every ID changed | Pass | With points also moved by up to 18 metres, new way IDs and some names removed, each got its own ID or a new one, never another's |
| 7. Report and `sameAs` | Pass | An uncertain pair was settled as `true` and as `false`. Wrong IDs in `sameAs` failed clearly |
| 8. Damaged or missing list | Pass | Each kind of damage failed and left the files unchanged. The instructions cover all three topics |

A list that is missing is made again without a warning, as a new resort's would be. Publishing can't lose IDs this way, because it stops if a live version has no list.
