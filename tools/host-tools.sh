#!/bin/bash
# Builds the host (build-machine) tools that the Android cross-compile needs but a typical
# build machine lacks, into ./host-tools (gitignored). No root needed. ADR 0012.
#   - bison 3.8.2   : Ruby from git ships parse.y, not the generated parse.c
#   - Ruby 3.1.7    : (no openssl ext: system OpenSSL is too new for 3.1 and the host
#                     Ruby only runs build scripts) cross-compiling Ruby requires a host ("base") Ruby of the SAME
#                     minor version as the target (mkxp-z's Ruby 3.1 branch)
# Usage: tools/host-tools.sh        then: export PATH="$PWD/host-tools/bin:$PATH"
set -euo pipefail
ROOT="$(cd "$(dirname "$0")/.." && pwd)"
PREFIX="$ROOT/host-tools"
SRC="$PREFIX/src"
JOBS="$(nproc)"
mkdir -p "$SRC"

BISON_VER=3.8.2
BISON_SHA256=9bba0214ccf7f1079c5d59210045227bcf619519840ebfa80cd3849cff5a5bf2
RUBY_VER=3.1.7
RUBY_SHA256=0556acd69f141ddace03fa5dd8d76e7ea0d8f5232edf012429579bcdaab30e7b

fetch() { # <url> <file> <sha256>
  local url="$1" file="$2" sum="$3"
  [[ -f "$SRC/$file" ]] || curl -sSL -o "$SRC/$file" "$url"
  echo "$sum  $SRC/$file" | sha256sum -c --quiet - || { echo "checksum FAILED: $file"; rm -f "$SRC/$file"; exit 1; }
}

if [[ ! -x "$PREFIX/bin/bison" ]]; then
  fetch "https://ftp.gnu.org/gnu/bison/bison-$BISON_VER.tar.xz" "bison-$BISON_VER.tar.xz" "$BISON_SHA256"
  rm -rf "$SRC/bison-$BISON_VER" && tar -xf "$SRC/bison-$BISON_VER.tar.xz" -C "$SRC"
  (cd "$SRC/bison-$BISON_VER" && ./configure -q --prefix="$PREFIX" --disable-nls && make -s -j"$JOBS" && make -s install)
fi
"$PREFIX/bin/bison" --version | head -1

if [[ ! -x "$PREFIX/bin/ruby" ]]; then
  fetch "https://cache.ruby-lang.org/pub/ruby/3.1/ruby-$RUBY_VER.tar.gz" "ruby-$RUBY_VER.tar.gz" "$RUBY_SHA256"
  rm -rf "$SRC/ruby-$RUBY_VER" && tar -xf "$SRC/ruby-$RUBY_VER.tar.gz" -C "$SRC"
  # Ruby 3.1 predates GCC 15's C23 default (bool/true/false keywords) -> force gnu17.
  (cd "$SRC/ruby-$RUBY_VER" && CFLAGS="-O2 -std=gnu17" ./configure -q --prefix="$PREFIX" \
      --disable-install-doc --disable-install-rdoc --without-gmp \
      --with-out-ext=openssl,fiddle,readline,dbm,gdbm,win32,win32ole \
      && make -s -j"$JOBS" && make -s install)
fi
"$PREFIX/bin/ruby" --version
