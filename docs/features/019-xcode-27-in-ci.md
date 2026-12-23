---
status: idea
release: later
---

# Test with Xcode 27 in CI

Move CI's iPhone job from GitHub's `macos-26` runner back to one with Xcode 27, so that every pull request is built with the latest Xcode and tested on the latest iOS.

We used the `xcode-27` runner while building feature 017 and moved to `macos-26`, which has Xcode 26.6 and iOS 26 simulators, for two reasons:

- **Overloaded machines.** With image `20261216.0451`, a running simulator keeps the runner overloaded. Simulators took 3.5 to 9 minutes to start, and the app test failed in three of six finished runs, at a different point each time. GitHub is tracking this in [runner-images issue 15553](https://github.com/actions/runner-images/issues/15553).
- **Too few machines.** GitHub had no runner for 7 of 14 jobs, and cancelled each after about 15 minutes.

Start by checking whether that issue is fixed in the image GitHub now uses. Then run the iPhone job at least five times on one commit. Move only if every job gets a runner and passes. If not, leave CI on `macos-26` instead of building a workaround.

To move, change `runs-on` and `SIMULATOR` in `.github/workflows/ci.yml`, and remove the comment there about this feature.
