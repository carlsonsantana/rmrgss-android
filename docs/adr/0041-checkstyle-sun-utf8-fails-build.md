# 0041. Checkstyle with the Sun rules and UTF-8, failing every build

- Status: accepted
- Date: 2026-12-18

## Context and Problem Statement

The app's own Java (`app/src/main/java`: 7 classes, about 1,450 lines) had no style check. Its
style was consistent but undocumented: 100 columns, few `final` parameters, inline magic numbers,
Javadoc only where it helped. The comments and some UI strings also use non-ASCII characters
(→ ° — …), so a file saved in another encoding would quietly change the text.

We want one well-known style, checked by a tool, and a violation should stop the build rather
than become a warning nobody reads.

## Decision Drivers

- A standard rule set, not a home-made one to maintain.
- Fail, don't warn. The repo has no CI, so a check that has to be run by hand would be forgotten.
- The Java sources are UTF-8, and that has to hold.
- Upstream code (SDL's Java glue, compiled from `app/jni/SDL2`) is not ours to restyle.
- No new prerequisite: the build already needs JDK 17 (ADR 0006).

## Considered Options

- Rule set: **Checkstyle's stock `sun_checks.xml`**, Sun with relaxed rules (100 columns, no
  `FinalParameters`, …), Google style.
- Existing violations (499 at the start): **fix the code**, or record them in a baseline of
  suppressions so only new code must pass.
- When it fails: **every build (`preBuild`)**, only on `./gradlew check`, or a git pre-commit hook.
- Encoding: **valid UTF-8 without BOM**, valid UTF-8 with BOM allowed, or pure ASCII.
- Escape hatch: **none**, `@SuppressWarnings("checkstyle:…")`, or a central suppressions file.

## Decision Outcome

Chosen options: the stock Sun rules, with the code fixed to pass them. The check fails every build,
files must be valid UTF-8 without a BOM, and there is no escape hatch.

- **Tool:** Gradle's built-in `checkstyle` plugin with `toolVersion = '12.3.1'`. Checkstyle 13 and
  later need Java 21, and Gradle runs Checkstyle on the daemon's JDK 17. `maxWarnings = 0` and
  `ignoreFailures = false`. AGP doesn't create Checkstyle tasks, so `app/build.gradle` registers
  `:app:checkstyle` over `src/main/java` only (SDL's glue is excluded) and makes `preBuild` and
  `check` depend on it. `./gradlew assembleDebug` stops at the first violation.
- **Config:** `config/checkstyle/checkstyle.xml` is the 12.3.1 jar's `sun_checks.xml`, copied
  verbatim apart from blocks marked `rmrgss`:
  - `charset = UTF-8` on the Checker, so files are read as UTF-8.
  - `RegexpSingleline` `invalidUtf8`: Checkstyle decodes with `CodingErrorAction.REPLACE`, so bytes
    that aren't valid UTF-8 become U+FFFD and this check reports them. A real U+FFFD in source must
    be written `�`.
  - `RegexpSingleline` `utf8Bom`: a leading U+FEFF is an error.
  - TreeWalker `skipFileOnJavaParseException = true` with `javaParseExceptionSeverity = error`.
    The Java parser can't read a BOM, and without these properties Checkstyle aborts with a stack
    trace, so `utf8Bom` never reports. With them, the file gets an ordinary error and `utf8Bom`
    names the cause. The build still fails.
  - The stock `SuppressionFilter` and `SuppressionXpathFilter` are removed. They are optional
    hooks for suppression files, and this project allows no suppressions.
- **javac** uses `compileOptions.encoding = 'UTF-8'` too, so the compiler and Checkstyle agree.
- **Code:** reformatted to pass, with no behaviour change. That meant 80 columns, `final`
  parameters, Javadoc with `@param`/`@return` on every method and field, named constants instead
  of magic numbers, and braces on every block. It also meant one declaration per line, no hidden
  fields (constructor parameters renamed), and `package-info.java` for both packages.
  `ImmersiveSDLActivity` copies its parameter into a local instead of reassigning it.
  `GameActivity` is now `final`, which satisfies `DesignForExtension`.

### Consequences

- Good: one documented style, checked in a couple of seconds on every build, and the sources are
  guaranteed to be clean UTF-8.
- Good: nothing new to install. Gradle fetches Checkstyle from Maven Central like other build deps.
- Bad: Sun's rules are verbose (Javadoc on private fields, `final` everywhere, 80 columns), so
  even a quick experiment has to comply before it builds.
- Bad: no way to excuse a single line. A real clash with an Android or SDL API has to be solved in
  code, or by a new ADR that adds a suppression mechanism.
- Note: bumping `toolVersion` means recopying `sun_checks.xml` from the new jar and re-applying the
  `rmrgss` blocks. Moving to Checkstyle 13+ also needs a Java 21 toolchain for the task.

## More Information

Verified on 2026-12-18. `./gradlew :app:checkstyle` reports 0 violations, and the report lists
only our 10 files (no SDL glue). These failed the build:

- a 93-column line (`assembleDebug` stopped in `:app:checkstyle`)
- a file with an ISO-8859-1 byte (`invalidUtf8`)
- a file starting with a UTF-8 BOM (`utf8Bom` plus the TreeWalker parse error)
- a syntax error (TreeWalker parse error)

A file with valid UTF-8 `é` passed. The x86_64 APK built, and the game ran on `rpgtest`.
