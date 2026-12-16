# 0037. Fetch the native sources with a recursive clone

- Status: accepted (supersedes how ADR 0025 fetches the submodules; the submodules themselves stay).
  Amended by ADR 0038: `get_deps.sh` is gone, the Makefile applies the patches.
- Date: 2026-12-16

## Context and Problem Statement

Since ADR 0025 the native sources are git submodules, but `app/jni/get_deps.sh` fetched them:
`git submodule update --init --depth 1` for `app/jni`, then only the nested submodules we build
(`fluidsynth/gcem`, `SDL2_ttf/external/{freetype,harfbuzz}`), then our patches. The docs said
never to use `--recursive`. The user wants the standard git way instead: clone with
`--recurse-submodules`, and no custom fetch logic in the script.

## Decision Drivers

- Setup with plain, well-known git commands; a fresh clone is ready to build without a script.
- Keep every source pinned by commit (ADR 0025) and our patches applied (ADR 0013, 0035).

## Considered Options

1. Keep `get_deps.sh` fetching a chosen subset of the nested submodules.
2. **Recursive clone; `get_deps.sh` only applies the patches.**

## Decision Outcome

Chosen option: **2**, the user's choice.

- Fresh clone: `git clone --recurse-submodules --shallow-submodules <url>`.
  Existing checkout, or after a pull that moves a pin: `git submodule update --init --recursive --depth 1`.
  `--shallow-submodules` / `--depth 1` matter for the nested submodules: ours are `shallow = true`
  in `.gitmodules`, but SDL_image's and FluidSynth's are not.
- `get_deps.sh` keeps the name and only applies `patches/<dep>/*.patch` (idempotent, as before).
  The "missing" errors in `app/build.gradle` and `gen_mkxpz.py` print the
  `git submodule update` command.

### Verification (2026-12-16)

`git clone --recurse-submodules --shallow-submodules` of this repo into an empty directory:
exit 0, every submodule and nested submodule checked out at its pinned commit, in ~11 min
(GNU Savannah answered one HTTP 500 for gnulib; git's retry got it). The new `get_deps.sh` then
applied all five patches.

### Consequences

- Good: standard git workflow; no custom fetch code to keep up.
- Bad: the clone also pulls nested submodules we never build. Measured: the clone is 2.4 GB on
  disk, `app/jni` 1.2 GB of it. The unused part is about 630 MB: SDL_image's 8 optional image
  libraries (213 MB, with libjxl's own nested testdata and third-party trees), FluidSynth's
  `test/manual` test data (416 MB, with nested SoundFont test sets) and freetype's `dlg` (1 MB).
  libiconv's nested `gnulib` has no commit recorded, so git skips it.
- Bad: a nested submodule upstream adds later is fetched too, unasked.
- Neutral: the patches are still a separate step (`app/jni/get_deps.sh`), since git can't apply
  them on checkout.

## More Information

- ADR 0025 (sources as submodules, pins, licenses), 0013 and 0035 (patches).
