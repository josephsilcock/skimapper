---
status: ready
release: first
---

# Tell screen reader users what clearing did

After **Clear** or **Clear route**, tell someone using VoiceOver or TalkBack that it worked, and put the screen reader somewhere sensible.

This follows [feature 003](003-search.md), which adds **Clear**, and [feature 004](004-plot-route.md), which adds **Clear route**. Both clear what they should, but on iPhone a VoiceOver user can't tell:

- After **Clear route**, nothing is announced. VoiceOver stays where the button was, which is now around "Key".
- After **Clear**, VoiceOver jumps to the last row of the list.

Things to settle:

- What is announced, and where the screen reader goes, after each button.
- Whether TalkBack has the same problem on Android. It hasn't been checked.
