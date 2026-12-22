# 0014. Self-authored RGSS1 test fixture instead of a third-party sample game

- Status: superseded — fixture removed 2026-12-13 (see the note at the end); refined 0003
- Date: 2026-12-05

## Context and Problem Statement

ADR 0003 chose "an RTP-free sample XP game" as the M5–M7 fixture but left the source open.
Third-party sample games carry unclear licences (and the APK is GPL-3.0, ADR 0012), usually
need the RTP (graphics, windowskins, fonts) or MIDI, and can't be regenerated or tweaked to
probe a specific behaviour.

## Decision Drivers

- Licence-clean and redistributable inside a GPL APK.
- Truly RTP-free, no MIDI: depends only on engine built-ins.
- Exercises exactly what each milestone verifies: render, text, input, save round trip.
- Reproducible from text in the repo; easy to extend with probes (e.g. a debug HUD).

## Considered Options

- Self-authored minimal RGSS1 game, generated from Ruby source by a script.
- A downloaded freeware/"sample" XP project.
- Wait for the real game (M8).

## Decision Outcome

Chosen option: "self-authored minimal RGSS1 game". `tools/sample-game/*.rb` holds the game
scripts (plain Ruby, built-ins only: Sprite, Bitmap, Graphics, Input, Marshal);
`host-tools/bin/ruby tools/make-sample-game.rb [OUTDIR]` packs them into the formats RPG
Maker XP itself writes: `Game.ini` (`Scripts=Data\Scripts.rxdata`) and
`Data/Scripts.rxdata` (Marshal'd `[[id, name, Zlib-deflated source], …]`). Output goes to
`build/sample-game/` by default.

The fixture is a title menu (New Game / Save Test / Load Test / Quit) with a pulsing cursor,
a status line and a debug HUD (frame counter + held RGSS buttons).

### Consequences

- Good: tiny (~1 KB), no licence questions, no RTP/MIDI, deterministic; the HUD makes input
  problems visible in a screenshot.
- Bad: doesn't cover the default RGSS scripts (Window_*, Scene_*, maps, audio). Those are
  tested when the real game arrives (M8); add a freely licensed real project earlier if a
  milestone needs it.

**Update (2026-12-13):** the fixture (`tools/sample-game/`, `tools/make-sample-game.rb`) was
removed. The real game (M8) now covers rendering, input, saves and restarts, and no build step
used it. `-Prpg.gameDir=<dir>` still bakes any other game folder. Old files: git history.

**Update (2026-12-21):** the idea is back as the probe game of the scripted e2e tests,
`tests/e2e/` (ADR 0045).
