# 0004. Target x86_64 first and verify on the existing emulator

- Status: accepted; extended by ADR 0024 (all four ABIs built, x86_64 still the dev/test ABI)
- Date: 2026-12-03

## Context and Problem Statement

mkxp-z ports normally build for ARM (arm64-v8a / armeabi-v7a). Development and testing
use an x86_64 emulator image (`android-30 google_apis x86_64`); no ARM device is available. An ARM `.so`
cannot run on an x86_64 emulator.

## Decision Drivers

- The user insists on verifying every step; the verify loop must be local and scriptable.
- No hardware on hand; downloading an ARM emulator image means slow host-emulated execution.

## Considered Options

- Build x86_64, test on the existing emulator.
- Build arm64-v8a, test on a physical phone over adb.
- Pull an arm64 emulator image.
- Build all ABIs, decide test target later.

## Decision Outcome

Chosen option: "Build x86_64, test on the existing emulator," because it keeps the
verification loop fully local and fast. `arm64-v8a` is added later (M8) for real devices by
extending the ABI list.

### Consequences

- Good: fast, local, scriptable verification; no extra hardware/downloads.
- Bad / risk: x86_64 Android builds of Ruby/SDL2 are less-trodden than ARM; arm support is
  deferred.

## More Information

Related: 0001 (engine build), 0005 (NDK).
