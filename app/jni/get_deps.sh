#!/bin/bash
# Fetches the native sources into app/jni/: they are git submodules, each pinned by commit in
# this repo (.gitmodules lists them with their upstream versions; ADR 0025). Versions match the
# reference recipe's deps.json (BookerRues9/mkxp-z-android-reworked, GPL-3.0; ADR 0001, 0012).
#
# Use this, not `git submodule update --init --recursive` / `git clone --recurse-submodules`:
# it fetches depth-1 copies and starts only the nested submodules we build. SDL_image's
# nested ones (unused image libraries) are a lot of source we never compile.
# Then it applies our patches (patches/<dep>/). Safe to run again (e.g. after a pin bump).
set -euo pipefail
cd "$(dirname "$0")"

# Our own submodules: every one under app/jni/ (all of them, at depth 1).
git -C ../.. submodule update --init --depth 1 -- app/jni

# Nested submodules that we build, and only those:
#   FluidSynth's gcem (header-only, needed by its CMake build; ADR 0021)
#   SDL_ttf's FreeType + HarfBuzz (compiled by SDL2_ttf/Android.mk)
git -C fluidsynth submodule update --init --depth 1 -- gcem
git -C SDL2_ttf   submodule update --init --depth 1 -- external/freetype external/harfbuzz

# Our patches on top of the upstream sources: patches/<dep>/*.patch applies to submodule <dep>
# (mkxp-z: ADR 0013; openal: ADR 0035). Idempotent: skipped if already applied, aborts loudly
# if a patch no longer applies (e.g. after a pin bump).
for p in patches/*/*.patch; do
  [[ -e "$p" ]] || continue
  dep=$(basename "$(dirname "$p")")
  if git -C "$dep" apply --reverse --check "../$p" 2>/dev/null; then
    echo "patch $dep/$(basename "$p"): already applied"
  elif git -C "$dep" apply --check "../$p"; then
    git -C "$dep" apply "../$p" && echo "patch $dep/$(basename "$p"): applied"
  else
    echo "patch $dep/$(basename "$p"): DOES NOT APPLY to $dep $(git -C "$dep" rev-parse --short HEAD)" >&2
    exit 1
  fi
done

git -C ../.. submodule status -- app/jni
echo "Done."
