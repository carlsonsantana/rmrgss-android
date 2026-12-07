# 0023. Screen rotation: immersive fullscreen and a pad that fits each orientation

- Status: accepted (extends ADR 0017 and 0022)
- Date: 2026-12-07

## Context and Problem Statement

The game already followed the phone's rotation: SDL asks for `FULL_USER` (mkxp-z's window is
resizable), mkxp-z letterboxes the picture to any size, and the pad reads its size again on
every change. But the result was poor. The status and navigation bars stayed visible, which
took space from the picture. In landscape the full-size D-pad and face buttons covered a large
part of the picture, even on tall phones whose black side bars could hold them. The user asked
for rotation that adjusts both the video and the controls.

## Decision Drivers

- Generic (any RPG Maker game), no engine patch.
- On tall phones (≥ 19.5:9) the picture should be fully clear in landscape.
- The ADR 0022 editor must keep the game paused.

## Decision Outcome

- **Immersive fullscreen**: the overlay `mkxp.json` sets `"fullscreen": true`, and
  `org.libsdl.app.ImmersiveSDLActivity` (the parent of `GameActivity`) turns every SDL window
  style request into "fullscreen". SDL leaves fullscreen whenever the window is minimized, which
  on Android means every native pause. The bars would then flash. That changes the surface size,
  and on every surface change SDL resumes the engine, so the editor's pause would undo itself
  (seen as a pause/resume loop). The class has to be in SDL's package because `sendCommand` is
  package-private. With `SHORT_EDGES` (set by SDL) the window also covers the display cutout.
- **Pad safe area**: the controls are laid out and clamped inside the view minus the cutout's
  safe insets, and laid out again when the insets change.
- **Landscape sizing**: a unit is 1/5 of the short side, as before. In landscape it shrinks
  to fit the side bar (`bar / 2.42` units, the width of the face-button group) but never
  below 1/6.5 of the short side. On 20:9 (2400×1080) every control sits in the bars. On 16:9
  the bars (240 px) are too narrow for a usable size, so controls overlap the picture.
- **Over-picture controls are faint**: a control that intersects the game rectangle (4:3,
  centred) is drawn at ~60 % opacity, or fully opaque while pressed.
- **Editor + rotation**: while the editor is open, `GameActivity`'s `SDLSurface.surfaceChanged`
  hides window focus from SDL for that call. The surface still gets its new size, but SDL doesn't
  resume. Done resumes as before.

### Consequences

- Good: in both orientations the picture and the pad use the whole screen. Tall phones play in
  landscape with the picture clear.
- Good: the game stays paused in the editor across rotation and Home.
- Bad: system bars can't be shown at all (swipe from the edge shows them briefly, SDL
  re-hides after 2 s). This is normal for a game.
- Bad: the game rectangle assumes 640×480 (RGSS1 default). A game with another resolution gets
  slightly wrong "over the picture" fading and L/R placement, but no functional change.
- Bad: while the editor is open after a rotation, the frozen frame is stretched to the new
  shape until Done.
- Tap coordinates on the portrait AVD moved down by the 126 px nav bar (see CLAUDE.md).

## Verification (2026-12-07, `rpgtest`)

Sensor rotation (`adb emu sensor set acceleration`): portrait ↔ landscape, no system bars,
the picture is letterboxed correctly, and on 1920×1080 the pad is smaller with the parts over
the picture faint. `wm size 1080x2400`: in landscape all controls are inside the side bars,
and portrait is fine. The editor opens in landscape with one `nativePause()`. Rotating to
portrait while it is open gives no `nativeResume()`, and Done gives one `nativeResume()`.
Home → relaunch resumes with the bars hidden. check-symbols PASS.
