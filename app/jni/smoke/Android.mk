LOCAL_PATH := $(call my-dir)

include $(CLEAR_VARS)

LOCAL_MODULE := main
LOCAL_SRC_FILES := main.c deps_check.c
# Links every dependency mkxp-z will use (same set as the recipe's mkxp-z.mk).
LOCAL_SHARED_LIBRARIES := SDL2 SDL2_image SDL2_ttf SDL2_sound openal ruby
LOCAL_STATIC_LIBRARIES := libogg libvorbis libtheora physfs pixman uchardet libiconv openssl
LOCAL_LDLIBS := -lGLESv1_CM -lGLESv2 -llog -landroid -lz

include $(BUILD_SHARED_LIBRARY)
