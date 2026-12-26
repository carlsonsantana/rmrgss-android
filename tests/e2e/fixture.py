"""The APKs under test (ADR 0045), each built once per test run.

- The fixture APKs bake the probe game: make-fixture.rb packs fixture/ into
  build/e2e/fixture-game (variant "base"), or fixture-<variant>-game, then Gradle builds it
  with -Prpg.gameDir. The variants (make-fixture.rb, ADR 0046): "update", version 2 of base,
  installed over it; "rgssad", base packed into an encrypted Game.rgssad.
- The real-game APK bakes <repo>/game, as a normal build does.

Both are x86_64 only (the emulator's ABI) and are copied to build/e2e/. Gradle's own output,
app/build/outputs/apk/debug/, keeps whichever was built last.
E2E_NO_BUILD=1 reuses the copies from an earlier run.
"""
import os
import shutil
import subprocess
import zipfile

from device import ANDROID_HOME, OUT, ROOT

RUBY = os.path.join(ROOT, "host-tools", "bin", "ruby")
GRADLE_APK = os.path.join(ROOT, "app", "build", "outputs", "apk", "debug", "app-debug.apk")
REAL_GAME_APK = os.path.join(OUT, "real-game.apk")

_built = set()


def has_real_game():
    return os.path.isfile(os.path.join(ROOT, "game", "Game.ini"))


def fixture_game(variant="base"):
    """The folder make-fixture.rb writes VARIANT to."""
    return os.path.join(OUT, "fixture-game" if variant == "base" else "fixture-%s-game" % variant)


def fixture_apk(variant="base"):
    apk = os.path.join(OUT, "fixture.apk" if variant == "base" else "fixture-%s.apk" % variant)
    if _needs_build(apk):
        game = fixture_game(variant)
        subprocess.run([RUBY, os.path.join(ROOT, "tests", "e2e", "make-fixture.rb"), game, variant],
                       check=True)
        _gradle("-Prpg.gameDir=" + os.path.relpath(game, ROOT))
        shutil.copy(GRADLE_APK, apk)
        _built.add(apk)
    return apk


def real_game_apk():
    if _needs_build(REAL_GAME_APK):
        _gradle()
        shutil.copy(GRADLE_APK, REAL_GAME_APK)
        _built.add(REAL_GAME_APK)
    return REAL_GAME_APK


def with_asset(apk, name, content, out_name):
    """A copy of APK, as build/e2e/OUT_NAME, whose assets/NAME is CONTENT; signed with the debug key."""
    out = os.path.join(OUT, out_name)
    unsigned = out + ".unsigned"
    tools = os.path.join(ANDROID_HOME, "build-tools", "36.0.0")
    with zipfile.ZipFile(apk) as src, zipfile.ZipFile(unsigned, "w") as dst:
        src.getinfo("assets/" + name)   # KeyError if the APK doesn't have it
        for entry in src.infolist():
            data = content if entry.filename == "assets/" + name else src.read(entry)
            if not entry.flag_bits & 0x800:   # UTF-8 names without the flag: zipfile read CP437
                entry.filename = entry.filename.encode("cp437").decode("utf-8")
            dst.writestr(entry, data)
    subprocess.run([os.path.join(tools, "zipalign"), "-f", "-P", "16", "4", unsigned, out], check=True)
    os.remove(unsigned)
    subprocess.run([os.path.join(tools, "apksigner"), "sign",
                    "--ks", os.path.join(ROOT, "app", "debug.keystore"),
                    "--ks-pass", "pass:android", out], check=True)
    return out


def _needs_build(apk):
    if apk in _built:
        return False
    if os.environ.get("E2E_NO_BUILD") == "1":
        if not os.path.isfile(apk):
            raise RuntimeError("E2E_NO_BUILD=1 but there is no %s yet" % apk)
        return False
    return True


def _gradle(*props):
    os.makedirs(OUT, exist_ok=True)
    subprocess.run([os.path.join(ROOT, "gradlew"), "-p", ROOT, "-q", "assembleDebug",
                    "-Prpg.abis=x86_64", *props], check=True)
