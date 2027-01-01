# GridType Vision

> Status: living draft. Written from an interview with the project owner (Dec 2026).
> Anything marked **Open** is deliberately undecided and should be explored, not guessed.

## Why GridType exists

MessagEase is a landmark input method: a tiny grid, gestures instead of a key per character,
and a famously deep charset. It is also dated, missing features, and now behind a subscription
that its pace of development doesn't justify. Its patent has expired.

GridType is an open-source Android keyboard built on the same core idea, done properly:
modern look, deep customization, no subscription. Familiar to MessagEase users, but not a
pixel copy — we keep what works and fix what doesn't.

## Fixed principles

These are set in stone. Everything else is open to experiment.

1. **The 4×4 grid.** The keyboard is always a 4×4 grid of cells (`00`..`33`, column then row).
2. **The 3×3 input field.** Nine of those cells form the main input field. This is where
   language characters live and what changes when the language changes.
3. **The control cells.** The remaining 7 cells hold controls (hide, settings, backspace,
   enter, space, cursor, …). They are far more locked down than the input field.
4. **The gestures.** Input is a cell plus a gesture: tap, long press, drag (8 compass
   directions), drag-and-return, bolt, loop.
   Direction and distance are measured from where the finger lands, not from cell borders: a swipe
   of about a third of a cell counts, wherever in the cell it starts.
5. **Discoverability is a requirement.** If a friend can't figure out a function without
   being told, the design is wrong — even if MessagEase did it that way.

## Layers

Every cell+gesture resolves through three layers, highest priority first:

| Layer | Who sets it | Editable? |
|---|---|---|
| **Hardcoded** | The app. Internal functions on some gestures (hide, settings, backspace, …). | No. Shown disabled in the editor. |
| **User** | The user, via the editor. Overrides the language. | Yes. Can be reset to the language default. |
| **Language** | The language file (`.lang`). The default layout. | Only by authoring/editing a language. |

(Hardcoded wins over everything; user wins over language.)

## Modes

A **mode** is a complete 4×4 grid definition — not just the 3×3. Switching mode may change
control cells too (e.g. in numbers mode the `0` takes part of a shortened space bar).
The same three layers apply inside every mode.

- **Letters** and **Numbers** are the two main modes.
- **Caps** is a third mode, but it is **optional per language** (Hebrew has none).
  Whether a language has caps is decided by the language file, not by the user. Caps is
  generated automatically by uppercasing the letters mode; users may override single caps
  cells like any other cell. No "copy from" buttons.
- **Each language owns its modes.** The numbers pad is editable per language (currency
  symbols: ₪ vs $ vs €). A new language starts from a shared default numpad.
- **Custom modes.** A user may add their own modes to a language (e.g. "SSH", "Math"):
  a full grid of their own, without touching the language's built-in modes.
  - Every custom mode must contain a **"back to main layout"** action (hardcoded, so the user
    can never get stuck).
  - The default layouts reserve a **"go to custom mode 1"** action somewhere, so a custom
    mode is always reachable. Users can also put "go to mode X" on any gesture, e.g. a
    physicist puts their math-symbols mode next to the numbers rather than the letters.
- **Per-app mode.** Android tells the keyboard which app owns the focused text field, and
  what kind of field it is. Rules like "in Termux / JuiceSSH, start in SSH mode" pick the
  starting mode (and optionally language) per app. Field types do the same generically:
  a number field opens Numbers, a URL field can open a mode with `/ . :` up front.
- **Private mode (hidden, automatic).** Password fields, and fields that ask for no
  learning (e.g. incognito tabs), switch off gesture confirmations, haptics, the
  near-cursor echo and any prediction/learning. The user never picks it.
- **Modifiers / terminal layout** is just a custom mode the user navigates to. GridType won't
  try to ship 60 terminal commands like dedicated SSH keyboards; it gives power users the
  tools to build their own.
- **Open:** how the user switches modes. MessagEase's method was not guessed by anyone we
  asked. Try several approaches and test them on people.
  First try, in the app now: tapping the globe cell switches to numbers and back. The cell
  says `123` or `abc`, whichever the tap leads to.
- **Default numbers mode** (`assets/modes/numbers.json`): 1 2 3 on the top row, every symbol
  where it is among the English letters, and `0` on the left two thirds of the space bar.

## Orientation and landscape

- Size and position are stored separately for portrait and landscape.
- **No split keyboard.** Two-handed split typing produced more mistakes.
- Landscape keeps one grid; the extra width becomes a **side panel**. Candidates:
  cursor/selection pad, numpad, word suggestions / prediction. **Open:** which, and whether
  the user chooses.

## Actions

What a cell+gesture produces. Any of:

- **Text** — a letter, a word, a string (up to 255 chars), emoji.
- **Rich characters** — the MessagEase-style charset: `π² 7¾ ½ ° ± …`.
- **Combining marks** — e.g. Hebrew niqqud, applied to the previous letter.
- **Commands** — Tab, delete word, cursor moves, switch mode/language, hide, settings, …
- **Clipboard** — Copy, Cut, **Paste last** (instant) and **Show clipboard** (history
  picker) as separate actions. Clipboard history is not shown in private mode, and clips
  that Android marks as sensitive are masked.
  First placement, to be tried out: on the globe cell, swipe *up* = copy · up-and-return or swipe
  to the *top right* = cut ·
  swipe *down* = paste last · down-and-return = show clipboard · loop = select all.
- **Remove current word** — a supercharged backspace that deletes the whole word around the
  cursor, next to the plain "delete word back".
- **Default backspace cell gestures** (logical directions, see below):
  tap = delete one back · swipe *back* = delete one back · swipe *forward* = delete one
  forward · drag-return *back* = delete word back (Ctrl+Backspace) · drag-return
  *forward* = delete word forward (Ctrl+Delete) · loop = remove the whole current word.
- **Writing direction.** "Back" and "forward" follow the active keyboard language: in an
  LTR language back = left, in an RTL language (Hebrew) back = right, i.e. you always
  swipe toward the text you are deleting. Decided by the keyboard language, not the text
  under the cursor, so it stays predictable in mixed Hebrew/English text. **One rule
  for everything:** all back/forward gestures flip together on a direction change —
  backspace/delete and the space-bar cursor swipes alike (in Hebrew, swiping right on
  the space bar moves the cursor back).
- **Key combos** — real key events with modifiers: Ctrl+C, Ctrl+D, Esc, Alt+x, arrows,
  F-keys, Home/End/PgUp. Terminals and SSH clients need key events, not committed text.

All text passes through the Unicode safety filter (`TextFilter.kt`).
**Open:** RLM/LRM direction marks are currently stripped; Hebrew users may need them.

## Display

- **Primary actions.** Each action has a "primary" checkbox. Default: only single letters
  and digits are primary.
- **Keyboard views:** Full (everything), Primary (declutter), Blind (no labels at all).
  Swiping *up* from any spacebar cell goes to the next view. Only the labels change, never what
  the keys do. Primary also keeps the main icon of each control key. The view is remembered.
  After each switch the spacebar says what changed and how to undo it. The first time, that
  message stays until every label is back; later it fades out over 10 seconds. While labels are
  hidden, a crossed-out eye stays on the spacebar.
- **Spyglass:** hold any spacebar cell, then tap a key to see everything it does, enlarged to
  fill the keyboard. Each of the 8 directions has three lines: drag, drag-return and bolt; the
  middle has tap, long press and loop. Every line starts with the symbol and color that the debug
  mode uses for that gesture, dimmed and followed by a dim "-" when the gesture is free. Nothing is typed meanwhile. Tap again to pick another key; the right end of the spacebar closes it.
- **Labels.** A plain character is shown as itself. Anything longer than 2 graphemes shows a
  short user-editable label (≤3 chars) in a **dashed outline chip**; commands and key
  combos show a **filled chip** with an icon. A chip can never be confused with a real
  letter or emoji.
- **Color by character type** (on the keyboard): tap letters, swipe letters and digits,
  punctuation and symbols, combining marks each get their own color.

## Typing effects (nice-to-have)

Playful feedback, never required for typing:

- **Slash trail on the keyboard:** the finger leaves a short trail along the gesture, like a
  blade swipe. Drawn inside the keyboard itself, so no platform risk.
  - The trail is **render-only and separate from gesture detection**: detection reads raw
    touch points; the trail just draws them. Changing the effect can never change what
    gets typed.
  - Better than a chain of circles: a smoothed path (spline through the touch points)
    drawn as a **tapered ribbon**, thick at the finger and thinning and fading toward the
    tail within ~150 ms, with a soft glow, colored from the theme hue. Every frame, at the
    screen's full refresh rate.
  - On release, a small burst in the gesture's direction confirms which gesture was
    recognised (the color could tell its type: tap, drag, loop…).
- **Letter pop at the cursor (experimental):** the typed character appears next to the text
  cursor with a tiny burst that follows the gesture's direction. Possible because a
  keyboard can learn the cursor's screen position (`CursorAnchorInfo`) and its window can be
  taller than the keys with touches passing through and the app not resized. Keyboard
  windows are trusted, so this is not a "draw over apps" overlay. Not every app reports the
  cursor; there it falls back to nothing. Validate with a throwaway prototype first.
- Both are off in private mode and can be turned off entirely.

## Typo buzz

- Optional, off by default. When a space or punctuation finishes a word that isn't in the
  dictionary, the phone gives two pulses. Nothing is corrected or shown.
- Entirely on the phone: a bundled word list per supported language (English so far), plus
  Android's personal dictionary. No typed text is stored or sent.
- Never in private mode, or in address, code and terminal fields.
- Most typos here are a swipe that registered as a tap or as the next direction. So a stray symbol
  inside a word counts as a typo, and rare words that such a slip produces ("jut" for "but") are
  left out of the dictionary.
- **Later:** judging by context, to catch a real word in the wrong place ("form" for "from"). The
  same slips tell which words are likely to be mixed up.

## Themes

- **Simple** (default): dark or light, plus **one hue per language**. The UI and the
  keyboard derive every color from that hue: the hue itself for tap letters, a warmer
  neighbour for swipe letters and digits, a cooler one for punctuation and symbols, faint
  tints for backgrounds and outlines. Switching language visibly changes the color.
- **Granular**: set symbol, background and outline colors individually.

## Languages

- The globe control cell (left column, 2nd row; `01`) shows a small globe on its right side,
  next to the `123` / `abc` label. A swipe toward it, or a long press anywhere on the cell,
  temporarily replaces the 3×3 with a picker: one row per language (3 languages → 3 rows),
  names spelled out, each row drawn in **that language's own color scheme**. Choose by
  tapping a row, or by holding the globe, sliding onto a row and releasing.
  **Open:** whether to keep both ways (drag-and-return E currently cycles layouts).
- The picker's language order is fixed (set in settings) and identical from every language,
  so the hand learns positions; it never reorders by recent use.
- Adding/removing languages lives in the language settings, not on the keyboard.
- Building a brand-new language is an advanced, separate tool, not part of the everyday
  editor. "Total control is not always good."

## The layout editor

The previous attempt failed because the built UI looked nothing like what was imagined.
**Rule: the editor is designed as a visual mockup and agreed on before it is coded.**

Flow:

1. **Pick a cell** on a picture of the real grid.
2. The cell shows its **gesture map**: every gesture and its current action.
   Hardcoded gestures are greyed out; user overrides are marked as such.
3. **Pick a gesture** and set its action:
   - type it directly (with any keyboard, GridType included),
   - search characters by Unicode name ("superscript two", "qamats"),
   - or pick a command from a list.
4. **Reset** an override back to the language default.

Mockup: https://claude.ai/artifact/GB88osZMeDVEYMH2xJU4QW

Combining marks are displayed on a dotted circle (`◌ָ`) so they are visible.

**Open:** whether outer control cells are partly user-customizable, and within what limits.

## Emoji

The emoji drawer (prefab library) works well. Keep it.
Swipe *up* or to the *top right* (as on MessagEase) from Enter opens it, `ABC` closes it. It also
closes when typing starts in another field.

## Non-goals (for now)

- Split / two-thumb layouts.
- Pixel-for-pixel MessagEase replication.
- A subscription.

## Open questions

- Mode switching gesture/UX.
- Where the default "go to custom mode 1" action lives.
- Globe: whether both long press and drag E stay.
- Landscape side-panel contents.
- Which control cells become customizable.
- Direction marks (RLM/LRM) in the filter.
- Prediction / suggestions: whether, and where.
