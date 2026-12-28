---
status: ready
release: first
---

# Put the list of runs and lifts in a useful order

Someone who scrolls through the list should be able to find a run or lift by its name.

Found while testing [feature 027](027-show-packaged-resorts.md). The list is in the order of the IDs, which mean nothing to a skier. That did not matter with 60 rows, but the whole of Verbier has 428. The first rows are "Unnamed lift", and 161 rows have no name.

**Severity: low.** Search finds anything that has a name.

The simplest order is by name, with those that have no name last. Accents and capitals should not affect it, and numbers should be in number order, so that "Piste 9" comes before "Piste 10". Both apps should show the same order.

Feature [150](150-full-list-in-search.md) moves this list into search. In Verbier 198 named runs share 93 names, because one run is often several lines, so sorting still leaves repeats. Whether to group them is undecided: don't build that unless the maintainer asks for it.
