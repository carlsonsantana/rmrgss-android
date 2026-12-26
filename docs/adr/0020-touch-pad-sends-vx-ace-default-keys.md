# 0020. Touch pad buttons press RPG Maker VX Ace's default keys

- Status: accepted (supersedes ADR 0019; extends ADR 0017). The keys are now the *defaults*;
  the player can remap each button (ADR 0022).
- Date: 2026-12-06 (updated 2026-12-25: C presses Enter, see below)

## Update (2026-12-25): C presses Enter

The user now wants defaults that work in every XP, VX and VX Ace game, without setting up the
controls each time. Touch C presses **Enter** instead of Z, which is button A on XP. The rest of the
table stays:

| Button | A | B | C | X | Y | Z | L | R |
|---|---|---|---|---|---|---|---|---|
| Key | LShift | X | Enter | A | S | D | Q | W |

- All eight are in mkxp-z's bindings common to every RGSS version (`defaultKbBindings` in
  `keybindings.cpp`), so each touch button is the RGSS button of its name. This removes the XP
  limitation described below.
- Space is also C everywhere, but games that read the keyboard themselves may use it for something
  else, while Enter usually confirms.
- A key the player chose in the editor (ADR 0022) is kept. Games that read the keyboard themselves may
  still need the editor, and one that reads the Z key no longer gets it from touch C.

The text below is the original decision.

## Context and Problem Statement

ADR 0019 made the touch pad's A B C X Y Z L R press F13–F20 through a native helper
(`librunnerinput.so`). A Drekirokr-specific layer in `compat.rb` then mapped those keys to the
game's actions. That made this one game fully playable by touch, but it was game-specific. The
user's goal is broader: make **any** RPG Maker game easier to play on Android. Drekirokr is only
a test case. They asked for each button to press a fixed keyboard key, the RPG Maker
VX Ace defaults, and not to follow this game's own bindings for now.

## Decision Outcome

Each touch button presses the VX Ace default key for its letter, as a normal Android key event
through `KeyInjector` (ADR 0017):

| Button | A | B | C | X | Y | Z | L | R |
|---|---|---|---|---|---|---|---|---|
| Key | LShift | X | Z | A | S | D | Q | W |

- The user chose this table **exactly, for every RGSS version**. Asked about XP, they declined
  sending the C key there instead.
- `librunnerinput.so` and `KeyInjector.scancode()` are removed. Android has keycodes for all of
  these keys, so no native code is needed.
- `compat.rb` drops the ADR 0019 touch layer (`TouchButtons`, the `button_state_*` /
  `get_binding_icon` overrides, the `Keyb_Sprite` patch, `when_defined`). It is back to its
  pre-0019 content.
- Layout is unchanged: X Y Z over A B C bottom-right, L / R pills in the top corners.

### Consequences

- Good: generic. There is no game-specific input code, and a VX / VX Ace game gets every button
  as labelled.
- Good: one native library less, and a physical keyboard and the touch pad behave the same.
- Bad, on RGSS1 (XP) games: mkxp-z uses XP's layout there, where **Z = button A** and
  C / Space / Enter = button C. So touch **C acts as A**, and no touch button gives RGSS C.
  The touch A button is also A (LShift).
- Bad, on Drekirokr (XP, own raw bindings): touch C = its JUMP key, so OK is unreachable by
  touch (title menu can't be confirmed). Touch A (LShift) = LT, and L / R (Q / W) are unbound.
  B, X, Y, Z (X, A, S, D) do match its Cancel, Info, Extra and Menu.
- Follow-up (user, "later"): make keyboard play feel the same as the pad, e.g. one
  layout across RGSS versions.

## Verification (2026-12-06, `rpgtest`)

A debug `compat.rb` logged the Windows VK and RGSS button seen per tap:
A → LShift (VK 10/A0) = A · B → X = B · **C → Z = A** · X → A = X · Y → S = Y · Z → D = Z ·
L → Q = L · R → W = R. In Drekirokr, touch C passes "Press any key" but doesn't select
Continue in the title menu. `tools/check-symbols.py` PASS, no `librunnerinput.so` in the APK.
