"""Installing an update over the app re-extracts the game and keeps the saves (ADR 0016)."""
import base
import device
import fixture


def save_md5():
    return device.run_as("md5sum files/game/E2ESave.rxdata").split(" ")[0]


class UpdateKeepsSaves(base.FixtureTestCase):
    """The probe wrote a save on its first run; then the same APK is installed again."""

    @classmethod
    def setUpClass(cls):
        super().setUpClass()
        cls.md5_before = save_md5()
        device.run_as("rm -f files/game/e2e-out/results.txt")
        cls.update_since = device.device_time()
        device.install(fixture.fixture_apk(), replace=True)
        device.start_app()
        cls.booted = bool(device.wait_until(cls.BOOT_SECONDS, device.results))

    def test_game_boots_after_update(self):
        self.assertTrue(self.booted, "the probe didn't finish after the update")

    def test_game_files_reextracted(self):
        """The new install's stamp differs, so GameInstaller copies the game again."""
        self.assertRegex(device.log_since(self.update_since), r"rmrgss *: installed game:")

    def test_save_file_unchanged(self):
        self.assertTrue(self.md5_before, "the probe wrote no save")
        self.assertEqual(save_md5(), self.md5_before)

    def test_game_reads_old_save(self):
        self.assertTrue(any(line.startswith("PASS save (existing ") for line in device.results()),
                        "the probe didn't find its save")

    def test_logcat_clean(self):
        self.assertLogClean(self.update_since)
