# 0028. Ruby without the socket extension

- Status: accepted (changes ADR 0012's Ruby build, follows ADR 0026)
- Date: 2026-12-15

## Context and Problem Statement

`--with-static-linked-ext` compiled Ruby's `socket` C extension (`TCPSocket`, `UDPSocket`,
`UNIXSocket`, `Addrinfo`, …) into `libruby.so`. No RPG Maker runtime has sockets: RGSS1/RGSS2/RGSS3
embed only the core classes plus `Zlib` and `Win32API`. The app has no `INTERNET` permission
either, so TCP/UDP calls would fail anyway, and `socket.rb` (the pure-Ruby part) isn't shipped
(ADR 0012). Nothing in mkxp-z, the compat layer (ADR 0018) or the game uses it. After ADR 0026
removed `openssl` and ADR 0027 removed `HTTPLite`, it was the last networking code left.

## Decision Outcome

Build Ruby **without** the socket extension: `socket` is in `--with-out-ext`, next to `openssl`.

### Consequences

- Good: `libruby.so` (x86_64, unstripped) is 14.2 MB instead of 14.5 MB, and it no longer exports
  `Init_socket` or `rsock_*` symbols. arm64-v8a 13.7 MB, x86 13.9 MB, armeabi-v7a 11.8 MB.
- Good: the engine has no networking code left, which matches the manifest's permissions.
- Bad: a game that does `require 'socket'` (written for mkxp-z, not RGSS) gets a `LoadError`.
  To support one, revert this ADR, add the `INTERNET` permission and ship `socket.rb`.

### Verification

`make -C app/jni ABI=<abi> ruby` for all four ABIs (after deleting `build-<abi>/lib/libruby.so*`),
`./gradlew assembleDebug`, `tools/check-symbols.py` PASS. On `rpgtest`, a temporary probe in
`compat.rb` got `LoadError: cannot load such file -- socket`, and `Socket`/`TCPSocket` were
undefined. Casia boots to its title screen.
