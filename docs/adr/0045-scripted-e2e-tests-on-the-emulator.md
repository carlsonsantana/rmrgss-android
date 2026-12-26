# 0045. Scripted end-to-end tests on the emulator, with a self-authored probe game

- Status: accepted (extended by 0046)
- Date: 2026-12-21

## Context and Problem Statement

Every build runs Checkstyle (ADR 0041), Android Lint (ADR 0042) and the native-library check
(ADR 0044). All three are static: none of them starts the app. Whether the app actually works was
only ever checked by hand on the `rpgtest` emulator. That meant booting it, driving the game with
`tools/keypress.sh` and `adb shell input tap`, reading logcat and looking at screenshots. Most of
those steps were the same every time, but nothing recorded them, so whether a milestone check
still held depended on when someone last repeated it.

The risk in this project sits mostly in how the build is put together, not in our Java (about
2,300 lines, mostly UI). Pin bumps, patches and the deliberate trimming in ADRs 0026–0036 (Ruby
exts, decoders, image loaders, FreeType modules) can produce an APK that compiles, links and
passes the static checks, then fails at runtime. A feature the real game doesn't happen to use
could break without anyone noticing.

Which of those manual checks can be scripted, and what should they run against?

## Decision Drivers

- Repeat the mechanical part of the manual testing as one command with a pass/fail result.
- Cover what the build ADRs promise to keep, whatever game is shipped.
- Same result on every run: no dependence on the real game's menus or content.
- Licence-clean: nothing from Enterbrain (default scripts, RTP) in this public GPL repo.
- Oracles that don't break when rendering or the emulator GPU changes (SwiftShader and the host
  GPU already render differently).
- Keep the normal build independent of a running emulator.

## Considered Options

- **Fixture game:**
  - A probe game we write ourselves, packed into `Scripts.rxdata` by a script.
  - A project made in the RPG Maker XP editor.
  - mkxp-z's `customScript` option (one plain `.rb` file instead of `Scripts.rxdata`).
  - Only the real game.
- **Oracle:** files written by the probe, plus logcat and `dumpsys`; or screenshot comparison.
- **Where it runs:** a script run on request; or a Gradle task in every build.
- **Test code:** one bash script; or Python `unittest`, one module per area.
- **Fixture packer:** keep it in Ruby; or port it to Python like the tests.

## Decision Outcome

Chosen options: a self-authored probe game packed into `Scripts.rxdata`, oracles from files,
logcat and `dumpsys`, and tests run on request with Python `unittest`, one module per area. The
fixture packer stays in Ruby.

**The fixture.** `tests/e2e/fixture/scripts/*.rb` are plain Ruby. `tests/e2e/make-fixture.rb`
(run with `host-tools/bin/ruby`) packs them into the format RPG Maker XP writes, `Game.ini` plus
`Data/Scripts.rxdata`, the same way the earlier fixture of ADR 0014 did. It also copies
`fixture/media/`: tiny files we made ourselves (an 8×8 red image as PNG, JPG, BMP and GIF; a
ZIP holding another PNG; a 0.3 s tone as WAV, OGG and MP3; a one-note MIDI file).
`tests/e2e/make_media.py` regenerates those files with ffmpeg and ImageMagick. Its
output is committed, so a test run doesn't need those tools. The APK is built with the existing
`-Prpg.abis=x86_64 -Prpg.gameDir=build/e2e/fixture-game`, so the fixture gets exactly our
`mkxp.json` overlay, preloads, Ruby stdlib and SoundFont.

The other fixture options were rejected:

- **The editor:** a new editor project comes with Enterbrain's default scripts and usually the
  RTP. Both are licensed to RPG Maker owners and can't be committed to a public GPL repo.
  `.rxdata` is also binary, so changes to a probe couldn't be reviewed, and an agent can't run
  the Windows editor.
- **`customScript`:** mkxp-z then skips the `preloadScript` list (`binding-mri.cpp`: preloads only
  run on the `Scripts.rxdata` path). It also needs its own `mkxp.json`, which conflicts with our
  overlay (`syncGameAssets` fails on duplicates). A generated `Scripts.rxdata` boots the way a
  real game does.
- **Only the real game:** its content changes and isn't ours, and it may not use every feature
  we promise to keep.

**What the probe checks.** On start, the probe writes one line per check to
`e2e-out/results.txt` in `<filesDir>/game`. Each check is tied to an ADR:

- **Ruby** (ADR 0012, 0040, 0026/0028/0036):
  - version 3.1;
  - `require` of stdlib and static exts (`set`, `json`, `base64`, `digest/md5`, `date`,
    `stringio`, `zlib`, `objspace`);
  - zlib and JSON round trips;
  - Shift_JIS to UTF-8 conversion;
  - `LoadError` for the exts we leave out (`socket`, `openssl`, `io/console`, `ripper`, `pty`).
- **Images and archives** (ADR 0032, 0031): `Bitmap.new` on each image format; the pixel read
  back must be red. A PNG found by RGSS-style lookup (no extension) after `System.mount` of the
  ZIP.
- **Text** (ADR 0033): `draw_text` with the built-in font, also with `outline` (FreeType's
  stroker); a minimum count of drawn pixels.
- **Audio** (ADR 0021, 0029, 0030): `Audio.se_play` on WAV, OGG and MP3, and `Audio.bgm_play` on
  those plus MIDI. Decode failures only reach logcat (`Unable to decode …`), so the tests check
  for them there.
- **Preloads** (ADR 0039): `Object#type` and `nil.id` (`ruby_classic_wrap`);
  `MKXP.data_directory` (`mkxp_wrap`); `FindWindowA` emulated, and an unknown Windows call
  returning 0 (`win32_wrap`); `kglVersion` (`kgl2_wrap`).
- **Saves** (ADR 0008, 0016): a save file written with `File` + `Marshal` beside the game files,
  like `Scene_Save`, or read back if it already exists.

The probe then loops. It shows a status screen, writes `e2e-out/heartbeat.txt` (pid and frame
count) twice a second, appends each new RGSS button press to `e2e-out/input.txt`, and obeys
`e2e-out/cmd.txt`: `quit` ends the game, `raise` raises an error.

**The tests** (`python3 -I -m unittest discover -v tests/e2e`; `-k input` for one area) reach the
device through `device.py` (adb, `run-as`, logcat, `dumpsys`, taps, and `tools/keypress.sh` for
held keys). `fixture.py` builds each APK once per run (`E2E_NO_BUILD=1` reuses the copies in
`build/e2e/`). Each test class starts from a fresh fixture whose probe has finished (`base.py`):
the first one installs the APK, later ones only wipe its data (`pm clear`), so no class depends on
another or on the order they run in. A class that has to *do* something (an update, a quit)
does it once in `setUpClass`, and its test methods each assert one outcome. What they check:

- **Boot:** every probe line, the game loop running, and no crash, script error or undecodable
  audio in logcat.
- **Input:** `keypress.sh` DOWN ENTER ESC must give `DOWN C B`; touch-pad taps on B, C and the
  D-pad must give `B A DOWN`, which includes the known touch-C → A of XP games (ADR 0020; change
  the test when that mapping changes on purpose. Since 2026-12-25 touch C gives `C`); Back must give `B`.
- **Gear editor** (ADR 0022): it pauses the game (the frame count stops), Back closes it and the
  game resumes, and that Back doesn't reach the game.
- **Rotation** (ADR 0023): landscape and back, with the same process and the game still running.
- **Update** (ADR 0016): `adb install -r`, then the files are re-extracted, the save keeps the
  same md5 and the game reads it back.
- **Quit and relaunch** (ADR 0015): `quit` ends the process through `GameActivity.onDestroy`, and
  a relaunch runs in a new process without crashing.
- **The error oracle itself:** after `raise`, both the logcat pattern and the focus check
  (mkxp-z's error dialog takes the focus away from the activity) must notice. The real-game
  smoke test relies on both.
- **Real game, boot smoke**, if `game/Game.ini` exists (else skipped): a fresh install, then after 30 s it must
  be the same process, with the game's activity focused (no error dialog) and a clean logcat.

The tests uninstall the app, refuse to run on anything but an emulator, and need the default
touch layout on a 1080×1920 screen in portrait (they reset `wm size` and set the rotation).
Screenshots go to `build/e2e/` for a person to look at; nothing compares pixels.

**Python, not bash.** The first version was one bash script. It worked, but it was hard to read
and easy to get wrong: `cmd | grep -q` under `pipefail` fails when grep quits early (SIGPIPE),
and commands quoted through `adb shell` and `run-as` lose their quotes. `unittest` gives named
tests per area, assertions that show what differed, one `subTest` per probe check, and `-k` to
run one area. It is in Python's standard library, and Python is already required
(`check-symbols.py`, `gen_mkxpz.py`); the code stays compatible with 3.9 like those. The cost is
that each class sets up its own fresh state, about 10 s more per class than one ordered script.
`tools/keypress.sh` stays shell, because people use it by hand too.

**`make-fixture.rb` stays Ruby.** Python has no Marshal writer: we'd have to write our own for
a format Ruby writes correctly by definition. Ruby is needed to build the APK anyway
(`host-tools/`), so porting it removes no dependency. The probe scripts are Ruby by nature.

**Not in Gradle.** A build must not need a running emulator, and a full run takes about 2
minutes plus the APK builds. Run it after a pin bump, a patch, a change to `*.mk` or to the
overlay, and before a release.

**Still manual:** anything that needs judgement. That covers how the pad and the picture look
(the screenshots help), immersive bars, how audio sounds, the real game's menus and gameplay,
and ARM ABIs, which the emulator can't run far (ADR 0024).

### Consequences

- Good: one command replaces the repeated part of manual testing, and its result is pass/fail.
- Good: every "keep X" in the build ADRs now has a runtime check, independent of the game
  shipped. Verified: removing a GIF fails `image-gif`, and corrupting the MP3 fails the logcat
  check.
- Good: everything in the repo is ours and readable text, apart from about 25 KB of self-made
  media.
- Bad: the tests delete the app's data on the emulator, and it leaves the last-built APK
  (the real game's) in `app/build/outputs/`.
- Bad: the touch coordinates match the default layout on a 1080×1920 screen. Changing the pad's
  geometry means updating them in `device.py` (and in CLAUDE.md).
- Bad: audio checks prove decoding, not sound. `bgm_pos` is reported, not asserted.
- Bad: `solidFonts`, RGSSAD archives and RGSS2/3 aren't covered by the fixture. RGSSAD and the
  `Scripts.rxdata` default-script path are only covered by the real game's boot.
- Note: there are still no JVM unit tests. `GameInstaller`'s stale-file removal and its
  "crash mid-copy" restamp would be the first candidates, after moving the logic out of
  `Context`/`AssetManager`.

## More Information

Revives the idea of ADR 0014 (a self-authored RGSS1 fixture, removed on 2026-12-13), this time as
a test fixture, not a stand-in for the real game.

Verified on 2026-12-21 on `rpgtest` (API 30, x86_64, SwiftShader): all 25 tests pass, the real
game's boot included, in about 2 minutes plus the APK builds. A probe line reporting FAIL fails
its subtest.
