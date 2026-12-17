# PROGRESS — read this first when resuming

> ✅ **M0–M4 COMPLETE (2026-12-04).** ✅ **M5–M7 COMPLETE (2026-12-05).** M8 in progress: the real game runs (title → gameplay → save/load).

Live status of the milestone ladder (see `CLAUDE.md` for the full ladder, `docs/adr/` for
why each decision was made).

## Current milestone: **M8 — real game + arm64-v8a** (IN PROGRESS)
The game: **Drekirokr — Dusk of the Dragon** in `<repo>/game` (user-supplied, not modified). A
Windows release built on a **custom mkxp-z** (XPA-style RGSS1, 370 external scripts).
ADR 0018 explains how it runs on upstream mkxp-z.

### Done (2026-12-05)
- Build bakes the game: Gradle `syncGameAssets` = `game/` − exe/dll/so + `app/src/main/game-overlay/`
  → `assets/game/` (APK ~219 MB; first-launch extraction **2.9 s** for 196 MB). Fixture:
  `-Prpg.gameDir=build/sample-game`. The old `app/src/main/assets/game/` is gone.
- `game-overlay/android/compat.rb` (preloadScript): Win32API emulation, `\` paths + APPDATA →
  `files/appdata`, custom-engine shims (ambience channel, lastKey/lastJoy, axis_*ex?, Symbol
  buttons, rgss_main, Plane waves, SteamLite, …), Android window rules.
- Engine **patch 0003**: Font shadow/outline/out_color in RGSS1.
- **Verified on `rpgtest`** (touch + `tools/keypress.sh`): language select → intro → battle demo
  → title (cursor by touch) → New → name entry → first map; walk by D-pad; menu (key D); save to
  `files/appdata/Drekirokr/Slots/Quickslot.rxdata`; cold restart → Continue → load OK.
  check-symbols PASS.

### Done (2026-12-07, evening): all four ABIs — x86_64, arm64-v8a, x86, armeabi-v7a (ADR 0024)
- `make -C app/jni all-abis` pre-builds deps for all four (new x86 / armeabi-v7a cases in the
  Makefile). Gradle packs all four by default; `-Prpg.abis=x86_64` for fast dev builds.
  `check-symbols.py` checks every ABI in the APK (ELF32 for 32-bit). APK ~338 MB (was ~250).
- Fix: `$SRCDIR` now set via `SDLActivity.nativeSetenv` (was `Os.setenv`), so it reaches the
  engine under ARM translation (separate guest libc environment).
- Verified on `rpgtest`: check-symbols PASS ×4. x86_64 boots the game; **x86 (32-bit, native)**:
  title → Continue → save loads → map + dialogue. ARM runs only through the emulator's
  `libndk_translation`: armeabi-v7a boots and draws the welcome screen, then crashes at random
  (translator); arm64 boots the engine, then the translator hits unimplemented `fcvtzs`.
  **ARM still needs a real device test.** → done 2026-12-10, see below.

### Done (2026-12-10): second game — Casia (stock RPG Maker XP, RGSS 1.04)
- User replaced `game/` with **Casia** (stock XP scripts + community scripts, 103 MIDI files)
  to test MIDI. Two generic fixes in `compat.rb`:
  - `ENV["SystemRoot"]`/`WINDIR` → `files/windows`, its `Fonts` → symlink to the game's `Fonts/`.
    Wachunga's "Auto font install" crashed on `nil + '\Fonts\\'` before the title.
  - `Object#type` (Ruby 1.8 alias of `#class`) restored when `RGSS_VERSION` is undefined (XP/VX).
    The caterpillar script's `nil.type` crashed on the first step/menu.
- Verified on `rpgtest`, touch only: title → New Game → intro choice → dialogue → walk →
  menu (B) → save screen (opened by probe, like a save-point event) → `files/game/Save1.rxdata`
  → cold restart → Continue → loads at the saved tile. On this XP game touch **C confirms** menus.
  **MIDI:** probe teleport to the Beach (map 22) → autoplay `020-Field03.mid`, `Audio.bgm_pos`
  advances in real time, no FluidSynth errors. MIDI first appears at the Pub (map 8) / Beach;
  early scenes use MP3/OGG. check-symbols PASS ×4.
- Docs (`CLAUDE.md`, ADR 0020 notes) still describe Drekirokr as THE game.
- **Real phone (Galaxy A32):** Casia's MIDI game-over ME (`006-Defeat02.mid`) plays — FluidSynth +
  GeneralUser GS confirmed by ear.

### Done (2026-12-16): native sources fetched by a recursive clone (ADR 0037)
- Setup is now `git clone --recurse-submodules --shallow-submodules` (existing checkouts:
  `git submodule update --init --recursive --depth 1`). `app/jni/get_deps.sh` only applies
  `patches/`.
- Cost: ~630 MB of unused nested submodules (SDL_image's image libs, FluidSynth test data).
- Verified: fresh recursive clone → all pins checked out → `get_deps.sh` applies all 5 patches.

### Done (2026-12-17): Ruby's pure-Ruby standard library shipped (ADR 0040)
- `syncGameAssets` copies `app/jni/build-<first rpg.abis>/lib/ruby/3.1.0/**/*.rb` into
  `<game>/android/ruby/` (1.5 MB, 0.47 MB compressed, 203 files; once for all ABIs), minus dev tools
  (rubygems, bundler, rdoc, irb, reline), networking (net, drb, resolv, socket, ipaddr) and the front
  files of exts in `--with-out-ext` (openssl, ripper, coverage, syslog, io/console).
- `mkxp.json`: `"rubyLoadpath": [".", "android/ruby"]` (`.` = the game folder, mkxp-z's old default).
- Verified on `rpgtest` (x86_64) with a probe preload: `set`, `json`, `base64`, `bigdecimal`, `digest`,
  `psych`/`yaml`, `date`, `csv`, `erb`, `securerandom`, `fileutils`, … load and work; `matrix`
  (bundled gem), `socket`, `openssl` → `LoadError` as intended. The game (now **Tina of the Stars**)
  reaches its title. check-symbols PASS (x86_64; native code unchanged).

### Done (2026-12-17): compat.rb deleted, every mkxp-z preload loaded (ADR 0039)
- `game-overlay/android/compat.rb` deleted (Win32API emulation, `\` paths, APPDATA/SystemRoot,
  Drekirokr custom-engine shims); `mkxp.json`: `BGMTrackCount: 2` removed.
- `syncGameAssets` copies `jni/mkxp-z/scripts/preload/*.rb` into `<game>/android/`; `mkxp.json` loads
  `ruby_classic_wrap.rb`, `win32_wrap.rb`, `kgl2_wrap.rb`, `mkxp_wrap.rb`.
- `mkxp-z.mk`: MiniFFI built (`-DMKXPZ_MINIFFI` + `miniffi-binding.cpp`, `miniffi.cpp`; plain C, no libffi).
  Makefile: `objspace` ext built again. Existing checkouts: delete `app/jni/build-*/lib/libruby-android.a`,
  then `make -C app/jni all-abis`.
- All four ABIs rebuilt, check-symbols PASS. On `rpgtest`, probes: Win32API = MiniFFI with
  win32_wrap's emulation (`FindWindowA` = 42, `GetClientRect` 640x480, unknown DLLs → 0); every KGL2
  function as documented (soft shadow = the script's 50x50 example; hard shadows keep the soft edge,
  same as upstream); `MKXP.*` names work.
- Drekirokr no longer runs. **Casia stops before the title**: "Auto font install" line 62,
  `ENV['SystemRoot'] + …` on nil (error dialog screenshot taken). Not fixed.

### Done (2026-12-16): patches applied by the Makefile (ADR 0038)
- `app/jni/get_deps.sh` removed. `make -C app/jni` (target `patch`, run first by `all`/`all-abis`)
  applies `patches/<dep>/*.patch`. It's silent if they're already applied and stops if one doesn't apply.
  `libopenal.a` rebuilds when its patches change.
- After a pull that adds an mkxp-z patch: `make -C app/jni patch` (or a full make) before Gradle.
  No build change (same sources, same commits).

### Done (2026-12-16): Ruby without developer/terminal extensions (ADR 0036)
- `cgi/escape`, `coverage`, `io/console`, `objspace`, `pty`, `racc/cparse`, `ripper`, `syslog`
  added to `--with-out-ext`: no RGSS runtime has them, Casia's only `require` is its own
  `fileutils.rb`. `libmain.so` 216–320 KB smaller per ABI (1.06 MB over four; `ripper` ~205 KB).
- All four ABIs rebuilt, check-symbols PASS. On `rpgtest` a probe got `LoadError` for each, kept
  exts (zlib, etc, stringio, …) and core `ObjectSpace` work; Casia boots to its title.

### Done (2026-12-15): libmain.so exports only SDL_main (ADR 0034)
- Version script `app/jni/libmain.map` (passed in `mkxp-z.mk`): ~5,430 exported symbols (libc++,
  pixman, PhysFS, Vorbis, mkxp-z classes, ...) → 1. `--gc-sections` now drops the unreferenced
  code: stripped `libmain.so` is 13–15% smaller (x86_64 5699 → 4878 KB, ~2.9 MB over four ABIs).
- All four ABIs rebuilt, check-symbols PASS. On `rpgtest`, SDL finds `SDL_main` and Casia boots
  to its title.


### Done (2026-12-15): one native library (ADR 0035)
- SDL2 (+image/ttf/sound), OpenAL and Ruby are now static in `libmain.so`, the APK's only `.so`.
  `getLibraries()` = `{ "main" }`, `APP_MODULES := main`, `libmain.map` also exports
  `JNI_OnLoad` + `Java_org_libsdl_app_*`. Ruby: `--disable-shared`, the Makefile assembles
  `libruby-android.a` (interpreter + static exts + encodings). OpenAL: `LIBTYPE=STATIC` + new
  `patches/openal/0001-*` (SDK CMake 3.22 < 3.26); `get_deps.sh` now patches any `patches/<dep>/`.
- Native code ~11% smaller (68.7 → 61.3 MB over four ABIs; debug APK 288.6 → 273.8 MB).
- Existing checkouts: run `app/jni/get_deps.sh` (OpenAL patch), then `make -C app/jni all-abis`
  rebuilds OpenAL and Ruby (new target names). Old `libruby.so*`/`libopenal.so` left in
  `build-<abi>/lib` are unused.
- check-symbols PASS ×4. On `rpgtest` (x86_64) Casia boots → title → New Game → intro choice.
- LTO not enabled. Possible later for release only (ADR 0035, "Possible next step").
### Done (2026-12-15): FreeType with only the .ttf/.otf modules (ADR 0033)
- `app/jni/SDL2_ttf.mk` + `freetype.mk` replace SDL_ttf's `Android.mk`. Kept: truetype, sfnt,
  cff (+ psaux/pshinter/psnames), autofit, smooth, raster and gzip. Registered modules:
  `generated/freetype/ftmodule.h`. Stripped `libSDL2_ttf.so` is ~6% smaller (x86_64 2173 → 2034 KB).
- All four ABIs rebuilt, check-symbols PASS. On `rpgtest`, Casia's title text renders. A probe
  drew a CFF `.otf` font, the game's `.ttf` fonts and a `solidFonts` (monochrome) font.

### Done (2026-12-15): SDL_image with only PNG, JPG, BMP and GIF loaders (ADR 0032)
- `app/jni/SDL2_image.mk` replaces the submodule's `Android.mk`. TGA, LBM, PCX, PNM, SVG, XCF,
  XPM, XV, QOI and ICO/CUR are stubs now. GIF stays because `IMG_isGIF` routes GIFs to mkxp-z's
  libnsgif. PNG/JPG saving (`Bitmap#to_file`) is still on. Stripped `libSDL2_image.so` is ~45%
  smaller (x86_64 213 → 120 KB).
- All four ABIs rebuilt, check-symbols PASS. On `rpgtest`, Casia shows its title. A probe
  loaded BMP/GIF/PNG/JPG (TGA fails as expected) and saved valid PNG/JPG files.

### Done (2026-12-15): PhysicsFS with only folder and ZIP archives (ADR 0031)
- 7Z, WAD, QPAK, ISO9660 and VDF turned off in `physfs.mk`. RPG Maker's encrypted archives use
  mkxp-z's own readers, and ZIP stays for RTPs, patches and `System.mount`. Stripped `libmain.so`
  is 31–58 KB smaller per ABI.
- All four ABIs rebuilt, check-symbols PASS. On `rpgtest`, Casia boots to its title, and a probe
  mounted a zip with `System.mount` and read it with `load_data`.

### Done (2026-12-15): OpenAL without embedded HRTF data (ADR 0030)
- `-DALSOFT_EMBED_HRTF_DATA=OFF`: mkxp-z always creates its context with HRTF off, and RGSS has no
  positional audio. `libopenal.so` is ~160 KB smaller per ABI (x86_64 stripped 1722 → 1557 KB),
  so the APK is ~640 KB smaller.
- All four ABIs rebuilt, check-symbols PASS. On `rpgtest` the game plays audio (`ALC_HRTF_SOFT = 0`,
  stereo rendering, active output track).

### Done (2026-12-15): SDL_sound with only WAV, MP3 and Vorbis decoders (ADR 0029)
- `app/jni/SDL2_sound.mk` replaces the submodule's `Android.mk`. FLAC, ModPlug, Shorten, AIFF,
  AU, VOC, RAW and CoreAudio are no longer built, and Timidity MIDI stays off. OGG/MIDI BGM go
  to libvorbis/FluidSynth, but SEs (OGG too) decode through SDL_sound.
  `libSDL2_sound.so` x86_64 (stripped): 418 → 119 KB.
- All four ABIs build, check-symbols PASS. On `rpgtest`, a probe played WAV/MP3/OGG SEs, a WAV BGS and
  an MP3 BGM (`bgm_pos` advancing), with no decode errors.

### Done (2026-12-15): Ruby built without the socket extension (ADR 0028)
- `socket` added to Ruby's `--with-out-ext`, next to `openssl`; no RGSS runtime has sockets and
  the app has no `INTERNET` permission. Rebuilt `libruby.so` for **all four ABIs** (x86_64
  14.5 → 14.2 MB); no `Init_socket`/`rsock_*` symbols left.
- check-symbols PASS. On `rpgtest`, a probe got `LoadError` for `require 'socket'`, and Casia
  boots to its title.

### Done (2026-12-15): mkxp-z without HTTPLite, OpenSSL removed (ADR 0027)
- Patch 0004 drops the `HTTPLite` Ruby module (moves `json2rb`/`rb2json`, which `CFG` uses, into
  `binding-mri.cpp`). `mkxp-z.mk` skips `http-binding.cpp` + `src/net/`, no `-DMKXPZ_SSL`.
- OpenSSL is gone: submodule, Makefile target, `prebuilt.mk` modules, README credit.
- Verified: all four ABIs build, check-symbols PASS, no SSL/httplib symbols in `libmain.so`.
  On `rpgtest`, Casia boots to its title screen. A probe confirmed `HTTPLite` is undefined and `CFG[]`, `CFG[]=` and `to_hash` work.

### Done (2026-12-15): Ruby built without the openssl extension (ADR 0026)
- `openssl` added to Ruby's `--with-out-ext`; no RGSS runtime has OpenSSL. The OpenSSL library
  stayed for mkxp-z's `HTTPLite` (removed later, ADR 0027). `libruby.so` x86_64 22.9 → 14.5 MB.
- Rebuilt for **x86_64 only**: run `make -C app/jni ABI=<abi> ruby` after deleting
  `app/jni/build-<abi>/lib/libruby.so*` for arm64-v8a, x86, armeabi-v7a (target only depends
  on `configure`, so it won't rebuild by itself).
- check-symbols PASS; Casia boots to its title on `rpgtest`.

### Done (2026-12-14): native sources are git submodules (ADR 0025)
- 19 submodules under `app/jni/` (`.gitmodules`: shallow, `ignore = dirty`, release named in a
  comment), pinned at the commits the old tags/branches/tarballs pointed to. New: `gnulib`
  (stable-202501), used to bootstrap libiconv from git. `get_deps.sh` = init at depth 1 + only
  the nested submodules we build (gcem, freetype, harfbuzz) + mkxp-z patches. (Now `--recursive`: ADR 0037.)
- `host-tools.sh` also builds gperf 3.2 and Autoconf 2.72 + automake 1.17 (`host-tools/autotools`,
  libiconv only). The Makefile generates libiconv's `configure` (rule `libiconv/libcharset/configure`).
- Gradle ships only the `.sf2` and the license from the SoundFont repo.
- **Clean build verified:** fetched sources, host-tools and all build outputs moved aside
  and rebuilt. 8 of 10 pre-built libs per ABI are byte-identical (libiconv too);
  libcrypto differs only by build date, libruby only in debug info. APK: same entries and native
  lib sizes. check-symbols PASS ×4. `rpgtest`: fresh install → title → New Game → first map.

### Done (2026-12-13): sample-game fixture removed
- `tools/sample-game/` + `tools/make-sample-game.rb` (ADR 0014) removed (user's call): unused since
  M8, no build step needs it; the real game covers what it tested. `-Prpg.gameDir` stays.

### Done (2026-12-12): M3 smoke test removed
- Last run of `app/jni/smoke/deps_check.c` (x86_64, sources unchanged, built outside the tree):
  **14/14 pass**. Then removed (user's call): the game + `check-symbols.py` cover it; a new,
  targeted check gets written if a dependency breaks. Old one in git history (ADR 0013 note).

### Done (2026-12-10): runs on a real ARM phone
- User tested on a **Samsung Galaxy A32** (arm64 SoC; installs the arm64-v8a libs from the
  four-ABI APK): **the game runs.** armeabi-v7a → done 2026-12-12, see below.

### Done (2026-12-12): armeabi-v7a runs on a real phone
- User tested on a **Samsung SM-G531H** (32-bit ARM): **the game runs.** Some text and some
  tiles don't draw — a limit of that phone's old GPU, accepted as is (user: status done).
  All four ABIs have now run on real or emulated hardware.

### Done (2026-12-07, later): rotation polish — immersive fullscreen + adaptive pad (ADR 0023)
- Rotation already worked (SDL `FULL_USER`). Now: **no system bars** (overlay `mkxp.json`
  `fullscreen: true` + `org.libsdl.app.ImmersiveSDLActivity` forcing every SDL window style to
  fullscreen), pad laid out in the **cutout-safe area**, in **landscape the pad shrinks into the
  black side bars** (fully clear picture on 20:9; on 16:9 it overlaps and draws faint ~60 %).
- Fixed: the editor's pause was undone by surface changes (bars flashing on pause, or a rotation):
  `surfaceChanged` now hides focus from SDL while the editor is open.
- Verified on `rpgtest` (sensor rotation, `wm size 1080x2400`, editor + rotate, Home/resume).
  check-symbols PASS. Portrait tap coords moved +126 px (CLAUDE.md updated).

### Done (2026-12-07): touch pad editor — key mapping + layout (ADR 0022)
- New **gear button** (portrait: between L and R at (540,423); landscape: under L). It opens an
  editor that **pauses the game** (SDL native pause): drag to move a control, tap it to change
  its key (buttons) or remove it; panel Add (only controls not on screen) / Reset / Done;
  Back = Done. The gear can't be removed. Saved in SharedPreferences `touch_pad`, positions per
  orientation. New classes `GamepadConfig`, `GamepadEditor`; `TouchGamepadView` reworked.
- Verified on `rpgtest` (touch only): every editor action, pause/resume in logcat, cold restart
  keeps the layout, landscape, reset. **With C → Enter, Drekirokr's title menu and dialogue work
  by touch.** check-symbols PASS.

### Done (2026-12-06, evening): MIDI music via FluidSynth (ADR 0021)
- FluidSynth 2.5.7 (upstream mkxp-z's pin) built static by `make -C app/jni fluidsynth`
  (all drivers off, `osal=embedded`), linked into `libmain.so` with `-DSHARED_FLUID`.
  SoundFont **GeneralUser GS v2.0.3** (32 MB) fetched by `get_deps.sh` → `app/jni/soundfont/`,
  shipped as `<game>/android/GeneralUser-GS.sf2`; overlay `mkxp.json` sets `midiSoundFont`.
- Verified on `rpgtest`: throwaway preload plays `Alphabetta.mid` → `Audio.bgm_pos` advances in
  real time, no FluidSynth errors; A/B with a missing `.sf2` logs "Failed to load SoundFont" +
  "No preset found" and RSS 169 vs 228 MB → SoundFont is loaded. Real game boots normally.
  check-symbols PASS. APK ~250 MB, extraction ~3.5–4.3 s.
- ~~Not verified by ear~~ → **heard on a real phone** (Galaxy A32, Casia's `006-Defeat02.mid`
  game-over ME, 2026-12-10).

### Done (2026-12-06, later): touch buttons press VX Ace default keys (ADR 0020, supersedes 0019)
- User: goal is *any* RPG Maker game, not Drekirokr-specific input. Buttons now press
  A=LShift B=X C=Z X=A Y=S Z=D L=Q R=W, exactly, on every RGSS version (user declined the
  per-version C key). `librunnerinput.so` removed; `compat.rb` touch layer removed (back to
  pre-0019 content).
- Verified on `rpgtest` (VK/RGSS log per tap): every button sends its key. On this XP game touch
  C = RGSS A = the game's JUMP, so **touch can't confirm menus in Drekirokr** (title menu
  stuck). B/X/Y/Z match its Cancel/Info/Extra/Menu. check-symbols PASS.
- Later (user, "don't worry now"): make keyboard play feel the same as the pad.

### Superseded (2026-12-06): touch pad = RPG Maker's 8 buttons via F13–F20 (ADR 0019)
- User's choice: the pad exposes RPG Maker's **A B C X Y Z L R**, not Xbox buttons or game keys.
- Buttons press **F13–F20** via new `librunnerinput.so` (`SDL_PushEvent`; Android has no
  keycode for F13+). `compat.rb` makes them the RGSS buttons + the game's actions through the
  game's own `$KEY_REMAP` (OK→C, Cancel/Run→B, Jump→A, Info→X, Extra→Y, Menu→Z, LT→L, RT→R).
  Prompts show the RMXP letter while touch is in use. Name-entry keyboard works by touch.
- Layout: X Y Z / A B C bottom-right; L / R pills in the top corners (above the game in portrait).
- Verified on `rpgtest` by touch only (see ADR 0019): intro skip, title, Continue/load, dialogue,
  name entry, menu (Z), L/R, X help, Y data, B back, A jump, landscape. check-symbols PASS.
- Not verified: B-hold run while walking (needs multitouch injection).
- No touch button for PAUSE / PARTY / MAP / PUP / PDOWN / F1 config (no RMXP letter in
  `$KEY_REMAP`). Ask the user if any of these matter.
- Emulator note: on `rpgtest` (~25 fps) the title's "Press any key" only appears ~8 s after
  skipping the intro. Earlier presses are (correctly) ignored.

### Next
1. ~~MIDI~~ done (ADR 0021), heard on a real phone (Galaxy A32, 2026-12-10).
2. Custom-engine fidelity: extra wave modes, Plane waves, downscaling are approximated
   (ADR 0018). Port the real C++ if the engine source becomes available.
3. ~~arm64-v8a~~ all four ABIs build (ADR 0024); **arm64-v8a runs on a real phone** (Galaxy A32,
   2026-12-10); **armeabi-v7a runs on a real phone** (SM-G531H, 2026-12-12; old GPU drops some
   text/tiles, accepted). Left: real-device perf check.
4. Release: app name/icon (still "RM RGSS"), release signing, AAB + asset pack (>200 MB).
5. Keep playing deeper (battles, shops, world map, config screen) to flush remaining shim gaps.

### User answers (2026-12-06)
- Custom mkxp-z source: **not available** → keep the approximations (item 2 stays as is).
- Touch pad: RPG Maker buttons A B C X Y Z L R → keys LShift X Z A S D Q W (ADR 0020).
- Distribution: "don't bother about it" → skip release packaging (item 4) unless asked.

### Debug loop for overlay/preload changes (no rebuild needed)
`./gradlew :app:syncGameAssets`, push `app/build/generated/gameAssets/game/{mkxp.json,android}` to `/data/local/tmp/ov/`, `run-as … cp -r` into `files/game/`,
`am force-stop` + `am start`. Script errors appear in logcat tag `mkxp` (and in a dialog).
Ruby `$stderr`/`puts` do **not** reach logcat: for probes, write a file in `files/game/` and
`run-as … cat` it. `install -r` afterwards restores the shipped overlay.

## M7 — on-screen touch gamepad; playable with no keyboard ✅ DONE (2026-12-05)
- ADR 0017. `TouchGamepadView` (overlay on SDL's `mLayout`): 8-way D-pad bottom-left,
  OK (Enter→Input::C) / Cancel (Esc→Input::B) / A (LShift→Input::A) bottom-right, sized from the
  short screen side. Keys go through **`KeyInjector`** → `SDLActivity.onNativeKeyDown/Up`,
  each held ≥ 50 ms. Multitouch; D-pad pointer sticky; hides on physical-key input, returns on touch.
- **Back = Esc (Input::B)** in `GameActivity.dispatchKeyEvent`; virtual keys released on
  pause/focus loss. No engine patch.
- **Verified on `rpgtest` with touch/`input` only:** tap Down moves exactly one row; OK → Save
  writes `Save1.rxdata`; Load reads it; Back and Cancel → "Cancel pressed"; holding A → HUD
  `held [A]`; holding Up → `held [U]` + auto-repeat, released on lift; physical key hides the
  overlay; Quit by touch → process ends; relaunch (launcher) → Load by touch reads the old save;
  landscape rotation fine (no restart, pad on the side bars). check-symbols PASS.
- Touch coordinates on the 1080×1920 portrait AVD: D-pad centre (259,1535), Up (259,1400),
  Down (259,1665), OK (929,1545), Cancel (767,1632), A (767,1459).

## M6 — game baked into the APK; standalone; saves persist ✅ DONE (2026-12-05)
- Game ships in **`app/src/main/assets/game/`** (fixture generated there by
  `host-tools/bin/ruby tools/make-sample-game.rb app/src/main/assets/game`; the real game
  replaces this dir at M8).
- **`GameInstaller`** (ADR 0016), called from `GameActivity.getArguments()` (SDL thread, right
  before `SDL_main`): copies assets/game → `files/game` when `files/game.stamp`
  (`versionCode:lastUpdateTime`) differs; `files/game.manifest` tracks shipped files so updates
  delete only stale shipped files; saves untouched. Crash-safe (stamp written last, `.part`
  files renamed).
- `androidResources.ignoreAssetsPattern` widened so `_dirs/` and dot-files get packaged.
- **Verified on `rpgtest`:** uninstall → install → launcher icon → game runs (no sideload,
  copy 29 ms); Save → Quit → relaunch ("game up to date") → Load OK; `install -r` v2 (new title +
  extra file) re-extracts, save still loads; v3 drops the file → "removed stale Data/Probe.txt",
  save kept; check-symbols PASS.

## M5 — engine runs a sideloaded game; keyboard works ✅ DONE (2026-12-05)
- Fixture: **self-authored RTP-free RGSS1 game** (ADR 0014): source `tools/sample-game/main.rb`,
  packed by `host-tools/bin/ruby tools/make-sample-game.rb` → `build/sample-game/`
  (`Game.ini` + `Data/Scripts.rxdata`). Menu + pulsing cursor + status line + debug HUD
  (frame counter, held RGSS buttons).
- Sideload: `adb push build/sample-game /data/local/tmp/` then
  `adb shell "run-as br.com.carlsonsantana.gamedev.rmrgss sh -c 'mkdir -p files/game && cp -r /data/local/tmp/sample-game/. files/game/'"`.
- **Key injection gotcha:** `adb shell input keyevent` (even `--longpress`, API 30) sends
  DOWN/UP in the same instant, and mkxp-z samples key *state* once per frame, so those taps are
  mostly lost. `adb emu event send` never reaches the kernel on this AVD. Use
  **`tools/keypress.sh DOWN ENTER ESC …`**: root `sendevent` to the `qwerty2` evdev device,
  held 150 ms (real-keyboard-like). It needs `adb root`, and the script runs it itself.
- **Verified on `rpgtest`:** RGSS1 detected, GL ES 3.0; title renders (embedded Liberation
  font, 640×480 letterboxed); Down/Up move cursor, Enter selects, Esc = cancel; Save Test
  writes `files/game/Save1.rxdata`, Load Test reads it back; Quit → clean shutdown.
- **Bug found + fixed (ADR 0015):** relaunch after Quit reused the cached process → SIGSEGV in
  `PHYSFS_init` (engine/Ruby are one-shot). `GameActivity.onDestroy()` now `System.exit(0)`s
  after SDL's join → every relaunch is COLD; verified save persists across processes; Home →
  resume (HOT) still works.
- Pinned debug signing key `app/debug.keystore` (ADR 0015): the default key in `~/.android`
  had been regenerated and `adb install` failed with
  INSTALL_FAILED_UPDATE_INCOMPATIBLE (needed one uninstall).
- check-symbols PASS on the final APK.

## M4 — link mkxp-z `libmain.so` ✅ DONE (2026-12-04)
- **Upstream mkxp-z dev @ `a8f9d9ee` (2026-11-22)**, not v2.4.2 (2023) nor the recipe's
  fork — reasons in ADR 0013. Built by `app/jni/mkxp-z.mk` (module `main` → `libmain.so`)
  against the M3 libs; theoraplay via `theoraplay.mk` (upstream's pinned tarball + SHA-256).
- Generated sources: `app/jni/gen_mkxpz.py` (upstream's embedtool; lists read from upstream
  meson) → `app/jni/gen-mkxp-z/`; run by `make -C app/jni`.
- Patches (`app/jni/patches/mkxp-z/`, applied by `get_deps.sh`): 0001 NULL-safe
  `getDefaultGameRoot` (SDL_GetBasePath is NULL on Android → crash), 0002 `PHYSFS_init(NULL)`
  on Android (PhysFS treats argv0 as `PHYSFS_AndroidInit*` → crash).
- `GameActivity` sets `SRCDIR=<filesDir>/game` (upstream reads it) — no engine patch needed.
- New gate tool **`tools/check-symbols.py`**: all strong undefined symbols of every `.so`
  resolve against the APK + **API-24** stubs; arch + 16 KB alignment. Weak `getentropy`
  (OpenSSL, NULL-checked) is allowed.
- **Verified on `rpgtest`:** check-symbols PASS; mkxp-z boots (RGSS1, OpenAL, GL ES 3.0,
  PhysFS); shows "No script file has been specified" (correct: no game yet); OK → clean
  shutdown, no crash.

## M3 — cross-compile all binary deps ✅ DONE (2026-12-04)
- Host tools: `tools/host-tools.sh` → `./host-tools/` (bison 3.8.2, Ruby 3.1.7). ADR 0012.
- Sources: `app/jni/get_deps.sh` (14 deps, versions pinned = recipe's deps.json).
- Pre-built (Makefile → `app/jni/build-x86_64/`): pixman, libiconv, OpenAL Soft (shared),
  OpenSSL (static), Ruby 3.1.7 (`libruby.so`, static C exts inside).
- ndk-build modules: ogg, vorbis, theora, uchardet, physfs (+ SDL2_image/ttf/sound's own
  `Android.mk`); `prebuilt.mk` wraps the pre-built ones.
- **Verified:** 7 `.so` + 14 `.a` all ELF64 x86-64; every `.so` 16 KB aligned, no
  `libc++_shared`, no host libs. On `rpgtest`, `smoke/deps_check.c` → **14/14 checks pass**:
  SDL2 2.32.10, SDL_image (decodes PNG), SDL_ttf (FreeType 2.13.2 / HarfBuzz 8.1.1),
  SDL_sound (WAV/OGG/MP3/FLAC/MIDI-less), ogg, vorbis, theora, pixman (composites a pixel),
  physfs (write+read in `filesDir`), iconv (SJIS→UTF-8), uchardet (detects SJIS),
  OpenSSL 3.5.9, OpenAL (opens "OpenAL Soft" device via OpenSL), **Ruby 3.1.7 VM boots and
  runs Zlib + Marshal + Shift_JIS + OpenSSL**. Screen green; Back exits cleanly.
- Fixes vs the recipe (OpenAL host audio-backend leak, Ruby gems over HTTP, physfs 7z flag,
  theora SIMD defines): see ADR 0012.
- Gotchas learned: `PHYSFS_init()` must precede any PhysFS call (else SIGSEGV);
  `PHYSFS_init(NULL)` is fine on Android.

## M2 — SDL2 native smoke window ✅ DONE (2026-12-04)
- Native build = ndk-build via Gradle `externalNativeBuild` (ADR 0011), mirroring the recipe:
  `app/jni/{Application.mk,Android.mk,get_deps.sh}`, smoke module `app/jni/smoke/`.
- SDL2 **release-2.32.10** fetched by `app/jni/get_deps.sh` into `app/jni/SDL2/` (gitignored);
  SDL Java glue compiled from that tree via `sourceSets.main.java.srcDirs`.
- `GameActivity` now extends `org.libsdl.app.SDLActivity`, loads `SDL2` + `main`. Manifest
  follows SDL's template (GLES2, singleInstance, configChanges, optional input features).
- **Verified on `rpgtest`:** `libSDL2.so` + `libmain.so` are ELF64 x86-64, LOAD align
  `0x4000`, no `libc++_shared` dependency; `pm dump` → `primaryCpuAbi=x86_64`; logcat
  `SDL_main started, SDL 2.32.10`, `renderer=opengles2`, ~60 fps; key (Space) and touch
  events reach native; screenshots show the colour cycling + moving square; Back →
  `SDL_main` returns cleanly, no crash.
- Known/accepted: upstream SDL warnings (Java deprecation, one C warning).
- **Fresh checkout needs** `app/jni/get_deps.sh` before `./gradlew assembleDebug`.

## M1 — minimal APK pipeline ✅ DONE (2026-12-04)
- Gradle project: `settings.gradle`, `build.gradle` (AGP 8.13.2), `app/build.gradle`
  (compileSdk 36, minSdk 24, targetSdk 34, ndkVersion 25.2.9519653, abiFilters x86_64),
  manifest, placeholder `GameActivity` (plain Activity, shows "RPG Runner — M1 OK").
  Gradle wrapper 8.13. See ADR 0010.
- Package / applicationId: `br.com.carlsonsantana.gamedev.rmrgss`.
- **Verified:** `./gradlew assembleDebug` BUILD SUCCESSFUL, zero deprecation warnings
  (`--warning-mode all`); `adb install` Success; `am start -W` Status ok (COLD, 581 ms);
  activity resumed; logcat `RPGRunner: GameActivity started`; screenshot shows the text.
- `primaryCpuAbi=null` is expected — no native libs yet (x86_64 proof moves to M2).

## M0 — Scaffold + toolchain + CLAUDE.md + ADRs ✅ DONE

### Done ✅
- SDK at `./android-sdk` (build-tools 36, platform android-36, cmake 3.22.1, emulator).
- **NDK r25c (25.2.9519653)** at `android-sdk/ndk/25.2.9519653` — survived the move.
- **System image `android-30;google_apis;x86_64` (rev 11) intact** — `system.img` 3.2 GB
  present after the move; no reinstall needed.
- JDK 17 for Gradle (ADR 0006).
- `CLAUDE.md`, `gradle.properties`, `local.properties`, `.gitignore`, ADRs 0001–0009.
- After relocation: `local.properties` `sdk.dir` re-pointed; `build-tools-venv` **recreated**
  (old one had shebangs hard-coded to the old path) → meson 1.12.1 + ninja 1.13.2 OK;
  AVD `rpgtest` re-pointed (`.avd/rpgtest.ini`), stale lock/launch-params removed.
  `emulator -list-avds` (with `ANDROID_AVD_HOME=$PWD/.avd`) shows `rpgtest`.

### KVM inside the Claude Code session ✅ (resolved 2026-12-04)
Claude Code runs inside a sandbox, and KVM was not enabled there at first, so the emulator had
no hardware acceleration. Once enabled, `emulator -accel-check` → "KVM (version 12) is
installed and usable." If acceleration fails again, check that KVM is enabled in the sandbox.

### Boot the test emulator
```bash
export ANDROID_HOME=$PWD/android-sdk ANDROID_AVD_HOME=$PWD/.avd
$ANDROID_HOME/emulator/emulator -avd rpgtest -no-window -no-audio -no-snapshot -gpu swiftshader_indirect -feature -Vulkan &
# (2026-12-16: without -feature -Vulkan the emulator segfaulted right after start; unset an
#  unauthorized DISPLAY too, and run it as a background task so it outlives the shell)
$ANDROID_HOME/platform-tools/adb wait-for-device   # then poll getprop sys.boot_completed == 1
```

### M0 verify gate ✅ PASSED (2026-12-04)
- NDK r25c ✅ · meson 1.12.1 / ninja 1.13.2 ✅ · system image ✅ · KVM ✅
- `adb devices` → `emulator-5554 device`; `sys.boot_completed=1`; `ro.product.cpu.abi=x86_64`;
  `ro.build.version.sdk=30` ✅

## Reference recipes to mine (do NOT fork wholesale — ADR 0001)
- `BookerRues9/mkxp-z-android-reworked` — `app/jni/{get_deps.sh,Makefile,make_xxd.sh}`,
  Docker `build.sh`; uses NDK r25c; has x86_64.
- `thehatkid/mkxp-z-android` — original native port.

## Open follow-ups
- **Fonts:** "Primary font not found: Arial" is harmless for Drekirokr (it sets its own
  `Fonts/` faces); stock XP games would need a metric-compatible Arial.
- Big real game: the extraction shows a black screen for its duration → progress UI if needed.
- ~~Ruby's pure-Ruby stdlib not shipped~~ → shipped as game assets (ADR 0040, 2026-12-17).
  Bundled gems (`matrix`, `rexml`, `prime`, …) still aren't.
- Licensing: ported recipe build files are GPL-3.0; app must be GPL-compatible (ADR 0012).
- APK is ~30 MB debug (libruby 14.8 MB, libmain 8 MB unstripped in debug) — check release size.
- Touch pad: no layout customisation / opacity setting. 8 RPG Maker buttons (VX Ace keys) + arrows,
  ADR 0020. Back = Esc only, no exit prompt (ADR 0017).
- ~~Remove the fixture's debug HUD~~ → the fixture itself was removed (2026-12-13).
