# mkxp-z engine -> libmain.so (SDL runs SDL_main from it). Built from UPSTREAM mkxp-z at the
# commit pinned in get_deps.sh (ADR 0001, 0013). Source lists and defines mirror upstream's
# src/meson.build + binding/meson.build for a non-Apple host; re-check them when bumping the pin.
LOCAL_PATH := $(call my-dir)/mkxp-z
MKXPZ_GEN := $(call my-dir)/gen-mkxp-z

ifeq ($(wildcard $(MKXPZ_GEN)/git-hash.h),)
$(error mkxp-z generated files missing: run "make -C app/jni mkxpz-gen")
endif

include $(CLEAR_VARS)

LOCAL_MODULE := main

# --- defines (upstream meson.build / src/meson.build / binding/meson.build) ---
LOCAL_CFLAGS := \
	-DMKXPZ_VERSION=\"2.4.2\" \
	-DHAVE_NANOSLEEP \
	-DMKXPZ_USE_GLES_BY_DEFAULT \
	-DMKXPZ_INIT_GL_LATER \
	-DMKXPZ_SSL \
	-DMKXPZ_ALCDEVICE=ALCdevice \
	-DMKXPZ_TTF_FONT=TTF_Font \
	-DMKXPZ_FLUIDSYNTH_SONAME=\"libfluidsynth.so\" \
	-fdeclspec \
	-Wno-non-virtual-dtor -Wno-reorder -Wno-uninitialized -Wno-unknown-pragmas \
	-Wno-undefined-var-template -Wno-delete-non-abstract-non-virtual-dtor
# Not defined, on purpose:
#  SHARED_FLUID         -> FluidSynth is dlopen()ed at runtime via MKXPZ_FLUIDSYNTH_SONAME;
#                          if absent, MIDI is disabled with a log line (follow-up: MIDI).
#  MKXPZ_MINIFFI        -> Win32API emulation; meaningless on Android (needs libffi too).
#  MKXPZ_HAVE_EXTRA_SHADERS / MKXPZ_CJK_FONT -> upstream defaults (off).
LOCAL_CPPFLAGS := -std=gnu++14

LOCAL_C_INCLUDES := \
	$(MKXPZ_GEN) \
	$(LOCAL_PATH)/binding \
	$(addprefix $(LOCAL_PATH)/src/, . audio crypto display display/gl display/libnsgif \
		display/libnsgif/utils etc filesystem filesystem/ghc input net system util \
		util/sigslot util/sigslot/adapter)

# --- sources: src/meson.build main_source (non-darwin) ---
LOCAL_SRC_FILES := $(addprefix src/, \
	main.cpp config.cpp eventthread.cpp settingsmenu.cpp sharedstate.cpp \
	audio/alstream.cpp audio/audio.cpp audio/audiostream.cpp audio/fluid-fun.cpp \
	audio/midisource.cpp audio/sdlsoundsource.cpp audio/soundemitter.cpp audio/vorbissource.cpp \
	crypto/rgssad.cpp \
	display/autotiles.cpp display/autotilesvx.cpp display/bitmap.cpp display/font.cpp \
	display/graphics.cpp display/plane.cpp display/sprite.cpp display/tilemap.cpp \
	display/tilemapvx.cpp display/viewport.cpp display/window.cpp display/windowvx.cpp \
	display/libnsgif/libnsgif.c display/libnsgif/lzw.c \
	display/gl/gl-debug.cpp display/gl/gl-fun.cpp display/gl/gl-meta.cpp display/gl/glstate.cpp \
	display/gl/scene.cpp display/gl/shader.cpp display/gl/texpool.cpp display/gl/tileatlas.cpp \
	display/gl/tileatlasvx.cpp display/gl/tilequad.cpp display/gl/vertex.cpp \
	util/iniconfig.cpp util/win-consoleutils.cpp \
	etc/etc.cpp etc/table.cpp \
	filesystem/filesystem.cpp filesystem/filesystemImpl.cpp \
	input/input.cpp input/keybindings.cpp \
	net/LUrlParser.cpp net/net.cpp \
	system/systemImpl.cpp)

# --- sources: binding/meson.build binding_source (no steam, no miniffi) ---
LOCAL_SRC_FILES += $(addprefix binding/, \
	binding-mri.cpp binding-util.cpp table-binding.cpp etc-binding.cpp bitmap-binding.cpp \
	font-binding.cpp graphics-binding.cpp input-binding.cpp sprite-binding.cpp \
	viewport-binding.cpp plane-binding.cpp window-binding.cpp tilemap-binding.cpp \
	audio-binding.cpp module_rpg.cpp filesystem-binding.cpp windowvx-binding.cpp \
	tilemapvx-binding.cpp http-binding.cpp)

LOCAL_SHARED_LIBRARIES := SDL2 SDL2_image SDL2_ttf SDL2_sound openal ruby
LOCAL_STATIC_LIBRARIES := theoraplay libtheora libvorbis libogg physfs pixman uchardet libiconv openssl
LOCAL_LDLIBS := -lGLESv2 -lz -llog -ldl -lm -landroid -latomic

include $(BUILD_SHARED_LIBRARY)
