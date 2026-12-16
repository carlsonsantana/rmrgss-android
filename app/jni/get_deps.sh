#!/bin/bash
# Applies our patches to the native sources in app/jni/. The sources themselves are git
# submodules, each pinned by commit in this repo (.gitmodules; ADR 0025), and are fetched by git
# (ADR 0037):
#   git clone --recurse-submodules --shallow-submodules <repo-url>
#   git submodule update --init --recursive --depth 1     # in an existing checkout / after a pin bump
#
# patches/<dep>/*.patch applies to submodule <dep> (mkxp-z: ADR 0013; openal: ADR 0035).
# Idempotent: skipped if already applied, aborts loudly if a patch no longer applies (e.g. after
# a pin bump). Safe to run again.
set -euo pipefail
cd "$(dirname "$0")"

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

echo "Done."
