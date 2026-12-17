# 0012. Pre-build autotools/CMake deps with a Makefile; build host tools locally

- Status: accepted
- Date: 2026-12-04

## Context and Problem Statement

M3 cross-compiles all of mkxp-z's native dependencies for Android. ndk-build (ADR 0011) can
compile plain C/C++ sources, but several dependencies need their own build systems:
autotools (pixman, libiconv, Ruby), CMake (OpenAL Soft), OpenSSL's `Configure`. In addition,
cross-compiling Ruby needs a **host Ruby of the same minor version (3.1)** and **bison**
(the git branch ships `parse.y`, not `parse.c`). A build machine usually has a newer Ruby (or
none) and may lack bison, and installing either system-wide needs root.

## Decision Drivers

- Stay close to the reference recipe (ADR 0001) so its fixes and versions carry over.
- Every `.so` must be x86_64 (later arm64-v8a), `c++_static`, 16 KB aligned.
- Builds must be reproducible and must not pull unverified code.
- No root required: host tools live in the repo (like `build-tools-venv`).

## Considered Options

- **A.** Recipe split: `app/jni/Makefile` pre-builds autotools/CMake/OpenSSL deps into
  `app/jni/build-$(ABI)/`; ndk-build wraps them as `PREBUILT_*` modules; simple C/C++ deps
  (ogg, vorbis, theora, uchardet, physfs, SDL2_image/ttf/sound) are ndk-build modules.
- **B.** Write `Android.mk` files for every dependency, including Ruby and OpenSSL
  (would mean hand-maintaining generated `config.h` files for each ABI).
- **C.** Build everything with one CMake superbuild.
- Host tools: system packages (needs root) / Docker (recipe) / **build locally**.

## Decision Outcome

Chosen: **A**, plus **host tools built locally by `tools/host-tools.sh`** into `./host-tools/`
(gitignored): bison 3.8.2 (GPG-verified against the GNU keyring, then SHA-256 pinned) and
Ruby 3.1.7 (SHA-256 from ruby-lang.org).

Versions are pinned in `app/jni/get_deps.sh` and match the recipe's `deps.json`:
libogg 1.3.6, libvorbis 1.3.7, libtheora 1.1.1, libiconv 1.18 (GPG-verified + SHA-256),
uchardet 0.0.8, pixman 0.42.2, physfs 3.2.0, OpenAL Soft 1.24.3, SDL2 2.32.10,
SDL2_image 2.8.12, SDL2_ttf 2.24.0, SDL2_sound 2.0.6, OpenSSL 3.5.9, Ruby `mkxp-z-3.1.7`.

Changes from the recipe (all verified at M3). Each entry gives the change, then **why**:
- **Out-of-tree builds** (`obj-$(ABI)/`). *Why:* the recipe configures inside the source
  tree, so building a second ABI (arm64-v8a at M8) means cleaning first, and leftover files
  from one ABI can leak into another. Separate build dirs let one checkout serve every ABI.
- **`API=24` and 64-bit ABIs only** (recipe: API 19/21, four ABIs). *Why:* the pre-built
  libraries must target the same API level as the app's `minSdk` (24, ADR 0010). A library
  built for a higher API may call functions that older devices lack (crash at load time). A
  lower one leaves bionic features unused for no gain. The 32-bit ABIs are out of scope
  (ADR 0004: x86_64 now, arm64-v8a at M8).
- **OpenAL: desktop backends forced off, and CMake given our own `PKG_CONFIG_LIBDIR`.**
  *What happened:* CMake ran the host's pkg-config, found the build machine's desktop audio
  headers and compiled a desktop backend into the Android `libopenal.so`. *Why it matters:* (1) the
  library's contents depended on which packages the build machine happened to have, so builds
  weren't reproducible; (2) desktop headers were mixed into an Android binary, and a mismatch
  there can miscompile silently; (3) the backend is dead code on Android (there's no
  desktop audio library to load), so it only adds size and confusing startup probing. Only OpenSL
  (+ WaveFile/Null) is wanted.
- **Ruby: `make install-local install-ext` instead of `make install`.** *What happened:*
  `make install` downloaded 15 "bundled gems" (rake, minitest, …) over **plain HTTP**: the host
  Ruby has no openssl, so Ruby's downloader falls back from HTTPS. *Why it matters:* code
  fetched over unauthenticated HTTP can be swapped in transit (supply-chain risk). It also makes
  the build depend on the network and on rubygems.org being up, and we never ship those gems
  anyway (mkxp-z only links `libruby.so`). Verified: the new install step does no downloads.
- **Ruby: `--disable-jit-support`.** *Why:* Ruby 3.1's MJIT works by running a C compiler at
  runtime. Android has no C compiler, so MJIT can never work there. Disabling it removes dead
  code and the build-time MJIT header generation.
- **Host Ruby: `-std=gnu17`, no openssl ext.** *Why:* GCC 15+ defaults to C23, where
  `bool`/`true`/`false` are keywords, and that breaks Ruby 3.1's older C code. Current
  OpenSSL releases are too new for Ruby 3.1's openssl ext. The host Ruby only runs build
  scripts, so it doesn't need openssl (but see the gem download above).
- **physfs: `PHYSFS_SUPPORTS_7Z` instead of the recipe's `PHYSFS_ARCHIVE_7Z`.** *Why:*
  physfs reads only `PHYSFS_SUPPORTS_*`, so the recipe's flag did nothing. *Actual impact:*
  none on behaviour. Unset `PHYSFS_SUPPORTS_7Z` falls back to the default (enabled), so 7z
  support was on either way. The fix makes the flag correct and explicit, so that if someone
  later sets it to 0 to disable 7z, it actually works.
- **theora: define `OC_X86_ASM` (+ `OC_X86_64_ASM` on x86_64).** *Why:* the recipe compiles
  theora's `lib/x86/*.c` SIMD files but never defines these macros, so those files compile to
  nothing and theora runs its slower plain-C paths. Theora decodes mkxp-z's video playback,
  so x86 builds would decode video more slowly for no reason. These are the same defines
  theora's own configure script sets.
- **ogg: write one generated header (`config_types.h`) instead of vendoring the recipe's
  "preconfigured" headers.** *Why:* we compared them, and all but `config_types.h` are
  byte-for-byte copies of upstream headers. Vendored copies go stale silently when a library
  version is bumped (header and library would then disagree). Using upstream `include/`
  directly keeps them in step, and the one generated header is trivial (fixed-width typedefs).

### Consequences

- Good: verified on the x86_64 emulator. All 7 `.so` and all 14 `.a` files are ELF64 x86-64,
  every `.so` has LOAD alignment 0x4000, and none needs `libc++_shared` or a host library.
  The on-device check (`app/jni/smoke/deps_check.c`) calls into every library and runs Ruby
  code (Zlib, Marshal, Shift_JIS, OpenSSL): **14/14 pass**.
- Good: zlib, openssl, stringio and the other C extensions are linked statically into
  `libruby.so`. RPG Maker XP needs Zlib to read `Scripts.rxdata`.
- Bad: three build steps before Gradle (`host-tools.sh`, `get_deps.sh`, `make`). The
  `prebuilt.mk` guard fails early with a clear message if `make` wasn't run.
- Bad / follow-up: **Ruby's pure-Ruby standard library (`lib/**/*.rb`) is not on the
  device**; only the C extensions are. `require 'set'` or `OpenSSL::Digest::SHA256`, which are
  defined in `.rb` files, fail. mkxp-z and stock RGSS scripts don't need them. If a game does,
  ship the needed `.rb` files as assets (decide at M5/M6).
  *Resolved by ADR 0040 (2026-12-17):* the standard library ships as game assets.
- Licensing: the Makefile and `.mk` files are ported from the reworked recipe, which is
  **GPL-3.0**, so they carry GPL-3.0. mkxp-z itself is GPL-2.0-or-later, so the shipped app
  must be GPL-compatible anyway (GPL-3.0 for the combined work). Revisit before any public
  release (M8).

## More Information

Related: 0001 (reference recipe), 0004 (x86_64 first), 0005 (NDK r25c), 0011 (ndk-build).
Build: `tools/host-tools.sh && app/jni/get_deps.sh && make -C app/jni ABI=x86_64`.
