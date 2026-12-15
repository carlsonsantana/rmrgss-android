# PhysicsFS (static): mkxp-z's virtual filesystem. ADR 0012, 0031.
# Platform sources for other OSes compile to nothing (guarded by PHYSFS_PLATFORM_*).
LOCAL_PATH := $(call my-dir)/physfs
include $(CLEAR_VARS)
LOCAL_MODULE := physfs
# Only ZIP besides plain folders (ADR 0031): RPG Maker's own .rgssad/.rgss2a/.rgss3a readers are
# mkxp-z's, and an RTP or patch can come as a zip. The other formats belong to other engines.
LOCAL_CFLAGS := \
	-DPHYSFS_SUPPORTS_ZIP=1 -DPHYSFS_SUPPORTS_7Z=0 -DPHYSFS_SUPPORTS_GRP=0 \
	-DPHYSFS_SUPPORTS_WAD=0 -DPHYSFS_SUPPORTS_HOG=0 -DPHYSFS_SUPPORTS_MVL=0 \
	-DPHYSFS_SUPPORTS_QPAK=0 -DPHYSFS_SUPPORTS_SLB=0 -DPHYSFS_SUPPORTS_ISO9660=0 \
	-DPHYSFS_SUPPORTS_VDF=0
LOCAL_EXPORT_C_INCLUDES := $(LOCAL_PATH)/src
LOCAL_SRC_FILES := $(patsubst $(LOCAL_PATH)/%,%,$(wildcard $(LOCAL_PATH)/src/*.c))
include $(BUILD_STATIC_LIBRARY)
