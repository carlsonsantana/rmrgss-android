# 0044. The native-library check runs in ndk-build, behind a stamp file

- Status: accepted
- Date: 2026-12-20

## Context and Problem Statement

`tools/check-symbols.py` (ADR 0013) checks that every `.so` in the APK loads on minSdk (strong
undefined symbols resolve against the NDK's API stubs), matches its ABI and is 16 KB aligned. It
was run by hand after a build. Nothing enforced it: a pin bump that pulls in a newer API symbol
still builds, and still runs on the API 30 emulator, so only someone remembering to run the
script would catch it. It also had its own hard-coded minSdk (24), separate from `build.gradle`.

Java code is already checked on every build (Checkstyle, ADR 0041; Lint, ADR 0042). Where should
the native check run so that it fails the build too?

## Decision Drivers

- Fail the build when `libmain.so` can't load on minSdk, as soon as it is linked.
- Never let a failed check pass silently on the next build.
- One source for minSdk.
- No dependence on internal paths of the Android Gradle Plugin.
- Keep checking a finished APK by hand possible (another game, a release APK).

## Considered Options

- **A rule in ndk-build (`Android.mk`)** that runs the script after `libmain.so` is linked.
- **A Gradle task** before `package<Variant>`, reading AGP's `stripped_native_libs` folder.
- Keep running it by hand.

## Decision Outcome

Chosen option: a rule in ndk-build. The script moves to `app/jni/check-symbols.py`, next to
`libmain.map` (what the library exports) and the other native build steps.

- The check belongs to the build that makes the library: it runs for each ABI exactly when
  `libmain.so` was (re)linked, inside the Gradle task that builds it, and also with a plain
  `ndk-build`. A Gradle task would add nothing: AGP packages the library from ndk-build's
  `obj/local/<abi>/`, and stripping changes none of what is checked (`.dynsym`, `DT_NEEDED`,
  `PT_LOAD`).
- minSdk comes from `TARGET_PLATFORM_LEVEL`, i.e. the `APP_PLATFORM` that Gradle passes from
  `minSdk`. The script no longer has a default for it: by hand on an APK it reads the APK's
  `minSdkVersion` with `aapt2`.
- It runs on `$(HOST_PYTHON)`, the NDK's own Python 3.9, with the NDK that builds the library
  (`--ndk $(NDK_ROOT)`). No new dependency.

**Stamp file.** The rule makes `obj/local/<abi>/libmain.so.checked` from `libmain.so` and the
script, and writes it only when the check passes. `main` (the goal Gradle builds) and
`installed_modules` (a plain `ndk-build`) depend on it. Without a stamp, a failed check would leave
`libmain.so` up to date, the next build would skip the check and package the bad library.
With it, the check runs again on every build until it passes. Deleting `libmain.so` on failure
would also work, but forces a full relink on every retry and removes the library you'd want to
inspect with `nm`/`readelf`.

### Consequences

- Good: no APK can be built with a `libmain.so` that fails on minSdk, has the wrong ABI or isn't
  16 KB aligned.
- Good: a check of an unchanged library costs nothing; a changed one adds a few seconds per ABI.
- Bad: the rule uses ndk-build internals (`LOCAL_BUILT_MODULE`, `TARGET_PLATFORM_LEVEL`,
  `HOST_PYTHON`, the `main`/`installed_modules` goals) of NDK r25c. Re-check them when bumping the
  NDK (ADR 0005).
- Bad: only `libmain.so` is checked in the build. A `.so` from elsewhere (an AAR, say) would only
  be seen by running the script by hand on the APK.
- Note: the stamp depends on `libmain.so` and the script, not on `Android.mk`. After changing the
  rule's arguments, delete `obj/local/<abi>/libmain.so.checked`.

## More Information

Verified on 2026-12-20: `./gradlew assembleDebug` (all four ABIs) runs the check for each ABI and
passes at API 24; an unchanged library is not checked again. With the rule's minSdk forced to 21,
the build fails (`__fwrite_chk`, `getgrnam_r`, … unresolved), fails again on the next build with
no stamp written, and after reverting passes without relinking `libmain.so`.
`python3 -I app/jni/check-symbols.py` on the APK reads minSdk 24 from it and passes.
