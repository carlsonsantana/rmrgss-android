# uchardet (static, C++): text encoding detection. ADR 0012.
LOCAL_PATH := $(call my-dir)/uchardet
include $(CLEAR_VARS)
LOCAL_MODULE := uchardet
LOCAL_C_INCLUDES := $(LOCAL_PATH)/src
LOCAL_EXPORT_C_INCLUDES := $(LOCAL_PATH)/src
LOCAL_SRC_FILES := $(patsubst $(LOCAL_PATH)/%,%, \
	$(wildcard $(LOCAL_PATH)/src/*.cpp) $(wildcard $(LOCAL_PATH)/src/LangModels/*.cpp))
include $(BUILD_STATIC_LIBRARY)
