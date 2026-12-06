# 0015. One engine run per process; pinned debug signing key

- Status: accepted
- Date: 2026-12-05

## Context and Problem Statement

At M5 the fixture quits cleanly ("Shutting down" → "Finished main function" → `onDestroy`),
but Android keeps the process cached. Launching again re-runs `SDL_main` in the same process
and crashes with SIGSEGV in `PHYSFS_init` (from `FileSystem::FileSystem` ←
`SharedState::initInstance` ← `rgssThreadFun`). mkxp-z is one-shot: PhysFS state, engine
statics and above all the Ruby VM (no re-init after `ruby_cleanup`) can't start twice.

Separately: if `~/.android` is wiped, the default debug keystore is
regenerated. The new signature forces an uninstall, which wipes `filesDir`
(game + saves) and would invalidate M6's "saves persist" check.

## Considered Options

- End the process once SDL has shut down (`System.exit(0)` after `super.onDestroy()`).
- Patch mkxp-z, PhysFS and Ruby so they can be re-initialised (large, fragile; Ruby doesn't
  support it).
- `android:process` tricks / restart via `AlarmManager` (complex, no benefit).

## Decision Outcome

Chosen option: end the process in `GameActivity.onDestroy()` after `super.onDestroy()`.
SDL's `onDestroy` sends quit and joins the SDL thread first, so the engine has finished and
files are closed. Every launch after a quit is therefore a cold start. Home → resume stays a
hot resume in the same process (no `onDestroy`), which is fine.

Debug builds are signed with a pinned `app/debug.keystore` (standard `android` /
`androiddebugkey` credentials, debug only) via `signingConfigs.debug`.

### Consequences

- Good: verified on `rpgtest`: Quit → process gone → relaunch is COLD and works; a save
  written in the previous process loads. Reinstalls no longer wipe data.
- Bad: process teardown is abrupt (normal for game ports). Any future Java-side state must
  be persisted before `onDestroy`.
