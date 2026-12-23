---
status: idea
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
