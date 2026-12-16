# 0025. Native sources as git submodules pinned by commit

- Status: accepted (changes how ADR 0011, 0012, 0013 and 0021 fetch their sources); how the
  submodules are fetched is superseded by ADR 0037 (recursive clone, `get_deps.sh` only patches)
- Date: 2026-12-14

## Context and Problem Statement

`app/jni/get_deps.sh` fetched every native source itself: `git clone --depth 1 -b <tag>` for
most dependencies, release tarballs with a SHA-256 for libiconv, theoraplay, FluidSynth + gcem,
and raw downloads for the SoundFont. Only mkxp-z was pinned by commit. Tags can be moved and
Ruby was pinned by a **branch** (`mkxp-z-3.1.7`), so a later fetch could build different code
without any change in this repo. The user asked whether git submodules would be better, and
whether the license allows them.

## Decision Drivers

- Reproducible builds: every source pinned to an exact commit, recorded in this repo.
- License: we must not redistribute anything we shouldn't, and the GPL/LGPL source offer for
  the APK must stay possible.
- Keep the clone small and the setup to one script.
- Keep upstream mkxp-z + small patches (ADR 0013), not a fork.

## Considered Options

1. Keep `get_deps.sh` fetching, but pin each git clone by commit.
2. **Git submodules for every source, `get_deps.sh` reduced to init + patches.**
3. Vendor the sources (copy them into the repo).

## Decision Outcome

Chosen option: **2**.

**License:** a submodule stores only a URL and a commit id, not the code. Legally it's the same
as a download script. The duties come from distributing the APK (GPL/LGPL corresponding source),
and neither approach meets them on its own. GitHub's automatic "Source code" archives leave out
submodule contents, so a release must publish its own source bundle with the fetched submodules
(README "Credits"). Option 3 would redistribute every dependency from this repo: more license
notices to carry and a much bigger repo, for nothing the pins don't already give.

**Before deciding we tested** that each host serves a depth-1 fetch of an exact commit (what a
shallow submodule needs): GitHub, freedesktop GitLab and GNU Savannah all do, for all 19 sources
and the nested ones we use. The depth-1 `.git` sizes run from 0.2 MB (theoraplay) to 69 MB
(SoundFont) and 53 MB (OpenSSL).

**What changed:**

- **`.gitmodules`**: 19 submodules under `app/jni/`, all `shallow = true` and `ignore = dirty`.
  The comment above each names the upstream release. The commits are the ones the old tags and
  branches pointed to, so the code is unchanged.
  - `ignore = dirty`: our mkxp-z patches and in-tree generated files (pixman's autoreconf,
    libiconv's autogen) don't show in `git status`. This is the same as before, when these trees
    were gitignored.
  - theoraplay and FluidSynth come from git at the commits of the tarballs upstream mkxp-z's
    `.wrap` files pin. gcem is FluidSynth's own nested submodule, at exactly the old
    `GCEM_REVISION`.
  - GeneralUser GS is the author's repo at the old pinned commit. Gradle ships only
    `GeneralUser-GS.sf2` and `documentation/LICENSE.txt` (renamed `GeneralUser-GS-LICENSE.txt`),
    not the demo MIDIs and docs.
- **`get_deps.sh`** runs `git submodule update --init --depth 1` for `app/jni`. It then starts only
  the nested submodules we build (`fluidsynth/gcem`, `SDL2_ttf/external/{freetype,harfbuzz}`) and
  applies the patches. A plain `--recursive` would also pull OpenSSL's 12 test-suite submodules
  and SDL_image's 8 optional image libraries: about 0.7 GB at depth 1, none of it compiled.
  SDL_image's `Android.mk` defaults every `SUPPORT_*` external library to false.
- **libiconv from git** has no `configure`. It's generated the way the 1.18 release was:
  - A new `gnulib` submodule, at `stable-202501`. libiconv's own `gitsub.sh` follows gnulib
    master, which isn't reproducible.
  - `tools/host-tools.sh` now builds **gperf 3.2**, plus **Autoconf 2.72 and automake 1.17** into
    `host-tools/autotools`. libiconv's `autogen.sh` rejects newer versions than these. They get
    their own prefix, kept off the Makefile's PATH, so pixman's `autoreconf` keeps the system
    autotools. The tarballs were GPG-verified against the GNU keyring when pinned, and are
    SHA-256 pinned.
  - The Makefile rule `libiconv/libcharset/configure` runs `autogen.sh` once for all ABIs. Its
    target is the last file `autogen.sh` writes, so an interrupted bootstrap runs again.
    `MAN2HTML=cat` avoids needing groff for HTML man pages we never ship, and libcharset's
    `aclocal-1.16` becomes our `aclocal-1.17` (its `autogen.sh` accepts 1.11 to 1.17).
- `gen_mkxpz.py` checks for `mkxp-z/meson.build`, not just the directory: an uninitialised
  submodule is an empty directory.

### Verification (2026-12-14, clean build)

Fetched sources, host-tools, `build-<abi>`/`obj-<abi>`, `gen-mkxp-z` and `app/build` were all
moved aside first, then rebuilt from scratch.

- Every new tree has the same files as the old fetch (`diff -r`, without `.git`). The only
  exceptions are files the old builds had generated in-tree, and freetype's unused `dlg`
  subproject, which the old `--recurse-submodules` clone had pulled in. The SoundFont and its
  license are byte-identical.
- `make -C app/jni all-abis`: of the 10 pre-built libraries per ABI, 8 are **byte-identical** to
  the old build, including **`libiconv.a` and `libcharset.a`**, built from our own generated
  `configure`. `libcrypto.a` differs only in OpenSSL's "built on" date. `libruby.so` has
  identical `.text`, `.rodata`, `.data` and dynamic symbols, and differs only in a few bytes of
  debug info, which the APK strips.
- `./gradlew assembleDebug` (four ABIs): same 2060 APK entries, and every native library is the
  same size. `check-symbols.py`: PASS.
- `rpgtest` (x86_64), fresh install: the game extracts (2026 files) and the engine starts
  (RGSS1, OpenAL 1.24.3, path cache). Title → New Game → intro choice → first map with dialogue.
  No FluidSynth / SoundFont errors.

### Consequences

- Good: every source is pinned by commit in this repo. A bump is a reviewed gitlink change, and
  tools like Dependabot can propose bumps.
- Good: no more hand-pinned tarball hashes. All sources come from public git commits, which
  gives a clear record for the source offer.
- Good: no version-specific workarounds left for tarballs vs. git (gcem placement, SoundFont
  download).
- Bad: `--recursive` / `clone --recurse-submodules` works but downloads ~0.7 GB we don't need;
  `get_deps.sh` is the documented way.
- Bad: three more host tools to build in `host-tools.sh` (gperf, Autoconf 2.72, automake 1.17).
- Bad: GNU Savannah is slow: ~25 s for libiconv and ~50 s for gnulib, at depth 1.
- Bad: the `SDL2_VERSION=... ./get_deps.sh` style overrides are gone. To try another version,
  check it out in the submodule.

## More Information

- Pins and their releases: `.gitmodules`. Bump procedure: comment at its top.
- ADR 0012 (host tools, pre-built deps), 0013 (mkxp-z + patches), 0021 (FluidSynth, SoundFont).
