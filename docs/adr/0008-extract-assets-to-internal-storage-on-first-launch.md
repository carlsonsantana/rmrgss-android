# 0008. Extract bundled assets to internal storage on first launch

- Status: superseded by 0048 (the game is read from the APK)
- Date: 2026-12-03

## Context and Problem Statement

The game is baked into the APK as assets (ADR 0002), but mkxp-z reads game files from a real
filesystem path and needs a writable location for saves/config. APK assets are not normal
files and are read-only.

## Decision Drivers

- Avoid Android scoped-storage permissions entirely.
- physfs/mkxp-z needs a writable directory for saves and config.
- Keep engine changes minimal.

## Considered Options

- Extract `assets/` → app internal `filesDir` on first launch; write `mkxp.json`; run there.
- Patch mkxp-z's IO layer to read straight from the APK via `AAssetManager`.
- Ship an extracted tree and mmap read-only.

## Decision Outcome

Chosen option: "Extract to internal `filesDir` on first launch," versioned so updates
re-extract. The engine's working dir and `mkxp.json` point at that directory; saves land
there too. No storage permissions needed, and no engine IO patching.

### Consequences

- Good: no permissions; writable saves; minimal engine changes; survives app updates.
- Bad / risk: one-time startup copy and ~2x disk (APK asset + extracted copy).

## More Information

Implemented in the `SDLActivity` subclass (ADR 0007), verified at milestone M6.

Implementation details (SDL-thread hook, stamp, manifest, asset ignore pattern): ADR 0016.
