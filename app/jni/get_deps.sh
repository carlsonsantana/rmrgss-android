#!/bin/bash
# Fetches the native dependencies (git clones / tarballs) into app/jni/ (all gitignored).
# Versions are pinned below, matching the reference recipe's deps.json
# (BookerRues9/mkxp-z-android-reworked, GPL-3.0; ADR 0001, 0012).
# Override one with e.g.:  SDL2_VERSION=release-2.32.8 ./get_deps.sh
set -euo pipefail
cd "$(dirname "$0")"

: "${LIBOGG_VERSION:=v1.3.6}"
: "${LIBVORBIS_VERSION:=v1.3.7}"
: "${LIBTHEORA_VERSION:=v1.1.1}"          # 1.2 changed the build
: "${LIBICONV_VERSION:=1.18}"
: "${LIBICONV_SHA256:=3b08f5f4f9b4eb82f151a7040bfd6fe6c6fb922efe4b1659c66ea933276965e8}"
: "${UCHARDET_VERSION:=v0.0.8}"
: "${PIXMAN_VERSION:=pixman-0.42.2}"      # 0.43+ dropped autotools
: "${PHYSFS_VERSION:=release-3.2.0}"
: "${OPENAL_VERSION:=1.24.3}"             # 1.25 needs C++20 (newer NDK)
: "${SDL2_VERSION:=release-2.32.10}"
: "${SDL2_IMAGE_VERSION:=release-2.8.12}"
: "${SDL2_TTF_VERSION:=release-2.24.0}"
: "${SDL2_SOUND_VERSION:=v2.0.6}"
: "${OPENSSL_VERSION:=openssl-3.5.9}"     # 3.5 LTS
: "${RUBY_VERSION_BRANCH:=mkxp-z-3.1.7}"  # mkxp-z's patched Ruby 3.1
# mkxp-z itself: upstream dev pinned by commit (last tag v2.4.2 is from 2023; ADR 0013)
: "${MKXPZ_COMMIT:=a8f9d9ee331034b7778d0f6c3a5603de8b87388f}"   # 2026-11-22
# theoraplay: same pinned tarball + hash as upstream mkxp-z's subprojects/theoraplay.wrap
: "${THEORAPLAY_COMMIT:=ec1aad1ee43592f216946cdc03b1ee4c4e1e2e59}"
: "${THEORAPLAY_SHA256:=f1f29e5cb8b0bc08c95be843832294c38a1efa1dddb31ec214d23982db2fcddb}"
# FluidSynth (MIDI): same tarball + hash as upstream mkxp-z's subprojects/fluidsynth.wrap (ADR 0021)
: "${FLUIDSYNTH_VERSION:=2.5.7}"
: "${FLUIDSYNTH_SHA256:=ce27840221ab00dd59bf27e85ecbba480c6c2a7c9fbec4243658f68f59c07f4a}"
# gcem (header-only, FluidSynth build dep): the revision + hash FluidSynth's FindGCEM.cmake pins
: "${GCEM_REVISION:=012ae73c6d0a2cb09ffe86475f5c6fba3926e200}"
: "${GCEM_SHA256:=28159274c54e9640354852e172d10d88eb159f4e7f2fea42edbcd20105ed3526}"
# SoundFont shipped with the game: GeneralUser GS v2.0.3 (free to redistribute; ADR 0021)
: "${SOUNDFONT_COMMIT:=684543d5e5efaef08d02be50dcda8d552478fa60}"
: "${SOUNDFONT_SHA256:=9575028c7a1f589f5770fccc8cff2734566af40cd26ed836944e9a5152688cfe}"
: "${SOUNDFONT_LICENSE_SHA256:=7b32efefdf95ce38a043799f0659853ddc00fbaa14d8c50f0aca16b9b8b405be}"

GIT_ARGS="-q -c advice.detachedHead=false --single-branch --depth 1"

clone() { # <dir> <tag-or-branch> <url> [extra git args]
  local dir="$1" tag="$2" url="$3"; shift 3
  if [[ -d "$dir" ]]; then
    echo "$dir: present"
  else
    echo "Downloading $dir ($tag)..."
    git clone $GIT_ARGS "$@" -b "$tag" "$url" "$dir"
  fi
}

clone libogg     "$LIBOGG_VERSION"     https://github.com/xiph/ogg
clone libvorbis  "$LIBVORBIS_VERSION"  https://github.com/xiph/vorbis
clone libtheora  "$LIBTHEORA_VERSION"  https://github.com/xiph/theora

# GNU libiconv: release tarball (ships the generated configure script)
if [[ -d libiconv ]]; then
  echo "libiconv: present"
else
  echo "Downloading libiconv ($LIBICONV_VERSION)..."
  f="libiconv-$LIBICONV_VERSION.tar.gz"
  curl -sSL -o "$f" "https://ftp.gnu.org/pub/gnu/libiconv/$f"
  echo "$LIBICONV_SHA256  $f" | sha256sum -c --quiet - || { echo "checksum FAILED: $f"; rm -f "$f"; exit 1; }
  tar -xzf "$f" && mv "libiconv-$LIBICONV_VERSION" libiconv && rm -f "$f"
fi

clone uchardet   "$UCHARDET_VERSION"   https://gitlab.freedesktop.org/uchardet/uchardet.git
clone pixman     "$PIXMAN_VERSION"     https://gitlab.freedesktop.org/pixman/pixman.git
clone physfs     "$PHYSFS_VERSION"     https://github.com/icculus/physfs
clone openal     "$OPENAL_VERSION"     https://github.com/kcat/openal-soft
clone SDL2       "$SDL2_VERSION"       https://github.com/libsdl-org/SDL
# SDL2_image: built-in stb_image (PNG/JPG) + SDL's BMP, no submodules needed
clone SDL2_image "$SDL2_IMAGE_VERSION" https://github.com/libsdl-org/SDL_image
# SDL2_ttf: needs FreeType + HarfBuzz from its submodules
clone SDL2_ttf   "$SDL2_TTF_VERSION"   https://github.com/libsdl-org/SDL_ttf --recurse-submodules --shallow-submodules
clone SDL2_sound "$SDL2_SOUND_VERSION" https://github.com/icculus/SDL_sound
clone openssl    "$OPENSSL_VERSION"    https://github.com/openssl/openssl
clone ruby       "$RUBY_VERSION_BRANCH" https://github.com/mkxp-z/ruby

# mkxp-z at an exact commit (git can't "clone -b <sha>", so init + fetch that one commit)
if [[ -d mkxp-z ]]; then
  echo "mkxp-z: present ($(git -C mkxp-z rev-parse --short HEAD))"
else
  echo "Downloading mkxp-z ($MKXPZ_COMMIT)..."
  git init -q mkxp-z
  git -C mkxp-z remote add origin https://github.com/mkxp-z/mkxp-z
  git -C mkxp-z fetch -q --depth 1 origin "$MKXPZ_COMMIT"
  git -C mkxp-z -c advice.detachedHead=false checkout -q FETCH_HEAD
fi

if [[ -d theoraplay ]]; then
  echo "theoraplay: present"
else
  echo "Downloading theoraplay ($THEORAPLAY_COMMIT)..."
  f="theoraplay-$THEORAPLAY_COMMIT.tar.gz"
  curl -sSL -o "$f" "https://github.com/icculus/theoraplay/archive/$THEORAPLAY_COMMIT.tar.gz"
  echo "$THEORAPLAY_SHA256  $f" | sha256sum -c --quiet - || { echo "checksum FAILED: $f"; rm -f "$f"; exit 1; }
  tar -xzf "$f" && mv "theoraplay-$THEORAPLAY_COMMIT" theoraplay && rm -f "$f"
fi

fetch() { # <url> <file> <sha256>: download + verify, delete on mismatch
  curl -sSL -o "$2" "$1"
  echo "$3  $2" | sha256sum -c --quiet - || { echo "checksum FAILED: $2"; rm -f "$2"; exit 1; }
}

if [[ -d fluidsynth ]]; then
  echo "fluidsynth: present"
else
  echo "Downloading fluidsynth ($FLUIDSYNTH_VERSION) + gcem..."
  f="fluidsynth-$FLUIDSYNTH_VERSION.tar.gz"
  fetch "https://github.com/FluidSynth/fluidsynth/archive/refs/tags/v$FLUIDSYNTH_VERSION.tar.gz" "$f" "$FLUIDSYNTH_SHA256"
  tar -xzf "$f" && rm -f "$f"
  # FindGCEM.cmake looks in <src>/gcem/include; CMake 3.22 can't auto-download it
  g="gcem-$GCEM_REVISION.zip"
  fetch "https://github.com/kthohr/gcem/archive/$GCEM_REVISION.zip" "$g" "$GCEM_SHA256"
  rm -rf "fluidsynth-$FLUIDSYNTH_VERSION/gcem"
  python3 -I -m zipfile -e "$g" "fluidsynth-$FLUIDSYNTH_VERSION/" && rm -f "$g"
  mv "fluidsynth-$FLUIDSYNTH_VERSION/gcem-$GCEM_REVISION" "fluidsynth-$FLUIDSYNTH_VERSION/gcem"
  mv "fluidsynth-$FLUIDSYNTH_VERSION" fluidsynth
fi

if [[ -f soundfont/GeneralUser-GS.sf2 ]]; then
  echo "soundfont: present"
else
  echo "Downloading GeneralUser GS SoundFont ($SOUNDFONT_COMMIT)..."
  mkdir -p soundfont
  base="https://raw.githubusercontent.com/mrbumpy409/GeneralUser-GS/$SOUNDFONT_COMMIT"
  fetch "$base/documentation/LICENSE.txt" soundfont/GeneralUser-GS-LICENSE.txt "$SOUNDFONT_LICENSE_SHA256"
  fetch "$base/GeneralUser-GS.sf2" soundfont/GeneralUser-GS.sf2.part "$SOUNDFONT_SHA256"
  mv soundfont/GeneralUser-GS.sf2.part soundfont/GeneralUser-GS.sf2
fi

# Our patches on top of upstream mkxp-z (patches/mkxp-z/*.patch, ADR 0013). Idempotent:
# skipped if already applied, aborts loudly if a patch no longer applies (e.g. after a pin bump).
for p in patches/mkxp-z/*.patch; do
  [[ -e "$p" ]] || continue
  if git -C mkxp-z apply --reverse --check "../$p" 2>/dev/null; then
    echo "patch $(basename "$p"): already applied"
  elif git -C mkxp-z apply --check "../$p"; then
    git -C mkxp-z apply "../$p" && echo "patch $(basename "$p"): applied"
  else
    echo "patch $(basename "$p"): DOES NOT APPLY to mkxp-z $MKXPZ_COMMIT" >&2; exit 1
  fi
done

echo "Done."
