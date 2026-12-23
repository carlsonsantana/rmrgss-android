# 0040. Ship Ruby's pure-Ruby standard library with the game

- Status: accepted (resolves ADR 0012's stdlib follow-up); amended by 0048: the library is in `assets/ruby/` -> `files/ruby/`
- Date: 2026-12-17

## Context and Problem Statement

ADR 0012 put only Ruby's C extensions on the device, linked into `libmain.so` (ADR 0035). The
pure-Ruby standard library (`set.rb`, `base64.rb`, `fileutils.rb`, …) was not shipped. Several
linked C extensions also have a Ruby front file that `require` loads first (`json.rb`,
`bigdecimal.rb`, `digest.rb`, `psych.rb`, `date.rb`), so `require 'json'` failed as well, even
though the C code was in the library. Only extensions without a front file (`zlib`, `stringio`,
`strscan`, …) loaded.

Stock RGSS scripts don't need any of this, but community scripts and games do use `set`, `json`,
`base64`, `digest`, … A game that does would stop with a `LoadError`.

mkxp-z sets `$LOAD_PATH` from `rubyLoadpath` in `mkxp.json`. When that key is empty, it adds only
the game folder, which is also the working directory.

## Decision Drivers

- A game that runs on Windows with `require 'set'` should run here, with no edits to `game/`.
- The standard library must match the Ruby we link (3.1.7), and follow the pin.
- No extra native code and no per-ABI copies.

## Considered Options

- Ship only the files a game is found to need.
- Embed the `.rb` files in `libmain.so` and load them through a custom loader hook.
- **Ship the standard library as game assets, minus what can't work, and put it on `$LOAD_PATH`.**

## Decision Outcome

Chosen option: "ship the standard library as game assets". It covers every game at once for
1.5 MB (0.47 MB compressed), and it needs no native code.

- **Source:** the Makefile's `install-local install-ext` (ADR 0012) already installs the library
  into `app/jni/build-<abi>/lib/ruby/3.1.0/`. Its `.rb` files are the same for every ABI, so
  Gradle's `syncGameAssets` copies them once, from the first ABI in `rpg.abis`, into
  `<game>/android/ruby/`. The per-ABI `*-linux-android*/` folder (`rbconfig.rb`) is skipped. If
  that folder is missing, the task fails and says which `make` to run.
- **Left out** (exclude list in `app/build.gradle`):
  - Developer tools: `rubygems`, `bundler`, `rdoc`, `irb`, `reline`, `readline.rb`, `mkmf.rb`, `un.rb`.
  - Networking (no `socket` ext and no `INTERNET` permission, ADR 0026, 0028): `net/`, `drb`,
    `rinda`, `open-uri.rb`, `resolv*.rb`, `socket.rb`, `ipaddr.rb` (requires `socket` at load).
  - Front files of extensions in `--with-out-ext` (ADR 0026, 0036): `openssl`, `ripper`,
    `coverage.rb`, `syslog/`, `io/console/`.
  
  Files that only try such an extension inside `rescue LoadError` (`pp`, `fileutils`,
  `securerandom`) are kept.
- **`mkxp.json`:** `"rubyLoadpath": [".", "android/ruby"]`. The `"."` is required: once the key is
  set, mkxp-z no longer adds the game folder itself.

### Consequences

- Good: `require` of the standard library works, including the front files of the linked C
  extensions (`json`, `bigdecimal`, `digest`, `psych`/`yaml`, `date`).
- Good: the library follows the Ruby pin automatically, and the APK stores it once for all ABIs.
- Bad: +1.5 MB extracted into `files/game/android/ruby/` on first launch.
- Bad: when an extension is added to or removed from `--with-out-ext`, the Gradle exclude list
  must be updated by hand.
- Note: **bundled gems** (`matrix`, `prime`, `rexml`, `rss`, `net-ftp`, …) are not part of the
  standard library in Ruby 3.1. `install-local` doesn't install them, so they are still missing.
  If a game needs one, add its `lib/` from the gem the same way.

## More Information

Verified on `rpgtest` (x86_64) on 2026-12-17, with a temporary preload that wrote its results to a
file. `$LOAD_PATH` = `[".", "android/ruby"]`, and `require` succeeds for `set`, `json`, `base64`,
`bigdecimal`, `digest`, `digest/sha2`, `date`, `time`, `psych`, `yaml`, `stringio`, `strscan`,
`zlib`, `ostruct`, `forwardable`, `singleton`, `observer`, `securerandom`, `pp`, `fileutils`,
`tmpdir`, `csv`, `erb`, `cgi`, `uri`, `logger` and `pathname`. `JSON.generate`/`parse`, `Set`,
`Base64`, `Digest::SHA256`, `BigDecimal`, `YAML.dump`/`load`, `ERB` and `SecureRandom.hex` give
correct results. `matrix`, `socket` and `openssl` raise `LoadError`, as expected. The game
(Tina of the Stars) still reaches its title, and `check-symbols.py` passes (native code is
unchanged).
