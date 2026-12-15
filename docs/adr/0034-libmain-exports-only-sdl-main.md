# 0034. libmain.so exports only SDL_main

- Status: accepted
- Date: 2026-12-15

## Context and Problem Statement

`libmain.so` (mkxp-z, ADR 0013) is linked from mkxp-z plus the static libraries pixman, PhysFS,
libiconv, uchardet, FluidSynth, theoraplay/Theora/Vorbis/Ogg and libc++ (`c++_static`, ADR 0011).
The linker exports every global symbol of a shared library by default. As a result `libmain.so`
exported ~5,430 symbols on each ABI (x86_64: 5,439). That included all of libc++ (`std::`),
pixman, PhysFS, Vorbis/Ogg and mkxp-z's own classes.

No code outside the library needs these symbols. Nothing links against `libmain.so`. SDL2's
`SDLActivity` loads it and `nativeRunMain` calls `dlsym(handle, "SDL_main")`. The library has no
`JNI_OnLoad` and no `Java_*` functions. mkxp-z doesn't `dlsym` its own symbols, and Ruby
extensions link against `libruby.so`, not `libmain.so`.

The extra exports cost three things:
- a larger dynamic symbol table, which slows down loading;
- `--gc-sections` must keep exported code even when nothing calls it;
- our private libc++ is visible to other libraries, which can clash with another copy in the
  same process.

## Decision Outcome

Link `libmain.so` with the version script `app/jni/libmain.map`
(`{ global: SDL_main; local: *; };`), passed in `mkxp-z.mk` as
`LOCAL_LDFLAGS := -Wl,--version-script,…/libmain.map`. Every symbol except `SDL_main` becomes
local, so `--gc-sections` (Application.mk) can drop code that nothing reaches.

The other shared libraries (`libSDL2`, `libSDL2_image`, `libSDL2_ttf`, `libSDL2_sound`,
`libopenal`, `libruby`) keep their exports. `libmain.so` calls their APIs (~470 undefined
references), so they must stay exported.

### Consequences

- Good: 1 exported symbol instead of ~5,430 on every ABI.
- Good: stripped `libmain.so` is 13–15% smaller: x86_64 5699 → 4878 KB, arm64-v8a 5142 → 4352 KB,
  x86 5798 → 5060 KB, armeabi-v7a 4127 → 3516 KB (~2.9 MB less across the APK's four ABIs).
- Good: no other library can bind to our libc++, pixman, PhysFS, etc.
- Bad: a symbol that must be found from outside has to be added to `libmain.map`, otherwise the
  lookup fails at run time. Examples: a `JNI_OnLoad` or `Java_*` function added by a future
  mkxp-z pin or patch, or a symbol that SDL or a plugin `dlsym`s. Re-check this when bumping
  the mkxp-z or SDL2 pin.

### Verification

`./gradlew assembleDebug` (all four ABIs). `llvm-nm -D --defined-only` lists only `SDL_main` for
each ABI. `tools/check-symbols.py` PASS. On `rpgtest`, SDL logs
`Running main function SDL_main from library …/libmain.so` and Casia boots to its title screen.
