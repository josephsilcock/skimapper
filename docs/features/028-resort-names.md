---
status: qa-passed
release: first
---

# Give each run its own name

OpenSkiData can give one run several names joined with commas, such as "skitour: Arolla - Verbier, randonnée à ski: Arolla - Verbier, Les Profs". Show only the run's own name, "Les Profs", where the data proves which one that is. Leave the others as they are and list them, so that a person can check them.

This follows [feature 023](023-package-resorts.md) and changes only the resort job and its data. It comes before [feature 027](027-show-packaged-resorts.md), so that the apps never show the names as they are now. Characters that the map's font doesn't have are in [feature 031](031-name-characters.md).

## Spec

### Problem

26 of the 479 runs in the three resorts have a joined name. On a map or in directions, a skier would see a long list that includes trails and ski touring routes, and couldn't match it to the sign beside the run. The apps don't use these files yet, so the first person to see the difference is the maintainer, in the resort files and reports.

### Where joined names come from

OpenStreetMap has two kinds of thing that matter here:

- a **way** is one drawn line, and can have a name
- a **relation** groups several ways into a longer trail or route, and can have its own name

OpenSkiData lists both in a run's `sources`, and joins all their names with a comma and a space. This happens in two cases:

| Case | Example | Which is the run's own name |
|---|---|---|
| A run is part of a longer trail or route | "Piste de Clambin, Hattey" | The way's: "Hattey". The hand-made file made the same choice |
| Two named runs share one stretch | "Trabanta, Theytaz 2" | Both. Nothing in the data says which to show |

A comma alone doesn't prove that names were joined. Elsewhere, one way can have a name such as "HANAZONOパーク, Hanazono Park".

### The rule

Apply this to the runs that go in a resort's file, looking at that resort only. The parts of a name are the pieces between each comma followed by a space.

1. **Remove ski touring labels.** Drop every part that starts with `skitour:` or `randonnée à ski:`, ignoring capitals and any space before the colon. If no part is left, the run has no name.
2. **Work out each relation's name.** It is every part that appears in the source's names of all the runs that list the relation. This needs at least two such runs. With only one, the relation's name isn't known. If the runs share no part, the relation is known to have no name.
3. **Remove the relations' names.** Do this only if the name of every relation the run lists is known, and at least one part would be left. Otherwise keep what step 1 left.

Join the remaining parts in their original order, with a comma and a space. Never use the order of the parts to decide, and never look for likely words such as "Piste".

A run with one part left after step 1 keeps it, so a run named only after its trail, such as "Etiértses", is still called that. Names that aren't joined don't change, including "Jean Blanc (itineraire)" and "Les Chottes (abandonné)". Lift names don't change either.

### What it gives today

This was tried on the source of 23 December 2026. 20 names change and 6 joined names stay.

| Resort | Name in the source | Runs | Result |
|---|---|---|---|
| Crans-Montana | L'Arbiche, 23 Aminona superieure | 2 | 23 Aminona superieure |
| | L'Arbiche, 23 Aminona inferieure | 1 | 23 Aminona inferieure |
| | L'Arbiche, 23b Arbiche inferieure | 1 | 23b Arbiche inferieure |
| | Colombyre, L'Arbiche | 1 | L'Arbiche |
| | Aprili, 23 Aminona inferieure | 1 | Stays. Only one run lists that relation |
| Verbier | Etiértses, Route des Ruinettes | 2 | Route des Ruinettes |
| | Etiértses, *ski tour*, Route des Ruinettes | 1 | Route des Ruinettes |
| | Etiértses, Chemin de Daboné | 1 | Chemin de Daboné |
| | Piste de Clambin, Clambin | 1 | Clambin |
| | Piste de Clambin, Hattey | 1 | Hattey |
| | *ski tour*, Gentianes - La Chaux | 2 | Gentianes - La Chaux |
| | *ski tour*, Fontanet | 2 | Fontanet |
| | *ski tour*, Combe | 1 | Combe |
| | *ski tour*, Les Profs | 1 | Les Profs |
| | *ski tour* only | 3 | No name |
| | Gentianes - La Chaux, La Chaux | 2 | Stays. Two runs share it |
| | Moneyeu, Pissevache | 1 | Stays. Two runs share it |
| | Trabanta, Theytaz 2 | 1 | Stays. Two runs share it |
| Arolla | Fontanesse 1, Rouge de La Remointze | 1 | Stays. Two runs share it |

*ski tour* stands for "skitour: Arolla - Verbier, randonnée à ski: Arolla - Verbier".

### IDs stay the same

The job recognises runs partly by the name in `ids.json`. That file must keep the name exactly as OpenSkiData gives it, and matching must keep using that name. The tidied name goes only in `resort.json` and the report.

### The report

Add two sections, each with a count, in a fixed order:

- **Names changed:** each run's ID, the name in the source, the name it has now or "no name", and where it starts
- **Joined names left as they are:** each run's ID, name and starting point. List a run if its final name still has more than one part and it lists more than one source

The job never picks a name when the data doesn't show which is right. The first section still needs a person to check it, because the rule works from evidence and could be wrong.

Sections about the runs in the resort file show the new name. Sections about IDs, and about runs that aren't in the file, can show the source's name.

### Other states

| State | What happens |
|---|---|
| No joined names in a resort | Both sections say 0 |
| No name in the source | No name, as now. Any relation the run lists is then known to have no name, because its name would have been copied to the run |
| The source changes, so a relation's name can or can't be worked out any more | The name can change at the next build. The ID doesn't, and the report shows the new result |
| `sources` isn't as expected | The build stops and names the file and problem, as now |
| A check fails | The resort's files aren't changed, as now |
| Offline | No change. Building never uses the network |

### Acceptance criteria

Check these by running the job and its tests. Nothing changes in the apps.

1. Building the three resorts from the source of 23 December 2026 gives exactly the results in the table above. No other run or lift name changes.
2. After that build, each `ids.json` is identical to the one before, byte for byte. In each `resort.json`, only run names differ. Building again changes no file.
3. In tests with made-up runs, a trail's name is removed when two runs show what it is, and with two relations both names are removed.
4. In tests, a name stays as it is when only one run lists a relation, when one of two relations isn't known, when two named ways share a stretch, when nothing would be left, and when a single way's name has a comma in it.
5. In tests, ski touring labels are removed, and a run with nothing else has no name.
6. In a test, a run whose shown name changes between builds, because another run on its trail was added or removed, keeps its ID.
7. Each `report.txt` has both new sections: 0 changed and 1 left for Arolla, 5 and 1 for Crans-Montana, and 15 and 4 for Verbier.
8. `docs/development.md` briefly explains the two sections and says that the source's names are kept in `ids.json`. It and feature 027 point to feature 031 for missing characters. The package command still works and still warns about the three "Cœur" runs. CI passes.

### Non-functional needs

- **Speed and memory.** Building all three resorts still takes under 5 minutes on a laptop, with 2 GB of memory. Don't read the source files a second time.
- **Security.** Treat names as untrusted, as the job does now: remove control characters before printing them, and never use them as a file path.
- **Privacy.** No personal details, machine names or local paths in the files or report.
- **Libraries and downloads.** None.
- **Cost.** Nothing.
- **Accessibility and analytics.** Not applicable, because no screen changes. Shorter names will also be easier to hear with a screen reader.

### Out of scope

- Characters the font doesn't have, and checking place names: feature 031
- Any change to the core, the apps, `resorts/` or the resort file's format
- A setting to choose a name by hand. If a name is wrong, it can be corrected in OpenStreetMap. Add a setting only if that isn't enough
- Showing trail names, run numbers or both names of a shared stretch separately
- Fixing spelling, capitals, notes in brackets, or two spellings of one name
- Lift names, because none in the three resorts is joined
- Ski touring labels in other languages or without a colon, such as "Skitour Gernkogel"

### Assumptions

- **The way's name is the run's own name.** The hand-made Verbier file made this choice. With this rule, all 50 of its runs get the same name, or lack of one, from the job.
- **No name is better than a ski touring route's name** on a marked run. The hand-made file did this too, and the apps already cope with runs that have no name.
- **The Crans-Montana names may not match the signs.** The ways called "23 Aminona superieure" belong to a trail called "L'Arbiche", also number 23. The rule treats them like the others, and the report lists them for the maintainer to check.
- **Order is a clue, not proof.** Across all of OpenSkiData, the relation's name came first in 1,209 of the 1,214 downhill runs where this kind of evidence could tell. That supports the rule, but isn't enough to guess "Aprili, 23 Aminona inferieure".
- Using only the runs in the resort's own file is enough evidence for these three resorts, and avoids keeping the rest of the world's names in memory.

## QA

Checked on 26 December 2026 from `main` at a187a98, using debug builds with the network blocked: the Android emulator (Android 17) and the iOS Simulator (iOS 27). No real phone was used, and screen readers were checked by reading their captions or logs, not by listening.

**Result: passed.** This feature changes only the data job, so there is nothing to compare between the apps.

| Criterion | Result | What was checked |
|---|---|---|
| 1. Expected names | Pass | Built all three resorts from the source of 23 December 2026. The names match the table |
| 2. Nothing else changes | Pass | The build changed no committed file, including every `ids.json` |
| 3 to 6. Rules for names and IDs | Pass | The job's 170 tests pass |
| 7. Reports | Pass | 0 changed and 1 left for Arolla, 5 and 1 for Crans-Montana, 15 and 4 for Verbier |
| 8. Documents, packaging and CI | Pass | The two sections are explained, and CI passed for the tested code. Packaging works. It no longer warns about the three "Cœur" runs because feature 031 has since added the missing character |
