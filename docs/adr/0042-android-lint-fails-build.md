# 0042. Android Lint, failing every build

- Status: accepted
- Date: 2026-12-18

## Context and Problem Statement

Checkstyle (ADR 0041) checks how the Java looks, not whether it is right for Android. Some
mistakes only show on devices we don't test on. The emulator runs API 30, minSdk is 24 and
targetSdk is 34, so an API newer than minSdk or a rule that only Android 14 enforces works on
`rpgtest` and fails elsewhere. `tools/check-symbols.py` guards the native side against this.
Nothing guarded the Java and the manifest.

The first run of Android Lint found 52 errors and 53 warnings. Every error and most warnings
were in SDL's Java glue. Our code and manifest had 9 warnings: no launcher icon, a repeated
activity label, `onTouchEvent` without `performClick`, fixed English text in `setText`, and
four findings that are fine here.

## Decision Drivers

- Fail, don't warn, as with Checkstyle (ADR 0041): the repo has no CI.
- SDL's glue (compiled from `app/jni/SDL2`) is upstream code: not ours to fix in place.
- No new prerequisite: Lint ships with AGP.
- An exception must be visible and explained, not scattered through the code.

## Considered Options

- Tool: **Android Lint** (built into AGP), Error Prone, PMD / SpotBugs.
- When it fails: **before every APK is packaged**, only on `./gradlew check`, in `preBuild`.
- SDL's findings: **ignore the `jni/SDL2/**` path in `lint.xml`**, a `lint-baseline.xml`,
  patch them.
- Our accepted findings: **`app/lint.xml` entries with a reason**, `@SuppressLint` /
  `tools:ignore` in the code, a baseline.

## Decision Outcome

Chosen options: Android Lint before every APK is packaged. SDL's glue is ignored by path, and
each accepted finding of ours is an `app/lint.xml` entry with its reason.

- **Config:** `android.lint` in `app/build.gradle` sets `abortOnError`, `warningsAsErrors`,
  `checkDependencies = false` and `lintConfig = file('lint.xml')`. Every warning fails.
- **When:** `package<Variant>` depends on `lint<Variant>`, so `assembleDebug`, `installDebug` and
  release builds all stop on a finding before an APK is made. Not from `preBuild` like Checkstyle:
  Lint reads the compiled classes and compiling depends on `preBuild`, which would be a cycle.
  Release builds also keep AGP's own `lintVitalRelease`.
- **`app/lint.xml`** is the only place for exceptions; there is no `@SuppressLint` or
  `tools:ignore` in the code. It ignores:
  - `jni/SDL2/**` for every issue. A baseline would have to be redone on every SDL pin bump.
  - The Gradle/AGP version nags, because the versions are pinned on purpose (ADR 0010).
  - `UnusedAttribute` for `android:preferMinimalPostProcessing`, an API 30+ hint that older
    Androids ignore.
  - `ViewConstructor` on `TouchGamepadView`, which is only built in code and never inflated
    from XML.
- **Our findings, fixed:**
  - Launcher icon: a blank placeholder made of five PNGs,
    `res/mipmap-{m,h,xh,xxh,xxxh}dpi/ic_launcher.png` (48–192 px). These are plain images
    anyone can replace (README "The game"), rather than adaptive-icon XML.
  - Gear tap: it now goes through `TouchGamepadView.performClick()`, which also lets
    accessibility services open the editor. It's posted as `() -> performClick()`, because
    Lint doesn't count the method reference `this::performClick` as a call.
  - All of `GamepadEditor`'s visible texts are now in `res/values/strings.xml` (`editor_*`).
  - The activity's repeated `android:label` was removed.

### Consequences

- Good: API-level, manifest and Android-misuse mistakes stop the build, like style violations.
- Good: every exception is in one file, with its reason.
- Bad: Lint adds a few seconds to a build when sources change (its tasks are cached otherwise).
- Bad: SDL's glue is unchecked. Its findings have to be reviewed by hand on an SDL pin bump.
- Note: Lint skips SDL's glue, but its code still runs. On the 2026-12-18 review, SDL 2.32.10's
  `HIDDeviceManager` registers a receiver for its own `USB_PERMISSION` broadcast without
  `RECEIVER_EXPORTED`/`RECEIVER_NOT_EXPORTED`. With targetSdk 34, Android 14+ throws a
  `SecurityException`, which SDL's HIDAPI catches and logs: no crash, but HIDAPI USB controllers
  probably don't work there. Not patched yet. Its 4 `NewApi` errors are false alarms: that code
  only runs on API 26+.

## More Information

Verified on 2026-12-18: `./gradlew :app:lintDebug` reports 0 issues. `--dry-run` shows
`lintDebug` before `packageDebug` for both `assembleDebug` and `installDebug`, and `lintRelease`
before `packageRelease`. Making a string resource unused stopped `assembleDebug` in
`:app:lintDebug` with `UnusedResources`, and the APK wasn't rebuilt. On `rpgtest` (x86_64), the
blank icon showed in the launcher, the gear opened the editor, and every editor dialog showed
the same text as before.
