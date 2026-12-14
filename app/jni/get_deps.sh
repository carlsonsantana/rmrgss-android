#!/bin/bash
# Fetches the native sources into app/jni/: they are git submodules, each pinned by commit in
# this repo (.gitmodules lists them with their upstream versions; ADR 0025). Versions match the
# reference recipe's deps.json (BookerRues9/mkxp-z-android-reworked, GPL-3.0; ADR 0001, 0012).
#
# Use this, not `git submodule update --init --recursive` / `git clone --recurse-submodules`:
# it fetches depth-1 copies and starts only the nested submodules we build. OpenSSL's and
# SDL_image's nested ones (test suites, unused image libraries) are ~0.7 GB we never compile.
# Then it applies our patches to mkxp-z. Safe to run again (e.g. after a pin bump).
set -euo pipefail
cd "$(dirname "$0")"

# Our own submodules: every one under app/jni/ (all of them, at depth 1).
git -C ../.. submodule update --init --depth 1 -- app/jni

# Nested submodules that we build, and only those:
#   FluidSynth's gcem (header-only, needed by its CMake build; ADR 0021)
#   SDL_ttf's FreeType + HarfBuzz (compiled by SDL2_ttf/Android.mk)
git -C fluidsynth submodule update --init --depth 1 -- gcem
git -C SDL2_ttf   submodule update --init --depth 1 -- external/freetype external/harfbuzz

# Our patches on top of upstream mkxp-z (patches/mkxp-z/*.patch, ADR 0013). Idempotent:
# skipped if already applied, aborts loudly if a patch no longer applies (e.g. after a pin bump).
for p in patches/mkxp-z/*.patch; do
  [[ -e "$p" ]] || continue
  if git -C mkxp-z apply --reverse --check "../$p" 2>/dev/null; then
    echo "patch $(basename "$p"): already applied"
  elif git -C mkxp-z apply --check "../$p"; then
    git -C mkxp-z apply "../$p" && echo "patch $(basename "$p"): applied"
  else
    echo "patch $(basename "$p"): DOES NOT APPLY to mkxp-z $(git -C mkxp-z rev-parse --short HEAD)" >&2
    exit 1
  fi
done

git -C ../.. submodule status -- app/jni
echo "Done."
