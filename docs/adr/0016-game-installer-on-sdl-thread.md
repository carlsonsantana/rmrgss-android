# 0016. Game installer: extract on the SDL thread, stamp + manifest, keep saves

- Status: accepted (implements 0008); partly superseded by 0048: only `.rb` files and folders are installed
- Date: 2026-12-05

## Context and Problem Statement

ADR 0008 decided to copy the APK's `assets/game/` to `<filesDir>/game` on first launch and
re-extract on updates. M6 needed the details: where to run the copy, when to re-run it, how
to keep saves, and how to make sure the APK actually contains every game file.

## Decision Drivers

- A real XP game can be hundreds of MB, so copying on the UI thread in `onCreate` risks an ANR.
- The copy must finish before mkxp-z reads anything.
- Saves (`Save*.rxdata`, written into the game dir by RGSS) must survive updates.
- Dev reinstalls keep the same `versionCode` but must still pick up new assets.
- aapt's default `ignoreAssetsPattern` silently drops `_*` directories and dot-files.

## Considered Options

- Copy in `onCreate` (UI thread) / in a splash activity / **in `getArguments()`**.
- Re-extract when: versionCode changes / **versionCode + `lastUpdateTime` changes** / every launch.
- On update: wipe the game dir / **overwrite shipped files, delete only files the previous version
  shipped (manifest)**.

## Decision Outcome

`GameInstaller.ensureInstalled()` is called from `GameActivity.getArguments()`, which SDL
calls on the SDL thread immediately before `SDL_main`. That's off the UI thread and strictly
before the engine starts. The screen stays black during the copy.

- Stamp `files/game.stamp` = `versionCode:lastUpdateTime`; extraction is skipped when it
  matches. It's deleted before copying and written last, so an interrupted copy is redone.
- Manifest `files/game.manifest` lists the files shipped by the installed version. On update,
  files in the old manifest that the new APK doesn't ship are deleted. Nothing else is touched,
  so saves and any other game-written files persist.
- Each file is written to `*.part`, then renamed.
- Bookkeeping lives beside `game/`, not inside it, so the game never sees it.
- `androidResources.ignoreAssetsPattern = '!.svn:!.git:!.DS_Store:!Thumbs.db:!desktop.ini:!*~'`.

### Consequences

- Good, verified on `rpgtest`: fresh install runs with no sideload (copy 29 ms); a save
  survives quit/relaunch (no re-extract) and two `install -r` upgrades (re-extract each time,
  new content shown); a stale file is removed; `_dir/` and dot-files are packaged.
- Bad: ~2× disk for the game (APK + copy), as ADR 0008 accepted. A big game shows a black screen
  for the copy duration; add a progress UI if that gets noticeable (M8).
- A save file name that the game also *ships* would be overwritten on update. Stock XP games
  don't ship saves.
