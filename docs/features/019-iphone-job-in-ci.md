---
status: idea
release: later
---

# Test the iPhone app in CI again

Turn CI's iPhone job back on, using Xcode 27 if possible. It is skipped, so the iPhone checks are run on a Mac before each merge instead.

We skipped it while building feature 017, for two reasons:

- **Too few machines.** GitHub had no runner for 8 of our 15 jobs, and cancelled each after about 15 minutes. It has [confirmed a shortage](https://github.com/actions/runner-images/issues/15291) of Apple silicon runners, whichever macOS version you choose.
- **Overloaded machines.** On `xcode-27` with image `20261216.0451`, a running simulator [keeps the runner overloaded](https://github.com/actions/runner-images/issues/15553). The app test failed in three of six finished runs, at a different point each time. The two failures with enough evidence to check came from the slow machine, not the app.

What we know:

- `macos-26` has Xcode 26.6 and iOS 26 simulators, but no iPhone 18 Pro. We tried it once and never got a runner, so we don't know whether the app builds or passes there.
- In the `xcode-27` simulator, the push notification service (`apsd`) reconnects to Apple about 550 times a minute. This may cause the overload or be a result of it. The app test passes on a Mac with the service off.

Start by checking whether GitHub has fixed both issues. Then remove `false &&` from the job's `if` on a test branch and run it at least five times on one commit. Turn it back on only if every job gets a runner and passes.

Then remove the local iPhone check from `docs/development.md`, `docs/pipeline.md` and the `implementer` and `lead-reviewer` agents.
