# 0036. Ruby without developer and terminal extensions

- Status: accepted (changes ADR 0012's Ruby build, follows ADR 0026 and 0028); `objspace` is back since ADR 0039
- Date: 2026-12-16

## Context and Problem Statement

`--with-static-linked-ext` builds every C extension that isn't in `--with-out-ext` into
`libruby-android.a`, and from there into `libmain.so` (ADR 0035). The extension table in
`ext/extinit.o` references every extension's `Init_*`, so `--gc-sections` can't drop the
ones nothing uses. Eight of them can't matter to an RPG Maker game:

| Extension | What it is | Why no game needs it |
|---|---|---|
| `cgi/escape` | C speedup for HTML/URL escaping | Not in any RGSS; a game would ship the pure-Ruby `cgi.rb` |
| `coverage` | Line coverage for test suites | Development tool |
| `io/console` | Terminal raw mode, `getch`, window size | No terminal; input goes through SDL |
| `objspace` | `memsize_of`, `ObjectSpace.dump`, allocation tracing | Profiling. Core `ObjectSpace.each_object`/`garbage_collect` don't need it |
| `pty` | Child processes in pseudo-terminals | Games can't spawn processes on Android, and RGSS never could |
| `racc/cparse` | C runtime for Racc-generated parsers | Needs `racc/parser.rb` (not shipped), which falls back to pure Ruby without it |
| `ripper` | Ruby's parser exposed to Ruby | Used by irb, rdoc and linters |
| `syslog` | Unix syslog | No game uses it; Ruby 3.4 moved it out of the default install |

RGSS1/RGSS2 (Ruby 1.8.1) and RGSS3 (Ruby 1.9.2) embed only the core classes plus `Zlib` and
`Win32API`, so no game written for them can call these. Libraries a game needs are shipped
with the game as `.rb` files: Casia's only `require` is its own `Data/fileutils.rb` (Ruby
1.8), which lazily requires `etc` (kept). mkxp-z itself only requires `zlib`, and `compat.rb`
(ADR 0018) requires nothing. The `.rb` halves of these extensions (`ripper.rb`, `objspace.rb`,
`expect.rb`, `io/console/size.rb`, …) aren't shipped either (ADR 0012).

## Decision Outcome

Build Ruby **without** them: `cgi/escape`, `coverage`, `io/console`, `objspace`, `pty`,
`racc/cparse`, `ripper` and `syslog` join `openssl` and `socket` in `--with-out-ext`. (It is a
single option on one line: autoconf keeps only the last `--with-out-ext`, and a make
backslash-newline would put a space into the list.)

### Consequences

- Good: `libmain.so` in the APK is 216–320 KB smaller per ABI, 1.06 MB over the four:

  | ABI | before | after | saved |
  |---|---|---|---|
  | arm64-v8a | 15,166,008 | 14,883,792 | 282,216 |
  | armeabi-v7a | 12,284,932 | 12,069,652 | 215,280 |
  | x86 | 17,361,144 | 17,041,328 | 319,816 |
  | x86_64 | 16,488,352 | 16,196,704 | 291,648 |

  `ripper` alone was ~205 KB of x86_64 code (its own copy of the parser).
- Bad: a game written for mkxp-z (not RGSS) that does `require 'ripper'` etc. gets a
  `LoadError`. To support one, remove the extension from `--with-out-ext` and ship its `.rb`
  files if it has any.

### Verification

`make -C app/jni ABI=<abi> ruby` for all four ABIs (after deleting
`build-<abi>/lib/libruby-android.a`); `obj-<abi>/ruby/exts.mk` no longer lists them.
`./gradlew assembleDebug`, `tools/check-symbols.py` PASS for all four. On `rpgtest` (x86_64),
a temporary probe in `compat.rb` got `LoadError: cannot load such file -- <ext>` for each of
the eight (and `socket`), while `zlib`, `etc`, `stringio`, `strscan` and `digest` loaded,
`ObjectSpace.each_object(Module)` counted 426 and `ObjectSpace.garbage_collect` ran. Casia
boots to its title screen.
