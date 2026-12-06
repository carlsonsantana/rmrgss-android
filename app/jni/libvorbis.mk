# libvorbis + vorbisfile + vorbisenc (static). Ported from the reworked recipe; ADR 0012.
LOCAL_PATH := $(call my-dir)/libvorbis
include $(CLEAR_VARS)
LOCAL_MODULE := libvorbis
LOCAL_CFLAGS := -ffast-math -fsigned-char
LOCAL_C_INCLUDES := $(LOCAL_PATH)/include $(LOCAL_PATH)/lib
LOCAL_EXPORT_C_INCLUDES := $(LOCAL_PATH)/include
# lib/ also holds test/tool programs with main(): leave those out.
VORBIS_EXCLUDE := barkmel.c psytune.c tone.c misc.c
LOCAL_SRC_FILES := $(filter-out $(addprefix lib/,$(VORBIS_EXCLUDE)), \
	$(patsubst $(LOCAL_PATH)/%,%,$(wildcard $(LOCAL_PATH)/lib/*.c)))
LOCAL_STATIC_LIBRARIES := libogg
include $(BUILD_STATIC_LIBRARY)
