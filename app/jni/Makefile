# Pre-builds the dependencies that ndk-build can't compile directly (autotools / CMake)
# into app/jni/build-$(ABI)/{lib,include}. ndk-build then wraps them as PREBUILT_* modules
# (prebuilt.mk). ADR 0012.
#
# Ported from BookerRues9/mkxp-z-android-reworked (GPL-3.0). ABIs: x86_64, arm64-v8a, x86,
# armeabi-v7a (ADR 0024). `make all-abis` builds the four in turn.
#
# Usage (from repo root):
#   tools/host-tools.sh                  # once: host bison, Ruby 3.1, gperf, Autoconf/automake for libiconv
#   git submodule update --init --recursive --depth 1   # once, unless cloned --recurse-submodules (ADR 0037)
#   make -C app/jni ABI=x86_64           # or arm64-v8a / x86 / armeabi-v7a
#   make -C app/jni all-abis             # all four
#   make -C app/jni patch                # only apply our patches (the targets above do it first)
#
# Patches in patches/<dep>/ are applied here too (ADR 0038), mkxp-z's included: ndk-build (Gradle)
# compiles mkxp-z, so run make before ./gradlew (needed anyway for the pre-built libs).

ROOT      := $(abspath $(CURDIR)/../..)
# The Android SDK: $ANDROID_HOME if set, else <repo>/android-sdk (override: make SDK=<dir>).
SDK       ?= $(or $(ANDROID_HOME),$(ROOT)/android-sdk)
NDK       ?= $(SDK)/ndk/25.2.9519653
TOOLCHAIN := $(NDK)/toolchains/llvm/prebuilt/linux-x86_64
CMAKE_BIN ?= $(SDK)/cmake/3.22.1/bin/cmake
HOST_TOOLS ?= $(ROOT)/host-tools
HOST_RUBY ?= $(HOST_TOOLS)/bin/ruby
# Autoconf 2.72 + automake 1.17 for libiconv's autogen.sh only (pixman uses the system ones)
HOST_AUTOTOOLS ?= $(HOST_TOOLS)/autotools
NPROC     := $(shell nproc 2>/dev/null || echo 4)

# minSdk of the app (app/build.gradle). Must match, or the libraries may use newer APIs.
API ?= 24
ABI ?= x86_64

ifeq ($(ABI), x86_64)
	HOST       := x86_64-linux-android
	CROSSFLAGS := -march=x86-64 -msse4.2 -mpopcnt
else ifeq ($(ABI), arm64-v8a)
	HOST       := aarch64-linux-android
	CROSSFLAGS := -march=armv8-a
else ifeq ($(ABI), x86)
	HOST       := i686-linux-android
	# The Android x86 ABI guarantees SSSE3 (NDK default for i686 too).
	CROSSFLAGS := -march=i686 -mssse3 -mfpmath=sse
else ifeq ($(ABI), armeabi-v7a)
	# configure's --host triple; the NDK's clang wrappers are named armv7a-linux-androideabi*.
	HOST       := arm-linux-androideabi
	CLANG_TRIPLE := armv7a-linux-androideabi
	CROSSFLAGS := -march=armv7-a -mthumb -mfloat-abi=softfp -mfpu=neon
else
$(error Unsupported ABI '$(ABI)' (use x86_64, arm64-v8a, x86 or armeabi-v7a))
endif
CLANG_TRIPLE ?= $(HOST)

PREFIX       := $(CLANG_TRIPLE)$(API)
BUILD_PREFIX := $(CURDIR)/build-$(ABI)
INCDIR       := $(BUILD_PREFIX)/include
LIBDIR       := $(BUILD_PREFIX)/lib
PKG_CONFIG_LIBDIR := $(LIBDIR)/pkgconfig
# Out-of-tree build dirs, so the same sources can be built for several ABIs.
OBJ          := $(CURDIR)/obj-$(ABI)

CC      := $(TOOLCHAIN)/bin/$(PREFIX)-clang
CXX     := $(TOOLCHAIN)/bin/$(PREFIX)-clang++
AR      := $(TOOLCHAIN)/bin/llvm-ar
NM      := $(TOOLCHAIN)/bin/llvm-nm
RANLIB  := $(TOOLCHAIN)/bin/llvm-ranlib
STRIP   := $(TOOLCHAIN)/bin/llvm-strip
OBJCOPY := $(TOOLCHAIN)/bin/llvm-objcopy
OBJDUMP := $(TOOLCHAIN)/bin/llvm-objdump
LD      := $(TOOLCHAIN)/bin/ld

# 16 KB page alignment (Android 15+ 16 KB devices) for anything linked here. What ships is static:
# libmain.so gets its alignment from Application.mk.
PAGE_LDFLAGS := -Wl,-z,max-page-size=16384

# Autotools deps (pixman, libiconv, Ruby): one section per function/object, so libmain.so's
# --gc-sections (Application.mk) can drop their unused code, like it does for the ndk-build
# modules. The CMake deps (OpenAL, FluidSynth) already get both flags from the NDK toolchain.
CFLAGS  := -O2 -fPIC -ffunction-sections -fdata-sections $(CROSSFLAGS) -DANDROID -I$(INCDIR)
LDFLAGS := -L$(LIBDIR) $(PAGE_LDFLAGS)

CMAKE_ARGS := \
	-DCMAKE_TOOLCHAIN_FILE="$(NDK)/build/cmake/android.toolchain.cmake" \
	-DANDROID_PLATFORM=$(API) \
	-DANDROID_ABI=$(ABI) \
	-DANDROID_STL=c++_static \
	-DCMAKE_INSTALL_PREFIX="$(BUILD_PREFIX)" \
	-DCMAKE_PREFIX_PATH="$(BUILD_PREFIX)" \
	-DCMAKE_BUILD_TYPE=Release \
	-DCMAKE_SHARED_LINKER_FLAGS="$(PAGE_LDFLAGS)" \
	-G "Unix Makefiles"

CONFIGURE_ENV := \
	CC="$(CC)" CXX="$(CXX)" AR="$(AR)" NM="$(NM)" RANLIB="$(RANLIB)" STRIP="$(STRIP)" \
	OBJCOPY="$(OBJCOPY)" OBJDUMP="$(OBJDUMP)" LD="$(LD)" \
	CFLAGS="$(CFLAGS)" CXXFLAGS="$(CFLAGS)" LDFLAGS="$(LDFLAGS)" \
	PKG_CONFIG_LIBDIR="$(PKG_CONFIG_LIBDIR)"

CONFIGURE_ARGS := --host=$(HOST) --prefix="$(BUILD_PREFIX)"

# Bionic before API 26 lacks getpwent()/nl_langinfo(): hide the headers from configure.
ifeq ($(shell test $(API) -ge 26; echo $$?), 1)
	CONFIGURE_ARGS += ac_cv_header_pwd_h=no ac_cv_header_langinfo_h=no
endif

export ANDROID_NDK_ROOT := $(NDK)
export ANDROID_NDK_HOME := $(NDK)
export PATH := $(TOOLCHAIN)/bin:$(HOST_TOOLS)/bin:$(PATH)

# OpenAL: OpenSL ES backend works on every supported Android version.
# Desktop backends are forced OFF and CMake gets our PKG_CONFIG_LIBDIR: otherwise it finds
# the host's desktop audio headers and builds a desktop backend into the Android .so (ADR 0012).
# No HRTF data, not even embedded: mkxp-z always creates its context with HRTF off (ADR 0030).
# Static, linked into libmain.so (ADR 0035).
OPENAL_ARGS := \
	-DLIBTYPE=STATIC -DCMAKE_POSITION_INDEPENDENT_CODE=ON \
	-DALSOFT_REQUIRE_OPENSL=ON \
	-DALSOFT_BACKEND_OBOE=OFF \
	-DALSOFT_BACKEND_PIPEWIRE=OFF -DALSOFT_BACKEND_PULSEAUDIO=OFF \
	-DALSOFT_BACKEND_JACK=OFF -DALSOFT_BACKEND_ALSA=OFF -DALSOFT_BACKEND_SNDIO=OFF \
	-DALSOFT_EXAMPLES=OFF -DALSOFT_UTILS=OFF \
	-DALSOFT_INSTALL_CONFIG=OFF -DALSOFT_INSTALL_HRTF_DATA=OFF -DALSOFT_EMBED_HRTF_DATA=OFF \
	-DALSOFT_INSTALL_AMBDEC_PRESETS=OFF -DALSOFT_INSTALL_EXAMPLES=OFF \
	-DALSOFT_INSTALL_UTILS=OFF

# FluidSynth (MIDI): static, every audio driver/backend OFF (mkxp-z only renders samples via
# fluid_synth_write_s16), "embedded" OS layer (no glib), no threads/OpenMP. Mirrors upstream
# mkxp-z's src/meson.build fluidsynth subproject options (ADR 0021).
FLUIDSYNTH_ARGS := \
	-DBUILD_SHARED_LIBS=OFF \
	-Dosal=embedded \
	-Denable-alsa=OFF -Denable-aufile=OFF -Denable-dbus=OFF -Denable-ipv6=OFF \
	-Denable-jack=OFF -Denable-ladspa=OFF -Denable-libinstpatch=OFF -Denable-libsndfile=OFF \
	-Denable-midishare=OFF -Denable-opensles=OFF -Denable-oboe=OFF -Denable-network=OFF \
	-Denable-oss=OFF -Denable-dsound=OFF -Denable-waveout=OFF -Denable-winmidi=OFF \
	-Denable-sdl2=OFF -Denable-sdl3=OFF -Denable-pulseaudio=OFF -Denable-pipewire=OFF \
	-Denable-readline=OFF -Denable-threads=OFF -Denable-openmp=OFF -Denable-unicode=OFF \
	-Denable-native-dls=OFF -Denable-systemd=OFF -Denable-coreaudio=OFF -Denable-coremidi=OFF \
	-Denable-framework=OFF -Denable-dart=OFF -Denable-kai=OFF \
	-DCMAKE_C_FLAGS=-DNDEBUG -DCMAKE_CXX_FLAGS=-DNDEBUG

RUBY_ARGS := \
	--prefix="$(BUILD_PREFIX)" \
	--with-baseruby="$(HOST_RUBY)" \
	--disable-shared \
	--enable-static \
	--enable-install-static-library \
	--disable-install-doc \
	--disable-rubygems \
	--disable-jit-support \
	--with-static-linked-ext \
	--with-out-ext=readline,dbm,gdbm,win32,win32ole,fiddle,openssl,socket,cgi/escape,coverage,io/console,pty,racc/cparse,ripper,syslog \
	--without-gmp

.PHONY: all all-abis patch init check-host pixman iconv openal fluidsynth ruby mkxpz-gen clean

all: patch pixman iconv openal fluidsynth ruby mkxpz-gen

ALL_ABIS := x86_64 arm64-v8a x86 armeabi-v7a
all-abis:
	for a in $(ALL_ABIS); do $(MAKE) ABI=$$a all || exit 1; done

# -------------------- our patches to the submodules (ADR 0038) --------------------
# patches/<dep>/*.patch applies to submodule <dep> (mkxp-z: ADR 0013; openal: ADR 0035).
# Checked on every run (git apply --check is fast), no stamp file: a submodule reset by
# `git submodule update --force` or a pin bump gets patched again. Silent when already applied;
# stops the build if a patch no longer applies (e.g. after a pin bump).
PATCHES := $(sort $(wildcard patches/*/*.patch))
patch:
	@for p in $(PATCHES); do \
		dep=$${p#patches/}; dep=$${dep%%/*}; \
		if git -C "$$dep" apply --reverse --check "../$$p" 2>/dev/null; then :; \
		elif git -C "$$dep" apply --check "../$$p"; then \
			git -C "$$dep" apply "../$$p" || exit 1; echo "patch $$p: applied"; \
		else \
			echo "patch $$p: DOES NOT APPLY to $$dep $$(git -C "$$dep" rev-parse --short HEAD)" >&2; \
			exit 1; \
		fi; \
	done

# -------------------- mkxp-z generated sources (ABI-independent) --------------------
# Embedded shaders/assets + git-hash.h that upstream's meson would generate (ADR 0013).
mkxpz-gen: patch
	python3 -I $(CURDIR)/gen_mkxpz.py

init:
	@mkdir -p $(LIBDIR) $(INCDIR) $(OBJ)

check-host:
	@test -x "$(HOST_RUBY)" || { echo "Missing host Ruby 3.1: run tools/host-tools.sh"; exit 1; }
	@test -x "$(HOST_TOOLS)/bin/bison" || { echo "Missing bison: run tools/host-tools.sh"; exit 1; }
	@test -x "$(CMAKE_BIN)" || { echo "Missing CMake at $(CMAKE_BIN)"; exit 1; }
	@test -x "$(HOST_TOOLS)/bin/gperf" -a -x "$(HOST_AUTOTOOLS)/bin/automake-1.17" || \
		{ echo "Missing gperf / automake 1.17: run tools/host-tools.sh"; exit 1; }

# -------------------- rebuild after a pin bump --------------------
# $(call head,<dep>): the submodule's HEAD file, which git rewrites on every checkout. As a
# prerequisite it rebuilds the library when its pin moves. The autotools deps have it on
# `configure`, so that is generated again too, and the .a follows. Changed flags (*_ARGS, CFLAGS)
# are not tracked: delete build-<abi>/lib/<lib>.a by hand.
head = $(shell git -C $(1) rev-parse --absolute-git-dir)/HEAD

# -------------------- pixman (autotools, static) --------------------
# mkxp-z uses only pixman's region functions (Bitmap's list of drawn rectangles); its drawing
# runs on the GPU. pixman's SIMD code only speeds up pixel operations (composite, fill, blit),
# which mkxp-z never calls, so the ARM SIMD/NEON assembly stays off: it would be dead code, and
# with it off pixman-arm.c needs no runtime CPU detection (NDK cpufeatures). Re-check if mkxp-z
# starts calling pixman_image_composite & co.
pixman: init $(LIBDIR)/libpixman-1.a
$(LIBDIR)/libpixman-1.a: pixman/configure
	rm -rf $(OBJ)/pixman && mkdir -p $(OBJ)/pixman
	cd $(OBJ)/pixman && $(CONFIGURE_ENV) \
		$(CURDIR)/pixman/configure $(CONFIGURE_ARGS) --enable-static --disable-shared \
		--disable-gtk --disable-libpng --disable-arm-simd --disable-arm-neon --disable-arm-a64-neon \
		--disable-arm-iwmmxt --disable-arm-iwmmxt2
	$(MAKE) -C $(OBJ)/pixman -j$(NPROC)
	$(MAKE) -C $(OBJ)/pixman install
pixman/configure: pixman/configure.ac $(call head,pixman)
	cd pixman && NOCONFIGURE=1 autoreconf -fi

# -------------------- libiconv (autotools, static) --------------------
iconv: init check-host $(LIBDIR)/libiconv.a
$(LIBDIR)/libiconv.a: libiconv/libcharset/configure
	rm -rf $(OBJ)/libiconv && mkdir -p $(OBJ)/libiconv
	cd $(OBJ)/libiconv && $(CONFIGURE_ENV) $(CURDIR)/libiconv/configure $(CONFIGURE_ARGS) \
		--enable-static --disable-shared --disable-nls
	$(MAKE) -C $(OBJ)/libiconv -j$(NPROC)
	$(MAKE) -C $(OBJ)/libiconv install
# The git checkout has no configure: generate it like the 1.18 release tarball was (Autoconf
# 2.72, automake 1.17, gperf; gnulib from our pinned submodule), once for all ABIs. It writes
# into the libiconv tree (`ignore = dirty` in .gitmodules). The HTML man pages it also generates
# would need groff -Thtml; we never ship them, so MAN2HTML=cat. libcharset's Makefile.devel
# names aclocal-1.16: its autogen.sh accepts 1.11..1.17, so it gets our aclocal-1.17 (ADR 0025).
# Target = the last file autogen.sh writes, so an interrupted bootstrap runs again.
libiconv/libcharset/configure: libiconv/configure.ac $(call head,libiconv) $(call head,gnulib)
	cd libiconv && PATH="$(HOST_AUTOTOOLS)/bin:$$PATH" GNULIB_SRCDIR="$(CURDIR)/gnulib" \
		MAKEFLAGS="MAN2HTML=cat ACLOCAL=aclocal-1.17" ./autogen.sh

# -------------------- OpenAL Soft (CMake, static) --------------------
openal: init check-host $(LIBDIR)/libopenal.a
# Rebuilt when its pin or its patches change; `| patch` = apply them first without forcing a rebuild.
$(LIBDIR)/libopenal.a: $(call head,openal) $(filter patches/openal/%,$(PATCHES)) | patch
	rm -rf $(OBJ)/openal && mkdir -p $(OBJ)/openal
	cd $(OBJ)/openal && PKG_CONFIG_LIBDIR="$(PKG_CONFIG_LIBDIR)" $(CMAKE_BIN) $(CURDIR)/openal $(CMAKE_ARGS) $(OPENAL_ARGS)
	$(MAKE) -C $(OBJ)/openal -j$(NPROC)
	$(MAKE) -C $(OBJ)/openal install

# -------------------- FluidSynth (CMake, static) --------------------
fluidsynth: init check-host $(LIBDIR)/libfluidsynth.a
$(LIBDIR)/libfluidsynth.a: $(call head,fluidsynth)
	rm -rf $(OBJ)/fluidsynth && mkdir -p $(OBJ)/fluidsynth
	cd $(OBJ)/fluidsynth && PKG_CONFIG_LIBDIR="$(PKG_CONFIG_LIBDIR)" $(CMAKE_BIN) $(CURDIR)/fluidsynth $(CMAKE_ARGS) $(FLUIDSYNTH_ARGS)
	$(MAKE) -C $(OBJ)/fluidsynth -j$(NPROC) libfluidsynth
	$(MAKE) -C $(OBJ)/fluidsynth install

# -------------------- Ruby 3.1 (mkxp-z branch; autotools, cross, static) --------------------
# No openssl ext: no RGSS runtime has OpenSSL, games never need it (ADR 0026).
# No socket ext: no RGSS runtime has sockets, and the app has no INTERNET permission (ADR 0028).
# No developer/terminal exts (cgi/escape coverage io/console pty racc/cparse ripper syslog):
# no RGSS runtime has them and no game needs them (ADR 0036). objspace stays: mkxp-z's
# kgl2_wrap.rb preload requires it (ADR 0039).
# Static, linked into libmain.so (ADR 0035). libruby-static.a holds only the interpreter, with
# dummy Init_ext/Init_enc (dmyext.o, dmyenc.o); the static C extensions and encodings stay in
# the build tree for the `ruby` executable. libruby-android.a = all of them in one archive:
# the interpreter minus the dummies, ext/extinit.o + every ext/*/*.a (exts.mk's EXTOBJS),
# enc/encinit.o + enc/libenc.a + enc/libtrans.a (ENCOBJS).
RUBY_A := $(LIBDIR)/libruby-android.a
ruby: init check-host $(RUBY_A)
$(RUBY_A): ruby/configure
	rm -rf $(OBJ)/ruby && mkdir -p $(OBJ)/ruby
	cd $(OBJ)/ruby && LIBS="-latomic" \
		$(CONFIGURE_ENV) $(CURDIR)/ruby/configure $(CONFIGURE_ARGS) $(RUBY_ARGS)
	$(MAKE) -C $(OBJ)/ruby -j$(NPROC)
	# install-local + install-ext, NOT "install": that also downloads the bundled gems
	# (over plain HTTP, since the host Ruby has no openssl) and we never ship them.
	$(MAKE) -C $(OBJ)/ruby install-local install-ext
	cd $(OBJ)/ruby && rm -f $@.tmp && cp libruby-static.a $@.tmp && \
		$(AR) d $@.tmp dmyext.o dmyenc.o && \
		exts=$$(printf 'print-%%:\n\t@echo $$($$*)\n' | $(MAKE) -s -f exts.mk -f - print-EXTOBJS) && \
		$(AR) q $@.tmp ext/extinit.o enc/encinit.o && \
		$(AR) qL $@.tmp $$(echo $$exts | tr ' ' '\n' | grep '\.a$$') enc/libenc.a enc/libtrans.a && \
		$(RANLIB) $@.tmp && mv $@.tmp $@
ruby/configure: ruby/configure.ac $(call head,ruby)
	cd ruby && PATH="$(HOST_TOOLS)/bin:$$PATH" autoreconf -fi

clean:
	rm -rf $(OBJ) $(BUILD_PREFIX)
