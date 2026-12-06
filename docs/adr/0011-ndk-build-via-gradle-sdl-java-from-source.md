# 0011. Build native code with ndk-build driven by Gradle; use SDL's Java glue from source

- Status: accepted
- Date: 2026-12-04

## Context and Problem Statement

M2 is the first native code: `libSDL2.so` plus a `libmain.so`. We must choose how native
code is compiled and packaged, and where SDL's Java classes (`org.libsdl.app.*`, which
`GameActivity` extends — ADR 0007) come from. This choice carries into M3/M4, when mkxp-z
and ~14 dependencies are added.

## Decision Drivers

- The reference recipe (ADR 0001) builds every dependency and mkxp-z as **ndk-build
  modules** (`Android.mk` + per-dep `*.mk`, `Application.mk`), driven by Gradle's
  `externalNativeBuild { ndkBuild }`. Matching it lets us port its `.mk` files directly.
- SDL2 ships a maintained `Android.mk`; no extra build glue needed.
- `c++_static` and 16 KB page alignment must apply to **every** `.so` (CLAUDE.md pitfalls).
- SDL's Java glue must match the native `libSDL2.so` version exactly (JNI signatures).

## Considered Options

1. ndk-build via Gradle `externalNativeBuild` (recipe's approach).
2. CMake via Gradle `externalNativeBuild` (SDL2 also supports CMake).
3. Build `.so` files outside Gradle (Makefile/meson) and drop them in `src/main/jniLibs/`.

For the Java glue: (a) copy `org/libsdl/app/*.java` into our tree, or (b) add SDL's
`android-project/app/src/main/java` as an extra Gradle `java.srcDirs` entry.

## Decision Outcome

Chosen: **option 1 + (b)**.
- `app/jni/Application.mk` sets `APP_STL := c++_static` and
  `APP_LDFLAGS := -Wl,-z,max-page-size=16384 -Wl,--gc-sections` (copied from the recipe);
  Gradle passes `APP_ABI` (from `abiFilters`) and `APP_PLATFORM` (from `minSdk`).
- `app/jni/Android.mk` includes `SDL2/Android.mk` and our modules. At M2 the `main` module
  is a smoke test (`app/jni/smoke/`); at M4 it is replaced by `mkxp-z.mk`.
- `app/jni/get_deps.sh` fetches pinned sources (SDL2 `release-2.32.10`, same as the recipe).
- SDL's Java sources are compiled straight from `app/jni/SDL2/android-project/...`, so
  bumping the SDL tag updates native and Java together.

Option 2 was rejected because we'd have to rewrite the recipe's ~14 `.mk` files. Option 3
was rejected because Gradle would no longer rebuild native code on change, and we'd have to
check alignment and STL by hand. For autotools-only deps like Ruby, M3 may still pre-build
static libraries with a Makefile and wrap them as `PREBUILT_STATIC_LIBRARY` modules, as the
recipe's `ruby.mk` does. That supplements this decision; it doesn't change it.

### Consequences

- Good: one command (`./gradlew assembleDebug`) builds native and Java; verified at M2 that
  both `.so` are x86_64 ELF64 with `LOAD` alignment `0x4000` and no `libc++_shared.so`.
- Good: SDL Java/native can't drift apart.
- Bad: `get_deps.sh` must be run before the first Gradle build (the Java srcDir and the
  `.mk` files live in fetched, gitignored trees).
- Bad: we inherit upstream SDL warnings (Java deprecation notes, one `-Wshorten-64-to-32`).
- Neutral: CLAUDE.md's original layout listed `src/main/jniLibs/`; that's no longer used.

## More Information

Related: 0001 (reference recipe), 0004 (x86_64 first), 0005 (NDK r25c), 0007 (SDLActivity).
