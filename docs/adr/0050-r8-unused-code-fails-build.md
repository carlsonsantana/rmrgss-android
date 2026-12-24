# 0050. R8 finds unused code, failing every build

- Status: accepted
- Date: 2026-12-24

## Context and Problem Statement

PMD (ADR 0049) reads one file at a time, so it reports unused private members only. A
package-private or public method, or a whole class, that nothing uses any more goes unnoticed. The
app is not a library: whatever Android doesn't start and our code doesn't reach is dead.

## Considered Options

- **R8's `-printusage` report, read by a Gradle task.**
- Error Prone's `UnusedMethod`: private methods only.
- Qodana's "Unused declaration": looks at the whole project, but it is a separate, heavy tool.
- Turning on `minifyEnabled`: removes unused code from the APK instead of telling us about it.

## Decision Outcome

Chosen option: `:app:unusedCode` runs R8 only for its report. The APK is still built without R8.

- **Tool:** R8 from the SDK's build-tools (`lib/d8.jar`), already needed by the build. Nothing new
  to download.
- **When:** `package<Variant>` and `check` depend on it, like PMD. It checks the debug classes.
- **Scope:** the classes compiled from `app/src/main/java`. SDL's glue is on R8's classpath, so
  overriding its methods counts as use, but its own unused code isn't reported.
- **Entry points:** `config/r8/unused-code.pro`. It keeps `GameActivity`, which Android starts by
  name, and anything with an annotation that ends up in the class file. `@Override` and
  `@SuppressWarnings` don't, so they don't excuse unused code.
- **Not reported:**
  - `static final` constants of primitive or `String` type. javac copies their values into the code
    that uses them, so R8 lists all of them as unused.
  - The private constructor of a class with only static methods, which Checkstyle requires.

### Consequences

- Good: dead methods and classes stop the build, also when only other dead code uses them.
- Bad: an unused non-private constant, or a non-private field with an initial value, isn't found
  (the initialiser counts as a use). PMD finds the private ones.
- Note: code reached only from outside Java (a new activity or service in the manifest, a method
  called through JNI or reflection) must get a `-keep` rule in `unused-code.pro`.

## More Information

Verified on 2026-12-24 with `-Prpg.abis=x86_64`. The code has no findings. A planted class, a
package-private and a public method, and a private method called only by one of them were all
reported, and the APK wasn't rebuilt. An annotated class and method weren't reported.
