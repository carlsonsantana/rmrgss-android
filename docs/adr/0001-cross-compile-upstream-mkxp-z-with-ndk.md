# 0001. Cross-compile upstream mkxp-z with the Android NDK

- Status: accepted
- Date: 2026-12-03

## Context and Problem Statement

We need the mkxp-z engine running on Android. Upstream `mkxp-z/mkxp-z` is desktop-only
(Meson; Windows/Linux/macOS) with no Android support. Working Android forks exist
(`thehatkid/mkxp-z-android`, `mkxp-z-android-reworked`, and the `Yami` frontend).

## Decision Drivers

- User explicitly asked to "compile it using Android NDK" and control the build.
- Want to be able to fix engine bugs and track upstream, not depend on an opaque binary.
- Existing forks have already solved the hard cross-compile details.

## Considered Options

- Cross-compile upstream mkxp-z ourselves via NDK (fork scripts as reference).
- Fork an existing Android port wholesale.
- Ship a prebuilt `.so`/APK from a port's releases.

## Decision Outcome

Chosen option: "Cross-compile upstream ourselves via NDK," because it matches the user's
intent and keeps full control of the engine, while we still de-risk by reusing the forks'
`get_deps.sh` / `Makefile` / `make_xxd.sh` as the reference recipe.

### Consequences

- Good: full control; upstream-trackable; understand the whole build.
- Bad / risk: significant cross-compile effort, especially Ruby 3.1 (see 0005).

## More Information

Supersedes nothing. Related: 0004 (ABI), 0005 (NDK version).
