---
status: ready
release: first
---

# Keep the Android CI job well within its time limit

The Android job in CI tests every pull request that changes the apps or the core. It should finish well before its limit, so that a pull request never fails only because the test has grown.

Found while testing [feature 018](018-android-37-in-ci.md). It isn't one of its criteria.

**Severity: medium.** Nobody using the app is affected. But the job uses 49 of its 60 minutes, and most new app features add to the test. Once it passes 60, every pull request that needs it fails. Each one already waits most of an hour.

**Where:** the "Core and Android app" job in `.github/workflows/ci.yml`.

**Steps**

1. On GitHub, open **Actions > CI**, then [run 51974918403](https://github.com/josephsilcock/skimapper/actions/runs/51974918403).
2. Look at how long "Core and Android app" took, and its step "Test the Android app".

- **Expected:** a clear margin. Feature 018 asked for less than 35 minutes, with 10 to spare.
- **Actual:** 49 minutes, with 11 to spare. [Run 51947036288](https://github.com/josephsilcock/skimapper/actions/runs/51947036288) took the same. The app test step alone grew from 7 minutes in feature 018 to 41. The limit was already raised from 45 to 60 minutes in feature 026.
