# 0017. Touch gamepad: a Java overlay injecting SDL key events; Back = Esc

- Status: accepted
- Date: 2026-12-05

## Context and Problem Statement

M7 (ADR 0009) needs the game to be playable on a bare touchscreen. mkxp-z reads input through
its keybindings (keyboard scancodes + SDL game-controller buttons) and samples key *state*
once per frame. Android's Back key arrives as `SDL_SCANCODE_AC_BACK`, which mkxp-z ignores.

## Decision Drivers

- No engine patch if avoidable (patches are a maintenance cost, ADR 0013).
- Instant taps (`input tap`, quick fingers, gesture-nav Back) must not be lost between frames.
- Real keyboards / gamepads must keep working and not be cluttered by the overlay.

## Considered Options

- Java `View` overlay on SDL's `mLayout`, injecting keys via `SDLActivity.onNativeKeyDown/Up`.
- SDL virtual joystick (`SDL_JoystickAttachVirtual`) driven from native code.
- Draw the pad inside the engine (Ruby/RGSS or a C++ layer in mkxp-z).

## Decision Outcome

Chosen option: **Java overlay + key injection**. `TouchGamepadView` draws an 8-way D-pad and
OK / Cancel / A buttons; it sends Android keycodes (DPAD_*, ENTER, ESCAPE, SHIFT_LEFT) through
`KeyInjector`, so SDL maps them to scancodes and mkxp-z's **default** bindings give
Input::Up/Down/Left/Right, C, B, A. No native code changed.

- `KeyInjector` holds every press for at least **50 ms** (about 3 frames), deferring early releases.
- Multitouch: a pointer owns the control it went down on; D-pad pointers are sticky (angle
  → 8 sectors, diagonals = 2 keys, centre dead zone), button pointers may slide between buttons.
- The overlay takes all touches (RGSS has no touch input). It hides while a physical
  keyboard/gamepad key is used and reappears on the next touch.
- **Back → Escape (Input::B)**: cancel / menu, the usual phone behaviour for RPG Maker
  games. Leaving the game = its own Quit (or Home). Handled in `GameActivity.dispatchKeyEvent`.
- Virtual keys are released on focus loss / pause (no stuck keys).

### Consequences

- Good: zero engine patches; works with any RGSS game that uses the default bindings.
- Good: one injector serves the overlay and Back, so both get the minimum-hold guarantee.
- Bad: games that remap keys in mkxp.json or read raw keys (e.g. `Input.press?(:X)` via
  extended input) may need extra buttons, which is a small change in `TouchGamepadView`.
- Bad: no in-game way to exit except the game's own menu. Revisit if a game has no Quit.
- Layout is fixed (proportional to the short side); no user customisation yet.
  (Superseded: the player can edit the layout and keys, ADR 0022.)

## More Information

Verified at M7 on `rpgtest` with only `adb shell input tap/swipe` + `input keyevent BACK`.
Related: 0007, 0009, 0015.
