---
status: qa-passed
release: later
---

# Test on Android 37 in CI

Move CI's Android emulator from API 36 to API 37, so that every pull request is tested on the latest Android.

We tried API 37.2 while building feature 017 and went back to 36. On GitHub's Linux runners, Android's display process (`surfaceflinger`) kept crashing with this error:

```text
mapper.ranchu: Assertion failed: !rcEnc->featureInfo()->hasReadColorBufferDma
```

The problem is in the emulator's graphics, not the app, which passed its full test on a 37.2 emulator on a Mac.

What we know, using emulator 37.3.10 and the `google_apis` image:

- The default storage is too small to install the app. `disk.dataPartition.size=6G` fixed that.
- `-gpu swiftshader_indirect` gave the error above, and so did `-gpu software -feature GLDirectMem`. `-gpu software` alone didn't start within the time limit.
- On the Mac, turning `GLDirectMem` off causes the same error. The Linux emulator may need a second feature turned on too, but we didn't prove that.
- We didn't try API 37.0, 37.1 or the `google_apis_ps16k` image.

Start by checking whether a newer emulator or system image fixes it. If not, leave CI on API 36 instead of building a workaround.

## Spec

### Problem

The app is built for Android 37.2 (`compileSdk` 37.2, `targetSdk` 37), but CI tests it on API 36. Android changes some behaviour only for apps that target the version they run on, so a pull request can break the app on the newest phones and still pass. This affects the maintainer, and later anyone with an Android 17 phone.

### Likely cause

The runner's command-line tools are probably at fault, not the emulator's graphics as we first thought. This hasn't been tested on our CI yet.

- CI creates the emulated device with `avdmanager` from the runner's own command-line tools. `ubuntu-24.04` [still has version 12.0](https://github.com/actions/runner-images/blob/main/images/ubuntu/Ubuntu2404-Readme.md).
- Versions before 20.0 [don't understand versions like `37.2`](https://github.com/actions/runner-images/issues/14484). They write `target=android-0` into the device's `.ini` file without an error. The emulator then takes it for a very old Android and leaves off graphics features that API 37 needs, including `GLDirectMem`.
- Someone [compared the two](https://github.com/danny801208-beep/android-api37-emulator-ci-diagnostic) on `ubuntu-24.04`, with the API 37.0 `google_apis` image and emulator 37.1.11. Version 12.0 gave our exact error 76 times in about three minutes. Version 22.0 gave none.

That test was on 37.0, not 37.2. Others have reported the same error without saying which tools they used, so there may be a second cause.

### Behaviour

Change only the "Core and Android app" job in `.github/workflows/ci.yml`, plus the workflow's `env` for the pinned version:

1. Install a pinned version of the command-line tools with the runner's `sdkmanager`, and create the device with that version's `avdmanager`. Use `cmdline-tools;24.0`, the newest stable version in December 2026. It should install into its own folder, `cmdline-tools/24.0`, so nothing needs replacing.
2. Use the image `system-images;android-37.2;google_apis;x86_64`.
3. After creating the device, fail with a clear message unless its `.ini` file says `target=android-37.2`. Print the target in the log either way.
4. Set `disk.dataPartition.size=6G` in the device's `config.ini`.
5. After the app test, count the `hasReadColorBufferDma` errors and `surfaceflinger` crashes in `logcat.txt`. Print both counts, and fail if either isn't zero. Android can report that it has started while its display process keeps crashing, so a finished start-up isn't proof.

Keep the current `-gpu swiftshader_indirect`. If it fails with a correct target, try `-gpu software`. Don't add `-feature` flags.

If 37.2 still fails with a correct target, try these images in order and use the first that meets the criteria. Expect the target to match the image.

1. `system-images;android-37.0;google_apis;x86_64`, which the comparison above used
2. `system-images;android-37.2;google_apis_ps16k;x86_64`

**If none works,** leave `ci.yml` on API 36. Don't merge a workaround, a retry or an optional job. Add the versions tried and the errors to this file, set its status to `needs-input` and stop.

**Slow or failed downloads** fail the job, as they do now. The existing 300-second limits on start-up and the 45-minute limit on the job stay the same.

### Acceptance criteria

Check these in the pull request's own CI runs, which use its version of the workflow. "The job" is "Core and Android app".

1. The job's log shows that the emulator is running API 37: `adb shell getprop ro.build.version.sdk` prints `37`.
2. The job's log shows the device's target matching the chosen image, for example `target=android-37.2`, not `android-0`.
3. The debug app installs, and the whole of `maestro/resort.yaml` passes with no steps removed, skipped or loosened.
4. The log of a passing job shows zero `hasReadColorBufferDma` errors and zero `surfaceflinger` crashes.
5. The job passes five times in a row on one commit. A failure that has nothing to do with the emulator, such as a GitHub outage, doesn't count, but the pull request must link to it and explain it.
6. On a temporary commit that uses the runner's own `avdmanager`, the job fails at the target check, before the app test, with a message that names the wrong target. Remove the commit before merging.
7. When the job fails, the `android-failure` artifact still contains the emulator log, the Android log and Maestro's output, if those steps had started.

### Non-functional needs

- **Time.** The slowest of the five runs takes less than 35 minutes, leaving 10 before the limit. On API 36, recent passing runs took 10 to 26 minutes, with 2 to 4 of those spent starting the emulator.
- **Cost.** None. The repository is public, so standard GitHub runners are free. Each run downloads about 2.5 GB for the 37.2 image and 170 MB for the tools.
- **Security.** Pin the tools' version. `sdkmanager` checks each download against the checksum in Google's package list. Add no third-party actions and no permissions.
- **Accessibility, analytics and offline use.** Not affected, because the app doesn't change.

### Out of scope

- Testing on several Android versions at once, or keeping API 36 as a second job
- Moving to the `ubuntu-26.04` runner
- Replacing `sdkmanager` with Google's newer `android` tool
- Changing the app, its SDK versions or the Maestro test
- The iPhone job, which is feature 019
- Testing on a real phone

### Assumptions

- Installing newer official tools is a fix, not the kind of workaround this file rules out, because it corrects a wrongly created device.
- Any API 37 image meets the goal. 37.2 comes first because the app is compiled against it.
- API 37 replaces API 36, as the description says. CI then no longer tests an older version, although the app supports Android 8 (API 26) and later.
- Command-line tools 24.0 still includes `avdmanager` and the `pixel_6` device. If not, use 22.0, the version in the comparison.
- The emulator raises the device's memory to the 4 GB that [API 37 needs](https://developer.android.com/studio/releases/emulator) by itself, so CI doesn't set it.
- CI keeps installing the newest stable emulator, which was 37.3.10 in December 2026. The emulator isn't pinned today, and this feature doesn't change that.

## QA

Checked on 26 December 2026 from `main` at 350fcf1, by reading GitHub's logs and failure artifacts. No workflow was started or run again. All five attempts are in [run 51576316590](https://github.com/josephsilcock/skimapper/actions/runs/51576316590), on commit d276b38.

**Result: passed.**

| Criterion | Result | What was seen |
|---|---|---|
| 1. API 37 | Pass | "running API 37" in all five attempts, and still in two later runs |
| 2. Target | Pass | `target=android-37.2` |
| 3. App test | Pass | The app installed and the whole test passed. The pull request changed only `ci.yml` and this file, so no step was removed. The steps skipped are the ones for iPhone |
| 4. No display errors | Pass | 0 `hasReadColorBufferDma` and 0 `surfaceflinger` |
| 5. Five in a row | Pass | 13 min 23 s, 14 min 24 s, 14 min 8 s, 16 min 14 s and 16 min 33 s |
| 6. Wrong target | Pass | [Run 51572932976](https://github.com/josephsilcock/skimapper/actions/runs/51572932976) stopped before the app test with "The emulated device has target=android-0, but it should be target=android-37.2." |
| 7. Failure artifact | Pass | The artifact of [run 51574018018](https://github.com/josephsilcock/skimapper/actions/runs/51574018018) has the emulator log, the Android log and Maestro's output |

Found outside these criteria: the job has since grown to about 49 minutes, against a limit of 60 ([feature 043](043-android-ci-time.md)).
