# Feature pipeline

GitHub issues are the queue. Nothing is scheduled: each step starts when you ask for it in Claude Code.

| To do this | Ask Claude Code |
|---|---|
| Build issue 12 | `/feature 12` |
| Test what has merged | "Use the qa agent on issue 12" |
| Explore a design | "Use the ux-designer agent to try some route-planning screens" |

## Building a feature

`.claude/workflows/feature.js` controls the order, and the agents in `.claude/agents/` do the work.

1. **Spec:** `spec-writer` writes acceptance criteria and posts them on the issue. If it has questions, the run stops.
2. **Build:** `implementer` opens a pull request from its own worktree.
3. **Review:** six `lens-reviewer` agents run at once, covering correctness, testing, architecture, documentation, security and NFRs. `lead-reviewer` decides which findings must be fixed.
4. **Repeat** steps 2 and 3 until the lead approves, for at most four rounds.
5. **Merge** the exact commit that was approved.

When a run needs you, it comments on the issue and adds `needs-input`. Reply on the issue, then run `/feature` again. It reuses the existing spec, branch and pull request.

## Labels

| Label | Meaning |
|---|---|
| `idea` | Not ready to build |
| `ready` | Waiting to be built |
| `building` | Being built or reviewed |
| `needs-input` | Waiting for the maintainer |
| `merged` | Waiting for QA |
| `qa-passed` | Checked in the running app |
| `qa-failed` | Failed QA, with a new issue opened |

## What enforces the rules

GitHub enforces that changes to `main` go through a pull request, with no force pushes. It does **not** yet enforce the agents' review or any tests, because there is no CI until a tech stack is chosen. Until then, the workflow is the only thing holding back an unapproved merge.

Once CI exists, make its checks required in the `Protect main` ruleset.
