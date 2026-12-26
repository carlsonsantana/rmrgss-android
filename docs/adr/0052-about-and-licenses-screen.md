# 0052. An About & licenses screen, from the gear and from the app's icon

- Status: accepted (extends ADR 0022)
- Date: 2026-12-26

## Context and Problem Statement

The APK contains GPL, LGPL, MPL, BSD, MIT, zlib, Apache and OFL code and data, but shipped only the
SoundFont's license. The GPL (v3, sections 4 to 6) asks for a copy of the license, the copyright and warranty
notices, and a way to get the source code. Most of the other licenses ask for their notice to be kept. Players must
be able to find all this in the app, without changes to the game.

## Considered Options

- **A button in the gear's editor panel**, and **a shortcut on the app's icon** (long press). The user's choice.
- A notice at first start: delays the game.
- An entry in the game's own menu: changes the game's scripts, differently for XP, VX and VX Ace.

## Decision Outcome

Both open `AboutActivity`: app version, copyright, no warranty, the source code's address, and the list of
projects. A tap on a project shows its role, address and full license text, offline. Web pages open in the
browser, so the app still has no `INTERNET` permission.

- **`app/src/main/assets/licenses.json` is the list**, this app first (its `url` is the source code link).
  `files` are paths from the repo root. Gradle's `syncLicenses` copies them to `assets/licenses/<path>`, so the texts
  are those of the pinned submodules. A missing file or field fails the build.
- **`app/src/main/licenses/`** has the texts of code that mkxp-z embeds without its license file (libnsgif,
  ghc::filesystem, sigslot, json5pp, rapidcsv, SDL_GameControllerDB, Liberation Sans, SFML, shaders), and of the NDK
  libraries linked in. They come from each upstream, or from the notices in the source files.
- **Left out**: embedded code that isn't linked in (SDL2's yuv2rgb and libm, mkxp-z's xBRZ shader), and public
  domain code, which asks for no notice (stb, dr_mp3, miniz, mkxp-z's CC0 preload scripts).
- **A task of its own** (`taskAffinity`): Android opens manifest shortcuts with `CLEAR_TASK`, which must not
  clear the game's task. From the editor, the game stays paused as when leaving to Home.
- The game isn't started by the shortcut: `AboutActivity` doesn't load `libmain.so`.

### Consequences

- Good: works without touch (shortcut), and follows a pin bump by itself.
- Bad: Android 7.0 has no icon shortcuts; there the gear is the only way.
- Bad: a new dependency, or new code embedded in one, must be added to `licenses.json` by hand.
- Bad: the shortcut's package name is fixed in `res/xml/shortcuts.xml`; change it with `applicationId`.
- Note: the link alone isn't the "corresponding source" of a published APK. Each published version needs a source
  bundle with the submodules' contents (README, Credits).

## More Information

`tests/e2e/test_about.py`. mkxp-z-android (thehatkid) states no license; it is credited as such.
