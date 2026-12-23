"""The engine and the scripts read the game from the APK (ADR 0048): the probe passes again after
every extracted file except Ruby's standard library is deleted. Both fixtures: loose files and
Game.rgssad (an archive inside the APK, plus a ZIP that the probe mounts).
"""
import base
import device


def game_files():
    """The files in files/game, without the standard library and the probe's own output."""
    listing = device.run_as("cd files/game && find . -type f ! -path \"./android/ruby/*\" "
                            "! -path \"./e2e-out/*\"")
    return sorted(line[2:] for line in listing.splitlines())


class FromApk(base.FixtureTestCase):

    @classmethod
    def setUpClass(cls):
        super().setUpClass()
        device.stop_app()
        device.run_as("cd files/game && find . -type f ! -path \"./android/ruby/*\" -delete")
        cls.left = game_files()
        cls.since = device.device_time()
        cls.booted = cls.relaunch()

    def test_extracted_files_deleted_first(self):
        self.assertEqual(self.left, [])

    def test_boots(self):
        self.assertTrue(self.booted, "the probe didn't finish without the extracted files")

    def test_probe_checks(self):
        """Every check passes: images, audio, MIDI, movie, fonts, scripts opening files."""
        self.assertProbePassed()

    def test_nothing_copied(self):
        """Reading leaves nothing behind: only the save the probe wrote is there."""
        self.assertEqual(game_files(), ["E2ESave.rxdata"])

    def test_engine_mounted_the_apk(self):
        self.assertRegex(device.log_since(self.since), r"Reading the game from the APK: \d+ files")

    def test_soundfont_loaded(self):
        """FluidSynth reports a SoundFont it can't load; without one, MIDI is silent."""
        self.assertNotRegex(device.log_since(self.since), r"(?i)fluidsynth *: .*(fail|unable|error)")

    def test_logcat_clean(self):
        self.assertLogClean(self.since)


class FromApkLoose(FromApk):

    def test_scripts_read_from_the_apk(self):
        self.assertIn("INFO from-apk true", device.results())


class FromApkArchive(FromApk):

    VARIANT = "rgssad"


del FromApk   # only the two fixtures run
