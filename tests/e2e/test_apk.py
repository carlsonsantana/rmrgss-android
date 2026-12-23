"""The game stays in the APK (ADR 0048): the engine and the scripts read it from there, and only
what Ruby's `require` needs is copied. Checked with loose files and with Game.rgssad (an archive
inside the APK). That everything still works is up to the probe's checks (test_probe.py,
test_archive.py).
"""
import base
import device

PRELOADS = ["android/%s.rb" % name for name in (
    "game_files", "kgl2_wrap", "mkxp_wrap", "ruby_classic_wrap", "win32_wrap")]


def on_disk(kind="f"):
    """What is in files/game, without the probe's own output."""
    listing = device.run_as("cd files/game && find . -mindepth 1 -type %s" % kind)
    return sorted(line[2:] for line in listing.splitlines() if "/e2e-out" not in line)


class LooseGame(base.FixtureTestCase):

    COPIED = ["lib/e2e_lib.rb", "lib/old/dropped.rb"]
    FOLDERS = ["Audio", "Audio/SE", "Data", "Graphics", "Graphics/Pictures", "android", "lib",
               "lib/old", "media"]

    def test_only_scripts_and_the_save_on_disk(self):
        """After every probe check read, listed and played files: nothing else was copied."""
        self.assertEqual(on_disk(), sorted(["E2ESave.rxdata"] + self.COPIED + PRELOADS))

    def test_folders_exist(self):
        self.assertEqual(on_disk("d"), sorted(self.FOLDERS))

    def test_app_data_is_small(self):
        """The APK's SoundFont alone is 32 MB; the standard library takes about 3 MB on disk."""
        kb = int(device.run_as("du -sk files").split()[0])
        self.assertLess(kb, 5 * 1024)

    def test_engine_mounted_the_apk(self):
        self.assertRegex(device.log_since(self.since), r"Reading the game from the APK: \d+ files")

    def test_soundfont_loaded(self):
        """FluidSynth logs a SoundFont it can't load; without one, MIDI is silent."""
        self.assertNotRegex(device.log_since(self.since), r"(?i)fluidsynth *: .*(fail|unable|error)")


class PackedGame(LooseGame):

    VARIANT = "rgssad"
    FOLDERS = ["android", "lib", "lib/old", "media"]
