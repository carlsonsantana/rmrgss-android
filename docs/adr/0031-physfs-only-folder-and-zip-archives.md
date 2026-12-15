# 0031. PhysicsFS with only folder and ZIP archives

- Status: accepted (changes ADR 0012's physfs flags)
- Date: 2026-12-15

## Context and Problem Statement

`app/jni/physfs.mk` kept the reworked recipe's archive flags. Besides plain folders, PhysicsFS
was built with ZIP, 7Z, WAD (Doom), QPAK (Quake), ISO9660 (CD images) and VDF (Gothic).

mkxp-z uses PhysicsFS to combine the `patches`, the game archive, the game folder and the `RTP`
folders from `mkxp.json` into one file system (`src/sharedstate.cpp`). It also uses it for its
case-insensitive path cache, for every asset read, and for `System.mount`/`System.unmount`.
The encrypted RPG Maker archives (`.rgssad`, `.rgss2a`, `.rgss3a` of XP, VX and VX Ace) are
read by mkxp-z's own archivers (`src/crypto/rgssad.cpp`, added with
`PHYSFS_registerArchiver`), not by PhysicsFS's built-in ones.

No RPG Maker game uses WAD, QPAK, ISO9660 or VDF. 7Z could hold an RTP or a patch, but ZIP
covers the same use and is what people ship in practice.

## Decision Outcome

Build PhysicsFS with **ZIP only** (`PHYSFS_SUPPORTS_ZIP=1`, every other `PHYSFS_SUPPORTS_*=0`).
Plain folders are always supported. ZIP stays so that an RTP or a patch can be shipped as a
zip, and so that games written for mkxp-z can `System.mount` a zip.

### Consequences

- Good: less code that parses archive formats. Stripped `libmain.so` is 31–58 KB smaller per ABI
  (arm64-v8a 5185 → 5142 KB, x86 5856 → 5798 KB).
- Bad: a game or `mkxp.json` that mounts a 7z, WAD, PAK, ISO or VDF file fails with a mount
  error. Repack it as a zip, or extract it into a folder.

### Verification

`./gradlew assembleDebug` (all four ABIs, physfs objects deleted first so ndk-build recompiles
them) and `tools/check-symbols.py`: PASS. `llvm-nm` on x86_64 `libmain.so` lists only
`__PHYSFS_Archiver_DIR` and `__PHYSFS_Archiver_ZIP`. On `rpgtest`, Casia boots to its title
screen. A probe preload script ran `System.mount` on a zip and `load_data` read a file from it.
