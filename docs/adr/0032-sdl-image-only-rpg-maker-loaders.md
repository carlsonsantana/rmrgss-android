# 0032. SDL_image with only the loaders RPG Maker uses

- Status: accepted (changes ADR 0011's SDL_image module)
- Date: 2026-12-15

## Context and Problem Statement

`Android.mk` included the SDL_image submodule's own `Android.mk`. It builds PNG and JPG through
the built-in stb_image, plus BMP, GIF, LBM, PCX, PNM, SVG, TGA, XCF, XPM, XV and QOI (and ICO/CUR
with BMP). The loaders that need external libraries (libpng, libjpeg, AVIF, JXL, WebP, TIFF)
were already off.

mkxp-z loads every `Bitmap` with `IMG_LoadTyped_RW` (`src/display/bitmap.cpp`). First it calls
`IMG_isGIF`: GIFs go to mkxp-z's own libnsgif reader, which can play animated GIFs.
`Bitmap#to_file` saves PNG and JPG with SDL_image (`IMG_SavePNG` with miniz, `IMG_SaveJPG` with
tinyjpeg) and BMP with SDL itself. The window icon is a PNG.
RPG Maker XP/VX/VX Ace pictures are PNG, JPG and BMP. The game's `Graphics/` folder has only
`.png` and `.jpg` files.

## Decision Outcome

Build SDL_image from our own `app/jni/SDL2_image.mk` with only `LOAD_PNG`, `LOAD_JPG` (stb_image),
`LOAD_BMP` and `LOAD_GIF`. GIF stays because `IMG_isGIF` is what sends GIFs to mkxp-z's libnsgif.
Without the define it returns 0 and mkxp-z could not open any GIF.
`IMG.c` references every `IMG_is*`/`IMG_Load*_RW`, so all the sources are still compiled. Without
its `LOAD_*` define, a loader compiles to a stub that returns 0/NULL. PNG and JPG saving stay on
(the defaults). The unused `SDL2_image_static` module is gone. The submodule is unchanged.

### Consequences

- Good: stripped `libSDL2_image.so` is ~45% smaller: x86_64 213 → 120 KB, arm64-v8a 175 → 99 KB,
  x86 224 → 122 KB, armeabi-v7a 136 → 74 KB.
- Good: less third-party parsing code (SVG, XCF, XPM, …) runs on files the game supplies.
- Bad: a game that ships TGA, PCX, LBM, PNM, SVG, XCF, XPM, XV, QOI or ICO/CUR images would fail
  to load them ("Error loading image"). RPG Maker can't load them either, but mkxp-z can. To
  support one, add its `-DLOAD_*` to `SDL2_image.mk`.

### Verification

`./gradlew assembleDebug` (all four ABIs) and `tools/check-symbols.py` PASS. On `rpgtest`, Casia
shows its title screen (JPG title, PNG windowskin). A temporary probe loaded BMP, GIF, PNG and JPG
pictures with the right size and colour. A TGA failed as expected. The probe also saved
`Bitmap#to_file` PNG and JPG files, which open as valid images with the right colour.
