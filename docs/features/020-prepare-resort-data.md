---
status: idea
release: first
---

# Prepare resort data

Turn OpenSkiData and the base map into the files the app needs for a resort, with a job instead of by hand, so that we can offer more than the one trial resort. This is the resort build job in the [tech stack](../decisions/001-tech-stack.md).

Start with a few resorts of different sizes. For each one, the job has to join up lifts and runs that don't meet, add short walking links, keep our own IDs the same between builds, and check that routes really can be found before the files are used.

It replaces the trial format and hand-made Verbier files from feature 017. Getting the files to phones is feature 021.
