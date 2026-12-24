# ndk-build application settings (mirrors the reworked recipe's Application.mk, ADR 0011).
# APP_ABI / APP_PLATFORM are passed by Gradle from abiFilters / minSdk.

APP_OPTIM := release

# Build only libmain.so: SDL2's Android.mk also defines the shared libSDL2, which nothing uses
# now that everything is linked statically into libmain.so (ADR 0035).
APP_MODULES := main

# Static libc++: libmain.so stays the only .so we ship, and it is 16 KB aligned
# (NDK r25's prebuilt libc++_shared.so is not).
APP_STL      := c++_static
APP_CPPFLAGS := -std=c++14 -frtti -fexceptions
APP_CFLAGS   := -O2 -fno-strict-aliasing -ffunction-sections -fdata-sections

# 16 KB page size support (Android 15+). NDK r25 doesn't do this by default.
APP_LDFLAGS := -Wl,-z,max-page-size=16384 -Wl,--gc-sections
