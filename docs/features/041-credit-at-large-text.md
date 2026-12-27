---
status: qa-passed
release: first
---

# Leave room for the list at large text sizes on Android

On Android, the map data credit below the map should not take over the screen at the largest text size.

Found while testing [feature 002](002-resort-map.md). Everything can still be reached by scrolling, so its criterion on large text passed.

**Severity: low.** It affects only people who use the largest text on a small phone, or with a large display size. For them the steps of a route are hard to read.

**Where:** Android only. On iPhone, including a small one, the credit stops growing and leaves room for the list.

**Steps**

1. Set the largest font size, on a small screen (320 by 569 dp was used) or with a large display size.
2. Open the app and look below the map.

- **Expected:** there is room to read several lines of the list at once.
- **Actual:** the credit takes about a third of the screen. On the small screen, the list is left with about 48 dp, less than one row of text. On a 1080 by 2400 screen at a large display size it had about 450 of the 2,400 pixels.

The credit must stay visible and readable, because the data licences need it.

## Spec

### Problem

A skier who needs very large text, on a small phone or with a large display size, can hardly read the steps of a route. The credit is always on the screen above the list, and it grows with the text size until it takes the list's room.

It has probably become worse since it was found. The credit was about 120 characters then. With [feature 027](027-show-packaged-resorts.md)'s Verbier package it is about 170, because it also names Skimap.org, Who's On First and Mapterhorn. On the small screen that is an estimated 9 lines, which leaves the list almost no height.

### Behaviour

The credit grows with the phone's text size up to 1.3 times its normal size, then stops. All of its words are always on the screen. Everything else keeps growing as now, and the list gets the room that the credit gives up.

iPhone already limits the credit in the same way, though at a larger size.

| State | What the user sees |
|---|---|
| Text size up to 1.3 | The same as now |
| Text size above 1.3 (Android offers 1.5, 1.8 and 2.0) | The credit is the size it has at 1.3, in full. The list has more room |
| Text size changed while the app is open | The credit and list have the right sizes on returning to the app |
| "Couldn't load the map." | The credit and list are as above |
| Loading, or a message such as "Couldn't load this resort." | The same as now, with no credit |
| Offline, or a slow phone | No difference, because nothing here uses the network |

### Technical limits

- **Change only the credit's `Text` in `androidApp/src/main/kotlin/skimapper/android/ResortScreenView.kt`.** Above a font scale of 1.3, give it a `LocalDensity` with the same density and a font scale of 1.3. Up to 1.3, leave `LocalDensity` alone, so that nothing changes there.
- Don't set a maximum number of lines, a fixed height, an ellipsis or scrolling on the credit.
- Keep its identifier, words, style, colour and padding.
- **If criterion 1's list height isn't reached,** also reduce the credit's line height from 16sp to 14sp when the limit applies. Don't make its letters smaller, and don't change the map or search button.
- Don't change the core, `maestro/` or the iPhone app.

### Acceptance criteria

Check these on Android with the Verbier package. The "small screen" is 320 by 569 dp in portrait, and the "largest text" is a font scale of 2.0. Heights come from the bounds of the elements `credit` and `list`.

1. On the small screen at the largest text, the list is at least 100 dp high, which is nearly three lines of its text. The whole credit is in view above it, from "Runs and lifts" to "Protomaps.", with no word cut off.
2. On a 1080 by 2400 screen at the largest display size and the largest text, the whole credit is in view, and the list is taller than the credit.
3. At font scales 1.0 and 1.3, the credit and list have the same bounds as before the change.
4. At 1.5, 1.8 and 2.0 on the same screen, the credit has the same height each time, and its letters are no smaller than at 1.3.
5. On the small screen at the largest text, with the route from "Bottom of Médran 2" to "Bottom of Mayentzet" shown, every step can be scrolled to and read in full, and so can the last row of the list.
6. On the small screen turned to landscape at the largest text, the whole credit is in view, and every row of the list can still be scrolled to and read.
7. With TalkBack on at the largest text, the credit is read in full, as one item between the map and the list.

### Tests

- **By hand:** all seven criteria. On an emulator, `adb shell wm size 1080x1920` with `adb shell wm density 540` gives the small screen, and `adb shell settings put system font_scale 2.0` the largest text. Put all three back afterwards. In the pull request, record the heights of the credit and list before and after for criteria 1 to 4, with a screenshot of criterion 1 before and after.
- **Maestro:** no new steps. The existing flow already checks the credit's words at the normal text size, and has to pass on Android.
- **Core:** no test, because the core doesn't change.
- **iPhone:** no check is needed, because nothing that the iPhone app uses changes.

### Non-functional needs

- **Licences.** The credit stays on the screen in full, without a tap or scrolling, at every text size.
- **Accessibility.** At its limit the credit's letters are about 14 dp high, close to the app's normal list text. Someone who needs it larger can use Android's magnification, or hear it with TalkBack.
- **Performance, privacy, analytics and cost.** No effect: no new events, network requests, libraries or services.

### Out of scope

- Any change to the iPhone app, including making both apps stop at the same size
- Shorter credit text, or a separate page for it
- The size of the map, search button or list text. On a small screen in landscape at the largest text, the list is still short
- The points in [feature 042](042-small-polish.md)

### Assumptions

- **1.3 is the right limit.** It is one of Android's own text sizes. The estimate for the small screen is 5 lines for the credit, leaving the list 110 to 140 dp. At 1.5 it would be 6 lines and might leave only 70. These figures come from a similar font and the height reported above, not from the app, so measure them first. The limit is one number, so it is easy to change.
- **Limiting the credit is better than hiding or scrolling it.** The licences need it to be seen, and iPhone already does it this way.
- **Longer credits aren't planned for.** A resort with a much longer credit would take more lines, and the limit may need looking at again.
- Only Android 17 has to be checked, as that is what CI and the shared emulator run.

## QA

Checked on 27 December 2026 from `main` at fcae462, using a debug build with the network blocked: the Android emulator (Android 17). The heights before the change are from a build of the commit before it. No real phone was used, and TalkBack was checked from its on-screen speech text, not by listening.

**Result: passed.**

| Criterion | Android | What was seen |
|---|---|---|
| 1. Small screen, largest text | Pass | The list is 160 dp high, and had no room before. The whole credit is in view on 5 lines |
| 2. Largest display size and text | Pass | The credit is 113.5 dp high and the list 252.4. Before, they were 296.3 and 69.6 |
| 3. Text at 1.0 and 1.3 | Pass | Both have the same bounds as before, on the small and the normal screen |
| 4. Text at 1.5, 1.8 and 2.0 | Pass | The credit is the same height and the same picture, pixel for pixel, as at 1.3 |
| 5. Route on the small screen | Pass | All 8 steps, and the last row of the list, can be scrolled to and read |
| 6. Small screen in landscape | Pass | The whole credit is in view on 3 lines, and rows can be scrolled to and read. See below |
| 7. TalkBack | Pass | The credit is one item with all its words, after the map and its location button and before the "Route" heading |

In landscape the list is only 64 dp high, so most rows have to be scrolled to read both of their lines. The spec expects this. Every row was checked with the trial, whose list is shorter. With Verbier, the list was scrolled in landscape to its last row, which is in full view.

Also tried: changing the text size with the app open, and "Couldn't load the map." The heights were right in both.
