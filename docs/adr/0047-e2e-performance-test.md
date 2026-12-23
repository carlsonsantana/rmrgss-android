# 0047. An e2e performance test with loose limits

- Status: accepted (extends 0045, 0046)
- Date: 2026-12-23

## Context and Problem Statement

The e2e suite checks what the app does, not how fast. A build flag, a patch or an mkxp-z pin bump
could make the game slow, or slow to start, and every test would still pass. How can the suite
notice, when the emulator's speed depends on the computer and on how it renders?

## Decision Drivers

- Same as ADR 0045 and 0046: licence-clean, no emulator in the normal build, and every check must
  be able to fail.
- No false alarms on a slower computer or with software rendering (SwiftShader).

## Considered Options

- Fixed, loose limits, with the measured numbers printed and saved.
- A stored baseline, failing on a difference of some percent.
- Timing the real game.

## Decision Outcome

Chosen: loose limits. A baseline is only valid on the machine that measured it. The real game is
supplied by the user, so its scenes aren't known to the tests.

`fixture/scripts/25_performance.rb` draws generated scenes when the test sends the command `perf`,
so the other tests don't pay for them. Each scene warms up for 30 frames, then every frame is timed
in the game, the scene's Ruby code included. `test_performance.py` checks:

| What | Limit | Measured |
|---|---|---|
| first start (extracts the game) | < 10 s | 1.7-2.0 s |
| next start | < 5 s | 1.3 s |
| `map-40fps`: tilemap with autotiles, 30 characters, tone, text, at RGSS1's 40 FPS | ≥ 30 FPS, p95 ≤ 60 ms | 40 FPS, 33 ms |
| `map-unlimited`: the same without the frame limiter | ≥ 25 FPS, p95 ≤ 70 ms | 46 FPS, 31 ms |
| `sprites-unlimited`: 200 turning, zoomed sprites, half additive | ≥ 20 FPS, p95 ≤ 80 ms | 40 FPS, 35 ms |
| `control-slow`: 100 ms of extra work per frame | ≤ 10 FPS, p95 ≥ 100 ms | 7.6 FPS, 140 ms |

p95 is the 95th percentile frame time. The start time runs from just before `am start` to the
game's first script, both on the device's time since boot. `control-slow` is the negative control:
it proves that slow frames are measured as slow, and it would fail every limit above it.

Measured on `rpgtest` (API 30, x86_64) with SwiftShader, three runs. The numbers of each run, with
the GL renderer's name, are printed and saved in `build/e2e/performance.json`.

### Rotation set-up fixed

The full run with this test failed in `test_screens.py`: a landscape class booted in portrait. The
committed suite failed the same way. The launcher is portrait-only, so:

- turned with the launcher in front, the display stays in portrait and `device.rotate` gives up;
- turned with a game in front, the display turns back when the game is stopped for the next class,
  and `user_rotation` is reset to 0, so the next game boots in portrait.

The classes now set `user_rotation` after the app is installed and stopped, with the launcher in
front and in portrait. The display turns when the game starts, and `setUpClass` fails if the
screen doesn't get the expected size.

### Consequences

- Good: a large slowdown fails the suite, and smaller ones can be seen by comparing two runs on
  the same machine.
- Bad: a regression that stays within the limits passes: about 45 % for `map-unlimited`, 50 % for
  `sprites-unlimited`.
- Bad: it says nothing about a phone. The emulator runs x86_64 code and draws on the computer;
  real figures need an ARM device, on which these tests refuse to run (they wipe the app's data).
