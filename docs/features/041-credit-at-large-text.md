---
status: ready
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
