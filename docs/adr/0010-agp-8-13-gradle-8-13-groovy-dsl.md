# 0010. AGP 8.13.2 on Gradle 8.13, Groovy DSL, no AndroidX deps

- Status: accepted
- Date: 2026-12-04

## Context and Problem Statement

M1 needs concrete Android Gradle Plugin / Gradle versions that build compileSdk 36 under
JDK 17 (ADR 0006), and a build-script language.

## Decision Drivers

- compileSdk 36 must be officially supported (no `suppressUnsupportedCompileSdk` hacks).
- Must run on JDK 17; stay on the AGP 8.x line (AGP 9 changes the DSL/Kotlin model).
- Minimal dependency surface: the app is a thin SDLActivity wrapper (ADR 0007).

## Considered Options

- AGP 8.9.x + Gradle 8.11 (CLAUDE.md's original lower bound; tops out at API 35).
- AGP 8.13.2 + Gradle 8.13 (newest 8.x on Google Maven at the time).
- AGP 9.x.

## Decision Outcome

Chosen: **AGP 8.13.2 + Gradle 8.13 (wrapper, `-bin`)**, Groovy DSL with `prop = value`
assignment syntax (the space syntax is deprecated for Gradle 10). App namespace /
applicationId **`br.com.carlsonsantana.gamedev.rmrgss`**; plain `android.app.Activity`, **no AndroidX
libraries** (SDLActivity doesn't need them).

### Consequences

- Good: supports API 36 cleanly; build is warning-free; tiny APK (~7.6 KB at M1).
- Bad: AGP 9 migration is deferred work. Changing applicationId later breaks upgrades of
  installed copies — pick the final ID before any public release (M8).

## More Information

Verified at M1: `./gradlew assembleDebug` → install → `am start` on `rpgtest` (API 30 x86_64).
