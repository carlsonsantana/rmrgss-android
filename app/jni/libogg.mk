# libogg (static). Ported from the reworked recipe (GPL-3.0); ADR 0012.
LOCAL_PATH := $(call my-dir)/libogg
include $(CLEAR_VARS)
LOCAL_MODULE := libogg
LOCAL_CFLAGS := -ffast-math -fsigned-char
LOCAL_C_INCLUDES := $(LOCAL_PATH)/../generated $(LOCAL_PATH)/include
LOCAL_EXPORT_C_INCLUDES := $(LOCAL_C_INCLUDES)
LOCAL_SRC_FILES := src/bitwise.c src/framing.c
include $(BUILD_STATIC_LIBRARY)
