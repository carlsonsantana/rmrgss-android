#!/bin/bash
# Builds the host (build-machine) tools that the Android cross-compile needs but a typical
# build machine lacks, into ./host-tools (gitignored). No root needed. ADR 0012.
#   - bison 3.8.2   : Ruby from git ships parse.y, not the generated parse.c
#   - Ruby 3.1.7    : (no openssl ext: system OpenSSL is too new for 3.1 and the host
#                     Ruby only runs build scripts) cross-compiling Ruby requires a host ("base") Ruby of the SAME
#                     minor version as the target (mkxp-z's Ruby 3.1 branch)
#   - libiconv from git ships no configure (ADR 0025). Its autogen.sh needs the versions the
#     1.18 release was generated with, which are older than a current distro's:
#       gperf 3.2                      -> host-tools/bin
#       Autoconf 2.72 + automake 1.17  -> host-tools/autotools/bin (own prefix: not on the
#                                         Makefile's PATH, so pixman keeps the system autotools)
# Every tarball is SHA-256 pinned (each was GPG-verified against the GNU keyring when pinned).
# Usage: tools/host-tools.sh        (app/jni/Makefile finds the tools there by itself)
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
GPERF_VER=3.2
GPERF_SHA256=e0ddadebb396906a3e3e4cac2f697c8d6ab92dffa5d365a5bc23c7d41d30ef62
AUTOCONF_VER=2.72
AUTOCONF_SHA256=ba885c1319578d6c94d46e9b0dceb4014caafe2490e437a0dbca3f270a223f5a
AUTOMAKE_VER=1.17
AUTOMAKE_SHA256=8920c1fc411e13b90bf704ef9db6f29d540e76d232cb3b2c9f4dc4cc599bd990
AUTOTOOLS="$PREFIX/autotools"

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

if [[ ! -x "$PREFIX/bin/gperf" ]]; then
  fetch "https://ftp.gnu.org/gnu/gperf/gperf-$GPERF_VER.tar.gz" "gperf-$GPERF_VER.tar.gz" "$GPERF_SHA256"
  rm -rf "$SRC/gperf-$GPERF_VER" && tar -xf "$SRC/gperf-$GPERF_VER.tar.gz" -C "$SRC"
  (cd "$SRC/gperf-$GPERF_VER" && ./configure -q --prefix="$PREFIX" && make -s -j"$JOBS" && make -s install)
fi
"$PREFIX/bin/gperf" --version | head -1

if [[ ! -x "$AUTOTOOLS/bin/autoconf" ]]; then
  fetch "https://ftp.gnu.org/gnu/autoconf/autoconf-$AUTOCONF_VER.tar.xz" "autoconf-$AUTOCONF_VER.tar.xz" "$AUTOCONF_SHA256"
  rm -rf "$SRC/autoconf-$AUTOCONF_VER" && tar -xf "$SRC/autoconf-$AUTOCONF_VER.tar.xz" -C "$SRC"
  (cd "$SRC/autoconf-$AUTOCONF_VER" && ./configure -q --prefix="$AUTOTOOLS" && make -s -j"$JOBS" && make -s install)
fi
"$AUTOTOOLS/bin/autoconf" --version | head -1

if [[ ! -x "$AUTOTOOLS/bin/automake-$AUTOMAKE_VER" ]]; then
  fetch "https://ftp.gnu.org/gnu/automake/automake-$AUTOMAKE_VER.tar.xz" "automake-$AUTOMAKE_VER.tar.xz" "$AUTOMAKE_SHA256"
  rm -rf "$SRC/automake-$AUTOMAKE_VER" && tar -xf "$SRC/automake-$AUTOMAKE_VER.tar.xz" -C "$SRC"
  # automake's configure checks for the Autoconf just built
  (cd "$SRC/automake-$AUTOMAKE_VER" && PATH="$AUTOTOOLS/bin:$PATH" ./configure -q --prefix="$AUTOTOOLS" \
      && make -s -j"$JOBS" && make -s install)
fi
"$AUTOTOOLS/bin/automake-$AUTOMAKE_VER" --version | head -1
