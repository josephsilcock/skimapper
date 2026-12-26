---
status: ready
release: first
---

# Small polish from QA of the resort data

Small points from testing features [020](020-prepare-resort-data.md), [029](029-publish-resorts.md) and [035](035-resort-data-out-of-git.md). They affect only the maintainer.

**Severity: low.**

1. **A bad resort ID is found late.** `docs/development.md` asks for an ID in lower case, such as `crans-montana`. A folder and ID of `Les Arcs` build, and pass the resort job's and server's tests that CI runs. Only preparing the site refuses it, so the mistake could be merged and then stop a publish.
2. **The packages release is marked "Latest" on GitHub.** Features 029 and 035 say that neither release should be. The workflow asks for this, but `resort-packages` has the label anyway.
3. **An out-of-date sentence.** Under "Resort server", `docs/development.md` says "nothing is online until the first publish". The resorts are online now.
4. **Two unclear failures in the resort job.** A `downloads.json` with a date that can't be read, and a folder named `settings.json`, print a stack trace instead of a message. Nothing is damaged.
5. **Extra text after the end of a source file is ignored.** Every other kind of damage that was tried stops the build.
