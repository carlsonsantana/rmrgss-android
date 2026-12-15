# 0033. FreeType with only the modules for .ttf and .otf fonts

- Status: accepted (changes ADR 0011's SDL_ttf module)
- Date: 2026-12-15

## Context and Problem Statement

`Android.mk` included the SDL_ttf submodule's own `Android.mk`. That file always includes
`external/freetype/Android.mk`, which compiles and registers every FreeType module: TrueType,
CFF, Type 1, CID, Type 42, PFR, Windows FNT, PCF, BDF, the SDF and OT-SVG renderers, and the
bzip2/LZW/gzip stream readers.

mkxp-z only opens fonts whose extension is `.ttf` or `.otf` from the game's `Fonts/` folder
(`src/filesystem/filesystem.cpp`), plus its embedded `liberation.ttf`. It renders with
`TTF_RenderUTF8_Blended` (anti-aliased) or, for fonts named in `mkxp.json`'s `solidFonts`,
`TTF_RenderUTF8_Solid`, which asks FreeType for `FT_RENDER_MODE_MONO`. RPG Maker XP, VX and
VX Ace ask Windows for installed fonts by name, which are almost always TrueType. A game can
still ship an OpenType/CFF font (`.otf`), and mkxp-z accepts one. The game's `Fonts/` folder has
only `.ttf` files.

## Decision Outcome

Build FreeType from our own `app/jni/freetype.mk` and register only these modules in
`app/jni/generated/freetype/ftmodule.h` (selected with `-DFT_CONFIG_MODULES_H=<ftmodule.h>`):

- `truetype` + `sfnt`: `.ttf` fonts and the OpenType container.
- `cff` + `psaux`, `pshinter`, `psnames`: `.otf` fonts with CFF outlines. This is kept to be
  safe, because mkxp-z officially accepts `.otf`.
- `autofit`: the auto-hinter (still built with HarfBuzz, as before).
- `smooth` (anti-aliased) and `raster` (monochrome: needed by `solidFonts`).
- `gzip`: sfnt's WOFF reader calls it (`FT_CONFIG_OPTION_USE_ZLIB`).

`base/` keeps only the API files these modules and SDL_ttf/HarfBuzz use. bdf, pcf, pfr, type1,
cid, type42, winfonts, sdf, svg, bzip2, lzw and cache are not compiled. Because the submodule's
`SDL2_ttf/Android.mk` always includes FreeType's own `Android.mk`, `app/jni/SDL2_ttf.mk` replaces
it too. It includes `freetype.mk` and HarfBuzz's own `Android.mk`, and builds the same shared
`SDL2_ttf` module. The unused `SDL2_ttf_static` module is gone. The submodules are unchanged.

### Consequences

- Good: stripped `libSDL2_ttf.so` is ~6% smaller (most of it is HarfBuzz): x86_64 2173 → 2034 KB,
  arm64-v8a 2030 → 1901 KB, x86 2234 → 2090 KB, armeabi-v7a 1678 → 1593 KB.
- Good: less third-party parsing code runs on files the game supplies.
- Bad: Type 1 (`.pfa`/`.pfb`), bitmap fonts (BDF/PCF/FNT), PFR and Type 42 cannot be loaded.
  mkxp-z never opens them anyway (it only enumerates `.ttf`/`.otf`). A `.ttf`/`.otf` file that
  is really one of those formats would fail to open. To support one, add its source file to
  `freetype.mk` and its `FT_USE_MODULE` line to `ftmodule.h`.

### Verification

`./gradlew assembleDebug` (all four ABIs) and `tools/check-symbols.py` PASS. On `rpgtest`, Casia
draws its title menu text. A temporary probe (CFF `NimbusSans-Regular.otf` copied to `Fonts/`,
`solidFonts` in `mkxp.json`) showed `Font.exist?` true for the `.otf` font and for the game's
Calibri and Comic Sans MS. Each one drew with its own metrics, different from the fallback font.
The solid font drew with a single alpha level, which means the monochrome `raster` renderer
works.

mkxp-z lowercases `solidFonts` entries but compares them case-sensitively with `Font#name`, so
a solid font must be named in lowercase in the scripts. This is an upstream quirk, unrelated to
this ADR.
