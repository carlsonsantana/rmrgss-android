# SDL_sound (static, linked into libmain.so: ADR 0035): decodes what mkxp-z doesn't handle itself. Replaces the submodule's own
# Android.mk, which built every decoder (ModPlug, FLAC, SHN, AIFF, …); ADR 0029.
# mkxp-z streams OGG BGM/BGS through libvorbis and MIDI through FluidSynth, by file signature;
# everything else, and every SE/ME sound effect (OGG included), goes through SDL_sound.
# RPG Maker's formats are WAV, MP3, OGG, MID (+ WMA, which SDL_sound never supported):
# keep WAV, MP3 and Vorbis. Timidity MIDI stays off (FluidSynth plays MIDI, ADR 0021).
LOCAL_PATH := $(call my-dir)/SDL2_sound
include $(CLEAR_VARS)
LOCAL_MODULE := SDL2_sound
LOCAL_CFLAGS := \
	-DSOUND_SUPPORTS_WAV=1 -DSOUND_SUPPORTS_MP3=1 -DSOUND_SUPPORTS_VORBIS=1 \
	-DSOUND_SUPPORTS_MIDI=0 -DSOUND_SUPPORTS_MODPLUG=0 -DSOUND_SUPPORTS_FLAC=0 \
	-DSOUND_SUPPORTS_AIFF=0 -DSOUND_SUPPORTS_AU=0 -DSOUND_SUPPORTS_VOC=0 \
	-DSOUND_SUPPORTS_RAW=0 -DSOUND_SUPPORTS_SHN=0 -DSOUND_SUPPORTS_COREAUDIO=0
LOCAL_C_INCLUDES := $(LOCAL_PATH)/src
LOCAL_EXPORT_C_INCLUDES := $(LOCAL_C_INCLUDES)
LOCAL_SRC_FILES := src/SDL_sound.c src/SDL_sound_wav.c src/SDL_sound_mp3.c src/SDL_sound_vorbis.c
LOCAL_STATIC_LIBRARIES := SDL2_static
include $(BUILD_STATIC_LIBRARY)
