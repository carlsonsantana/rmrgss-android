# Top-level ndk-build script (ADR 0011, 0012). Each dependency contributes its own module(s).
L_PATH := $(call my-dir)

# Built from source by ndk-build
include $(L_PATH)/SDL2/Android.mk
include $(L_PATH)/SDL2_image.mk
include $(L_PATH)/SDL2_ttf.mk
include $(L_PATH)/SDL2_sound.mk
include $(L_PATH)/libogg.mk
include $(L_PATH)/libvorbis.mk
include $(L_PATH)/libtheora.mk
include $(L_PATH)/uchardet.mk
include $(L_PATH)/physfs.mk
include $(L_PATH)/theoraplay.mk

# Pre-built by app/jni/Makefile: pixman, libiconv, OpenAL, FluidSynth, Ruby
include $(L_PATH)/prebuilt.mk

# libmain.so = the mkxp-z engine (ADR 0013).
include $(L_PATH)/mkxp-z.mk

# Gate (ADR 0044): right after libmain.so is linked, check-symbols.py checks that it loads on
# minSdk (APP_PLATFORM, which Gradle passes from minSdk), matches its ABI and is 16 KB aligned.
# The stamp is written only when the check passes: after a failure libmain.so stays up to date
# (for inspection) but the check runs again on every build until it passes. Gradle builds the
# goal `main`; a plain `ndk-build` builds `installed_modules`. LOCAL_BUILT_MODULE is still
# main's here (mkxp-z.mk is included last).
MAIN_CHECKED := $(LOCAL_BUILT_MODULE).checked
main installed_modules: $(MAIN_CHECKED)
$(MAIN_CHECKED): PRIVATE_ABI     := $(TARGET_ARCH_ABI)
$(MAIN_CHECKED): PRIVATE_MIN_SDK := $(TARGET_PLATFORM_LEVEL)
$(MAIN_CHECKED): PRIVATE_SCRIPT  := $(L_PATH)/check-symbols.py
$(MAIN_CHECKED): $(LOCAL_BUILT_MODULE) $(L_PATH)/check-symbols.py
	$(call host-echo-build-step,$(PRIVATE_ABI),Check) "$(notdir $<) at API $(PRIVATE_MIN_SDK)"
	$(hide) $(HOST_PYTHON) -I $(PRIVATE_SCRIPT) $< --abi $(PRIVATE_ABI) \
	    --min-sdk $(PRIVATE_MIN_SDK) --ndk $(NDK_ROOT)
	$(hide) touch $@
