# SDL_ttf (static, linked into libmain.so: ADR 0035) + HarfBuzz (static, the submodule's Android.mk) + FreeType (static, our
# freetype.mk: ADR 0033). Replaces the submodule's own Android.mk, which always included
# external/freetype/Android.mk with every FreeType driver. Same module as before otherwise;
# the unused SDL2_ttf_static module is gone.
SDL_TTF_DIR := $(call my-dir)/SDL2_ttf
include $(call my-dir)/freetype.mk
include $(SDL_TTF_DIR)/external/harfbuzz/Android.mk

LOCAL_PATH := $(SDL_TTF_DIR)
include $(CLEAR_VARS)
LOCAL_MODULE := SDL2_ttf
LOCAL_SRC_FILES := SDL_ttf.c.neon
LOCAL_C_INCLUDES := $(LOCAL_PATH) $(LOCAL_PATH)/external/freetype/include \
	$(LOCAL_PATH)/external/harfbuzz/src
LOCAL_CFLAGS := -O2 -DTTF_USE_HARFBUZZ
LOCAL_STATIC_LIBRARIES := freetype harfbuzz SDL2_static
LOCAL_EXPORT_C_INCLUDES := $(LOCAL_C_INCLUDES)
include $(BUILD_STATIC_LIBRARY)
