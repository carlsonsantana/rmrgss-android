# 0048. Read the game from the APK, with a Ruby preload for file access

- Status: accepted, step 1 of 3 done (see "Steps"). When finished it supersedes 0008 and 0016.
  Amends 0039: there is one preload of ours again, and `\` paths work in Ruby's file API.
- Date: 2026-12-23

## Context and Problem Statement

`GameInstaller` copies the whole game out of the APK (ADR 0008), so every game is on the phone
twice. Games can be hundreds of MB. PhysicsFS could read the APK itself, since an APK is a zip, but
an APK isn't mounted as a folder: Ruby's `File`, `Dir` and `require`, and FluidSynth, only open real
files. How can the game stay in the APK without breaking scripts that open files?

## Decision Drivers

- Storage: nothing big is copied, and nothing accumulates while playing.
- Scripts must see the files they would see on Windows.
- Saves stay in `files/game/`, as today.

## Considered Options

For scripts that open files of the APK:

- Intercept `open`/`stat`/`opendir` in `libmain.so` and copy a file when a script opens it.
- The same, but giving out descriptors into the APK.
- **A Ruby preload that wraps the file API.**

## Decision Outcome

Chosen: the preload, `app/src/main/game-overlay/android/game_files.rb`. Copying on open makes the
app's data grow over time. Descriptors into the APK would need far more native code.

- **Lookup:** `files/game/`, then `Game.rgssad` inside the APK (engine only), then the APK's loose
  files. As on Windows, scripts don't see inside the archive.
- **Reading an APK file** returns an in-memory `StringIO` that passes for a `File` (`is_a?`,
  `class`, `File ===`, `path`, `stat`, ...). Nothing is written to storage. `fileno`, `sysopen` and
  `IO.select` can't work and raise.
- **Writing** only goes to `files/game/`. A partial change (append, `r+`, `truncate`, `chmod`,
  `utime`) copies that one file first. Deleting or renaming an APK file raises `Errno::EACCES`.
- **Windows paths:** inside the game folder, `\` separates folders and case doesn't matter. A write
  reuses the existing file's name. Paths outside the game folder go to Ruby untouched.
- **Covered:** the path-based methods of `File`, `FileTest`, `File::Stat`, `Dir`, `IO` and
  `Kernel#open/test/save_data`; `Pathname`, `Find` and `FileUtils` work through them. `require` isn't
  wrapped: Ruby's standard library and the game's own `.rb` files stay real files.
- **`Game.rgssad` and the SoundFont** will be stored uncompressed in the APK, so they can be read
  at any position. RGSSAD data is encrypted, and tests show it compresses by less than 1 %.

### Steps

1. **Done:** the preload, while the game is still extracted. The engine doesn't offer APK files yet
   (`System.apk_files`, `apk_read`, `apk_time`), so on the device it only adds the Windows paths.
2. The engine mounts `base.apk` and reads the game, `Game.rgssad`, the SoundFont and the
   configuration from it.
3. `GameInstaller` stops copying the game: only Ruby's standard library, the game's `.rb` files and
   empty folders.

No migration of extracted copies (nobody else has the app installed: uninstall first), and no Play
asset packs (only `base.apk`).

### Consequences

- Good: when finished, a game takes its size once, plus about 1.5 MB.
- Good: community scripts with `\` or wrong-case paths work already.
- Bad: about 950 lines of Ruby of ours, to re-check when Ruby's version changes.
- Bad: a script that keeps an APK file open holds all of it in memory.
- Bad: a shipped file that the game has rewritten hides later versions of it from app updates.
- Note: `Dir.glob` is reimplemented for the game folder. It matches Ruby's own on 40 patterns,
  except for a few meaningless entries (`"/"`, `"./x"`) that it leaves out.

## More Information

`tests/preload/test_game_files.rb` runs on the host with the app's Ruby version and a fake engine,
and covers the APK half. The e2e probe checks `files-*` cover the Windows paths on the emulator.
Related: 0021 (SoundFont), 0031 (PhysicsFS archives), 0040 (standard library).
