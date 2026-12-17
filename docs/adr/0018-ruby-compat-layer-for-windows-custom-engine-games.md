# 0018. Run the real game unmodified: build-time game sync + Ruby compatibility preload

- Status: compat layer superseded by ADR 0039 (`compat.rb` deleted); the game sync still applies
- Date: 2026-12-05

## Context and Problem Statement

The real game ("Drekirokr — Dusk of the Dragon", in `<repo>/game`) is a Windows release built
on a **customised mkxp-z** (`Game.exe` + `x64-msvcrt-ruby310.dll`), not stock RPG Maker XP. It
boots from external Ruby (`Scripts/entrypoint.rb` → 370 scripts, "XPA" style) and relies on:

- Win32 DLL calls through `Win32API` (kernel32 INI/module name/command line, user32 window
  calls, winhttp for GameJolt, a dead Steam wrapper). Our mkxp-z has no MiniFFI, and even with it
  those DLLs don't exist on Android.
- Windows paths built with `"\\"` under `%APPDATA%` (saves, config, language).
- Engine extensions absent from upstream: `Audio.amb_*` (ambience channel), `rgss_main` in
  RGSS1, `Input.lastKey/lastJoy`, `Input::Controller.axis_*ex?`, Symbol buttons in RGSS1,
  `Graphics.downscaling/focused`, Sprite/Plane `wave_mode/wave_size`, Plane waves + `update`,
  `Tilemap#wrapping`, `Bitmap#draw_line`, Font shadow/outline in RGSS1, `Color/Tone/Rect ==`
  returning false for other types, `SteamLite`.
- Desktop window management (`Graphics.scale=`, `center`) which breaks the Android viewport.

The source of the custom engine is not available to us (yet).

## Decision Drivers

- Keep the game's own files byte-identical (easy updates: drop in a new release).
- Minimal engine patches (ADR 0013); the engine stays upstream mkxp-z.
- Each shim must be faithful where the game's logic depends on it, and may degrade only
  cosmetics.

## Considered Options

- Patch the game's scripts for Android.
- Port the custom engine's C++ changes into our mkxp-z (needs its source).
- A Ruby **compatibility preload** (`mkxp.json` `preloadScript`) + one small engine patch.

## Decision Outcome

Chosen option: **Ruby compatibility preload**, plus engine patch 0003.

- Gradle task **`syncGameAssets`** copies `rpg.gameDir` (default `<repo>/game`; fixture:
  `-Prpg.gameDir=build/sample-game`) minus `*.exe/*.dll/*.so` plus `app/src/main/game-overlay/`
  into `build/generated/gameAssets/game` → APK `assets/game/` (installed by ADR 0016). A game
  shipping its own `mkxp.json` fails the build (merge by hand).
- `game-overlay/mkxp.json`: `preloadScript: ["android/compat.rb"]`, `BGMTrackCount: 2`.
- `game-overlay/android/compat.rb`:
  - pure-Ruby `Win32API`: emulates kernel32 `GetModuleFileName`, `GetCommandLine`,
    `GetPrivateProfileString/Int` (real INI reader), user32 window queries; everything else is
    a logged no-op returning 0 (= failure), so online/Steam/console features switch themselves off.
  - `"\\"` → `"/"` at Ruby's File/FileTest/Dir/IO/load_data/save_data boundary;
    `ENV["APPDATA"] = <filesDir>/appdata` (outside the reinstalled game dir → survives updates).
  - shims for the engine extensions listed above. Faithful: ambience = BGM track 1 (plain BGM
    calls pinned to track 0), lastKey/lastJoy/axis edges, Symbol buttons, rgss_main, `==`, Steam
    stub (unlocks "succeed" so the local award list still works). **Cosmetic, degraded**: extra
    wave modes, Plane waves, downscaling (stored, not drawn).
  - Android window rules: `Graphics.scale=/fullscreen=/center/resize_window` are no-ops.
- **Patch 0003** (`font-shadow-outline-all-rgss-versions`): Font `shadow/outline/out_color`
  (+ defaults) bound in every RGSS version; defaults still follow rgssVer. Rendering already
  supported them.

### Consequences

- Good: the game runs unmodified from title to gameplay, with saves and loads, on stock upstream mkxp-z.
- Good: `compat.rb` is inert for stock games (the fixture still runs with it).
- Bad: visual extras of the custom engine are approximated until its source is ported.
- Bad: the shim list is discovered by running the game; new script paths may hit new gaps
  (the error dialog names the missing method; add it to `compat.rb`).
- Bad: the APK is ~219 MB (Play's base-APK limit is 200 MB → AAB + asset pack for Play).

## More Information

Verified on `rpgtest`: language select → intro → title → New → name entry → map, walking by
touch, menu, quick-save to `files/appdata/Drekirokr/Slots`, cold restart → Continue → load.
Related: 0002, 0013, 0016, 0017.
