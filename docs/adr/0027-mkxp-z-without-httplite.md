# 0027. mkxp-z without HTTPLite (and so without OpenSSL)

- Status: accepted (changes ADR 0013's source list, supersedes the "OpenSSL is kept" part of ADR 0026)
- Date: 2026-12-15

## Context and Problem Statement

Upstream mkxp-z always builds `binding/http-binding.cpp`, a Ruby module `HTTPLite`
(`get`, `post`, `post_body`, `JSON.parse/stringify`) on top of cpp-httplib in `src/net/`. It has no
meson option to turn it off. With `-DMKXPZ_SSL` it also links OpenSSL for HTTPS, with certificate
verification disabled. OpenSSL was in our build only for this.

No RGSS runtime has `HTTPLite`, so only games written for mkxp-z can use it. Our game doesn't
use it: none of its scripts mention `HTTPLite`, `Net::` or `TCPSocket`. Without it, the app has
no network client, and we drop a dependency that is large, slow to build and needs security
updates.

## Decision Outcome

Remove `HTTPLite`, and OpenSSL with it:

- **Patch `0004-remove-httplite.patch`** removes the `httpBindingInit()` call from
  `binding-mri.cpp`. `json2rb`/`rb2json` move from `http-binding.cpp` into `binding-mri.cpp`,
  because the `CFG` module (`CFG[]`, `CFG[]=`, `CFG.to_hash`) needs them too.
- **`mkxp-z.mk`** no longer compiles `binding/http-binding.cpp`, `src/net/*.cpp`, or defines
  `MKXPZ_SSL`. It no longer links `openssl`.
- **OpenSSL is gone**: the `app/jni/openssl` submodule, the Makefile's `openssl` target and the
  `openssl`/`libcrypto` modules in `prebuilt.mk`.

### Consequences

- Good: `libmain.so` has no OpenSSL and no HTTP client: no `SSL_*`, `EVP_*` or
  `httplib` symbols, and no `HTTPLite` string. The network surface is smaller.
- Good: one dependency less to fetch, build (×4 ABIs) and keep patched.
- Bad: a game that uses `HTTPLite` fails with `NameError`. Undo this ADR for such a game.
- When bumping the mkxp-z pin, re-check the patch and that no other source started needing
  `src/net/` or the JSON helpers' old location.

### Verification

`./gradlew assembleDebug` (all four ABIs) and `tools/check-symbols.py` PASS. On `rpgtest`
(x86_64), Casia boots to its title screen. A preload probe showed `defined?(HTTPLite)` is nil,
and that `CFG['preloadScript']`, a `CFG[]=`/`CFG[]` round trip of nested JSON, and
`CFG.to_hash` all work.
