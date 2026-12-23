# Features

One file per feature, named `<number>-<short-name>.md`, for example `002-resort-map.md`. Numbers have three digits and are never reused.

```markdown
---
status: ready
release: first
---

# Resort map

What you want and why. A sentence or two is enough.

## Spec

Written by the spec-writer agent.

## Questions

Only while the spec is waiting for answers.

## QA

Written by the qa agent.
```

`release` is `first` for the first version of the app, or `later`.

A feature that fixes a QA failure also has `fixes: "001"` in its frontmatter, giving the number of the feature that failed.

## Status

| Status | Meaning |
|---|---|
| `idea` | Not ready to build |
| `ready` | Waiting to be built |
| `needs-input` | Waiting for the maintainer |
| `built` | On `main`, waiting for QA |
| `qa-passed` | Checked in the running app |
| `qa-failed` | Failed QA, with a new feature file for the fix |

The status on `main` is the official one. A feature being built still says `ready` there, and has an open pull request from `feature/<number>`.
