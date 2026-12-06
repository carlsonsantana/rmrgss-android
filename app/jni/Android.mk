# Top-level ndk-build script (ADR 0011, 0012). Each dependency contributes its own module(s).
L_PATH := $(call my-dir)

# Built from source by ndk-build
include $(L_PATH)/SDL2/Android.mk
include $(L_PATH)/SDL2_image/Android.mk
include $(L_PATH)/SDL2_ttf/Android.mk
include $(L_PATH)/SDL2_sound/Android.mk
include $(L_PATH)/libogg.mk
include $(L_PATH)/libvorbis.mk
include $(L_PATH)/libtheora.mk
include $(L_PATH)/uchardet.mk
include $(L_PATH)/physfs.mk
include $(L_PATH)/theoraplay.mk

# Pre-built by app/jni/Makefile: pixman, libiconv, OpenSSL, OpenAL, Ruby
include $(L_PATH)/prebuilt.mk

# libmain.so = the mkxp-z engine (ADR 0013).
# The M2/M3 smoke test (app/jni/smoke/) can replace it for debugging: swap the two lines.
include $(L_PATH)/mkxp-z.mk

# Touch pad helper: F13-F20 key events for the RPG Maker buttons (ADR 0019)
include $(L_PATH)/runnerinput/Android.mk
# include $(L_PATH)/smoke/Android.mk
