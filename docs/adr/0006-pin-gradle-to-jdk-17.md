# 0006. Pin Gradle to JDK 17

- Status: accepted
- Date: 2026-12-03

## Context and Problem Statement

Android Gradle Plugin 8.x and Gradle 8.13 require JDK 17–21 (AGP's baseline is 17). A newer
default JDK on the build machine may break the build or refuse to run it.

## Decision Drivers

- AGP/Gradle compatibility and reproducible builds.
- compileSdk 36 needs a recent AGP, which still targets JDK 17 as its baseline.

## Considered Options

- Install/select JDK 17 and pin Gradle to it.
- Use the newest JDK with the newest Gradle/AGP that claims support.
- Research an exact compatible combo before committing.

## Decision Outcome

Chosen option: "Pin Gradle to JDK 17." We pin the version, not a path: Gradle's daemon JVM
criteria (`toolchainVersion=17` in `gradle/gradle-daemon-jvm.properties`, Gradle 8.8+) make the
daemon run on any locally installed JDK 17, whatever the system default or `JAVA_HOME` is, so a
change of default JDK doesn't silently break builds and the repo holds no machine-specific path.

Revised 2026-12-08: originally pinned with `org.gradle.java.home=<absolute JDK path>` in
`gradle.properties`; replaced because that path differs per machine (and per distro).

### Consequences

- Good: stable, well-supported AGP builds; insulated from system JDK drift.
- Bad / risk: a JDK 17 must be installed where Gradle can detect it (standard locations, or
  `org.gradle.java.installations.paths`); Gradle 8.13 does not auto-download one here.

## More Information

Set in `gradle/gradle-daemon-jvm.properties`: `toolchainVersion=17`. Verified 2026-12-08:
launched with `JAVA_HOME` set to a newer JDK, the daemon still runs on JDK 17 and `assembleDebug` passes.
