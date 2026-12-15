# 0035. One native library: everything linked statically into libmain.so

- Status: accepted
- Date: 2026-12-15

## Context and Problem Statement

The APK shipped seven native libraries per ABI: `libSDL2`, `libSDL2_image`, `libSDL2_ttf`,
`libSDL2_sound`, `libopenal`, `libruby` and `libmain` (mkxp-z). The rest (pixman, PhysFS,
libiconv, uchardet, FluidSynth, Theora/Vorbis/Ogg, libc++) was already static in `libmain.so`.
`GameActivity.getLibraries()` had to list the seven in load order.

Nothing else loads these libraries. With seven of them:
- every call from mkxp-z into SDL, OpenAL or Ruby goes through the PLT, and so does every call
  from Ruby to its own exported API (`rb_*`), because exported symbols can be interposed;
- every exported function must be kept, so `--gc-sections` can't drop unused code;
- the dynamic linker loads and relocates seven files at startup;
- each library carries its own copy of the libc++ parts it uses (`c++_static`, ADR 0011).

## Decision Outcome

Link everything statically into `libmain.so`, the app's only native library:

- **SDL2:** `mkxp-z.mk` uses SDL2's own `SDL2_static` module. `SDL2_image.mk`, `SDL2_ttf.mk`
  and `SDL2_sound.mk` build static libraries that depend on `SDL2_static`. `Application.mk` sets
  `APP_MODULES := main`, so ndk-build no longer builds the shared `libSDL2.so` that SDL2's
  `Android.mk` also defines. `-lOpenSLES` is added for SDL's audio driver.
- **OpenAL Soft:** `-DLIBTYPE=STATIC`, consumers get `-DAL_LIBTYPE_STATIC`. Its static build
  uses `$<BUILD_LOCAL_INTERFACE:…>` (CMake ≥ 3.26) and our SDK CMake is 3.22.1, so
  `patches/openal/0001-static-lib-with-cmake-3.22.patch` puts the `alsoft.fmt` objects into
  the archive directly. `get_deps.sh` now applies `patches/<dep>/*.patch` to every dependency,
  not only mkxp-z.
- **Ruby:** `--disable-shared`. Ruby's `libruby-static.a` holds only the interpreter, with
  dummy `Init_ext`/`Init_enc`. The static C extensions and encodings stay in the build tree for
  the `ruby` executable. The Makefile builds `libruby-android.a` from the same parts that
  `libruby.so` used to contain: `libruby-static.a` without `dmyext.o`/`dmyenc.o`, plus
  `ext/extinit.o`, every `ext/*/*.a` (`EXTOBJS` from `exts.mk`), `enc/encinit.o`,
  `enc/libenc.a` and `enc/libtrans.a`.
- **Exports (`libmain.map`, ADR 0034):** besides `SDL_main`, also `JNI_OnLoad` (where SDL
  registers its natives with `RegisterNatives`) and `Java_org_libsdl_app_*` (SDL's
  `HIDDeviceManager` natives, which the JVM looks up by name).
- `GameActivity.getLibraries()` returns `{ "main" }`.

LTO is not used. It would allow inlining across libraries, but it makes every link slow. See
"Possible next step".

### Consequences

- Good: the APK's native code is ~11% smaller. Stripped totals per ABI (7 libraries → 1):
  x86_64 18.58 → 16.49 MB, arm64-v8a 17.18 → 15.17 MB, x86 19.29 → 17.36 MB,
  armeabi-v7a 13.67 → 12.28 MB (7.4 MB less over four ABIs; debug APK 288.6 → 273.8 MB).
- Good: one library to load and check (`tools/check-symbols.py`), and no load-order list to
  keep in sync.
- Good: calls into SDL, OpenAL and Ruby are direct calls, not PLT calls. Ruby's own `rb_*`
  calls also bind locally, because the symbols are no longer exported.
- Good: `--gc-sections` drops the parts of SDL, OpenAL and Ruby that nothing uses, and there is
  only one copy of libc++.
- Bad: a symbol clash between two static libraries is now a link error, or (with archives) a
  silent choice of the first definition. Each shared library used to keep its own copy.
- Bad: OpenAL needs a patch while the SDK CMake is older than 3.26. Re-check it when bumping the
  OpenAL pin. It can be dropped when CMake is upgraded.
- Bad: `libmain.map` must also list anything SDL looks up by name. Re-check it when bumping the
  SDL2 pin (ADR 0034 already says so for mkxp-z and SDL2).
- Neutral: runtime speed changes little. Drawing is GPU-bound and the frame rate is capped at 60.
  The gain is in startup time, size, and CPU time in the Ruby interpreter.

### Possible next step: LTO in release builds

Gradle passes `NDK_DEBUG=0` to ndk-build for the release variant, so `Application.mk` could add
`-flto=thin` to `APP_CFLAGS`/`APP_LDFLAGS` only then. That covers the code ndk-build compiles
(mkxp-z, SDL, PhysFS, Vorbis, …). Ruby, OpenAL, FluidSynth, pixman and iconv are pre-built by
the Makefile, and they would need a separate `-flto` build tree to take part.

### Verification

`make -C app/jni ABI=<abi> openal ruby` for all four ABIs, then `./gradlew assembleDebug`: the
APK has only `lib/<abi>/libmain.so`. `tools/check-symbols.py` PASS ×4. `llvm-nm -D
--defined-only` on x86_64 lists 54 symbols: `SDL_main`, `JNI_OnLoad` and the HIDAPI `Java_*`
natives. On `rpgtest` (x86_64), SDL registers its natives (`nativeSetupJNI()`), runs `SDL_main`
from `libmain.so`, OpenAL opens the OpenSL device, and Casia reaches its title (Ruby + zlib read
`Scripts.rxdata`; SDL_image and SDL_ttf draw the menu). Keyboard input then goes from New Game
to the "Watch intro?" choice.
