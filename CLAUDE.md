# CLAUDE.md — rmrgss-android

Guidance for Claude Code (and humans) working in this repo.

## Project purpose

Build a **standalone Android app that IS one specific RPG Maker XP game**: the game is baked
into the APK and launches directly — no file browser, no sideloading by the end user. The
engine is [mkxp-z](https://github.com/mkxp-z/mkxp-z) (an open RGSS reimplementation on SDL2 +
Ruby), **cross-compiled from upstream with the Android NDK** (we do not fork a prebuilt port).

We mine two existing ports **as reference recipes only**:
- `BookerRues9/mkxp-z-android-reworked` — the most complete recipe; has x86_64 support, a
  `Makefile` that infers target/API from `ABI=`, `get_deps.sh`, `make_xxd.sh`, Docker `build.sh`.
- `thehatkid/mkxp-z-android` — the original native port.

## Environment contract

| Thing | Value |
|---|---|
| Repo root | the clone (all paths below are relative to it) |
| Android SDK | `$ANDROID_HOME`, else `./android-sdk` (gitignored; installed with `sdkmanager`, see README) |
| NDK | `25.2.9519653` (r25c) — see ADR 0005 |
| CMake | `cmake;3.22.1` in the SDK |
| build-tools / platform | `36.0.0` / `android-36` |
| Gradle / AGP | wrapper **8.13** / **8.13.2** — ADR 0010 · app id `br.com.carlsonsantana.gamedev.rmrgss` |
| Build JDK | **JDK 17**, picked by `gradle/gradle-daemon-jvm.properties` (`toolchainVersion=17`) — ADR 0006 |
| ABIs | **all four**: x86_64, arm64-v8a, x86, armeabi-v7a (ADR 0024); x86_64 = dev/test ABI (ADR 0004) |
| Test device | AVD `rpgtest` (android-30 google_apis x86_64), stored in `./.avd` → `export ANDROID_AVD_HOME="$PWD/.avd"` |

Do not assume global `$ANDROID_HOME`; export it per-shell: `export ANDROID_HOME="$PWD/android-sdk"`.
The `app/jni` Makefile, `app/jni/check-symbols.py` (by hand) and `tools/keypress.sh` use it too (else `./android-sdk`).
meson/ninja are **not** needed: `gen_mkxpz.py` replaces mkxp-z's meson step (ADR 0013).

## Repo layout (target)

```
CLAUDE.md
README.md                # public overview + credits (keep the Credits table in sync with .gitmodules)
LICENSE                  # GPL-3.0 (project is GPL-3.0-or-later; the build recipe derives from GPL code)
docs/adr/                # MADR architecture decision records (0001-0050)
.gitmodules              # native sources as submodules pinned by commit (ADR 0025)
local.properties         # sdk.dir (machine-local, gitignored)
gradle.properties        # daemon + AndroidX settings
gradle/gradle-daemon-jvm.properties  # daemon runs on JDK 17 (ADR 0006)
config/checkstyle/checkstyle.xml     # stock Sun rules + UTF-8, fails every build (ADR 0041)
config/pmd/pmd.xml                   # PMD good practice rules, fails every build (ADR 0049)
config/r8/unused-code.pro            # entry points for the unused-code check, fails every build (ADR 0050)
settings.gradle, build.gradle
app/
  build.gradle
  lint.xml                              # Android Lint exceptions, each with its reason (ADR 0042)
  src/main/AndroidManifest.xml
  src/main/res/mipmap-*/ic_launcher.png # placeholder launcher icon, 5 PNG sizes (ADR 0042)
  src/main/java/.../GameActivity.java   # thin, extends SDL's SDLActivity (ADR 0007)
  src/main/java/.../GameInstaller.java  # .rb files + empty folders -> filesDir, keeps saves (ADR 0016, 0048)
  src/main/java/.../TouchGamepadView.java, KeyInjector.java  # touch pad -> SDL keys (ADR 0017, 0020)
  src/main/java/.../GamepadConfig.java, GamepadEditor.java   # gear: user keys + layout (ADR 0022)
  src/main/java/org/libsdl/app/ImmersiveSDLActivity.java     # always-immersive bridge (ADR 0023)
  src/main/game-overlay/mkxp.json       # added to the game; loads the preloads (ADR 0018, 0039)
  src/main/game-overlay/android/game_files.rb  # our preload: Ruby's File/Dir on Windows paths + APK files (ADR 0048)
  jni/                                  # native build: ndk-build via Gradle (ADR 0011)
    Application.mk                      # c++_static + 16KB page alignment
    Android.mk                          # includes SDL2/Android.mk + per-dep *.mk + main module
    Makefile                            # applies patches/, pre-builds autotools/CMake deps -> build-$(ABI)/ (ADR 0012, 0024, 0038)
    *.mk, prebuilt.mk, generated/       # per-dep ndk-build modules / wrappers of pre-built libs
    mkxp-z.mk, theoraplay.mk            # engine -> libmain.so (upstream dev, pinned; ADR 0013)
    libmain.map                         # version script: what libmain.so exports (ADR 0034, 0035)
    check-symbols.py                    # gate run by Android.mk after linking libmain.so; also by hand on an APK (ADR 0044)
    gen_mkxpz.py -> gen-mkxp-z/         # embedded shaders/assets + git-hash.h (gitignored output)
    patches/<dep>/*.patch               # our minimal fixes (mkxp-z, openal), applied by `make` (target `patch`)
    SDL2/, ruby/, mkxp-z/, fluidsynth/, gnulib/, ...  # git submodules (versions = recipe deps.json)
    soundfont/                          # GeneralUser GS submodule: .sf2 + license -> <game>/android/ (ADR 0021)
tools/host-tools.sh                     # builds ./host-tools (bison, Ruby 3.1.7, gperf, autotools/), gitignored
game/                                   # THE game (user-supplied, never modified) -> APK assets/game/
tools/keypress.sh                       # held key presses on the emulator (root sendevent)
tests/preload/test_game_files.rb        # host unit tests of game_files.rb (ADR 0048)
tests/e2e/test_*.py                     # e2e tests on the emulator, one module per area (ADR 0045, 0046)
tests/e2e/device.py, fixture.py, base.py  # adb + pad layout + uiautomator; builds the APKs; fresh-fixture TestCase
tests/e2e/fixture/                      # probe game: scripts/*.rb + self-made media/
tests/e2e/make-fixture.rb, make_media.py  # fixture variants base|update|rgssad -> build/e2e/; regenerate media/
app/debug.keystore                      # pinned debug signing key (ADR 0015)
```

## Build / run commands

```bash
export ANDROID_HOME="$PWD/android-sdk"
# one-time setup (all required before the first Gradle build)
git submodule update --init --recursive --depth 1   # unless cloned with --recurse-submodules --shallow-submodules (ADR 0037)
tools/host-tools.sh                 # host bison, Ruby 3.1.7, gperf, Autoconf 2.72/automake 1.17 -> ./host-tools (ADR 0012, 0025)
make -C app/jni all-abis            # apply patches/<dep>/*.patch (ADR 0038), pre-build pixman/iconv/OpenAL/FluidSynth/Ruby (static) -> app/jni/build-<abi>
                                    # (only the patches: make -C app/jni patch — also after a pull/pin bump, before Gradle)
                                    # (one ABI: make -C app/jni ABI=x86_64|arm64-v8a|x86|armeabi-v7a)
# build everything (Java + ndk-build native) — APK lands in app/build/outputs/apk/debug/
./gradlew assembleDebug                     # all four ABIs (ADR 0024)
./gradlew assembleDebug -Prpg.abis=x86_64   # fast dev build: emulator ABI only
./gradlew :app:checkstyle                   # Java style alone (also runs before every build: ADR 0041)
./gradlew :app:lintDebug                    # Android Lint alone (also runs before every APK: ADR 0042)
./gradlew :app:pmd                          # Java good practice alone (also runs before every APK: ADR 0049)
./gradlew :app:unusedCode                   # unused classes and members, by R8 (also runs before every APK: ADR 0050)
# gate (ADR 0044): ndk-build checks libmain.so after linking it (loads on minSdk, right arch, 16 KB aligned)
# and fails the build; by hand on an APK (every ABI, minSdk read from it):
python3 -I app/jni/check-symbols.py [app.apk]
host-tools/bin/ruby tests/preload/test_game_files.rb  # preload unit tests, on the host (ADR 0048)
# e2e tests (ADR 0045, 0046), emulator running; uninstalls the app (wipes its data), builds 4 APKs:
python3 -I -m unittest discover -v tests/e2e     # -k input: one area; E2E_NO_BUILD=1: reuse build/e2e/*.apk
# install + launch + logs
$ANDROID_HOME/platform-tools/adb install -r app/build/outputs/apk/debug/app-debug.apk
$ANDROID_HOME/platform-tools/adb logcat | grep -iE 'mkxp|SDL|RGSS|AndroidRuntime'
# driving the game (M5+); the APK bakes <repo>/game (Gradle syncGameAssets; another folder: -Prpg.gameDir=<dir>)
tools/keypress.sh DOWN ENTER ESC                    # real held keys; NOT `adb shell input keyevent`
# emulator
$ANDROID_HOME/emulator/emulator -avd rpgtest -no-window -no-audio &   # -no-window when there is no X display
```

## The working method: milestone ladder (test every step)

**Rule: a milestone is "done" only when its check passes on the x86_64 emulator.** Never
advance to the next milestone on unverified work.

- **M0** scaffold + toolchain (NDK r25c) + this file + ADRs
- **M1** empty APK installs & launches (proves Gradle/AGP/JDK17/SDK36/x86_64)
- **M2** SDL2 native smoke window (proves NDK cross-compile + JNI load)
- **M3** cross-compile all binary deps; verify arch of each `.a`/`.so` (`llvm-readelf`)
- **M4** link `libmain.so`; verify no undefined symbols
- **M5** engine runs sample game sideloaded; keyboard input works
- **M6** bake game into `assets/`, first-launch extractor → `filesDir`, standalone + saves persist
- **M7** on-screen touch gamepad; playable with no keyboard
- **M8** (follow-on) real game + arm64-v8a (all four ABIs build: ADR 0024)

## Known pitfalls

- **Ruby 3.1 cross-compile** needs a host Ruby of the **same minor (3.1)** + bison →
  `tools/host-tools.sh`. Install with `install-local install-ext` (plain `install` fetches
  bundled gems over HTTP) (ADR 0012).
- **Ruby's pure-Ruby stdlib ships as game assets (ADR 0040):** Gradle copies
  `build-<abi>/lib/ruby/3.1.0/**/*.rb` into `assets/ruby/`, installed as `files/ruby/`; `mkxp.json` sets
  `"rubyLoadpath": [".", "../ruby"]` (keep `"."`: it is the game folder). The exclude list in
  `app/build.gradle` must follow `--with-out-ext`. Bundled gems (`matrix`, `rexml`, …) aren't shipped.
- **PhysFS:** call `PHYSFS_init()` before anything else (SIGSEGV otherwise). On Android argv0
  is read as a `PHYSFS_AndroidInit*` — pass `NULL`, never a string (patch 0002).
- **`SDL_GetBasePath()` is NULL on Android** (SDL2). mkxp-z's game dir comes from `$SRCDIR`,
  set by `GameActivity` to `<filesDir>/game`.
- **Emulator is API 30, minSdk is 24:** a lib can load here and fail on old devices. ndk-build runs
  `app/jni/check-symbols.py` on `libmain.so` after every link (ADR 0044) and fails the build. It
  writes `obj/local/<abi>/libmain.so.checked` only on success, so a failure is re-checked on every
  build; after changing the rule in `Android.mk`, delete that stamp. Re-check the rule's ndk-build
  internals on an NDK bump.
- Changing mkxp-z (or another dep): edit in `app/jni/<dep>`, then save as a new
  `patches/<dep>/NNNN-*.patch` (`git -C app/jni/<dep> diff`) — only the submodule's commit is
  tracked, its edits are not.
- **Native sources are submodules (ADR 0025, 0037):** fetch recursively (`git clone
  --recurse-submodules --shallow-submodules`, or `git submodule update --init --recursive --depth 1`),
  then `make -C app/jni` applies the patches first (target `patch`, ADR 0038). `ignore = dirty`, so
  `git status` won't show edits inside them. Bump a pin: fetch + checkout the tag in the
  submodule, `git add app/jni/<dep>`, update its comment in `.gitmodules` and README Credits.
- **libiconv from git has no configure:** the Makefile generates it with `host-tools/autotools`
  (Autoconf 2.72 + automake 1.17, what the 1.18 release used; its autogen.sh rejects newer),
  gperf 3.2 and the pinned `gnulib` submodule. pixman keeps using the system autotools.
- CMake deps can pick up **host** packages via pkg-config — always set `PKG_CONFIG_LIBDIR`
  to `build-$(ABI)/lib/pkgconfig` and disable desktop backends (OpenAL).
- 64-bit ABIs require **minSdk ≥ 21**. Recipe uses **`c++_static`** (not `libc++_shared`).
- Reworked recipe enforces **16KB page alignment** via linker flags — keep them.
- **compileSdk 36 → AGP 8.13.2 on Gradle 8.13** (ADR 0010), run under JDK 17 (the daemon finds an installed JDK 17 itself, whatever `JAVA_HOME` is). Use `prop = value` syntax in Groovy DSL.
- **ABIs (ADR 0024):** `rpgtest` runs x86_64 and x86 natively and ARM through `libndk_translation`,
  which can't run our ARM builds far (arm64: unimplemented `fcvtzs`; armv7: random crashes). ARM
  needs a real device. `adb install -r --abi X` does **not** change an installed app's ABI:
  build a single-ABI APK (`-Prpg.abis=X`), back up data, `adb uninstall`, install, check
  `dumpsys package … | grep primaryCpuAbi`.
- **Env vars for native code:** set them with `SDLActivity.nativeSetenv` (after `super.onCreate`),
  never `android.system.Os.setenv`. Under ARM translation the native libs have their own libc
  environment, so mkxp-z wouldn't see `$SRCDIR` (ADR 0024).
- **Key injection:** `adb shell input keyevent` (even `--longpress`) sends DOWN+UP at once and
  mkxp-z samples key state per frame, so taps are lost. Use `tools/keypress.sh` (root sendevent).
- **mkxp-z is one-shot per process** (Ruby VM, PhysFS): `GameActivity.onDestroy` exits the
  process, otherwise a relaunch in the cached process SIGSEGVs in `PHYSFS_init` (ADR 0015).
- The debug key is pinned in `app/debug.keystore` so the signature survives a wiped `~/.android` (a new key forces an uninstall, which deletes saves).
- **The game stays in the APK (ADR 0048).** `GameInstaller` runs on the SDL thread in `getArguments()`
  and copies only `.rb` files and empty folders. Saves live in `files/game/`; the installer never
  deletes files it didn't install.
- aapt drops `_dirs` and dot-files by default → keep the custom `ignoreAssetsPattern`.
- **Touch pad / Back** inject Android keycodes via `SDLActivity.onNativeKeyDown/Up` through
  `KeyInjector` (min 50 ms hold). Back = Esc = Input::B. `adb shell input tap` works for
  touch tests (the injector stretches the instant tap) — ADR 0017.
- **Touch buttons A B C X Y Z L R press VX Ace's default keys** LShift X Z A S D Q W (user's
  choice, all RGSS versions) — ADR 0020. On XP games mkxp-z reads Z as button **A**, so touch
  C ≠ RGSS C there; in Drekirokr touch can't confirm menus (known, accepted for now).
  Portrait tap coords (default layout, immersive 1080x1920): C (948,1779) B (793,1779)
  A (637,1779) Z (948,1615) Y (793,1615) X (637,1615) L (157,455) R (923,455) gear (540,455);
  D-pad centre (259,1661). Landscape (1920x1080): gear (120,192), C (1818,970).
- **The player can remap buttons and move/remove/add controls** via the gear (ADR 0022), saved in
  SharedPreferences `touch_pad`. Coordinates above assume the defaults: if taps miss, open the
  gear → Reset, or `pm clear` (also wipes `files/`, i.e. saves). The editor pauses SDL itself;
  `GameActivity.onWindowFocusChanged` must keep ignoring focus-gained while it is open.
- **Never edit `game/`.** Gradle copies mkxp-z's
  `scripts/preload/*.rb` into `<game>/android/`, and `mkxp.json` loads **all of them**:
  `ruby_classic_wrap.rb` (Ruby 1.8 `Object#type`, …), `win32_wrap.rb`, `kgl2_wrap.rb`, `mkxp_wrap.rb`
  (Ancurio's `MKXP.*` names). A new preload after a pin bump must be added to `mkxp.json` by hand.
  No custom-engine extensions, no `%APPDATA%`/`%SystemRoot%`. Saves land in `files/game/`.
- **`game_files.rb` (ours, ADR 0048)** wraps Ruby's file API inside the game folder: `\` and any case
  work, and it reads the APK's loose files through `System.apk_files/apk_read/apk_time`. Ruby's own class
  methods call each other (`Dir.entries` → `Dir.open`): inside a wrapper use the `REAL_*` methods.
- **The engine reads the game from the APK (ADR 0048, patch `mkxp-z/0006`)**: `$GAME_APK` (set by
  `GameActivity`) is mounted under `files/game/`, so a file in `files/game/` always wins (handy to try
  a changed asset without a rebuild). `.rgssad` and `.sf2` must stay in `noCompress` (`app/build.gradle`).
  Native code that opens a game file by path (`fopen`) won't find it: go through PhysicsFS.
- **`Win32API` = MiniFFI** (`-DMKXPZ_MINIFFI`, ADR 0039), wrapped by `win32_wrap.rb`: common user32
  calls emulated, any other Windows call returns 0 (the DLL can't be `dlopen`ed). `kgl2_wrap.rb`
  (loaded after it) emulates the KGL2 lighting DLL and needs the `objspace` ext (ADR 0039).
- **MIDI** = FluidSynth linked statically (`-DSHARED_FLUID`) + GeneralUser GS via `midiSoundFont`
  (ADR 0021). FluidSynth logs to logcat tag `fluidsynth`.
- **ndk-build doesn't rebuild on flag changes:** after editing `LOCAL_CFLAGS` in `mkxp-z.mk`,
  delete `app/build/intermediates/cxx/*/*/obj/local/<abi>/objs/main` or the old objects are reused.
  The same goes for a dependency whose source list or flags change: delete its `objs/<module>`, and
  its `lib<module>.a`/`.so` there too (for example `freetype` + `SDL2_ttf`).
- **`make -C app/jni` doesn't rebuild on flag changes either:** a pin bump rebuilds the pre-built
  library by itself (its submodule's `HEAD` is a prerequisite), but after editing its flags in the
  `Makefile` (`RUBY_ARGS`, `--with-out-ext`, `OPENAL_ARGS`, …) delete `build-<abi>/lib/<lib>.a` for
  every ABI (Ruby: `libruby-android.a`) and run `make` again.
- **Rotation / fullscreen (ADR 0023):** always immersive via `ImmersiveSDLActivity` (SDL drops
  fullscreen on every pause → bars flash → surface change → SDL resumes). In landscape the pad
  shrinks into the side bars when they're wide enough; controls over the picture draw faint.
  Rotate the AVD with `adb emu sensor set acceleration 9.81:0:0` (landscape) / `0:9.81:0`
  (portrait) after `settings put system accelerometer_rotation 1`; `wm size 1080x2400` = 20:9.
- Ruby `$stderr`/`puts` from game scripts don't reach logcat; probes should write a file.
- **No HTTPLite, no OpenSSL** (ADR 0027): patch 0004 drops mkxp-z's `HTTPLite` module and
  `mkxp-z.mk` skips `http-binding.cpp` + `src/net/`. Re-check both when bumping the mkxp-z pin.
- **Ruby has no `openssl` and no `socket` ext** (ADR 0026, 0028): both are in `--with-out-ext`;
  `require 'socket'` raises `LoadError`. The app has no `INTERNET` permission.
- **Ruby has no developer/terminal exts** (ADR 0036): `cgi/escape`, `coverage`, `io/console`,
  `pty`, `racc/cparse`, `ripper` and `syslog` are in `--with-out-ext` too. No RGSS runtime has
  them. Exception: `objspace` is built, because `kgl2_wrap.rb` requires it (ADR 0039).
- **SDL_sound has only WAV, MP3 and Vorbis decoders** (ADR 0029): our `SDL2_sound.mk` replaces the
  submodule's `Android.mk`. SEs (OGG too) decode through it. Another format → enable its decoder there.
- **OpenAL has no HRTF data**, not even embedded (ADR 0030): mkxp-z creates its context with
  `ALC_HRTF_SOFT, ALC_FALSE`. When bumping the mkxp-z pin, check that it still does.
- **PhysicsFS reads only folders and ZIP** (ADR 0031). The RGSSAD/RGSS2A/RGSS3A readers are mkxp-z's
  own. An RTP or a patch for `mkxp.json` must be a folder or a zip (no 7z).
- **SDL_image loads only PNG, JPG, BMP and GIF** (ADR 0032): our `SDL2_image.mk` replaces the
  submodule's `Android.mk`. GIF must stay: `IMG_isGIF` sends GIFs to mkxp-z's libnsgif.
- **FreeType has only the TrueType, CFF, sfnt, autofit, smooth and raster modules** (ADR 0033):
  `SDL2_ttf.mk` + `freetype.mk` replace SDL_ttf's `Android.mk`, and the registered modules are in
  `generated/freetype/ftmodule.h`. `raster` must stay because `solidFonts` renders monochrome.
- **One native library (ADR 0035):** SDL2 (+image/ttf/sound), OpenAL and Ruby are static in
  `libmain.so`; `getLibraries()` is `{ "main" }`, `APP_MODULES := main`. Ruby's archive is
  `libruby-android.a` (interpreter + static exts + encodings, assembled by the Makefile). OpenAL's
  static build needs `patches/openal/0001-*` while the SDK CMake is < 3.26.
- **`libmain.so` exports only `SDL_main`, `JNI_OnLoad` and `Java_org_libsdl_app_*`** (ADR 0034,
  0035, `app/jni/libmain.map`): SDL2 `dlsym`s `SDL_main`, registers its natives in `JNI_OnLoad`, and
  the JVM finds the HIDAPI natives by name. Anything else that must be found from outside has to be
  added to the map. Re-check when bumping the mkxp-z or SDL2 pin.
- mkxp-z/physfs needs a **writable path** for saves/config → we use `filesDir` (ADR 0008).
- **Checkstyle fails every build (ADR 0041):** `:app:checkstyle` runs in `preBuild` with the
  stock **Sun** rules (Checkstyle 12.3.1: the newest that runs on JDK 17). Any violation stops
  `assembleDebug`. Write Java to Sun's rules from the start: 80 columns, `final` parameters,
  Javadoc with `@param`/`@return` on every method and every field, named constants (only
  -1, 0, 1, 2 are free), braces always, one declaration per line, no parameter or local named like
  a field, members in declaration order (static fields, instance fields, constructors, methods,
  nested types last; ADR 0043). There's **no suppression mechanism**: fix the code. Sources must
  be valid UTF-8 without a BOM. Only `app/src/main/java` is checked (SDL's glue isn't). Report:
  `app/build/reports/checkstyle/`. Bumping Checkstyle = recopy `sun_checks.xml` from the new jar
  and re-apply the `rmrgss` blocks.
- **Android Lint fails every build too (ADR 0042):** `package<Variant>` depends on
  `lint<Variant>` (not `preBuild`: Lint needs the compiled classes, a cycle), with
  `warningsAsErrors`. Exceptions live only in `app/lint.xml`, each with a comment saying why; no
  `@SuppressLint`/`tools:ignore` in code. `jni/SDL2/**` is ignored there, so **review SDL's
  findings by hand on an SDL pin bump** (its USB receiver lacks `RECEIVER_EXPORTED`: ADR 0042).
  UI text goes in `res/values/strings.xml`, not `setText("…")`. Lint doesn't see
  `this::performClick` as a call: use `() -> performClick()`. Report: `app/build/reports/lint-results-debug.html`.
- **PMD fails every build too (ADR 0049):** `package<Variant>` depends on `:app:pmd`, with the rules named
  one by one in `config/pmd/pmd.xml`. Names need 3+ letters (except `x`, `y`, `dx`, `dy`, and loop, catch and
  lambda variables); return early rather than nest (`CognitiveComplexity` below 15). Don't use `// NOPMD`
  or `@SuppressWarnings("PMD…")`: fix the code. `onTouchEvent` itself must call `performClick()`, or Lint
  fails. Report: `app/build/reports/pmd/pmd.html`.
- **Unused code fails every build too (ADR 0050):** `:app:unusedCode` runs R8 only for its `-printusage`
  report (the APK isn't minified). Remove what it lists. Code reached only from the manifest, JNI or
  reflection needs a `-keep` rule in `config/r8/unused-code.pro`. It can't see unused non-private constants
  or fields with an initial value. Report: `app/build/reports/unused-code/usage.txt` (raw: constants are
  listed there but ignored).
- **E2E tests (ADR 0045, 0046):** Python `unittest` in `tests/e2e/` builds the probe fixture in three
  variants (`base`; `update` = its version 2, with changed `lib/*.rb`; `rgssad` = packed in `Game.rgssad`) and the real game, and checks them on the emulator. The probe talks
  through files in `files/game/e2e-out/`. Each class starts from a fresh fixture (`base.FixtureTestCase`); a
  class that acts (update, quit) does it in `setUpClass` and asserts one outcome per method. A new "keep X" in
  a build ADR should get a probe check in `fixture/scripts/20_checks.rb`. Tap points come from
  `device.pad_layout`, a copy of `TouchGamepadView.layoutControls`' default layout: copy any change to the pad's
  geometry there. The expected buttons (`test_input.py`, `test_screens.py`, `test_editor.py`) follow ADR 0020.
  The editor tests find its dialogs by their English text (uiautomator). Python 3.9-compatible, standard
  library only. Rotate with `device.rotate` (it waits for `mCurrentRotation` and resends: a request during a
  rotation or a `wm size` change can be lost). To boot the game in landscape, set the rotation with the launcher
  in front, just before the start (`before_start` in `test_screens.py`): the launcher is portrait-only, and going
  back to it from a turned game resets `user_rotation` to 0 (ADR 0047). A probe hang shows its check in `e2e-out/current.txt`.
- **Performance test (ADR 0047):** `test_performance.py` times start-up and generated scenes
  (`fixture/scripts/25_performance.rb`, run on the command `perf`). Its limits are loose (emulator speed varies);
  to judge a change, compare `build/e2e/performance.json` before and after on the same machine and GL renderer.
- **Movies (ADR 0046):** `Graphics.play_movie` (theoraplay) waits **forever** if theoraplay can't start a
  movie: mkxp-z never checks for a decode error. Still pictures and 4:4:4 video do that. Patch
  `mkxp-z/0005` fixes a crash when a movie ends (audio thread vs. freed mutex): re-check on an mkxp-z pin bump.
- **`bgm_pos` after a short looping BGM** jumps back once on the next BGM (mkxp-z, ADR 0046): position checks
  in the probe run first, on fresh tracks.

## Conventions

- Every non-trivial architecture decision gets a **new numbered MADR** in `docs/adr/`.
