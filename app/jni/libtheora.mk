# libtheora 1.1 (static), x86 SIMD on x86/x86_64. Ported from the reworked recipe; ADR 0012.
LOCAL_PATH := $(call my-dir)/libtheora
include $(CLEAR_VARS)
LOCAL_MODULE := libtheora
LOCAL_CFLAGS := -ffast-math -fsigned-char \
	-Wno-parentheses -Wno-shift-op-parentheses -Wno-shift-negative-value
LOCAL_C_INCLUDES := $(LOCAL_PATH)/include $(LOCAL_PATH)/lib
LOCAL_EXPORT_C_INCLUDES := $(LOCAL_PATH)/include
# encode.c / encoder_disabled.c are alternatives to the real encoder sources.
THEORA_EXCLUDE := encode.c encoder_disabled.c
LOCAL_SRC_FILES := $(filter-out $(addprefix lib/,$(THEORA_EXCLUDE)), \
	$(patsubst $(LOCAL_PATH)/%,%,$(wildcard $(LOCAL_PATH)/lib/*.c)))
# x86 SIMD: the OC_X86_* defines are required (as theora's configure sets them); without
# them these sources compile to nothing, as happened in the reference recipe (ADR 0012).
ifneq ($(filter x86 x86_64,$(TARGET_ARCH_ABI)),)
	LOCAL_CFLAGS += -DOC_X86_ASM
	LOCAL_C_INCLUDES += $(LOCAL_PATH)/lib/x86
	LOCAL_SRC_FILES += lib/x86/mmxencfrag.c lib/x86/mmxfdct.c lib/x86/mmxfrag.c \
		lib/x86/mmxidct.c lib/x86/mmxstate.c lib/x86/x86enc.c lib/x86/x86state.c
	ifeq ($(TARGET_ARCH_ABI),x86_64)
		LOCAL_CFLAGS += -DOC_X86_64_ASM
		LOCAL_SRC_FILES += lib/x86/sse2fdct.c
	endif
endif
LOCAL_STATIC_LIBRARIES := libogg
include $(BUILD_STATIC_LIBRARY)
