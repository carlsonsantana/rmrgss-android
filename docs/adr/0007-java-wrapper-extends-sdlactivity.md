# 0007. Java wrapper extends SDL's SDLActivity

- Status: accepted
- Date: 2026-12-03

## Context and Problem Statement

mkxp-z uses SDL2, which ships `SDLActivity.java` as the standard Android entry point handling
the GL surface, input, and audio plumbing. We need an Android entry activity that loads the
engine `.so` and launches the bundled game.

## Decision Drivers

- Reuse SDL's battle-tested surface/input/audio glue.
- User referred to "the Java part"; the port references are mostly Java.

## Considered Options

- Java Activity extending `SDLActivity`.
- Kotlin Activity extending `SDLActivity`.
- Custom `NativeActivity`/`GameActivity` glue (no SDLActivity).

## Decision Outcome

Chosen option: "Java Activity extending `SDLActivity`," because it matches the SDL/port
convention and the user's wording, with minimal custom code. Our subclass adds only the
first-launch asset extraction (ADR 0008) and later the touch overlay (ADR 0009).

### Consequences

- Good: minimal, conventional, reuses SDL plumbing.
- Bad / risk: tied to SDL's Android lifecycle assumptions.

## More Information

Entry point: `app/src/main/java/.../GameActivity.java`. Related: 0008, 0009.
