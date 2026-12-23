# 0048. Read the game from the APK, with a Ruby preload for file access

- Status: accepted. Supersedes 0008 and, except for the stamp, the manifest and the SDL thread, 0016.
  Amends 0040 (the standard library's place) and 0039: there is one preload of ours again, and `\` paths work in Ruby's file API.
- Date: 2026-12-23

## Context and Problem Statement

`GameInstaller` copied the whole game out of the APK (ADR 0008), so every game was on the phone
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
- **`Game.rgssad` and the SoundFont** are stored uncompressed in the APK, so they can be read
  at any position. RGSSAD data is encrypted, and tests show it compresses by less than 1 %.

### What is still copied (`GameInstaller`)

- Ruby's standard library: `assets/ruby/` -> `files/ruby/`, outside the game folder
  (`"rubyLoadpath": [".", "../ruby"]`).
- The game's `.rb` files (and the preloads), at their own place in `files/game/`.
- The game's folders, empty: the engine and Ruby's own code can then write into them, and `Dir`
  works on them.

The APK is read as a zip, since `AssetManager` can't tell files from folders. As in ADR 0016, a stamp
decides when to copy again, and a manifest which old files and empty folders to remove.

No migration of extracted copies (nobody else had the app installed: uninstall first), and no Play
asset packs (only `base.apk`).

### The engine (patch `mkxp-z/0006`)

- `GameActivity` sets `$GAME_APK` to the APK's path, which changes on every update.
- `FileSystem::mountApk()` mounts the APK first, rooted at `assets/game`, and lists its loose files
  for `System.apk_files`. Then `Game.rgssad`, `.` and the patches are mounted, each before the
  previous ones.
- `addPath()` (so `System.mount` too) can mount an archive that is inside a mounted one. A *folder* of
  the APK can't be mounted that way.
- `mkxp.json`, `Game.ini` and the preloads are read before or outside PhysicsFS: when they aren't on
  disk, SDL reads them from the APK's `assets/game/`.
- FluidSynth gets a second SoundFont loader whose callbacks read through PhysicsFS.
- Without `$GAME_APK` nothing changes.

### Consequences

- Good: a game takes its size once, plus about 3 MB on disk (the real game's data: 79 MB before).
- Good: community scripts with `\` or wrong-case paths work already.
- Bad: about 950 lines of Ruby of ours, to re-check when Ruby's version changes.
- Bad: a script that keeps an APK file open holds all of it in memory.
- Bad: a shipped file that the game has rewritten hides later versions of it from app updates.
- Bad: if a file is both loose and in `Game.rgssad`, a script that opens it gets the archive's version
  (`System.apk_read` reads through PhysicsFS). Released games don't ship both.
- Note: `Dir.glob` is reimplemented for the game folder. It matches Ruby's own on 40 patterns,
  except for a few meaningless entries (`"/"`, `"./x"`) that it leaves out.

## More Information

`tests/preload/test_game_files.rb` runs on the host with the app's Ruby version and a fake engine,
and covers the APK half. The e2e probe checks `files-*` cover the Windows paths on the emulator.
`tests/e2e/test_apk.py` checks that after the whole probe only the `.rb` files, the folders and the save
are on disk, with loose files and with `Game.rgssad`; `test_update.py` checks updates.
Related: 0021 (SoundFont), 0031 (PhysicsFS archives), 0040 (standard library).
