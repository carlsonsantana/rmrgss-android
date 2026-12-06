# Wraps the libraries pre-built by app/jni/Makefile (build-$(ABI)/) as ndk-build modules.
# ndk-build can't compile these itself (autotools/CMake/Configure). ADR 0012.
PREBUILT_DIR := $(call my-dir)/build-$(TARGET_ARCH_ABI)

ifneq ($(words $(wildcard $(PREBUILT_DIR)/lib/libruby.so $(PREBUILT_DIR)/lib/libfluidsynth.a)),2)
$(error Pre-built deps missing for $(TARGET_ARCH_ABI): run "make -C app/jni ABI=$(TARGET_ARCH_ABI)")
endif

include $(CLEAR_VARS)
LOCAL_MODULE := pixman
LOCAL_SRC_FILES := $(PREBUILT_DIR)/lib/libpixman-1.a
LOCAL_EXPORT_C_INCLUDES := $(PREBUILT_DIR)/include/pixman-1
LOCAL_EXPORT_LDLIBS := -L$(PREBUILT_DIR)/lib -lcpufeatures
include $(PREBUILT_STATIC_LIBRARY)

include $(CLEAR_VARS)
LOCAL_MODULE := libiconv
LOCAL_SRC_FILES := $(PREBUILT_DIR)/lib/libiconv.a
LOCAL_EXPORT_C_INCLUDES := $(PREBUILT_DIR)/include
include $(PREBUILT_STATIC_LIBRARY)

include $(CLEAR_VARS)
LOCAL_MODULE := libcrypto
LOCAL_SRC_FILES := $(PREBUILT_DIR)/lib/libcrypto.a
LOCAL_EXPORT_C_INCLUDES := $(PREBUILT_DIR)/include
include $(PREBUILT_STATIC_LIBRARY)

include $(CLEAR_VARS)
LOCAL_MODULE := openssl
LOCAL_SRC_FILES := $(PREBUILT_DIR)/lib/libssl.a
LOCAL_EXPORT_C_INCLUDES := $(PREBUILT_DIR)/include
LOCAL_STATIC_LIBRARIES := libcrypto
include $(PREBUILT_STATIC_LIBRARY)

include $(CLEAR_VARS)
LOCAL_MODULE := openal
LOCAL_SRC_FILES := $(PREBUILT_DIR)/lib/libopenal.so
LOCAL_EXPORT_C_INCLUDES := $(PREBUILT_DIR)/include $(PREBUILT_DIR)/include/AL
include $(PREBUILT_SHARED_LIBRARY)

# Ruby puts config.h in an arch dir named after the host triple: find it.
RUBY_INC := $(PREBUILT_DIR)/include/ruby-3.1.0
RUBY_ARCH_INC := $(firstword $(wildcard $(RUBY_INC)/*-android*))
include $(CLEAR_VARS)
LOCAL_MODULE := ruby
LOCAL_SRC_FILES := $(PREBUILT_DIR)/lib/libruby.so
LOCAL_EXPORT_C_INCLUDES := $(RUBY_INC) $(RUBY_ARCH_INC)
include $(PREBUILT_SHARED_LIBRARY)

# FluidSynth (MIDI), static; linked into libmain.so with -DSHARED_FLUID like upstream (ADR 0021)
include $(CLEAR_VARS)
LOCAL_MODULE := fluidsynth
LOCAL_SRC_FILES := $(PREBUILT_DIR)/lib/libfluidsynth.a
LOCAL_EXPORT_C_INCLUDES := $(PREBUILT_DIR)/include
include $(PREBUILT_STATIC_LIBRARY)
