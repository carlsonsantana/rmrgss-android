# 0051. An asset sets the enabled touch buttons and their default keys

- Status: accepted (extends ADR 0020 and 0022)
- Date: 2026-12-25

## Context and Problem Statement

The default key of each touch button (ADR 0020) was fixed in Java, and every button was on screen
until the player removed it. Whoever packages a game should be able to choose, in one configuration,
which of A B C X Y Z L R are on screen and which key each one presses by default. The D-pad and the settings
(gear) button are not configurable.

## Considered Options

- **A JSON file in the app's assets.** The user's choice.
- Gradle properties: rejected by the user.
- Android resources (`res/values`).

## Decision Outcome

`app/src/main/assets/touch_buttons.json` has one entry per button, read by `GamepadDefaults`:

```json
"A": { "enabled": true, "key": "SHIFT_LEFT" }
```

- `key` is the name of an Android keycode without `KEYCODE_`. The shipped file has ADR 0020's keys.
- `enabled: false` means the button isn't on screen by default. The player can still add it with the
  editor's Add (the user's choice). Without `enabled`, the button is enabled.
- The player's own changes (ADR 0022), to keys and to which buttons are on screen, win over the file.
  Reset goes back to the file's setup, so it hides a disabled button the player added.
- The file must list all eight buttons with a key. An unknown button, setting or key, or a missing
  one, stops the app at start with a message in logcat, so a typo isn't mistaken for a working file.

### Consequences

- Good: no Java to edit, and the file is outside `assets/game/`, so the game's files stay as they are.
- Bad: a mistake is found when the app starts, not when it is built.
- Note: a key or a removed / added button the player saved before an update that changes the defaults
  is kept.

## More Information

`tests/e2e/test_buttons.py` swaps the file inside the fixture APK and re-signs it, so it needs no
second build.
