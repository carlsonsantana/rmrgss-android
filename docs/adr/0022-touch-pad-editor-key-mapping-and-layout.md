# 0022. Touch pad editor: user key mapping and layout (gear button)

- Status: accepted (extends ADR 0017 and 0020)
- Date: 2026-12-07

## Context and Problem Statement

The touch pad (ADR 0017) had a fixed layout, and its RPG Maker buttons pressed fixed keys
(ADR 0020: VX Ace defaults). That is wrong for some games. On XP games touch C acts as A, and
in Drekirokr touch C can't confirm menus. Some players also want buttons elsewhere or fewer of
them. The user asked for an on-screen button that lets the player change each RPG Maker
button's key and edit the layout: move, remove and add controls. The settings button itself
can't be removed, and a control can't be added twice.

## Decision Drivers

- Generic: no per-game code, and the ADR 0020 defaults stay the defaults.
- Must be usable by touch alone (the pad exists because there may be no keyboard).
- The game must not react while the player edits (e.g. a battle running on).

## Decision Outcome

A **gear button** (`GamepadControl.SETTINGS`) is part of the pad. Releasing a touch on it opens
the **editor** (`GamepadEditor`):

- The pad switches to edit mode: dimmed, dashed box around each control, each RPG Maker button
  shows the key it presses (yellow). No keys are sent.
- **Drag** a control to move it (clamped on screen). **Tap** a control: for a button,
  "Change key…" (list: Enter, Space, Esc, Shift/Ctrl/Alt L/R, Tab, Backspace, PgUp/PgDn,
  A–Z, 0–9, F3–F11, plus "Default") or "Remove"; for the D-pad, "Remove"; for the gear, a
  note that it can't be removed.
- Panel in the middle: **Add** lists only controls *not* on screen (each control exists
  once, so it can't be added twice), **Reset** (default layout = every control back at its
  default place; or default keys), **Done**. **Back = Done.**
- **The game is paused** while the editor is open: `SDLActivity.mNextNativeState = PAUSED;
  handleNativeState()`, the same SDL pause as Home. Editor dialogs take window focus, and
  `GameActivity.onWindowFocusChanged` ignores focus-gained while editing so a dialog closing
  doesn't resume the game. Done calls SDL's own `onWindowFocusChanged(true)` path, which
  resumes. Keys are swallowed while editing.
- Storage: SharedPreferences `touch_pad` (`GamepadConfig`): `key<i>` per button, `hide<i>`
  per removed control, and `<port|land><i>x/y` for positions as **fractions of the view size,
  per orientation**. A control never moved in an orientation keeps its computed default place,
  so portrait edits don't break landscape and vice versa.
- F1, F2 and F12 are not offered: mkxp-z reserves them (key config, FPS, reset).
- The D-pad always sends arrow keys. Only the 8 RPG Maker buttons are remappable.

### Consequences

- Good: a player can fix XP games themselves. Verified: in Drekirokr, C → Enter makes touch C
  pass the title menu and advance dialogue, which ADR 0020 left impossible.
- Good: no native change and no new dependency; the settings survive updates (app data).
- Bad: one key per button (no combos). Two buttons may share a key (allowed).
- Bad: the centre panel can cover a control dragged under it. Drag it from its visible part.
- Bad: no resize yet; sizes stay proportional to the short screen side.
- Settings are per install, not per game; this APK is a single game anyway (ADR 0002).

## Verification (2026-12-07, `rpgtest`)

By `adb shell input tap/swipe` only: gear → editor, logcat `nativePause()`; drag A to the
centre; C → Enter; remove Z; Add lists only Z → added back; Add again → "every button is
already on screen"; tap gear → "can't be removed"; no `nativeResume()` while dialogs
opened/closed; Done → `nativeResume()`. Cold restart: layout and key kept. Title → menu →
Continue → loaded save → dialogue by touch C (Enter). Landscape: gear under L, A at its
landscape default (per-orientation positions). Reset layout + keys in landscape → portrait
back to defaults, C = Z. Back closes the editor. check-symbols PASS.
