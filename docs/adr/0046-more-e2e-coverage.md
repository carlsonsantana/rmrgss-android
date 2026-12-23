# 0046. More e2e coverage: names, RGSSAD, all audio channels, movies, app lifecycle, screens

- Status: accepted (extends 0045)
- Date: 2026-12-22

## Context and Problem Statement

ADR 0045 scripted the manual checks, but a review of what real XP games do on a phone found
gaps in what the suite exercised:

- **The probe:** file names with the wrong case or non-ASCII characters; the encrypted
  `Game.rgssad` most released XP games ship (mkxp-z's own reader, ADR 0031); the ME and BGS
  channels; whether `bgm_pos` moves at all; movies (theoraplay is built and linked, and nothing
  played one).
- **The app:** Home and back; Android killing the app in the background; touch input in
  landscape; the editor's features (only "it pauses" and "Back closes it" were tested); screen
  shapes other than 16:9; a real update (the test reinstalled the same APK); an update
  interrupted during extraction.

Which of these can be checked automatically, and with what oracles?

## Decision Drivers

- Same as ADR 0045: deterministic, licence-clean, no dependence on how the emulator renders, no
  emulator in the normal build.
- A check must be able to fail: every new oracle gets a negative control, or a reason why it
  can't pass by accident.

## Considered Options

- **RGSSAD:** a second fixture variant that boots from `Game.rgssad`; or one extra file in an
  archive beside the loose base fixture.
- **A real update:** a "version 2" fixture APK; or editing files on the device before
  reinstalling the same APK.
- **Interrupted update:** kill the process while it copies; or recreate on the device what a
  crash would leave.
- **Letterboxing:** sample colours in a screenshot; or keep screenshots for people only.
- **Movies:** check one; or drop theoraplay in an ADR.

## Decision Outcome

Chosen: fixture variants for RGSSAD and the update, a real kill during extraction, colour
samples at computed points, and a movie check. theoraplay stays.

**Fixture variants** (`make-fixture.rb OUTDIR [base|update|rgssad]`, built by `fixture.py`):

- `base`: as before, plus generated files: `Graphics/Pictures/title.png` and `Audio/SE/tone.ogg`
  (looked up with another case), `media/日本語の画像.png`, `media/café crème.png` and
  `media/効果音.ogg` (copies of the red PNG and the tone: generated, so no non-ASCII names are
  committed), `media/version.txt` = 1 and `media/dropped.txt`.
- `update`: version 2 of base: `version.txt` = 2, no `dropped.txt`, a new `added.txt`.
- `rgssad`: base with every file mkxp-z reads through PhysFS (`Data/Scripts.rxdata` included)
  packed into `Game.rgssad`, written by `make-fixture.rb` from the format in mkxp-z's
  `src/crypto/rgssad.cpp`. Only `Game.ini` and `media/archive.zip` stay loose
  (`System.mount` needs a real file). The same probe runs against it, so every image and audio
  check also proves the archive reader.

Each variant is one more Gradle build per test run (incremental: tens of seconds).

**New probe checks** (`20_checks.rb`; a missing name raises `Errno::ENOENT` in all of these
calls, checked on the device, so a name check can't pass by accident):

- `case-image`, `case-audio`: `Graphics/Pictures/Title`, `GRAPHICS/pictures/TITLE.PNG` and
  `audio/se/TONE` find the lower-case files (mkxp-z's `pathCache`).
- `non-ascii-image-japanese`, `non-ascii-image-accented` (a space too), `non-ascii-audio`:
  through aapt, the APK, `GameInstaller` (or the archive) and PhysFS.
- `bgm-pos-advances`, `bgs-pos-advances`: with a new 4 s tone, the position moves more than
  0.5 s in 1 s.
- `me-pauses-bgm`: mkxp-z fades the BGM out and pauses it while an ME plays. So `bgm_pos`
  standing still (±0.05 s) proves the ME is playing, and moving again after `me_stop` proves
  the BGM resumed.
- `me-*` (WAV, OGG, MP3, MIDI), `bgs-*` (WAV, OGG, MP3): decode errors reach logcat only, as
  for SE/BGM.
- `movie-ogv`: `Graphics.play_movie` of a 1 s Theora + Vorbis file must take 0.7 s to 10 s. It
  blocks while the movie plays and returns at once, without an error, when it can't decode
  the file, so the time is the oracle. mkxp-z exposes `play_movie` to every RGSS version, not
  only RGSS3.
- The probe now writes the running check's name to `e2e-out/current.txt`, so a hang names its
  check in the test failure.

**App tests:**

- `test_lifecycle.py`: **Home and back**: the frame count stands still in the background, then
  the same process runs again. **Killed in the background** (`am kill` after Home): the relaunch
  is a new process, reads the save written before, and doesn't extract again.
- `test_screens.py`: the probe's picture is now solid blue (`30_main.rb`). For landscape 16:9,
  portrait 20:9 and landscape 20:9 (`wm size 1080x2400`), each class boots on that shape and
  checks four things. The screen has the expected size. The picture is blue just inside each
  edge facing a bar and black just outside, at points not under a control. Each control's grey
  fill is where the layout puts it. Taps on B, C and the D-pad give `B A DOWN`.
- `test_editor.py`: remap B to the Z key in the editor's dialogs (uiautomator finds them by
  text). The game then sees A; the preference is saved and still applies after a restart. Remap
  B and remove C, then Reset → default keys and Reset → default layout: the game sees the
  defaults and the preferences hold no key or hidden entry.
- `test_update.py`: **version 2 over version 1**: the changed file is replaced, the new file
  added, the file version 2 no longer ships is removed (it is in version 1's manifest: ADR
  0016), and the save and another file the game wrote are kept. **Interrupted**: version 2 is
  installed, then a root shell on the device waits for the SoundFont's `.part` file (the
  largest file, about 30 MB: copying it takes about 400 ms of the 420 ms extraction) and kills
  the process. The test checks that the kill came mid-copy (`game.stamp` missing, `media/`
  still version 1). The relaunch must extract again, finish with a complete version 2
  (SoundFont md5 equal to the host's, no `.part` or `.tmp` left), keep the save and pass every
  probe check.

**Tap points are computed, not listed.** `device.pad_layout` copies
`TouchGamepadView.layoutControls` for the default layout. `device.tap` uses it for the screen's
current size and rotation. On 1080×1920 it gives the coordinates CLAUDE.md lists. A change to
the pad's default geometry must be copied there.

**Colour samples are not screenshot comparison.** ADR 0045 kept pixels out of the oracles
because SwiftShader and the host GPU render differently. A solid fill and black bars come out
exact on both, and a faint control over the picture lifts red and green to about 38. So the
thresholds are tight (< 16), and the points are computed from the layout, not taken from a
reference image.

### What the new tests found

- **theoraplay never finishes starting on some valid movies, and mkxp-z then waits forever.**
  `Movie::preparePlayback` loops on `THEORAPLAY_isInitialized` and on the first audio packet
  without checking `THEORAPLAY_decodingError`. Reproduced on the host with the same theoraplay
  commit and a desktop libtheora, so it isn't our Android build: a still picture (Theora
  writes repeated frames as empty packets) stalls after one frame. 4:4:4 video stops the decoder
  (an `assert` in debug builds), and mkxp-z waits forever too. The fixture's movie is a moving
  4:2:0 picture (`make_media.py`). A real game with such a movie would freeze. Not fixed here:
  theoraplay's project doesn't accept AI-written changes, and mkxp-z would need a timeout or an
  error check in that loop.
- **A crash when a movie ends** (fixed: patch `mkxp-z/0005`). `~Movie()` destroyed the audio
  mutex and freed the audio queue before stopping the `movieaudio` thread. One run aborted with
  "pthread_mutex_lock called on a destroyed mutex" in that thread. The patch stops and joins the
  thread first. The race is rare: 80 plays in a row on the unpatched build didn't crash again.
  So the fix is justified by the backtrace and the code, not by a before/after count.
- **`bgm_pos` jumps back once on the BGM that follows a short looping one** (mkxp-z, not fixed):
  about a second in, the position restarts near 0, then counts normally. Playback isn't
  affected, but a game that saves `bgm_pos` to resume its music later would resume at the wrong
  place. The position checks run first, on fresh tracks, before the per-format checks loop
  0.3 s files.
- A rotation request sent right after a `wm size` change is lost. `device.rotate` sends it again.

### Consequences

- Good: each item of the review has a check. A run has 74 tests and takes about 8 minutes, the
  four APK builds included.
- Good: the RGSSAD reader, the movie path and the installer's recovery now run on every e2e run.
- Bad: three fixture APKs to build instead of one.
- Bad: the editor tests depend on its English strings (`res/values/strings.xml`) and on the key
  picker opening scrolled to the current key (Z is picked because it is near X).
- Bad: `device.pad_layout` duplicates the Java layout code; a change to one must be copied to the
  other.
- Bad: the interrupted-update test relies on the SoundFont being the file copied longest. It
  checks that the kill came mid-copy, so a change there fails loudly instead of passing silently.

## More Information

Verified on 2026-12-22 on `rpgtest` (API 30, x86_64, SwiftShader): all 74 tests pass, the real
game's boot included, in about 8 minutes with every APK rebuilt.
