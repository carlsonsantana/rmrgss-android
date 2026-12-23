"""Updates (ADR 0016, 0046, 0048): installing version 2 of the game over version 1. The game is
read from the new APK; the .rb files, the only ones on disk, are replaced, and removed if version
2 no longer ships them. What the game wrote (saves) is kept. An update interrupted while copying is
redone on the next launch.

Version 2 is make-fixture.rb's "update" variant: media/version.txt and lib/e2e_lib.rb say 2,
dropped.txt and dropped.rb are gone, added.txt and added.rb are new.
"""
import subprocess
import time

import base
import device
import fixture

LARGE = "a_large.rb"          # version 2 only: copied first, and for the longest (54 MB)
GAME_WRITTEN = "Notes.txt"    # a file the game wrote, not a save


def save_md5():
    return device.run_as("md5sum files/game/E2ESave.rxdata").split(" ")[0]


class Version2Checks:
    """What must hold once version 2 has booted."""

    def test_game_is_version_2(self):
        """From the APK: the changed file, the new one, and not the dropped one."""
        self.assertIn("INFO version 2", device.results())
        self.assertIn("INFO added true dropped false", device.results())

    def test_scripts_on_disk_are_version_2(self):
        self.assertIn("INFO lib-version 2", device.results())
        self.assertIn("version 2", device.game_file("lib/added.rb"))
        self.assertEqual(device.run_as("ls -d files/game/lib/old"), "")

    def test_no_partial_files_left(self):
        self.assertEqual(device.run_as("find files -name *.part -o -name *.tmp").strip(), "")


class UpdateToVersion2(Version2Checks, base.FixtureTestCase):
    """The probe wrote a save on its first run (version 1); then version 2 is installed."""

    @classmethod
    def setUpClass(cls):
        cls.update_apk = fixture.fixture_apk("update")   # build it before the clock starts
        super().setUpClass()
        device.run_as("echo written by the game > files/game/" + GAME_WRITTEN)
        cls.md5_before = save_md5()
        device.run_as("rm -f files/game/e2e-out/results.txt")
        cls.update_since = device.device_time()
        device.install(cls.update_apk, replace=True)
        base.installed_over(cls.update_apk)
        device.start_app()
        cls.booted = bool(device.wait_until(cls.BOOT_SECONDS, device.results))

    def test_game_boots_after_update(self):
        self.assertTrue(self.booted, "the probe didn't finish after the update")
        self.assertProbePassed()

    def test_installer_ran_again(self):
        """The new install's stamp differs, so GameInstaller copies the files again."""
        self.assertRegex(device.log_since(self.update_since), r"rmrgss *: installed game:")

    def test_removal_logged(self):
        self.assertIn("removed stale game/lib/old/dropped.rb", device.log_since(self.update_since))

    def test_save_file_unchanged(self):
        self.assertTrue(self.md5_before, "the probe wrote no save")
        self.assertEqual(save_md5(), self.md5_before)

    def test_game_reads_old_save(self):
        self.assertTrue(any(line.startswith("PASS save (existing ") for line in device.results()),
                        "the probe didn't find its save")

    def test_other_game_written_file_kept(self):
        self.assertIn("written by the game", device.game_file(GAME_WRITTEN))

    def test_logcat_clean(self):
        self.assertLogClean(self.update_since)


class UpdateInterruptedWhileCopying(Version2Checks, base.FixtureTestCase):
    """Version 2 is installed, and the process is killed while GameInstaller copies the
    large script (a root shell on the device waits for its .part file). The next launch must
    copy again and end with a complete version 2, the save kept."""

    @classmethod
    def setUpClass(cls):
        cls.update_apk = fixture.fixture_apk("update")
        super().setUpClass()
        cls.md5_before = save_md5()
        device.install(cls.update_apk, replace=True)
        base.installed_over(cls.update_apk)
        part = "/data/data/%s/files/game/%s.part" % (device.PKG, LARGE)
        watcher = subprocess.Popen(
            [device.ADB, "shell",
             "timeout 30 sh -c 'while [ ! -e %s ]; do :; done' && kill -9 $(pidof %s)"
             " && echo killed" % (part, device.PKG)],
            stdout=subprocess.PIPE, universal_newlines=True)
        time.sleep(1)   # the watcher is polling
        device.start_app()
        cls.killed = "killed" in watcher.communicate(timeout=60)[0]
        device.wait_until(10, lambda: not device.app_pid())
        cls.stamp_after_kill = device.run_as("cat files/game.stamp")
        cls.lib_after_kill = device.game_file("lib/e2e_lib.rb").strip()
        cls.relaunch_since = device.device_time()
        cls.booted = cls.relaunch()

    def test_killed_while_copying(self):
        """The stamp is deleted before copying and written last: no stamp = interrupted."""
        self.assertTrue(self.killed, "the large script's .part file never appeared")
        self.assertEqual(self.stamp_after_kill, "", "the copy had already finished")

    def test_half_updated_before_relaunch(self):
        """lib/ is copied after the large script, so the kill left version 1's file there."""
        self.assertEqual(self.lib_after_kill, "E2E_LIB_VERSION = 1")

    def test_relaunch_copies_again(self):
        self.assertRegex(device.log_since(self.relaunch_since), r"rmrgss *: installed game:")

    def test_large_file_complete(self):
        self.assertEqual(device.run_as("wc -c < files/game/" + LARGE).strip(), str(9 * 6000000))

    def test_save_kept(self):
        self.assertTrue(self.md5_before, "the probe wrote no save")
        self.assertEqual(save_md5(), self.md5_before)

    def test_game_boots(self):
        self.assertTrue(self.booted, "the probe didn't finish after the relaunch")
        self.assertProbePassed()

    def test_logcat_clean(self):
        self.assertLogClean(self.relaunch_since)
