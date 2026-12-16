# 0038. Apply the patches in the Makefile

- Status: accepted (amends ADR 0037: `app/jni/get_deps.sh` is removed)
- Date: 2026-12-16

## Context and Problem Statement

After ADR 0037, `app/jni/get_deps.sh` no longer fetched anything: it only applied
`patches/<dep>/*.patch` to the submodules. It was a separate setup step between
`git submodule update` and `make -C app/jni`. If you forgot it, for example after a pull that
added a patch, nothing complained and the build quietly used unpatched sources. The user wants
the script gone and its job done by the Makefile.

## Decision Drivers

- One fewer manual step, so the patches can't be skipped by mistake.
- Keep the old behaviour: idempotent, and it fails loudly when a patch no longer applies.
- `make` must already run before `./gradlew` (it builds the pre-built libs and `mkxpz-gen`).

## Considered Options

1. Keep `get_deps.sh` as a separate step.
2. Keep the script and have a Makefile target call it.
3. **Remove the script; a `patch` target in the Makefile does its job.**

## Decision Outcome

Chosen option: **3**, the user's choice.

- `make -C app/jni patch` runs the same loop as the script, over `$(sort $(wildcard patches/*/*.patch))`:
  already applied (`git apply --reverse --check`) → nothing is printed; applies cleanly → applied;
  otherwise → `DOES NOT APPLY to <dep> <commit>` and the build stops.
- `all` (and so `all-abis`, once per ABI) and `mkxpz-gen` depend on `patch`.
- `$(LIBDIR)/libopenal.a` depends on `patches/openal/*.patch` (so it rebuilds when they change)
  and is order-only on `| patch` (patched first, but a phony target doesn't force a rebuild).
- There is no stamp file. The check runs on every `make` and takes milliseconds, so a submodule
  reset by `git submodule update --force`, `git checkout .` or a pin bump gets patched again.

### Verification (2026-12-16)

- All patches already applied → `make patch` prints nothing, exit 0.
- OpenAL patch reverted by hand → `make patch` re-applies it; a second run prints nothing.
- An unappliable patch in `patches/openal/` → `DOES NOT APPLY to openal dc7d705`, make exit 2.
- `make -n ABI=<abi> openal` does not rebuild an up-to-date OpenAL.

### Consequences

- Good: setup is submodules → `tools/host-tools.sh` → `make` → `./gradlew`, and the patches
  can't be forgotten by anyone who runs make.
- Good: OpenAL rebuilds when its patches change. Before, a new patch was applied to the source
  but the old `libopenal.a` stayed in use.
- Bad: mkxp-z is compiled by ndk-build (Gradle), which doesn't run make. After a pull that adds an
  mkxp-z patch, run `make -C app/jni` (or `make -C app/jni patch`) before `./gradlew`, as you would
  have run `get_deps.sh`.
- Bad: a patch that no longer applies (after a pin bump) stops every Makefile target, even one
  that doesn't use that dependency.
- Neutral: the loop is shell inside make (`$$` escapes). There is still a single copy of it.

## More Information

- ADR 0013 and 0035 (the patches), 0025 and 0037 (submodules).
