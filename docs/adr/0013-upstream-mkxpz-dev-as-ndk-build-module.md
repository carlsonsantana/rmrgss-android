# 0013. Build upstream mkxp-z `dev` branch (pinned commit) as an ndk-build module, with minimal patches

- Status: accepted
- Date: 2026-12-04

## Context and Problem Statement

M4 links the mkxp-z engine as `libmain.so`. ADR 0001 says we build **upstream** mkxp-z, not a
prebuilt port. Looking at upstream and the reference recipe revealed:

- Upstream's branches: **`dev`** (default branch, the only active one), **`release`**
  (= tag v2.4.2, May 2023), `autobuild` (2023) and `symphony-of-war` (a game-specific
  branch). There is no `master`.
- Upstream's last release, **v2.4.2, is from May 2023**. `dev` is 538+ commits ahead and
  uses a completely different build: a meson superbuild that builds every dependency as a
  subproject (including FluidSynth, ANGLE and mesa).
- Upstream CI builds Windows/Linux/macOS, **not Android**. Master does know about Android
  (defaults to GLES there and skips desktop audio), but nobody tests it.
- The reference recipe's `app/jni/mkxp-z/` is **a fork of v2.4.2**: 147/199 files identical
  to v2.4.2, but ~5,000 changed lines in 52 files plus ~2,700 new lines (touch overlay, game
  picker, Android/"portable" bindings). Against dev only 52 files are still identical.

So we must choose (1) which upstream revision, (2) how to build it, (3) how to carry the
Android changes it needs.

## Decision Drivers

- ADR 0001: upstream, not a fork. Keep our delta small, visible and re-appliable.
- Reuse the M3 dependency build (ADR 0011/0012); don't run two parallel dependency builds.
- Get GLES/Android fixes and MIDI (FluidSynth) support from upstream rather than writing
  them ourselves.
- Every change must be verified on the emulator (milestone rule).

## Considered Options

Revision: **(a) `dev` pinned to a commit**; (b) tag v2.4.2 / the `release` branch (same
commit); (c) the recipe's fork.
Build: **(i) ndk-build module listing upstream's sources**; (ii) upstream's meson superbuild
cross-compiled for Android.
Changes: **(x) small patch files applied by `get_deps.sh`**; (y) a fork repository.

## Decision Outcome

Chosen: **(a) + (i) + (x)**.

**(a) dev @ `a8f9d9ee` (2026-11-22)**, pinned in `get_deps.sh`. *Why:* dev already
knows Android (GLES by default, `SHARED_FLUID`-less FluidSynth loading by SONAME) and has 3.5
years of fixes. v2.4.2 would mean redoing the recipe's large fork. The recipe's GLES-looking
shader diffs turned out to be whole-file line-ending changes, not fixes. *Risk accepted:*
dev is untested on Android, so we find and fix issues ourselves (that's what the patches
are for).

**(i) `app/jni/mkxp-z.mk`** compiles upstream's sources against the M3 libraries. *Why:*
upstream's superbuild would rebuild every dependency a second way (its own wraps and
versions) and add ANGLE/mesa/X11/Wayland machinery that's irrelevant on Android. ndk-build
keeps one dependency build (ADR 0012) and gets `c++_static` + 16 KB alignment for free
(ADR 0011). *Cost:* the source list and defines are copied from upstream's
`src/meson.build` / `binding/meson.build` and must be re-checked when the pin moves (noted in
the `.mk` header). The module is named `main` → `libmain.so`.

Generated files: `app/jni/gen_mkxpz.py` (run by `make -C app/jni`) writes
`gen-mkxp-z/*.xxd` with **upstream's own `embedtool.py`** (identical array names), reading
the shader/asset lists **from upstream's meson.build files**, so a pin bump can't silently
drift. It also writes `git-hash.h`. Upstream defaults are kept: no xBRZ (GPLv3 extra shader),
no CJK font (liberation.ttf). theoraplay is fetched as the exact tarball + SHA-256 that
upstream's wrap pins, and built by `theoraplay.mk`.

Defines (mirroring upstream meson for Android): `MKXPZ_VERSION="2.4.2"`, `HAVE_NANOSLEEP`,
`MKXPZ_USE_GLES_BY_DEFAULT`, `MKXPZ_INIT_GL_LATER`, `MKXPZ_SSL`, `MKXPZ_ALCDEVICE=ALCdevice`,
`MKXPZ_TTF_FONT=TTF_Font`, `MKXPZ_FLUIDSYNTH_SONAME="libfluidsynth.so"`, `-fdeclspec`.
Deliberately **not** defined:
- `SHARED_FLUID`: without it, mkxp-z `dlopen`s FluidSynth at runtime and, if absent, logs
  "Midi playback is disabled" and carries on. *Why:* M4 needs no FluidSynth, and MIDI stays
  a separate, later decision (open follow-up).
- `MKXPZ_MINIFFI`: Win32API emulation for calling Windows DLLs. *Why:* meaningless on
  Android, and it would require libffi.

**(x) Patches in `app/jni/patches/mkxp-z/`**, applied idempotently by `get_deps.sh`, which
aborts loudly if one stops applying after a pin bump. *Why:* the delta stays small,
reviewable and attributable, and could be upstreamed. Each patch fixes an issue found on the
emulator:
- `0001-null-safe-getDefaultGameRoot.patch`: `SDL_GetBasePath()` returns NULL on Android
  (SDL2 doesn't support it there). Upstream passed it straight to `std::string`, so it
  crashed with a SIGSEGV in `strlen` on startup. Now it falls back to `"."`. Platform-neutral.
- `0002-android-physfs-init-null-argv0.patch`: on Android, PhysFS reinterprets `argv0` as a
  `PHYSFS_AndroidInit*`, so mkxp-z's real `argv[0]` string made it dereference garbage
  (SIGSEGV in `PHYSFS_init`). We pass `NULL`, which PhysFS documents as valid. It only
  affects PhysFS's base/pref dirs, which mkxp-z doesn't use (it uses `SDL_GetPrefPath`).

Game location (Java, not a patch): `GameActivity` sets `SRCDIR=<filesDir>/game` before SDL
starts. Upstream already reads `$SRCDIR` on `__linux__` (which includes Android) before
falling back to the base path. *Why:* no engine change needed, and it's where ADR 0008
extracts the game.

Verification gate: `tools/check-symbols.py` (new). For every `.so` in the APK, every strong
undefined symbol must be provided by its `DT_NEEDED` libraries, using the APK's own libs or
the NDK's **API-24** system stubs. *Why:* the emulator is API 30, so a symbol that only exists
on newer Android would load fine in testing and crash on minSdk devices. The tool found
`getentropy` (API 28+). It is weak and checked for NULL at runtime by OpenSSL, so it's
allowed and reported. A negative run at API 21 correctly flags real misses.

### Consequences

- Good (verified on `rpgtest`): `libmain.so` = mkxp-z (12.8 MB, x86-64, 16 KB aligned,
  `SDL_main` exported). `check-symbols.py` passes at API 24. The engine boots: RGSS1, OpenAL
  "ALC_SOFT_pause_device", **OpenGL ES 3.0** context, PhysFS path cache, MIDI gracefully
  disabled. With no game installed it shows its proper message box ("No script file has been
  specified…"), and OK shuts it down cleanly.
- Bad: the source list/defines are a manual mirror of upstream meson (re-check on every bump).
- Bad: dev is a moving, unreleased target. We pin by commit, so bumping is deliberate.
- Follow-ups surfaced: no default font ("Primary font not found: Arial", falls back to the
  embedded Liberation); MIDI (FluidSynth + SoundFont) still open; Ruby's pure-Ruby stdlib is
  absent (ADR 0012).

## More Information

Related: 0001 (upstream), 0007 (SDLActivity), 0008 (filesDir), 0011 (ndk-build), 0012 (deps).
The M2/M3 smoke test stays in `app/jni/smoke/` and can be swapped back in via `Android.mk`.

**Update (2026-12-12):** the smoke test was removed. Its last run (x86_64, unchanged sources)
passed 14/14; the game itself and `tools/check-symbols.py` cover the same ground day to day.
If a dependency breaks, write a targeted check for that problem (the old one is in git history).
