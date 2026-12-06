# 0002. Single game baked into the APK (standalone, not a generic player)

- Status: accepted
- Date: 2026-12-03

## Context and Problem Statement

The existing ports are generic players that read a game folder from shared storage. The user
wants a "standalone RPG Maker XP game" — an app that *is* one game.

## Decision Drivers

- "Standalone": install one APK, launch straight into the game.
- Avoid Android scoped-storage permission friction.
- Want to spin up a game-specific app, not a file browser.

## Considered Options

- Single game baked into the APK as assets.
- Generic player + user-sideloaded game folder.
- Reusable engine lib + thin per-game wrapper module.

## Decision Outcome

Chosen option: "Single game baked into the APK," because it is the literal definition of the
requested standalone app and sidesteps storage permissions. (A reusable engine/wrapper split
can be revisited later if multiple game apps are wanted.)

### Consequences

- Good: true standalone UX; no storage permissions.
- Bad / risk: game ships inside APK (size); updating the game = new APK.

## More Information

Related: 0008 (how baked assets reach the engine at runtime).
