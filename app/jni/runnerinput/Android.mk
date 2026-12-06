# librunnerinput.so: lets the touch pad press keys that no Android keycode maps to (ADR 0019).
LOCAL_PATH := $(call my-dir)
include $(CLEAR_VARS)
LOCAL_MODULE           := runnerinput
LOCAL_SRC_FILES        := runner_input.c
LOCAL_SHARED_LIBRARIES := SDL2
include $(BUILD_SHARED_LIBRARY)
