# 0030. OpenAL Soft without embedded HRTF data

- Status: accepted (changes ADR 0012's OpenAL build options)
- Date: 2026-12-15

## Context and Problem Statement

The OpenAL build already had `ALSOFT_INSTALL_HRTF_DATA=OFF`, so no `.mhr` files were installed.
`ALSOFT_EMBED_HRTF_DATA` was still at its default (ON), though. That option compiles
`hrtf/Default HRTF.mhr` (156 KB) into `libopenal.so`, so every ABI in the APK carried a copy.

HRTF only matters for 3D (positional) audio over headphones. mkxp-z always creates its OpenAL
context with `ALC_HRTF_SOFT, ALC_FALSE` (`src/main.cpp`, mkxp-z issue #341: HRTF made audio
sound worse). No game script can change that. The RGSS `Audio` module in XP, VX and VX Ace has
no positional audio (only volume, pitch and position). The app ships no `alsoft.conf`
that could ask for HRTF.

## Decision Outcome

Add `-DALSOFT_EMBED_HRTF_DATA=OFF` to `OPENAL_ARGS` in `app/jni/Makefile`. OpenAL Soft keeps
its HRTF code. If anything ever asks for HRTF, it finds no data set and falls back to plain stereo
panning, the same output the game gets today.

### Consequences

- Good: `libopenal.so` (stripped) is about 160 KB smaller per ABI, for example x86_64
  1722 → 1557 KB. The APK stores native libraries uncompressed, so it shrinks by about 640 KB
  with all four ABIs.
- Bad: if mkxp-z adds positional audio (its comment says that would need HRTF), it gets no HRTF.
  **When bumping the mkxp-z pin, check the `ALC_HRTF_SOFT` attribute in `src/main.cpp`.**

### Verification

`make -C app/jni ABI=<abi> openal` for all four ABIs, then `./gradlew assembleDebug` and
`tools/check-symbols.py`: PASS. On `rpgtest` the game starts, OpenAL logs `ALC_HRTF_SOFT = 0`
and "Stereo rendering" with no errors, and the app has an active 48 kHz stereo track in
`dumpsys media.audio_flinger`.
