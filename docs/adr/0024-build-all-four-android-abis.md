# 0024. Build all four Android ABIs (x86_64, arm64-v8a, x86, armeabi-v7a)

- Status: accepted (extends ADR 0004)
- Date: 2026-12-07

## Context and Problem Statement

Until now the APK only held x86_64 libraries (ADR 0004: verify on the x86_64 emulator first).
Real phones are almost all arm64-v8a. Older and cheap ones are armeabi-v7a, and a few
tablets and Chromebooks are x86. The user asked for builds for "other architectures like
arm64, x86 and arm".

## Decision Drivers

- One APK should install on any Android device (minSdk 24).
- Keep the fast x86_64-only dev loop.
- Every ABI must pass the same gate (`tools/check-symbols.py`): symbols resolve at minSdk 24,
  right ELF class/machine, 16 KB aligned.

## Decision Outcome

- **`app/jni/Makefile`** knows four ABIs. `x86` = `i686-linux-android` (`-march=i686 -mssse3
  -mfpmath=sse`, OpenSSL `android-x86`). `armeabi-v7a` = configure host `arm-linux-androideabi`
  with the NDK clang wrapper `armv7a-linux-androideabi24-clang` (new `CLANG_TRIPLE`), `-march=armv7-a
  -mthumb -mfloat-abi=softfp -mfpu=neon`, OpenSSL `android-arm`. `make -C app/jni all-abis` builds
  all four. Each ABI has its own `build-<abi>/` and `obj-<abi>/`.
- **Gradle**: `abiFilters` comes from the property `rpg.abis` (comma-separated). The default is all
  four. Dev builds use `-Prpg.abis=x86_64`. An unknown ABI fails the build. The ndk-build modules
  needed no change: SDL2, libtheora (x86 SIMD only on x86/x86_64) and the others already switch
  on `TARGET_ARCH_ABI`. `prebuilt.mk` fails with the right `make` command if an ABI's deps are missing.
- **`tools/check-symbols.py`** checks every ABI in the APK by default (`--abi` picks one), with ELF32
  for the 32-bit ABIs.
- **`$SRCDIR` is set through SDL's JNI** (`SDLActivity.nativeSetenv`), not `android.system.Os.setenv`.
  Under ARM translation (the emulator's native bridge, or Intel Chromebooks / x86 tablets running
  ARM-only libs) the native libs use a separate guest libc. That libc has its own `environ`, so
  the Java-side setenv was invisible to mkxp-z: no `Game.ini`, no `mkxp.json`, so no SoundFont.
  `nativeSetenv` runs inside `libSDL2.so`, so the value lands in the environment the engine
  reads, translated or not. It must come after `super.onCreate` (the libs are loaded there).
  `SDL_main` only starts later, from `surfaceChanged`.

### Verification (2026-12-07, `rpgtest`, API 30 x86_64 image, abilist x86_64,x86,arm64-v8a,armeabi-v7a)

- All four ABIs build. check-symbols PASS for all four (28 libs) in the default APK.
- **x86_64**: real game boots, as before (now via `nativeSetenv`).
- **x86** (native 32-bit): title → Continue → quick-save loads → map + dialogue render.
- **armeabi-v7a** (via `libndk_translation` 0.2.2): fresh install extracts the game, engine
  boots and draws the welcome screen with the touch pad. Later it crashes at random points
  (SIGSEGV in host x86 code, once a jump to 0, no guest backtrace). The same 32-bit code runs
  cleanly natively on x86, so we put this down to the translator. **Not proven: needs a real
  armv7 device.**
- **arm64-v8a** (via translation): engine boots (RGSS1, GL, OpenAL, path cache, fonts), then the
  translator stops at `fcvtzs s1, s1` in `Sprite::setX` ("Undefined instruction 0x5ea1b821").
  That is a base ARMv8.0 instruction that every arm64 CPU has, and this translator version
  doesn't implement it. **Not proven: needs a real arm64 device.**

### Consequences

- Good: one APK for every Android device. The x86_64 dev loop is unchanged (`-Prpg.abis=x86_64`).
- Bad: the APK grows by ~3×25 MB of native libs (default debug APK ~338 MB vs ~250 MB).
  Release should use an AAB (per-ABI splits) anyway.
- Bad: `make -C app/jni all-abis` takes about 4× the time and disk of one ABI.
- Risk: ARM is only verified up to engine start-up until a real device is tried.

## Testing notes (emulator)

- `adb install -r --abi <abi>` does **not** change the ABI of an installed package. `--abi` on a
  fresh install also did not take an ARM ABI when an x86 one was in the APK, and `uninstall -k`
  keeps the old ABI pinned (a v7a-only APK then fails with "Error deriving application ABI").
  What works: build a single-ABI APK (`-Prpg.abis=armeabi-v7a`), then `adb uninstall` (wipes
  data: back up `files/appdata` + `shared_prefs` first) and `adb install`. Check with
  `dumpsys package br.com.carlsonsantana.gamedev.rmrgss | grep primaryCpuAbi`.
- The headless emulator needs `-no-window` here (no X auth). Wake it with
  `input keyevent KEYCODE_WAKEUP` or the activity gets paused right after launch.

## More Information

Related: 0004 (x86_64 first), 0005 (NDK r25c), 0012 (pre-built deps), 0013 (libmain.so).
