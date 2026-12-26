# Feature pipeline

The files in [`docs/features/`](features/README.md) are the queue. Nothing is scheduled: each step starts when you ask for it in Claude Code.

| To do this | Ask Claude Code |
|---|---|
| Add a feature | "Add a feature for…", or write the file yourself |
| Build feature 001 | `/feature 1` |
| Test what has been built | "Use the qa agent on feature 001" |
| Explore a design | "Use the ux-designer agent to try some route-planning screens" |

A new feature file doesn't have to be on `main` before you build it. If it exists only in your checkout, the feature's pull request adds it.

## Building a feature

`.claude/workflows/feature.js` controls the order, and the agents in `.claude/agents/` do the work, on branch `feature/<number>` in its own worktree.

1. **Spec:** `spec-writer` adds the spec and acceptance criteria to the feature file. If the feature is too big for one pull request, it keeps the smallest useful part and adds the rest as new feature files. The run builds only that part, and tells you about the split at the end. If it has questions, the run stops.
2. **Build:** `implementer` builds it, sets the status to `built` and opens a pull request.
3. **Review:** six `lens-reviewer` agents run at once, covering correctness, testing, architecture, documentation, security and NFRs. `lead-reviewer` decides which findings must be fixed.
4. **Repeat** steps 2 and 3 until the lead approves, for at most four rounds. When only minor fixes are left, the lead checks them alone, with one extra round if needed.
5. **Merge** the exact commit that was approved, once CI passes. This is automatic, so the run doesn't ask you first. The code, spec and new status reach `main` together.

When a run needs you, it stops and Claude Code tells you why. Answer in the chat and ask it to continue. It passes your answers to the next run, which reuses the existing spec, branch and pull request.

## What enforces the rules

GitHub enforces that changes to `main` go through a pull request, with no force pushes. It does **not** enforce the agents' review, so the workflow is the only thing holding back an unapproved merge.

CI tests the core and Android app, and the server, when a pull request could affect them. It tests the resort job every time. The `Protect main` ruleset won't allow a merge until its "Core and Android app" check passes. That job waits for the build and every [part of the app test](development.md#parts-of-the-app-test), and passes only if they all did or nothing relevant changed. It always runs, because GitHub counts a skipped check as passed.

The iPhone job is [skipped for now](features/019-iphone-job-in-ci.md). Until it is back, a pull request that could affect the iPhone app needs to pass the [iPhone checks](development.md#tests) on a Mac before merging. GitHub can't enforce that, so the implementer records the result in the pull request and the lead reviewer checks it.
