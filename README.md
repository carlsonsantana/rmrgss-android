# RM RGSS

Turns one **RPG Maker XP / VX / VX Ace** game into a standalone Android app. The game is packed
into the APK and starts directly: no file browser, no copying files to the phone.

The engine is [mkxp-z](https://github.com/mkxp-z/mkxp-z), an open-source reimplementation of
RGSS (the Ruby game runtime of RPG Maker), cross-compiled from upstream with the Android NDK.

## Features

- **The game is inside the APK.** It's read from there, not extracted, so it takes its size only
  once. Saves persist across updates.
- **On-screen touch gamepad** (D-pad + A B C X Y Z L R). Players can remap buttons and move,
  add or remove controls (gear button). A physical keyboard or controller also works.
- **About & licenses screen** (gear button, or long press on the app's icon): notices, source code link and
  the license of every project used, readable offline.
- **The app's own screens in 27 languages** (the gear's editor, the About screen), following Android's language.
  The game's text stays as its authors wrote it.
- **Portrait and landscape**, always fullscreen. In landscape the pad moves to the side bars.
- **MIDI music** via FluidSynth and the GeneralUser GS SoundFont.
- **Stock RPG Maker XP, VX and VX Ace features**, with the game's files never modified. mkxp-z's
  [`ruby_classic_wrap.rb`](https://github.com/mkxp-z/mkxp-z/tree/dev/scripts/preload) restores
  Ruby 1.8 behaviour such as `Object#type`, and its `win32_wrap.rb` emulates common Win32API calls
  (others return 0). All of mkxp-z's preload scripts are loaded, plus one of ours that makes
  Windows paths (`\`, any upper/lower case) work in scripts that open files. Custom-engine extensions aren't supported.
- **All four Android ABIs**: arm64-v8a, armeabi-v7a, x86_64, x86. minSdk 24 (Android 7.0).

## No game included

This repository contains **no game**. Put your game's folder (with `Game.ini`, `Data/`,
`Graphics/`, `Audio/` …) at `game/` in the repo root. That folder is gitignored and gets
packed into the APK at build time.

Only publish an APK with a game you have the rights to distribute. That includes any RPG
Maker RTP assets it uses, which have their own license terms.

## Building

Builds on Linux x86_64. [`CLAUDE.md`](CLAUDE.md) lists the exact toolchain.

### 1. Clone with the submodules

The native sources are git submodules, each pinned to a commit. Clone recursively (depth-1
copies are enough):

```bash
git clone --recurse-submodules --shallow-submodules https://github.com/carlsonsantana/rmrgss-android.git
```

Already cloned without them, or a pinned dependency changed after a pull:
`git submodule update --init --recursive --depth 1`.

### 2. System packages

JDK 17, git, curl, unzip, python3, a C/C++ compiler with make, autoconf, automake,
libtool and perl. On Debian/Ubuntu, for example:

```bash
sudo apt install openjdk-17-jdk git curl unzip python3 build-essential autoconf automake libtool perl
```

### 3. Android SDK

Download the "command line tools only" package from
<https://developer.android.com/studio#command-line-tools-only>. Unzip it so that
`android-sdk/cmdline-tools/latest/bin/sdkmanager` exists in the repo root (`android-sdk/` is
gitignored), then install the pinned packages:

```bash
export ANDROID_HOME="$PWD/android-sdk"
SDKM="$ANDROID_HOME/cmdline-tools/latest/bin/sdkmanager --sdk_root=$ANDROID_HOME"
yes | $SDKM --licenses
$SDKM "platform-tools" "platforms;android-36" "build-tools;36.0.0" \
      "ndk;25.2.9519653" "cmake;3.22.1"
```

If you already have an SDK elsewhere, point `ANDROID_HOME` at it instead and install the
same packages there. Gradle, the `app/jni` Makefile and `tools/` all read `ANDROID_HOME`, and
fall back to `<repo>/android-sdk` when it isn't set.

### 4. The game

Copy your game folder to `game/` (see [No game included](#no-game-included)). The build
stops if it's missing.

The launcher icon is a blank placeholder: replace the five
`app/src/main/res/mipmap-*/ic_launcher.png` files with your own square PNGs, keeping their
names and sizes (mdpi 48, hdpi 72, xhdpi 96, xxhdpi 144, xxxhdpi 192 pixels).

To choose the touch buttons, edit `app/src/main/assets/touch_buttons.json`. For each of A B C X Y Z L R:

- `enabled`: `false` leaves the button off the screen until the player adds it with the gear button.
- `key`: the keyboard key it presses until the player picks another one, as an
  [Android keycode](https://developer.android.com/reference/android/view/KeyEvent) name without
  `KEYCODE_` (`ENTER`, `SHIFT_LEFT`, `Z`, `PAGE_UP`, …).

The D-pad and the gear button are always there. A mistake in the file stops the app at start; logcat
says what is wrong.

### 5. Build

```bash
export ANDROID_HOME="$PWD/android-sdk"   # in every new shell
tools/host-tools.sh          # builds host bison, Ruby 3.1, gperf, Autoconf 2.72, automake 1.17
make -C app/jni all-abis     # patches the native sources, pre-builds Ruby, OpenAL, FluidSynth, … for every ABI
./gradlew assembleDebug      # APK -> app/build/outputs/apk/debug/app-debug.apk (fails on any Checkstyle, PMD or Lint finding, on unused code,
                             # or if libmain.so can't load on minSdk, has the wrong arch or isn't 16 KB aligned)
```

The first three steps only run once, or again when a pinned dependency changes. After that, a
code change needs only `./gradlew assembleDebug`. To build just the emulator ABI (much faster),
use `make -C app/jni ABI=x86_64` and `./gradlew assembleDebug -Prpg.abis=x86_64`.

### 6. Test (optional)

With the `rpgtest` emulator (or another x86_64 emulator at 1080×1920) running,
`python3 -I -m unittest discover -v tests/e2e` builds a small self-made probe game and your game, installs each one and checks
that they work: Ruby, image, audio and movie formats, file names, RGSSAD archives, fonts, saves,
keyboard and touch input, the touch-control editor, the app's languages, rotation and screen shapes, updates,
leaving and coming back, and speed (with loose limits; the numbers go to `build/e2e/performance.json`). It uninstalls the app first, so the app's data on that emulator is lost.

The reasons behind each design choice are in [`docs/adr/`](docs/adr/).

## Translations

The app's own text is in [`app/src/main/res/values/strings.xml`](app/src/main/res/values/strings.xml) (English), with
one `values-<language>/strings.xml` per translation: Arabic, Belarusian, Catalan, Chinese (Simplified and
Traditional), Czech, Dutch, French, German, Greek, Hungarian, Indonesian (`in`), Interlingua, Italian, Japanese,
Korean, Lithuanian, Malay, Polish, Portuguese (European and Brazilian), Russian, Spanish, Thai, Turkish and Ukrainian.

**Claude (an AI) wrote the translations, and native speakers haven't reviewed them yet.** Corrections are welcome: edit
the language's file. For a new language, copy the English file to a new folder and leave out the strings marked
`translatable="false"`. A string without a translation shows in English (ADR 0053).

## Credits

This project builds on the work of others:

| Project | Role here | License |
|---|---|---|
| [mkxp-z](https://github.com/mkxp-z/mkxp-z) (from Ancurio's [mkxp](https://github.com/Ancurio/mkxp)) | The engine, built from upstream with [small patches](app/jni/patches/mkxp-z/) | GPL-2.0-or-later |
| [mkxp-z-android-reworked](https://github.com/BookerRues9/mkxp-z-android-reworked) by BookerRues9 | Reference recipe: the native dependency build (`app/jni/Makefile`, several `*.mk` files) and pinned dependency versions are ported from it | GPL-3.0 |
| [mkxp-z-android](https://github.com/thehatkid/mkxp-z-android) by thehatkid | The original Android port of mkxp-z, which the reworked recipe grew from | None stated |
| [SDL2](https://github.com/libsdl-org/SDL), SDL_image, SDL_ttf, [SDL_sound](https://github.com/icculus/SDL_sound) | Window, input, audio, the Android Java layer | zlib |
| [FreeType](https://freetype.org), [HarfBuzz](https://github.com/harfbuzz/harfbuzz) | Fonts and text shaping, bundled with SDL_ttf | FTL or GPL-2.0+ / MIT |
| [mkxp-z's Ruby 3.1](https://github.com/mkxp-z/ruby) | The RGSS scripting runtime | Ruby / BSD-2-Clause |
| [FluidSynth](https://github.com/FluidSynth/fluidsynth) + [gcem](https://github.com/kthohr/gcem) | MIDI playback | LGPL-2.1+ / Apache-2.0 |
| [GeneralUser GS](https://github.com/mrbumpy409/GeneralUser-GS) by S. Christian Collins | MIDI SoundFont | GeneralUser GS License |
| [OpenAL Soft](https://github.com/kcat/openal-soft) | Audio mixing, built with [one patch](app/jni/patches/openal/) for our CMake (bundles [{fmt}](https://github.com/fmtlib/fmt), PFFFT) | LGPL-2.0+ (MIT, BSD-style) |
| [PhysicsFS](https://github.com/icculus/physfs) | Game file system | zlib |
| [pixman](https://gitlab.freedesktop.org/pixman/pixman), [libiconv](https://www.gnu.org/software/libiconv/) (+ [gnulib](https://www.gnu.org/software/gnulib/) to bootstrap it), [uchardet](https://gitlab.freedesktop.org/uchardet/uchardet) | Graphics, text encoding | MIT / LGPL-2.1+ / MPL-1.1, GPL-2.0+ or LGPL-2.1+ |
| [libogg, libvorbis, libtheora](https://xiph.org/), [theoraplay](https://github.com/icculus/theoraplay) | Ogg audio and video | BSD-3-Clause / zlib |
| [libnsgif](https://www.netsurf-browser.org/projects/libnsgif/), [ghc::filesystem](https://github.com/gulrak/filesystem), [sigslot](https://github.com/palacaze/sigslot), [json5pp](https://github.com/kimushu/json5pp) | Embedded in mkxp-z | MIT |
| [rapidcsv](https://github.com/d99kris/rapidcsv), [SDL_GameControllerDB](https://github.com/mdqinc/SDL_GameControllerDB), [Liberation Sans](https://github.com/liberationfonts/liberation-fonts) | Embedded in mkxp-z: CSV files, controller mappings, default font | BSD-3-Clause / zlib / OFL-1.1 |
| [SFML](https://www.sfml-dev.org), [doing-sdl-right](https://github.com/Sentmoraap/doing-sdl-right) by Lilian Gimenez, [hue shader](https://gamedev.stackexchange.com/a/59808) by sam hocevar | Embedded in mkxp-z: geometry code, scaling shaders, hue changes | zlib / MIT / CC-BY-SA-4.0 |
| [HIDAPI](https://github.com/libusb/hidapi), [LibYAML](https://github.com/yaml/libyaml) | Controllers, embedded in SDL2; YAML, embedded in Ruby | HIDAPI License / MIT |
| [Android NDK](https://developer.android.com/ndk): libc++, cpufeatures | C++ runtime, processor detection | Apache-2.0 with LLVM exception / BSD-2-Clause |

None of these sources are stored in this repository. They are git submodules
([`.gitmodules`](.gitmodules)): the repository records only each one's URL and pinned commit,
`git clone --recurse-submodules` fetches them, and each keeps its own license. If you distribute an APK,
the GPL requires their license notices and the corresponding source code. The app's About & licenses screen has the
notices, from [`licenses.json`](app/src/main/assets/licenses.json) (ADR 0052), and links to the first entry's `url`:
if you change this project, point it to your own source code.
GitHub's automatic "Source code" archives leave out submodule contents, so they are not enough
for that: publish a source bundle that includes the fetched submodules.

The Java style check uses [Checkstyle](https://checkstyle.org) (LGPL-2.1-or-later), which Gradle
downloads at build time. [`config/checkstyle/checkstyle.xml`](config/checkstyle/checkstyle.xml) is
its `sun_checks.xml` with a few marked additions (ADR 0041, 0043). Nothing from Checkstyle goes into the APK.
[PMD](https://pmd.github.io) (BSD-style license) checks good practice the same way, with the rules in
[`config/pmd/pmd.xml`](config/pmd/pmd.xml) (ADR 0049).
R8, from the Android SDK, finds unused code; it only reports and doesn't change the APK (ADR 0050).

## License

Copyright (C) 2026 Carlson Santana Cruz

This program is free software: you can redistribute it and/or modify it under the terms of the
GNU General Public License as published by the Free Software Foundation, either version 3 of
the License, or (at your option) any later version. See [`LICENSE`](LICENSE).

This program is distributed in the hope that it will be useful, but WITHOUT ANY WARRANTY;
without even the implied warranty of MERCHANTABILITY or FITNESS FOR A PARTICULAR PURPOSE.
