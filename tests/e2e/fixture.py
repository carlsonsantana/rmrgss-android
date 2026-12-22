"""The APKs under test (ADR 0045), each built once per test run.

- The fixture APK bakes the probe game: make-fixture.rb packs fixture/ into
  build/e2e/fixture-game, then Gradle builds it with -Prpg.gameDir.
- The real-game APK bakes <repo>/game, as a normal build does.

Both are x86_64 only (the emulator's ABI) and are copied to build/e2e/. Gradle's own output,
app/build/outputs/apk/debug/, keeps whichever was built last.
E2E_NO_BUILD=1 reuses the copies from an earlier run.
"""
import os
import shutil
import subprocess

from device import OUT, ROOT

RUBY = os.path.join(ROOT, "host-tools", "bin", "ruby")
GRADLE_APK = os.path.join(ROOT, "app", "build", "outputs", "apk", "debug", "app-debug.apk")
FIXTURE_GAME = os.path.join(OUT, "fixture-game")
FIXTURE_APK = os.path.join(OUT, "fixture.apk")
REAL_GAME_APK = os.path.join(OUT, "real-game.apk")

_built = set()


def has_real_game():
    return os.path.isfile(os.path.join(ROOT, "game", "Game.ini"))


def fixture_apk():
    if _needs_build(FIXTURE_APK):
        subprocess.run([RUBY, os.path.join(ROOT, "tests", "e2e", "make-fixture.rb"), FIXTURE_GAME],
                       check=True)
        _gradle("-Prpg.gameDir=" + os.path.relpath(FIXTURE_GAME, ROOT))
        shutil.copy(GRADLE_APK, FIXTURE_APK)
        _built.add(FIXTURE_APK)
    return FIXTURE_APK


def real_game_apk():
    if _needs_build(REAL_GAME_APK):
        _gradle()
        shutil.copy(GRADLE_APK, REAL_GAME_APK)
        _built.add(REAL_GAME_APK)
    return REAL_GAME_APK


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
