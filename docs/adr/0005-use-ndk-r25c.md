# 0005. Use NDK r25c (25.2.9519653)

- Status: accepted
- Date: 2026-12-03
- Supersedes: the earlier intent to use NDK r23.2 (23.2.8568313)

## Context and Problem Statement

The native stack (Ruby 3.1, SDL2, OpenAL, FluidSynth) is hard to cross-compile and is
sensitive to NDK version. We initially intended
r23.2 (from the older `thehatkid` port), but the most complete, maintained recipe is the
`mkxp-z-android-reworked` fork, which documents **r25c** and explicitly supports x86_64.

## Decision Drivers

- Match the most complete, x86_64-capable reference recipe to minimise surprises.
- The `get_deps.sh` / `Makefile` we will mine were written/tested against r25c.

## Considered Options

- r25c (25.2.9519653) — reworked fork's documented recipe.
- r23.2 (23.2.8568313) — older thehatkid port; weaker x86_64 story.
- Newest NDK (r26/r27) — furthest from any documented recipe.

## Decision Outcome

Chosen option: "r25c," because it aligns with the scripts we are reusing and the one recipe
with proven x86_64 support. Installed via `sdkmanager "ndk;25.2.9519653"` (done in M0).

### Consequences

- Good: best alignment with the reference build scripts; x86_64 proven there.
- Bad / risk: not the newest toolchain.

## More Information

Supersedes the would-be r23.2 record. Related: 0001, 0004.
