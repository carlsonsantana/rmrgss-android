# 0039. No compat layer of ours: load mkxp-z's own preload scripts

- Status: accepted (supersedes ADR 0018's `compat.rb`, whose game sync still applies; changes ADR 0036's extension list)
- Date: 2026-12-17

## Context and Problem Statement

ADR 0018 added `compat.rb`, a Ruby preload that made Drekirokr run. That game was built on a
**customised mkxp-z**, and most of `compat.rb` shimmed that engine's extensions, which no
stock RPG Maker runtime has: the `Audio.amb_*` ambience channel (plus `BGMTrackCount: 2` in
`mkxp.json`), `Input.lastKey/lastJoy`, `Input::Controller.axis_*ex?`, Symbol buttons and
`rgss_main` in RGSS1, wave extras, `Tilemap#wrapping`, `Bitmap#draw_line`,
`Graphics.downscaling/focused`, `Color/Tone/Rect#==`, `SteamLite`, and no-op
`Graphics.scale=/fullscreen=/center/resize_window`. The rest emulated Windows: a pure-Ruby
`Win32API`, `"\\"` → `"/"` in Ruby's file API, `%APPDATA%` and `%SystemRoot%`. It also restored
Ruby 1.8's `Object#type`. The game in `game/` is now Casia, a stock RPG Maker XP game.

mkxp-z ships its own compatibility preloads in `scripts/preload/`:

| Preload | What it does |
|---|---|
| `ruby_classic_wrap.rb` | Ruby 1.8/1.9.2 behaviour the RGSS runtimes had: `Object#type`, `Object#id`, `Hash#index`, `TRUE/FALSE/NIL`, … |
| `win32_wrap.rb` | Emulates common Win32API calls (key state, cursor, `GetClientRect`, `FindWindowA("RGSS Player")`, …); any other call logs once and returns 0 |
| `kgl2_wrap.rb` | Emulates KGL2, a third-party lighting DLL (`KGL2.klib`), with the engine's `Bitmap#_kgl_*` shaders |
| `mkxp_wrap.rb` | Ancurio's mkxp names (`MKXP.data_directory`, `puts`, `raw_key_states`, `mouse_in_window`) |

As we built it, only `ruby_classic_wrap.rb` and `mkxp_wrap.rb` could load:

- **`win32_wrap.rb` reopens the native `Win32API` class.** That class comes from mkxp-z's MiniFFI,
  which we didn't build. Without it, `alias_method :mkxp_native_call, :call` raises `NameError`.
- **`kgl2_wrap.rb` needs both.** It wraps the same class, and it requires the `objspace`
  extension, which ADR 0036 had removed.

What should the Android build add to a game, and who should maintain it?

## Decision Drivers

- Prefer what upstream mkxp-z ships, and follows its pin, over shims we maintain ourselves.
- Official RPG Maker XP / VX / VX Ace features must work. Other engines' extensions are out of scope.
- `Win32API` is a class in RGSS1, RGSS2 and RGSS3. A script that only *creates* a `Win32API`
  object must not stop the game.

## Considered Options

- Keep `compat.rb` with every shim.
- Trim `compat.rb` to official features (Win32API emulation, Windows paths, `Object#type`).
- **Delete `compat.rb`, load every mkxp-z preload, and build what they need.**

## Decision Outcome

Chosen option: **delete `compat.rb`, load every mkxp-z preload, and build what they need.**

- **Game assets:** `app/src/main/game-overlay/android/compat.rb` is deleted. Gradle's
  `syncGameAssets` (already a dependency of `preBuild`) copies `app/jni/mkxp-z/scripts/preload/*.rb`
  from the pinned submodule into `<game>/android/`.
- **`mkxp.json`:** loads `ruby_classic_wrap.rb`, `win32_wrap.rb`, `kgl2_wrap.rb`, `mkxp_wrap.rb`,
  in that order (`kgl2_wrap.rb` wraps the `Win32API` that `win32_wrap.rb` set up). `BGMTrackCount: 2`
  is removed.
- **MiniFFI is built** (`mkxp-z.mk`: `-DMKXPZ_MINIFFI` + `binding/miniffi-binding.cpp`, `miniffi.cpp`),
  as upstream does by default (`use_miniffi`). It's plain C outside 32-bit Windows, no libffi.
  On Android it can only `dlopen` `.so` files: a Windows DLL name fails in `SDL_LoadObject`,
  `win32_wrap.rb` rescues that, and the call returns 0.
- **The `objspace` extension is built again** (removed from `--with-out-ext` in `app/jni/Makefile`),
  statically like the other kept exts. Its `.rb` half isn't shipped (ADR 0012), and
  `require 'objspace'` loads the C extension.

Nothing else of ours is added. Why the other parts of `compat.rb` aren't needed:

- **No default script of XP, VX or VX Ace calls `Win32API`.** This was checked for XP in Casia's
  89 stock scripts; VX and VX Ace are from their default scripts. Only community scripts use it.
- **Windows paths:** mkxp-z already maps `\` → `/` (and ignores case) for every file it reads
  itself: `load_data`, `Bitmap`, `Audio`, and `Scripts=` in Game.ini. The stock scripts save with
  bare names (`File.open("Save1.rxdata", "wb")`). So the wrapping of Ruby's file API, `%APPDATA%`
  and `%SystemRoot%` only served community scripts.

Engine patch 0003 (Font shadow/outline in RGSS1) is not part of this decision.

### Consequences

- Good: we maintain no Ruby shims, and the preloads follow the mkxp-z pin.
- Good: games that create or call `Win32API` load, and the common user32 calls behave. Games using
  KGL2 lighting or the mkxp `MKXP.*` names work.
- Bad: when a pin bump adds a preload, Gradle ships it, but `mkxp.json` must list it by hand (and
  it must work on Android).
- Bad: `ruby_classic_wrap.rb` also adds `Object#type` in VX Ace, although Ruby 1.9.2 had removed it.
  A working VX Ace game never calls it.
- Bad: `objspace` is a profiling extension no RGSS runtime had (`libmain.so` +37 KB on x86_64).
- Bad: a `.so` shipped inside a game can be called through `Win32API`/`MiniFFI`. The game is
  trusted, since it's baked into the APK.
- Note: `win32_wrap.rb` raises `NameError` for a library name with a dot other than `.dll`
  (`"libc.so"` → constant `Libc.so`). Windows games name DLLs without an extension or with `.dll`.
- Bad: games built for a custom mkxp-z (Drekirokr) no longer run. Their shims are in git history.
- Bad: community scripts that use `\` paths in Ruby's file API, `%APPDATA%` or `%SystemRoot%` fail.
  That includes **Casia**: its "Auto font install" script does `ENV['SystemRoot'] + '\Fonts\\'`
  when it loads → `NoMethodError` (`+` for nil) before the title.

## More Information

Verified on `rpgtest` (x86_64, GLES 3.0 SwiftShader) with temporary preload probes loaded after
the four, and check-symbols PASS ×4 (`Init_objspace` is in `libruby-android.a` for every ABI):

- **Win32API:** `Win32API` is `MiniFFI` and `mkxp_native_call` is defined. `FindWindowA("RGSS Player")`
  = 42, `GetClientRect(42)` = `[0, 0, 640, 480]`, `GetKeyState(VK_RETURN)` = 0, and
  `gdi32!AddFontResource` = 0.
- **KGL2:**
  - `KglVersion` = 200; `KglLoad` = 1, then 102.
  - `KglClear`, `KglInvert`, `KglClone` and `KglCompressAlpha` (colour × alpha, alpha 0) give the
    expected pixels.
  - `KglLightShader` = framebuffer − opacity × light. Tested with light blending on and off, with
    clipping at a negative offset, and with error codes 111 (out of bounds) and 103 (unbound).
  - `KglShadowShaderH/V/W` cast shadows; error codes 111 (y = h/2) and 105 (unbound).
  - With soft shadows on, `KglShadowShaderH(22, 40, 16)` on a 50x50 white bitmap matches the
    example in `kgl2_wrap.rb`'s comment for all 50 rows.
  - With soft shadows off, the 3-pixel soft edge stays unchanged instead of turning transparent as
    that comment says. mkxp-z's GPU shader and its CPU path for large bitmaps both do this, so it's
    upstream behaviour, the same on desktop.
- **mkxp:** `MKXP.data_directory` = `<filesDir>/`, `MKXP.mouse_in_window` = false,
  `MKXP.raw_key_states.getbyte(40)` = 0. `ObjectSpace.memsize_of` works.

Related: 0012 (Ruby build), 0018 (game sync + former compat layer), 0036 (Ruby extensions).
