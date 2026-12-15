# 0029. SDL_sound with only the decoders RPG Maker uses

- Status: accepted (changes ADR 0011's SDL_sound module)
- Date: 2026-12-15

## Context and Problem Statement

`Android.mk` included the SDL_sound submodule's own `Android.mk`, which builds every decoder:
WAV, MP3, Ogg Vorbis, FLAC, ModPlug (the whole libmodplug: MOD/IT/S3M/XM/…), Shorten, AIFF, AU,
VOC, RAW and the CoreAudio stub. Its Timidity MIDI decoder was already off.

mkxp-z checks the file signature when it streams BGM/BGS/ME: `OggS` goes to its own libvorbis
source and `MThd` to FluidSynth (ADR 0021). Everything else goes through SDL_sound, and so does
every SE, OGG included (`SoundEmitter` decodes all of them with `Sound_DecodeAll`).
RPG Maker XP/VX/VX Ace play WAV, MP3, OGG, MID and WMA. SDL_sound has no WMA decoder. The
game's `Audio/` folder has only `.mid`/`.midi`, `.mp3`, `.ogg` and `.wav` files.

## Decision Outcome

Build SDL_sound from our own `app/jni/SDL2_sound.mk` with only **WAV, MP3 and Vorbis**
(`SOUND_SUPPORTS_*=0` for the rest, their sources not compiled). It stays a shared library
because mkxp-z links it as `SDL2_sound`. The submodule is unchanged.

### Consequences

- Good: `libSDL2_sound.so` (x86_64, stripped) is 119 KB instead of 418 KB, and the build no
  longer compiles libmodplug's C sources.
- Good: less third-party parsing code runs on files the game supplies.
- Bad: a game that ships FLAC, tracker modules (`.mod`, `.it`, `.xm`, `.s3m`), AIFF, AU, VOC
  or Shorten audio would play nothing. RPG Maker can't play these either, but mkxp-z can. To
  support one, set its `SOUND_SUPPORTS_*` to 1 and add its source file(s) to `SDL2_sound.mk`.

### Verification

`./gradlew assembleDebug` (all four ABIs) and `tools/check-symbols.py` PASS. On `rpgtest`, a
temporary probe in the game overlay played SEs in WAV (`HAH`), MP3 (`Money`) and OGG
(`001-System01`), a WAV BGS (`clock2`) and an MP3 BGM (`Adventure`, `Audio.bgm_pos` 0.46 → 2.48 s
in 2 s). No exceptions, and logcat had no "Unable to decode sound" lines.
