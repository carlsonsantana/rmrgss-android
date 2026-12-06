# theoraplay (static): Theora+Vorbis video decoder used by mkxp-z's Graphics.play_movie.
# Mirrors upstream mkxp-z's subprojects/packagefiles/theoraplay/meson.build (thread=allowed). ADR 0013.
LOCAL_PATH := $(call my-dir)/theoraplay
include $(CLEAR_VARS)
LOCAL_MODULE := theoraplay
LOCAL_CFLAGS := -DTHEORAPLAY_ONLY_SINGLE_THREADED=0
LOCAL_SRC_FILES := theoraplay.c
LOCAL_EXPORT_C_INCLUDES := $(LOCAL_PATH)
LOCAL_STATIC_LIBRARIES := libtheora libvorbis libogg
include $(BUILD_STATIC_LIBRARY)
