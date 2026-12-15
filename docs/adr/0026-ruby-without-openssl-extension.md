# 0026. Ruby without the openssl extension

- Status: accepted (changes ADR 0012's Ruby build). The OpenSSL library was removed later, ADR 0027.
- Date: 2026-12-15

## Context and Problem Statement

Ruby was configured with `--with-openssl-dir`, so its `openssl` C extension was statically
linked into `libruby.so`. No RPG Maker runtime has OpenSSL: RGSS1/RGSS2 (Ruby 1.8.1) and RGSS3
(Ruby 1.9.2) embed only the core classes plus `Zlib` and `Win32API`. Even on the device, the
extension was only half there: `lib/openssl/*.rb` isn't shipped, so `require 'openssl'` and
`OpenSSL::Digest::SHA256` fail. It also had no CA certificates, since its `OPENSSLDIR` is a
build-machine path. Nothing used it besides the old M4/M5 smoke test.

## Decision Outcome

Build Ruby **without** the openssl extension: `openssl` is in `--with-out-ext`, and
`--with-openssl-dir` and the `ruby: openssl` Makefile dependency are gone.

The OpenSSL library itself is **kept**. mkxp-z is built with `-DMKXPZ_SSL`, so its `HTTPLite`
client (cpp-httplib) links `libssl.a`/`libcrypto.a` into `libmain.so` for HTTPS. Upstream turns
off certificate verification there, so that client doesn't need a CA store either.

### Consequences

- Good: `libruby.so` (x86_64, unstripped) is 14.5 MB instead of 22.9 MB, and it exports
  no OpenSSL symbols (5357 before).
- Good: Ruby's build no longer depends on OpenSSL being built first.
- Bad: a game that does `require 'openssl'` (written for mkxp-z, not RGSS) won't find it. Such
  a game needed the `.rb` files shipped anyway (ADR 0012); revert this ADR along with that.

### Verification

`make -C app/jni ABI=x86_64 ruby`, `./gradlew assembleDebug -Prpg.abis=x86_64`,
`tools/check-symbols.py` PASS, Casia boots to its title screen on `rpgtest`.
