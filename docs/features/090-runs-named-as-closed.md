---
status: qa-passed
release: first
---

# Leave out runs whose name says they are closed

A run that is mapped as open, but named as abandoned, should not be shown or used in a route.

Found while testing [feature 027](027-show-packaged-resorts.md). [Feature 044](044-check-source-status.md) leaves out runs and lifts by their status, but some mappers write it in the name instead and leave the status as open.

**Severity: medium.** A skier could be sent to a run that is no longer groomed, marked or patrolled.

**In Verbier:** Les Chottes (abandonné), La Meina (abandonné) and Piste Noire Greppon Blanc 3 (abandonné). They look like open runs, and can be chosen as a start or end. No quickest route between the bottoms of two named lifts uses them today.

**In the rest of the source data:** about 60 runs and a few lifts, in several languages, such as "Grenzpiste (stillgelegt)", "(abandonné) piste 92" and "The Coffin (CLOSED FOR 2027)".

A name can have such a word without being closed: "Utter Abandon", "Abandon Hope" and "Closed Captions" are real runs. Nearly all of the real ones put the word in brackets.

The report for each resort should name what was left out for this reason. Correcting the runs in OpenStreetMap would also help everyone else who uses the data, but it is separate, and new ones will appear.

## Spec

### Problem

A skier who follows a route could be sent to a run that is no longer groomed, marked or patrolled. The map also shows it like any open run. The resort job already leaves out what OpenSkiData marks as not operating, but these runs are marked as `operating`, and only the name says otherwise.

### The rule

**Leave out a run or lift if its name has a note in brackets that contains a word for closed.** The rest of the name doesn't matter.

- **Brackets** are `( )`, `[ ]` and the full-width `（ ）`. If a bracket is never closed, the note runs to the end of the name.
- **The words** are whole words, in any mix of capitals, anywhere in the note:

| Language | Words |
|---|---|
| English | closed, abandoned, disused, inactive, decommissioned, out of service |
| French | fermé, abandonné |
| German | stillgelegt, geschlossen, außer Betrieb, ausser Betrieb |
| Italian | chiuso, dismesso, abbandonato, abbandono, in disuso |
| Other languages, as found in the source | nieczynny, nefunkční, abandonat, нефункционираща, не работает, не працює, 废弃, 休止, 廃線, 撤去, 철거 |

- **Endings.** Allow for feminine and plural forms. `abandon` followed by any more letters counts, which covers French, Spanish, Romanian and the misspelling "Abandonded". `abandon` by itself doesn't. "nefunkcni" counts too, without its accents. "ferme" without its accent doesn't, because it means a farm. The Chinese, Japanese and Korean words count anywhere in the note, because those languages don't put spaces between words.
- **Accents.** An accented letter counts as a letter when finding whole words, however the source encodes it.
- **Which name.** Use the name exactly as OpenSkiData gives it, before [feature 028](028-resort-names.md) tidies it. If a joined name has such a note in any part, leave the run out.
- **Order.** Apply it last, after the other reasons for leaving something out, such as status or difficulty. The report then names only what this rule removed. It also applies to a run or lift that crosses the area's edge.

Keep the words together in one place in the resort job, with one line for each language. There is no setting for each resort.

### Closed for a while, or for part of a year or day

**These are left out too,** whatever the note says after or before the word, such as "(CLOSED FOR 2027)", "(temporary closed)", "(closed in summer)" or "(closed after 15:00)". The app doesn't know the season or time that a note means. Hiding an open run is a smaller mistake than sending someone down a closed one, and the report names it.

The run comes back, with its old ID, in the first build after a mapper removes the note. The source has 14 runs with "CLOSED FOR 2027" and one lift that says "temporary closed". No name in brackets gives a time of day or part of a year today.

### The report

- Two new lines under "Left out, wholly or partly inside the area": `runs whose name says they are closed` and `lifts whose name says they are closed`, each with its count.
- A new section, `Left out because their name says they are closed`, with its count. Each line gives whether it is a run or a lift, the name in the source and where it starts. The order is always the same for the same source.

The publish summary already includes the whole report, so it needs no change.

### States

| State | What happens |
|---|---|
| Nothing in a resort is named as closed | The counts and the section say 0 |
| No name | The rule doesn't apply |
| A run that was live is now left out | Its ID stays in `ids.json` as gone, and is never used for another run |
| Leaving it out breaks the resort, such as the example route | The build fails its checks, and the resort's files stay as they were, as now |
| No run or lift is left | The build fails with the existing message |
| Offline or slow | No change. Building never uses the network, and the apps don't change |

### What a publish does

No check or limit in [feature 036](036-automatic-resort-updates.md#what-is-held-back) changes. Its rules already suit this:

| What the rule removes | An automatic run |
|---|---|
| A few live runs that nothing depends on | Publishes without them |
| More live runs than the limit for removed runs | Holds the resort back |
| Runs that leave another run or a lift cut off | Holds the resort back |
| Any live lift | Holds the resort back |

**For Verbier,** a trial build that leaves out these names from the source of 23 December 2026 removed exactly the three runs named above. It went from 350 runs to 347. The limit is 7, no other run changed, and nothing was found that would hold it back. So the next publish that builds Verbier will put it online without the three runs, and **an automatic one won't ask first**. Newer source data could change that. Arolla and Crans-Montana don't change.

A hand run builds Verbier only with `build_all`, or with `verbier` in `resorts`. Skiers get the change with an app build that includes the new package.

### What it leaves out in the whole source

This was tried on every name in the source of 23 December 2026, among runs and lifts marked as operating. It counts all of them, including those that another rule leaves out anyway.

**62 runs, of which 57 are for downhill skiing:**

- **abandonné, 21:** "(abandonné) piste" (3), "(abandonné) piste 92" to "99" (14), "(abandonné) piste freeride 91", and Verbier's three
- **CLOSED FOR 2027, 14:** East Ridge (2), Sneaky Pete, "Sneaky Pete (CLOSED FOR 2027), Whistler Bowl (CLOSED FOR 2027)", The Coffin, West Cirque, West Cirque Access, Whistler Bowl (4), Whistler Bowl Access, Whistler Bowl Shoulder (2). West Cirque Access is a hiking trail
- **stillgelegt, 9:** no other name (5), Oh - God, 12, 12b, Grenzpiste
- **fermé, 7:** 104, Gilroy, Monterey, Sarnia, and three that aren't for downhill skiing: Ascension (2) and "Piste de ski de fond ( fermé 2021)"
- **Abandonded, 4:** Ridge Road, Short Chute, Tea Time, Thumper
- **Closed, 3:** Schiweg Hennesteck, Upper Lucky #7, and one with no other name
- **Others, 4:** "飞檐走壁盘山道（几乎废弃）", which says almost abandoned, "Croce media (pista nera abbandono)", "Ски писта „Голо Бърдо“ (нефункционираща)", and the bobsleigh run "Pista de bob Sinaia (Abandonata), Sinaia Bobsleigh Piste (Abandoned)"

**29 lifts,** such as "Col Saurel (fermé)", "Cimone (dismesso)" and "Ridge(Inactive)". None is in the three resorts.

**Near misses that stay:**

| Name | Why it stays |
|---|---|
| Utter Abandon, Abandon Hope, Closed Captions | Real names, with no brackets |
| La Remointze - ancienne piste (Arolla) | "Ancienne" can mean former or just old, and there are no brackets. **It is in a live resort,** so it is worth checking against the signs or with the resort |
| Course Ancienne Speedski (Verbier), Ancienne Nationale (Crans-Montana) | The same, and probably their real names |
| stillgelegte Piste 30, 33, 34 and 37, stillgelegte blaue Piste 30, Abandonded Ski Run, 废弃雪道 (2) | They do mean abandoned, but have no brackets. None is in the three resorts |
| "ehemalige rote Piste 2a" and 13 other runs with ehemalige or Ehem. | They mean former, but have no brackets. None is in the three resorts |
| Kitzbuehel (alt), Mutta Rodunda - Scansinas (Old Route) | Old doesn't mean closed |
| Lifts such as "Skilift Weilerhöhe stillgelegt", "Nieczynny wyciąg narciarski" and "außer Betrieb" | No brackets. None is in the three resorts |
| "(progetto) Ciuk-La Rocca", a lift | Planned, not closed |
| "青龙涧索道(已废)", a lift | It uses a shorter word for abandoned that isn't in the list. It isn't in any of the three resorts |

### Acceptance criteria

Check these by running the job and its tests. Never publish.

1. **Verbier.** Built from the source of 23 December 2026 and the live version's files, `resort.json` has 347 runs. Les Chottes, La Meina and Piste Noire Greppon Blanc 3 are the only runs gone, and no other run or lift changes. They stay in `ids.json` as gone.
2. **The other resorts don't change.** Arolla's and Crans-Montana's `resort.json` files are the same as before, byte for byte.
3. **The words.** Tests show that every word in the table, with its endings, capitals and each kind of bracket, leaves out a run and a lift. So does a note with other words around it, a decomposed accent, and one part of a joined name.
4. **Real names stay.** Tests show that "Utter Abandon", "Abandon Hope", "Closed Captions", "Reckless (Abandon)", "Trail (Enclosed)", "Jean Blanc (itineraire)" and a run with no name are kept.
5. **Closed for a while.** Tests show that "(CLOSED FOR 2027)", "(temporary closed)" and "(closed in summer)" are left out, and that a run whose note is removed in a later source gets its old ID back.
6. **The report.** Verbier's gives 3 runs and 0 lifts, and names the three runs with where they start. A run left out for another reason, such as its status, isn't in that section or count. Control characters in a name are removed, as in the rest of the report.
7. **Holding back.** Tests build a resort again after live runs or lifts are renamed as closed. One run that nothing depends on isn't reported as suspicious. More than the limit are, and so is one lift.
8. **The whole source and the documents.** The pull request confirms the lists above against every name in the source, and says what the next publish does for Verbier. The "Left out" table in [feature 020](020-prepare-resort-data.md#what-goes-in-a-file) has this rule. `docs/development.md` explains the new section of the report, how to add a word, and what to do if a run is left out wrongly. CI passes.

### Non-functional needs

- **Security.** Names are untrusted. Print them the way the report already does, and keep the pattern simple enough that a long or odd name can't make it slow.
- **Speed and cost.** No noticeable change to a build. No new service, library or download.
- **Privacy.** No names of people, machines or local paths in the files or the report.
- **Accessibility and analytics.** Not applicable, because no screen changes.
- **Checks on both phones.** CI counts any change to the resort job as one that affects the apps, so both apps' checks run, although neither app changes.

### Out of scope

- Any change to the apps, the core, the formats, the workflows or feature 036's limits
- Correcting names in OpenStreetMap
- Words outside brackets, and words for old, former, planned or ungroomed
- Notes in other fields, such as a run's description
- Reading dates or times in a note, or showing a run as closed instead of leaving it out. Live status is [feature 012](012-live-status.md)
- A setting to keep or leave out one run by hand

### Assumptions

- **Brackets are what tells a note from a name.** With this list, no name that it leaves out in the source looks like a real one. Looking for the words anywhere would catch eight more abandoned downhill runs, but "Closed Captions" shows that it would also hide real ones. If a resort with such names is added, look at this again.
- **A few words aren't in the source in brackets today,** such as "chiuso". They are here because new notes will appear, and they mean the same as words that are.
- **Hiding a stretch that an open run shares with a closed one is acceptable.** It happens in no run today.
- **The live version was built from the source of 23 December 2026.** The trial compared against that build's files.
- **The made-up resort's expected reports** need the new lines. Changing them also runs the server's tests in CI.

## QA

Checked on 27 December 2026 from `main` at 530ca4b. The resort job was run on a computer with the OpenSkiData files of 23 December 2026, and compared with the version just before this feature (fcae462). Both started from the published ID lists, and from a Verbier `resort.json` that is the same as the live one. Nothing was published, and no phone was used, because the apps don't change.

**Result: passed.** No name in today's source is wrongly left out, and none in the three resorts is missed by mistake.

| Criterion | Result | What was seen |
|---|---|---|
| 1. Verbier | Pass | 350 runs became 347. Only Les Chottes, La Meina and Piste Noire Greppon Blanc 3 went, and `ids.json` has them as gone. All 78 lifts and the other runs are the same, and three walking links went. The open runs with the same names, Les Chottes, La Meina and Greppon Blanc 3, are still there |
| 2. The other resorts | Pass | Arolla's and Crans-Montana's `resort.json` files are the same, byte for byte |
| 3. The words | Pass | The tests pass. A made-up source with 122 other names was also built, each on a run and a lift, and all were left out. They had every word in the table, endings, capitals, mixed, nested and unclosed brackets, odd spaces, decomposed accents, joined names and names of 20,000 characters |
| 4. Real names stay | Pass | The tests pass. In a second made-up source, all of the names in this criterion stayed, as did others with a word inside a longer word, outside the brackets or split between two notes |
| 5. Closed for a while | Pass | The tests pass. In Verbier, a run renamed "(CLOSED FOR 2027)" went, and stayed gone in the next build. With the note removed it got its old ID, even with a new OpenSkiData ID or OpenStreetMap way, and the resort file was the same as at first. So did a lift, and the three runs above |
| 6. The report | Pass | Verbier's gives 3 runs and 0 lifts, and names the three with where they start. A run named as closed that was also abandoned, or freeride, was counted only for that. New lines and other control characters were replaced with spaces |
| 7. Holding back | Pass | The tests pass. In Verbier, 7 removed runs that nothing depends on gave nothing, and 8 gave "8 runs were removed. The limit is 7". Of 60 runs closed one at a time, 43 gave nothing, and the other 17 were held back because they cut something off or broke the resort. Each of 40 lifts was held back |
| 8. The whole source and the documents | Pass | Counted again from the source files: 62 runs, 57 of them for downhill skiing, and 29 lifts, with the names in the lists above and in pull request 50. That pull request says what the next publish does, both documents are right, and its CI passed |

**Also checked**

- With every run or every lift in Arolla named as closed, or Verbier's example route broken, the build failed and the resort's files didn't change.
- A lift that crosses the edge of Crans-Montana, named as closed, moved from that count to the new one.
- A package could be made for all three resorts. The builds took the same time as before.
- A separate search of the source, for about 200 words and word stems in more than 20 languages, with or without brackets. It found no other run or lift in the three resorts that seems to be closed, apart from the "ancienne" ones above. Elsewhere, it found one lift that the near misses don't mention: "第３ペアリフト ー休止中ー", which has dashes instead of brackets.

**Not faults, because the spec doesn't cover them and no operating run or lift in the source has them today**

1. Some notes that mean closed are kept: "(FERMEE)" without its accent, "(hors service)", "(désaffecté)", "(out-of-service)" with hyphens, "(gesperrt)", "(cerrado)" and "(閉鎖)".
2. "Chiusa" is also a town in South Tyrol, so a run named "Klausen (Chiusa)" would be left out. The report would name it.
3. A run that comes back can hold a resort back in an automatic run, if it can't be reached or has no way back to a lift. The three Verbier runs would add that reason for two of them.

**Not seen:** the publish workflow on GitHub with this change. The commands that it runs were tested instead.
