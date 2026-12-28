---
status: qa-passed
release: first
---

# Make the app tests check that the list is at its top

The app tests often flick the list back to its top before they tap something near it. They should check that it got there, so that a pull request never fails, or passes, because a tap landed on something else.

Found in CI on [pull request 52](https://github.com/josephsilcock/skimapper/pull/52), which changes no app code or tests.

**Severity: medium.** It can fail any pull request that changes the apps or the core. It isn't known yet whether someone using the app would notice anything.

**Where:** `maestro/steps/check-route-ends.yaml`, in landscape on Android. Other steps in `maestro/steps/` use the same flick.

**Steps**

1. Open the [failed job](https://github.com/josephsilcock/skimapper/actions/runs/52146237508/job/161248266681), "Test the Android app (routes)".
2. Find the step that taps `route-start` after the phone is turned to landscape.

- **Expected:** the flick brings the whole **From** button into view, and the tap opens the search.
- **Actual:** the list wasn't at its top. The button's bounds were 497 to 609, but the list starts at 560, so the tap at 553 landed on the map credit. The search never opened, and the test stopped because it couldn't find `result-lift-medran-2-bottom`.

The same job passed in the 8 runs before this one. Either the flick did nothing, or the app scrolled back to the route's status line, which has focus and stood at the bottom edge of the screen.

## Spec

### Problem

Every pull request that changes the apps, the core or the app tests waits for the app tests. The tests flick the list back to its top in 17 places, and none of them checks that it got there. If a flick falls short, the next tap can land on the map credit or a heading. The test then fails for a reason that has nothing to do with the pull request, or passes without having checked what it says it checks. This wastes the time of whoever is building or reviewing.

### Cause

**The app isn't at fault.** On the Android 17 emulator, the list was flicked to its top at different moments from 0.8 to 2 seconds after turning the phone, with the status line focused. It stayed there each time, and was still there 15 seconds later. The app never scrolled back to the status line. So nothing in the app changes, and no feature file is needed for it.

**The likely cause is a flick that fell short.** On a busy emulator a flick can lose its momentum and move the list only as far as a short drag would. With the emulator kept busy on purpose, 4 of 15 flicks stopped short. In the failed job the list moved 88 pixels of the 351 it needed, which fits. This was reproduced locally, but it isn't proved that it is what happened in that job.

No flick fell short on iPhone in these checks, but the tests there have the same gap, so they get the same check.

### Behaviour

A new shared step, `maestro/steps/flick-to-top.yaml`, takes `HEADING`, the words of a section heading such as `Route`:

1. Flick the list down, as now.
2. Check that the heading is in view with its top edge below the top edge of the list, and above the first element of a section.
3. If it isn't, flick again, up to 5 flicks in all.
4. If it still isn't, fail with the label "The list didn't stop with the heading in view after 5 flicks". Maestro doesn't fill in variables in a label, so the words are fixed. The log shows which step ran it.

**Why this check.** It is the same on both phones, and it holds only while nothing covers the start of that section:

| | iPhone | Android |
|---|---|---|
| List at its top | The heading is 22 points below the list's edge | 38 pixels below it |
| Scrolled a little further than that | The heading is pinned exactly at the list's edge, so the check fails | The heading is cut off at the list's edge, so the check fails |
| Scrolled well past it | Still pinned, so the check fails | The heading isn't reported at all, so the check fails |

These were measured in portrait and landscape.

**Why "above the first element of a section".** While a route is shown, the map's key has an entry that also says "Route". With a one-step route, that entry can be on the screen while **From** is partly hidden, so words below the list's edge aren't enough. The key comes after every section that the tests go back to, so its entry is never above `selected`, a row of "Your location" or `route-start`. One pattern covers all three, so callers give only the heading.

Two simpler checks don't work. "The button is visible" is true when most of it is covered. "The button is below its heading" was still true on iPhone with the list scrolled 48 points and part of the button behind the heading.

**What it proves.** If `HEADING` is the first section in the list, the list is at its top, give or take the distances above. If another section comes first, such as "Selected", it proves that the heading and the start of its section are clear of the map, the credit and any pinned heading. That is what a tap there needs.

**Which places change.** All 17 have the same weakness, so each `swipe: { from: { id: list }, direction: DOWN, duration: 100 }` becomes the shared step. Lines are as on `main` when this was written:

| File in `maestro/steps/` | Lines | `HEADING` |
|---|---|---|
| `check-route-ends.yaml` | 13, 22, 32 | `Route` |
| `check-route-ends.yaml` | 75 | `Selected` |
| `check-limit.yaml` | 57 | `Selected` |
| `check-limit.yaml` | 151 (iPhone only) | `Route` |
| `check-search.yaml` | 134 | `Selected` |
| `check-location.yaml` | 66, 189 (iPhone only) | `Your location` |
| `check-route-from-location.yaml` | 20 | `Route` |
| `check-route-from-location.yaml` | 118, 152, 171, 211 | `Your location` |
| `choose-end.yaml` | 6 | `Route` |
| `choose-my-location.yaml` | 6 | `Route` |
| `open-limits.yaml` | 6 | `Route` |

The `scrollUntilVisible` before most of them stays, because a flick isn't enough from far down the list. Other swipes stay as they are. If a heading in the table turns out to be wrong for a place, use the one that the next line depends on and say so in the pull request.

### Technical notes

The comments in the step say why the check is "below the list" and not "visible", and why it needs `above`.

```yaml
- evalScript: ${output.isAtTop = false}
- repeat:
    times: 5
    while: { true: "${!output.isAtTop}" }
    commands:
      - swipe: { from: { id: list }, direction: DOWN, duration: 100 }
      - runFlow:
          when:
            visible:
              text: "${HEADING}"
              below: { id: list }
              above: { id: "selected|location-.*|route-start" }
          commands:
            - evalScript: ${output.isAtTop = true}
- assertTrue:
    condition: ${output.isAtTop}
    label: The list didn't stop with the heading in view after 5 flicks
```

- Maestro's `below` and `above` compare top edges only. That is why the list itself can be the reference.
- To imitate weak flicks, replace the flick with a slow drag, such as `swipe: { start: "50%,73%", end: "50%,82%", duration: 1500 }`. On iPhone, a slow drag that starts on the "Hardest runs" button doesn't move the list, so start it somewhere else. Real flicks from that button work.
- In `docs/development.md`, under "To add a check", add a sentence that says to use this step to go back to the top of the list.
- Nothing needs a new library, service, setting or download. No app or core code changes.

### Acceptance criteria

1. `maestro/steps/flick-to-top.yaml` is the only file in `maestro/` that flicks the list to its top. Searching `maestro/` for `from: { id: list }` finds it and nothing else.
2. On Android, with the route from `choose-route.yaml` shown and the phone turned to landscape, the step brings the whole **From** button into view, and tapping it opens the search.
3. The same is true on iPhone, starting in landscape with the list scrolled so that the "Route" heading is pinned and part of the **From** button is behind it.
4. On both phones, with the flick temporarily replaced by a slow drag too short to reach the top in one go, the step repeats it and passes only once the heading is clear of the list's edge.
5. On both phones, with a heading that doesn't exist, the step stops after 5 flicks, in about a minute at most, and the test fails with the label above.
6. When the first flick works, the step adds less than a second to it on either phone.
7. On both phones, with a one-step route, the map key's "Route" entry on the screen and **From** or **To** partly behind the list's edge, the check fails before a flick. The step then passes with the whole button clear.
8. The whole app test passes on the commit to be merged: every Android part in CI without a rerun, and `maestro/resort.yaml` on an iPhone simulator.

Criteria 2 to 5 and 7 can be checked with a small temporary flow, which isn't committed.

### Non-functional needs

- **Time:** the check took about 0.2 seconds on iPhone and 0.05 on Android when the first flick worked. Each flick that falls short adds about 7 seconds, which is how long Maestro looks for the heading, plus the flick itself.
- **Real failures stay visible:** no job reruns, no retries around whole flows and no longer timeouts. Only the flick is repeated, at most 5 times. If the app starts moving the list back by itself, the step or the tap after it can still fail.
- **Accessibility, analytics and running cost:** nothing changes.

### Out of scope

- Any change to the apps or the core.
- Swipes that move the list by a set distance, and `scroll-down-to.yaml`.
- Making the emulator in CI faster or less busy.

### Assumptions

- Five flicks are enough. In the failed job one weak flick covered a quarter of the distance, so five of them would still get there. The number is easy to change.
- Repeating the flick is acceptable because the tests aren't about how far one flick goes.
- The headings keep the words "Route", "Selected" and "Your location". If one changes, the tests fail with the label above.
- The distances for "Selected" and "Your location" weren't measured. Each app draws every section heading in the same way, so they should behave like "Route". The full runs in criterion 8 check them.
- The first element of each section keeps an identifier that the pattern matches. If one changes, the tests fail with the label above.

## QA

Checked on 28 December 2026 from `main` at 624ab40, with temporary flows that aren't committed. On the Android emulator (Android 17) and an iPhone 18 Pro simulator (iOS 27). Every criterion passes, but criterion 8 rests on earlier logs, because the whole app test wasn't run again.

| Criterion | Android | iPhone | What was seen |
|---|---|---|---|
| 1. One file flicks the list | Pass | Pass | The search finds only `flick-to-top.yaml`, which both apps use |
| 2. Landscape on Android | Pass | Android only | From a scrolled list, all of **From** came into view, and the tap opened the search. It took 4 flicks |
| 3. Landscape on iPhone | iPhone only | Pass | With **From** partly behind the pinned heading, the check was false. One flick brought it clear, and the tap opened the search |
| 4. Short, slow drags | Pass | Pass | Failed the check twice, and passed on the 3rd drag |
| 5. A heading that doesn't exist | Pass | Pass | Failed with the label after 5 flicks, in 42 seconds on Android and about 46 on iPhone |
| 6. Time added | Pass | Pass | 0.08 to 0.14 seconds on Android, and 0.16 to 0.19 on iPhone |
| 7. The key's "Route" entry | Pass | Pass | With the entry on the screen, and **From** partly hidden on Android and fully hidden on iPhone, the check was false. The words below the list's edge alone would have passed. After the step, the whole button was clear and the tap opened the search |
| 8. The whole app test | Pass, from logs | Pass, from logs | Not run again here. CI passed all four Android parts at the first attempt, for this feature (0ce6833) and for 092 (181e885), whose code is the same as on `main`. All 70 uses of the step in the second run needed one flick. The log of the iPhone run on 181e885, made on a Mac by the agent that built 092, has no failures, and one flick for each of 72 uses |

**Worth knowing:** feature 092 made the flick slower, 400 ms instead of 100 ms. In landscape on Android it now moves the list only about 140 pixels, so 5 flicks cover about 700. The iPhone also needed 4 flicks once, just after turning to landscape. That is enough for the places that use it today.
