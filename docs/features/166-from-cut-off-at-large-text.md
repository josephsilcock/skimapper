---
status: needs-input
release: first
fixes: "165"
---

# Show the whole From button after Clear route at the largest text size

QA of [feature 165](165-sheet-talkback-and-reopening.md) found that **Clear route** can still leave the top of the From button cut off on Android. It needs all three of these: TalkBack on, the largest text size, and landscape.

**Severity: low.** TalkBack goes to the right button and reads it, and the button works. Someone who also looks at the screen sees the top of the word "From" cut off.

Seen on 29 December 2026 on `main` at 795e082, on the Android emulator (Android 17, 411 by 914 dp).

**Steps**

1. Open the trial at 46.0931, 7.2508 with the network blocked. Choose "My location" as the start and "Bottom of Mayentzet" as the end.
2. Set the text to 2 times the normal size, and turn the phone to landscape.
3. Scroll the list until **Clear route** is the first whole thing below the heading.
4. Turn TalkBack on, touch **Clear route** and double-tap. Try it several times, because it doesn't always happen.

- **Expected:** TalkBack goes to "From, Choose a start", with the whole button in view, including its top edge.
- **Actual:** TalkBack goes there, but in 2 of 4 tries the top 18 dp of the button's 90 was behind the heading. It stayed like this.

| | List's top edge | From button |
|---|---|---|
| Tries 1 and 4 | 142 | **124** to 214 |
| Tries 2 and 3 | 142 | 146 to 237 |

It wasn't seen in these cases:

- at the largest text size with TalkBack off, or at middle height
- in landscape at the normal size (3 tries), or at 1.3 and 1.5 times the normal size (1 try each)

It wasn't compared with the version before feature 165.

## Questions

1. Should this be fixed now, or is it rare and minor enough to leave? QA suggests fixing it with the next change to the list, because the button is still read out and still works.
