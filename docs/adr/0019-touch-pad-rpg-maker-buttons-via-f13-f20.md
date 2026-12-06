# 0019. Touch pad = RPG Maker's 8 buttons, sent as F13–F20 and mapped in compat.rb

- Status: superseded by ADR 0020 (was: accepted, extends ADR 0017)
- Date: 2026-12-06

## Context and Problem Statement

Drekirokr (ADR 0018) does not read RGSS buttons for most things. It has named actions
(OK, CANCEL, MENU, RUN, JUMP, EXTRA, INFO, LT, RT, …), each bound to a **raw** keyboard key and
a **raw** gamepad button (`ConfigConstants::DEFAULT_BUTTONS` / `DEFAULT_JOYBUTTONS`, rebindable
in its config screen), read through `button_state_{t,r,p}`. The M7 pad (Enter / Esc / LShift)
therefore reached only OK and Cancel: Menu, Run, Jump, Info, Extra, LT/RT had no touch button.

The user asked for the pad to expose **RPG Maker's buttons A, B, C, X, Y, Z, L, R** (not
Xbox glyphs or game-specific keys). The game itself states the mapping from its actions to those
buttons in `$KEY_REMAP` (Input Globals): OK→C, CANCEL/RUN/GOFF→B, JUMP→A, INFO→X, EXTRA→Y,
MENU→Z, LT→L, RT→R. The table is otherwise unused, so it is the developer's own intent.

## Decision Drivers

- Touch must not collide with the player's real keyboard / gamepad or with the game's own
  bindings. Two examples: mkxp-z maps physical LShift → RGSS A, but the game binds LShift
  to LT. And pad Y → RGSS X → INFO, but the game binds pad Y to MENU.
- No engine patch; keep the M7 `KeyInjector` (≥ 50 ms hold) and overlay.
- On-screen prompts should name the button the player actually has under the thumb.

## Considered Options

1. Inject the RMXP-default keyboard keys (Z/X/C/A/S/D/Q/W) and rely on the game's raw bindings.
   L/R hit nothing (the game binds LT/RT to Shift). Breaks if the player rebinds keys, and
   prompts would say "D" for the Z button.
2. A virtual SDL gamepad. The game's pad map doesn't match `$KEY_REMAP` (pad A = OK *and*
   RUN, pad X = JUMP *and* EXTRA), and mkxp-z's own pad→RGSS map disagrees again.
3. **A private channel**: the 8 buttons press **F13–F20**, keys no Android keycode, real device
   or game binding produces. `compat.rb` turns them into the RGSS buttons and the game's actions.

## Decision Outcome

Chosen option 3.

- **Native:** `app/jni/runnerinput/` builds `librunnerinput.so` (public SDL2 API only).
  `KeyInjector.nativeScancode(sc, down)` pushes `SDL_KEYDOWN/UP` with that scancode.
  mkxp-z's event thread only reads `keysym.scancode` into its key state. Needed because
  `SDLActivity.onNativeKeyDown` only takes Android keycodes and Android has none that SDL turns
  into F13+. Loaded by `GameActivity.getLibraries()` before `main`.
- **Java:** `KeyInjector` key ids ≥ `0x10000` are SDL scancodes (`KeyInjector.scancode()`).
  `TouchGamepadView`: X Y Z over A B C bottom-right (C = confirm, bottom-right corner); L / R are
  pills in the top corners, above the 4:3 game picture in portrait and in the side bars in
  landscape. Order A B C X Y Z L R = F13…F20 (compat.rb relies on it).
- **compat.rb** (`AndroidCompat::TouchButtons`):
  - `button_state_{t,r,p}(action)` also return true when the action's `$KEY_REMAP` letter is
    triggered / repeated / pressed on the pad (`Input.*ex?(0x7C..0x83)`). This is a module
    prepended to `Object`, so it wraps the game's later top-level `def`s.
  - `Input.press?/trigger?/repeat?/release?` with `Input::A…R` (or `:A`…) also see the pad.
  - While the pad is the last input used, `get_binding_icon(action)` returns `keys/<letter>`
    (the game ships A…Z icons), so prompts show "Z" for Menu, not "D". Calls with
    `forceInput` (the name screen's fixed keyboard/pad legend columns) are left alone.
  - Name entry's on-screen keyboard (`Keyb_Sprite#update_gamepad_read`) reads the pad raw;
    C types, B deletes, Z toggles capitals. Finish / Default are its ↵ / Tab keys.
    Patched when the class is defined, through `AndroidCompat.when_defined` (TracePoint `:end`).
  - Arrows stay arrow keys; Back stays Esc (ADR 0017).

### Consequences

- Good: all eight buttons reach the game's intended actions; player key/pad rebinding is
  unaffected (touch goes through `$KEY_REMAP`, not through bindings); no engine patch.
- Good: generic part (RGSS buttons) works for any RGSS game; only the action/prompt layer is
  Drekirokr-specific and lives in its compat layer.
- Bad: actions without an RMXP letter in `$KEY_REMAP` have no touch button: **PAUSE** (the
  game auto-pauses on focus loss), **PARTY**, **MAP**, PUP/PDOWN, F1 config. The title menu
  has Config, so only the in-game shortcuts are missing.
- Bad: F13–F20 show up in `Input.lastKey`, so the game's key-rebinding screen would record a
  touch press as "F13". That's harmless but odd.

## Verification (2026-12-06, `rpgtest`)

Touch only (`adb shell input tap`): B skips the intro; C on "Press any key" → title menu →
Continue loads the save; dialogue advances with C. Name entry: C types, B ×5 deletes 5 chars,
D-pad to ↵ + C finishes. Map: Z opens the menu, whose prompts read L / R / Y Data / X Help.
R / L slide the character panel, X shows the help overlay, Y opens Data, B backs out, A jumps.
Landscape layout OK. `tools/check-symbols.py` PASS (`librunnerinput.so` included).
Not checked: holding B while walking to run (needs two simultaneous touches; `input` can't).
