---
status: ready
release: first
---

# Give the app colours of its own

The app should have a look of its own, instead of plain grey on iPhone and Android's default purple.

**Prototype:** [`prototypes/declutter/option-1.html`](../../prototypes/declutter/option-1.html), which opens in a browser. Don't copy its code. [`map-and-themes.html`](../../prototypes/declutter/map-and-themes.html) has the contrast checks and what else was tried.

This was part of [feature 111](111-map-look-and-colours.md), which has the map's colours. It follows that one, but doesn't need it.

## Design

**Pale sky:**

| Part | Colour |
|---|---|
| Buttons, links and icons | `#00609f` |
| Words on buttons | `#ffffff` |
| Words | `#0b2740` |
| Second line of words | `#42596e` |
| Panels | `#ffffff` |
| Fields such as "From" | `#e3f2fd` |
| Start and end bar | `#cfe9fb`, with words in `#0b2740` |
| Dividing lines | `#d3e4f1` |
| Edges of controls | `#64809a` |
| Warning on a route from "My location" | `#231804` on `#ffe9a8`, with an edge in `#92400e`. Today it is a plain row |

Both apps stay light only. Android stops using its default purple.

### What must stay true

- Words have a contrast of at least 4.5 to 1, and the edges of controls at least 3 to 1.
- The blue location dot keeps its colour.

## Spec

### Problem

The two apps look like unfinished samples: grey fields on iPhone, and purple buttons on Android. More seriously, the warning that a route from "My location" may start in the wrong place looks like any other row, so a skier can miss it.

### Behaviour

Only colours change. Sizes, layout, words, order and what each control does stay as they are.

| Part | Colour |
|---|---|
| The sheet, the side panel, search, the menu of limits, and the screens for loading and errors | Panels |
| The credit and the strip behind the status bar | Panels, as see-through as now, with the words' colour |
| Titles, headings, names, messages, and what the user types | Words |
| The detail under a name, the small heading in a field such as "From", and the prompt in an empty text field | Second line of words |
| From, To, Hardest runs, and the text field in search | Fields, with a line 1 wide round them in the edges' colour |
| "Search runs and lifts" and "Show my location", over the map | Panels, with the same line round them. The icon has the buttons' colour |
| **Clear**, **Clear route**, **Update route**, **Open Settings**, **Cancel**, the text cursor and the chosen limit | Buttons, links and icons |
| **Try again** | White words on the buttons' colour |
| The sheet's handle | Edges of controls |
| Lines between rows and under headings | Dividing lines |

**The warning** starting "Check where you are before you set off." has the design's amber behind it for the full width of the list. It has a bar down its left side, 6 wide, in `#92400e`, inside the row's present margin, so that the words don't move. It looks the same in the list, at the sheet's low height, with its short words at large text sizes, and in landscape. "You've moved" stays a plain row.

**The start and end bar** doesn't exist yet. [Feature 151](151-one-thing-in-the-sheet.md) adds it, with the colours above, so don't add them to the code now.

| State | What happens |
|---|---|
| Offline, slow, no location, or an error | The same words and controls as now, in the new colours |
| Dark mode on the phone | The app stays light, as now |
| Android 12 and later, with colours from the wallpaper | The app keeps its own colours |

### Contrast

Worked out from the design's colours. All pass, so none was changed.

| | On panels | On fields | On the bar | On amber |
|---|---|---|---|---|
| Words, `#0b2740` | 15.2 | 13.3 | 12.1 | |
| Second line, `#42596e` | 7.3 | 6.4 | 5.8 | |
| Buttons and links, `#00609f` | 6.6 | 5.8 | 5.3 | |
| Edges of controls, `#64809a` | 4.1 | 3.6 | 3.3 | |
| The warning's words, `#231804` | | | | 14.5 |
| The warning's bar, `#92400e` | | | | 5.9 |

White words on a button have 6.6. The words of the credit have at least 13, even over a black run. Dividing lines are only decoration, so the rule for edges isn't for them.

### Technical limits

- **One theme file for each app** has every colour: `Theme.kt` on Android and `Theme.swift` on iPhone. No other view has a colour code. Colours on the map and in the key still come from the core and the style.
- **Android:** a light Material colour scheme in place of the default one. Set every role that the app's controls use, including the `surfaceContainer` ones, which menus and text fields use, so that no purple or grey-purple is left. In some versions of Material 3 an outlined button's border uses the role for dividing lines, which is too pale, so set the border of "Search runs and lifts" itself.
- **iPhone:** set the tint and the words' colour once, at the root. Three things don't follow those: the prompt in an empty text field, whose usual grey is too pale, the headings of sections in the list, and the lines between rows.
- **Keep changes to the views small,** because features 150 to 153 change them too. The new Key button and the open key of [feature 150](150-full-list-in-search.md) get the same colours, whichever is built second: the button and its cross as buttons and links, and the key as a panel.
- No change to the core, the style, the resort files or the packages. No new library, font or image.

### Acceptance criteria

Check each on both iPhone and Android, with `resort` set to `trial` and the network blocked, unless it says otherwise.

1. **The main screen.** The sheet, fields, headings, links, handle, lines, credit, "Search runs and lifts" and "Show my location" have the colours in the table. Nothing is purple, or the grey of the phone's own controls.
2. **The warning.** With a route from "My location" at 46.0931, 7.2508 to "Bottom of Mayentzet", the whole warning is amber with its bar, and in view at middle and low without a tap. The same is true in landscape, and at the largest text size.
3. **Search.** The field, its prompt, the typed words, **Cancel**, and the names and details of results have the colours in the table. The prompt can be read easily.
4. **The menu of limits** has a white background, and shows which limit is chosen.
5. **Messages.** "Couldn't load this resort.", with a white-on-blue **Try again**, "Couldn't load the map." and a message about the location have the new colours.
6. **The phone's settings.** With dark mode on, and on Android with a red wallpaper and its colours turned on, the app looks the same.
7. **Nothing moves.** At middle and low, in landscape, and at the largest text size, before and after screenshots have every control and line of words in the same place.
8. **Screen readers.** VoiceOver and TalkBack read the same words in the same order as on `main`, including the warning.

### Tests

- **App tests:** nothing new, because Maestro can't see colours. The whole flow has to pass on both apps on the commit to be merged, with no change to it.
- **By hand:** every criterion. Measure the colours in screenshots with a colour picker, because see-through layers can change them. Attach before and after screenshots from each app of criteria 1 to 5, without a real location in them. Put every phone setting back afterwards.

### Non-functional needs

- **Accessibility.** Contrast is above. No meaning is given by colour alone: the warning keeps its words, and the chosen limit keeps its mark.
- **Speed, privacy, analytics and cost.** No effect. No events, because analytics arrives with [feature 009](009-analytics-and-errors.md).

### Publishing

Say this in the pull request too. **Nothing has to be published.** The colours are in the apps, so they are in the next build of each, with any package, whether it was made before or after this change. An older build keeps the old colours. This doesn't cause automatic updates to hold anything back.

### Out of scope

- The map's colours and the key's samples ([feature 111](111-map-look-and-colours.md)).
- The start and end bar, symbols, rounder corners, bolder words, outlined buttons, and other changes of shape in the prototype.
- A dark theme, an app icon and a launch screen.

### Assumptions

- **iPhone's fields get a line round them,** which they don't have today. The design gives a colour for the edges of controls, and the pale blue alone has a contrast of only 1.1 with the panel.
- **The two controls over the map are white, not pale blue,** as in the prototype, so that they stand out from the lakes and glaciers.
- **The text field in search is pale blue,** though it is white in the prototype, because the table's row covers fields that are filled in.
- **The warning's edge is a bar on its left,** as in the prototype.
