# SDL_image (static, linked into libmain.so: ADR 0035): decodes the game's pictures. Replaces the submodule's own Android.mk,
# which turned on every loader (TGA, LBM, PCX, PNM, SVG, XCF, XPM, XV, QOI, …); ADR 0032.
# RPG Maker's picture formats are PNG, JPG and BMP: PNG/JPG through the built-in stb_image,
# BMP through IMG_bmp.c. GIF stays: mkxp-z calls IMG_isGIF to send GIFs to its own libnsgif.
# IMG.c references every IMG_is*/IMG_Load*_RW, so all sources are compiled; without its
# LOAD_* define a loader builds as a stub returning 0/NULL. Saving (Bitmap#to_file) keeps PNG
# (miniz) and JPG (tinyjpeg), on by default.
LOCAL_PATH := $(call my-dir)/SDL2_image
include $(CLEAR_VARS)
LOCAL_MODULE := SDL2_image
LOCAL_SRC_FILES := \
	src/IMG.c src/IMG_avif.c src/IMG_bmp.c src/IMG_gif.c src/IMG_jpg.c src/IMG_jxl.c \
	src/IMG_lbm.c src/IMG_pcx.c src/IMG_png.c src/IMG_pnm.c src/IMG_qoi.c src/IMG_stb.c \
	src/IMG_svg.c src/IMG_tga.c src/IMG_tif.c src/IMG_webp.c src/IMG_WIC.c src/IMG_xcf.c \
	src/IMG_xpm.c src/IMG_xv.c
LOCAL_C_INCLUDES := $(LOCAL_PATH)/include
LOCAL_CFLAGS := -DUSE_STBIMAGE -DLOAD_PNG -DLOAD_JPG -DLOAD_BMP -DLOAD_GIF
LOCAL_EXPORT_C_INCLUDES := $(LOCAL_PATH)/include
LOCAL_STATIC_LIBRARIES := SDL2_static
include $(BUILD_STATIC_LIBRARY)
