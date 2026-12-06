# PhysicsFS (static): mkxp-z's virtual filesystem. Flags from the reworked recipe; ADR 0012.
# Platform sources for other OSes compile to nothing (guarded by PHYSFS_PLATFORM_*).
LOCAL_PATH := $(call my-dir)/physfs
include $(CLEAR_VARS)
LOCAL_MODULE := physfs
# Note: the macro is PHYSFS_SUPPORTS_7Z (the recipe's PHYSFS_ARCHIVE_7Z is ignored by physfs).
LOCAL_CFLAGS := \
	-DPHYSFS_SUPPORTS_ZIP=1 -DPHYSFS_SUPPORTS_7Z=1 -DPHYSFS_SUPPORTS_GRP=0 \
	-DPHYSFS_SUPPORTS_WAD=1 -DPHYSFS_SUPPORTS_HOG=0 -DPHYSFS_SUPPORTS_MVL=0 \
	-DPHYSFS_SUPPORTS_QPAK=1 -DPHYSFS_SUPPORTS_SLB=0 -DPHYSFS_SUPPORTS_ISO9660=1 \
	-DPHYSFS_SUPPORTS_VDF=1
LOCAL_EXPORT_C_INCLUDES := $(LOCAL_PATH)/src
LOCAL_SRC_FILES := $(patsubst $(LOCAL_PATH)/%,%,$(wildcard $(LOCAL_PATH)/src/*.c))
include $(BUILD_STATIC_LIBRARY)
