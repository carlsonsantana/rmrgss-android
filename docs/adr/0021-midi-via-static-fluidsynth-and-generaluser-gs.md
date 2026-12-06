# 0021. MIDI music via statically linked FluidSynth + GeneralUser GS SoundFont

- Status: accepted
- Date: 2026-12-06

## Context and Problem Statement

RPG Maker XP/VX games often use `.mid` BGM/ME. Drekirokr has 8 MIDI BGM tracks. Upstream
mkxp-z renders MIDI with FluidSynth and a SoundFont (`midiSoundFont`). Our build had neither:
`fluid-fun.cpp` tried to `dlopen("libfluidsynth.so")`, failed, and logged "Midi playback is
disabled". MIDI tracks were silent.

## Decision Outcome

**Do what upstream mkxp-z's meson build does:** build FluidSynth statically and link it into
`libmain.so` with `-DSHARED_FLUID` (direct calls, no `dlopen`).

- **Source:** FluidSynth **2.5.7**, the tarball and SHA-256 of upstream's
  `subprojects/fluidsynth.wrap`. Its build dependency gcem (header-only) is the revision and hash
  pinned by FluidSynth's own `FindGCEM.cmake`. It goes into `fluidsynth/gcem/` because
  CMake 3.22 can't auto-download it. Both are fetched by `get_deps.sh`.
- **Build:** `make -C app/jni fluidsynth` (CMake, static `libfluidsynth.a`) with upstream's
  option set. Every audio driver/MIDI driver/backend is OFF, because mkxp-z only calls
  `fluid_synth_write_s16` and streams through OpenAL. `osal=embedded` means no glib, and
  threads/OpenMP/libsndfile are off. The only external symbols left are libc/libm/liblog
  and the C++ runtime. `prebuilt.mk` wraps it as module `fluidsynth`.
- **SoundFont:** **GeneralUser GS v2.0.3** (S. Christian Collins), 32 MB. It's General MIDI/GS
  complete, sounds good for its size, and its license allows free use and redistribution in
  software. It's fetched at a pinned commit with SHA-256 into `app/jni/soundfont/` (gitignored),
  together with its license. Gradle `syncGameAssets` ships both as `<game>/android/`, and the
  overlay `mkxp.json` sets `"midiSoundFont": "android/GeneralUser-GS.sf2"`. The path is relative
  to the game folder, which is mkxp-z's cwd (`SRCDIR`).

### Alternatives considered

- **Shared `libfluidsynth.so` + dlopen:** that's what the code did by default. It means one more
  `.so` to check, and it gains nothing because MIDI isn't optional for us.
- **FluidR3_GM (141 MB) / MuseScore General (200+ MB):** too big. **TimGM6mb (6 MB):** small,
  but it sounds noticeably worse. GeneralUser GS is the usual middle ground.
- **Load the SoundFont straight from the APK** (custom FluidSynth file callbacks on
  `AAsset`): it would avoid a 32 MB copy, but it needs an engine patch. The copy adds only
  about 0.5 s to the one-time extraction (ADR 0016).

### Consequences

- MIDI BGM/ME play. Verified on `rpgtest` with a throwaway preload that plays
  `Audio/BGM/Alphabetta.mid`: `Audio.bgm_pos` advances in real time, and FluidSynth logs no
  errors. In an A/B run with a missing `.sf2`, FluidSynth logs "Failed to load SoundFont" and
  "No preset found" for every note, and RSS is 169 MB against 228 MB. So the SoundFont is
  loaded and used.
- Costs: APK +32 MB (~250 MB debug), RSS +~59 MB (RGSS1/2 load the SoundFont at engine start,
  into 2 pre-created synths), first-launch extraction ~3.5–4.3 s on the emulator.
- FluidSynth is LGPL-2.1+ and linked statically. That fits the app's GPL-3.0 licensing
  (ADR 0012).
- A game that ships its own SoundFont and `mkxp.json` would need a hand merge (`syncGameAssets`
  fails on a duplicate `mkxp.json`, as before).
- `midiChorus` / `midiReverb` keep mkxp-z's defaults (off), which is cheaper on phones.
