# 0049. PMD good practice rules, failing every build

- Status: accepted
- Date: 2026-12-24

## Context and Problem Statement

Checkstyle (ADR 0041) checks how our Java looks and Android Lint (ADR 0042) how it uses Android.
Neither asks for meaningful names, for early returns instead of nesting, or catches common Java
mistakes such as an unclosed file or an empty `catch`. The code had one- and two-letter names
(`c`, `hw`, `px`) and touch and drawing methods with deep nesting.

## Decision Drivers

- Fail, don't warn, as with the other two checks.
- Few false alarms: a rule must be worth following every time.
- No new prerequisite: it has to run on the build's JDK 17.

## Considered Options

- **PMD with rules named one by one.**
- PMD with whole categories: 549 findings on our 9 files, mostly matters of taste, and a PMD bump
  could add rules by itself.
- More Checkstyle rules: name patterns and `NestedIfDepth` exist, but few rules about mistakes.

## Decision Outcome

Chosen option: PMD with named rules.

- **Tool:** Gradle's built-in `pmd` plugin with `toolVersion = '7.30.0'`. `:app:pmd` checks
  `src/main/java` only (not SDL's glue).
- **When:** `package<Variant>` and `check` depend on it. PMD needs the compiled classes to resolve
  types, so like Lint it can't run from `preBuild`. It uses the debug classes for both variants.
- **Rules:** `config/pmd/pmd.xml`, grouped by purpose.
  - `ShortVariable`: at least 3 letters, except `x`, `y`, `dx` and `dy`. PMD itself allows short
    loop, catch and lambda variables. It checks length, not meaning.
  - No rule asks for early returns directly. `CognitiveComplexity` (limit 15),
    `AvoidDeeplyNestedIfStmts`, `ConfusingTernary` and `CollapsibleIfStatements` push that way.
- **Left off on purpose:**
  - `OnlyOneReturn`: the opposite of early returns.
  - `LambdaCanBeMethodReference`: wants `this::performClick`, which Lint rejects (ADR 0042).
  - `DoNotTerminateVM`, `CallSuperLast`: `GameActivity.onDestroy` must exit the process (ADR 0015).
  - `ReturnEmptyCollectionRatherThanNull`: null from `GamepadConfig.position` means "default place".
  - `ExceptionAsFlowControl`: `GameInstaller` throws to its own `catch`, which logs the failure.
- **Code**, with no intended behaviour change:
  - Short names replaced.
  - `TouchGamepadView`: `onTouchEvent`, `onDraw` and `controlAt` split into smaller methods;
    `margin` is a local variable.
  - `GameInstaller` names UTF-8 when it reads and writes its lists (Android's default anyway).

### Consequences

- Good: names, nesting and common mistakes are checked on every build.
- Bad: PMD reads one file at a time, so it doesn't report unused package-private or public
  members. That needs a whole-program tool such as R8's `-printusage`.
- Note: PMD honours `// NOPMD` and `@SuppressWarnings("PMD…")`. As with Checkstyle, we don't use
  them: fix the code, or change the rule list with a reason.
- Note: PMD marks old rules as deprecated in the build output. On a bump, replace them.

## More Information

Verified on 2026-12-24: `./gradlew assembleDebug -Prpg.abis=x86_64` passes with 0 PMD, Checkstyle
and Lint findings. A file with a one-letter parameter stopped it in `:app:pmd`, and the APK wasn't
rebuilt. `--dry-run` shows `pmd` before `packageRelease` too. A class of deliberate mistakes made
16 of the rules report, and `x` and `dy` passed. All 93 e2e tests passed on `rpgtest`, in two runs
because the emulator exited during the first (83 tests, then the other 10).
