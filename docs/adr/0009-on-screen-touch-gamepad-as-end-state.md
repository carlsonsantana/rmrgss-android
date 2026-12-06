# 0009. On-screen touch gamepad as the shipped input method

- Status: accepted
- Date: 2026-12-03

## Context and Problem Statement

RPG Maker XP games are keyboard/gamepad-driven (arrows / Enter / Esc). A standalone game on a
touchscreen phone has no keyboard. During development we can map the emulator's host keyboard,
but the shipped app must be playable by touch alone.

## Decision Drivers

- "Standalone game" must be playable on a bare touchscreen.
- Early milestones should not be blocked on building the overlay.

## Considered Options

- On-screen touch virtual gamepad (D-pad + confirm/cancel/menu).
- Keyboard/physical-gamepad only.
- Hardware keyboard only, ever.

## Decision Outcome

Chosen option: "On-screen touch virtual gamepad" as the end state. For early verification
(M1–M5) we use the emulator-mapped keyboard; the touch overlay is its own milestone (M7),
built via SDL's virtual controller / a touch→key mapping.

### Consequences

- Good: playable on real phones with no peripherals.
- Bad / risk: extra Java/engine-config work; overlay layout/tuning needed.

## More Information

Verified at milestone M7 (playable by touch only). Related: 0007.
