# FreeType (static, linked into SDL2_ttf): replaces SDL_ttf's external/freetype/Android.mk,
# which compiled every font driver (ADR 0033). mkxp-z opens only .ttf and .otf files from the
# game's Fonts/ (src/filesystem/filesystem.cpp) and its embedded .ttf fonts, so we keep:
# truetype + sfnt (TrueType), cff + psaux/pshinter/psnames (.otf with CFF outlines), autofit,
# smooth (anti-aliased) and raster (monochrome: Font#solid renders with FT_RENDER_MODE_MONO),
# gzip (sfnt's WOFF reader, FT_CONFIG_OPTION_USE_ZLIB). Gone: bdf, pcf, pfr, type1, cid, type42,
# winfonts, sdf, svg, bzip2, lzw, cache and their base/ API wrappers. The registered modules
# are listed in generated/freetype/ftmodule.h.
LOCAL_PATH := $(call my-dir)/SDL2_ttf/external/freetype
include $(CLEAR_VARS)
LOCAL_MODULE := freetype
LOCAL_SRC_FILES := \
	src/base/ftbase.c src/base/ftbbox.c src/base/ftbitmap.c src/base/ftdebug.c \
	src/base/ftfstype.c src/base/ftgasp.c src/base/ftglyph.c src/base/ftinit.c \
	src/base/ftmm.c src/base/ftstroke.c src/base/ftsynth.c src/base/ftsystem.c \
	src/base/fttype1.c \
	src/autofit/autofit.c src/cff/cff.c src/gzip/ftgzip.c src/psaux/psaux.c \
	src/pshinter/pshinter.c src/psnames/psmodule.c src/raster/raster.c src/sfnt/sfnt.c \
	src/smooth/smooth.c src/truetype/truetype.c
LOCAL_C_INCLUDES := $(LOCAL_PATH)/../../../generated/freetype $(LOCAL_PATH)/include \
	$(LOCAL_PATH)/../harfbuzz/src
LOCAL_CFLAGS := -DFT2_BUILD_LIBRARY -DFT_CONFIG_MODULES_H='<ftmodule.h>' \
	-DFT_CONFIG_OPTION_USE_HARFBUZZ -Os -DFT_PUBLIC_FUNCTION_ATTRIBUTE=
LOCAL_EXPORT_C_INCLUDES := $(LOCAL_PATH)/include
include $(BUILD_STATIC_LIBRARY)
