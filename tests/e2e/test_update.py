"""Updates (ADR 0016, 0046): installing version 2 of the game over version 1 re-extracts it,
replaces changed files, removes the files version 2 no longer ships, and keeps what the game
wrote (saves). An update interrupted during extraction is redone on the next launch.

Version 2 is make-fixture.rb's "update" variant: media/version.txt says 2, media/dropped.txt
is gone, media/added.txt is new.
"""
import hashlib
import os
import subprocess
import time

import base
import device
import fixture

SOUNDFONT = "android/GeneralUser-GS.sf2"   # the largest file (~30 MB): copied for the longest
GAME_WRITTEN = "Notes.txt"                 # a file the game wrote, not a save


def save_md5():
    return device.run_as("md5sum files/game/E2ESave.rxdata").split(" ")[0]


def host_md5(path):
    digest = hashlib.md5()
    with open(path, "rb") as f:
        for block in iter(lambda: f.read(1 << 20), b""):
            digest.update(block)
    return digest.hexdigest()


class UpdateToVersion2(base.FixtureTestCase):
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

    def test_game_files_reextracted(self):
        """The new install's stamp differs, so GameInstaller copies the game again."""
        self.assertRegex(device.log_since(self.update_since), r"rmrgss *: installed game:")

    def test_changed_file_replaced(self):
        self.assertEqual(device.game_file("media/version.txt").strip(), "2")

    def test_new_file_added(self):
        self.assertIn("version 2", device.game_file("media/added.txt"))

    def test_file_no_longer_shipped_removed(self):
        """It is in version 1's manifest, so the update deletes it (ADR 0016)."""
        self.assertEqual(device.game_file("media/dropped.txt"), "")
        self.assertIn("removed stale media/dropped.txt", device.log_since(self.update_since))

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


class UpdateInterruptedDuringExtraction(base.FixtureTestCase):
    """Version 2 is installed, and the process is killed while GameInstaller copies the
    SoundFont (a root shell on the device waits for its .part file). The next launch must
    extract again and end with a complete version 2, the save kept."""

    @classmethod
    def setUpClass(cls):
        cls.update_apk = fixture.fixture_apk("update")
        super().setUpClass()
        cls.md5_before = save_md5()
        device.install(cls.update_apk, replace=True)
        base.installed_over(cls.update_apk)
        part = "/data/data/%s/files/game/%s.part" % (device.PKG, SOUNDFONT)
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
        cls.version_after_kill = device.game_file("media/version.txt").strip()
        cls.relaunch_since = device.device_time()
        cls.booted = cls.relaunch()

    def test_killed_during_extraction(self):
        """The stamp is deleted before copying and written last: no stamp = interrupted."""
        self.assertTrue(self.killed, "the SoundFont's .part file never appeared")
        self.assertEqual(self.stamp_after_kill, "", "the extraction had already finished")

    def test_half_updated_before_relaunch(self):
        """media/ is copied after android/, so the kill left version 1's file there."""
        self.assertEqual(self.version_after_kill, "1")

    def test_relaunch_extracts_again(self):
        self.assertRegex(device.log_since(self.relaunch_since), r"rmrgss *: installed game:")

    def test_game_is_complete_version_2(self):
        self.assertEqual(device.game_file("media/version.txt").strip(), "2")
        self.assertEqual(device.game_file("media/dropped.txt"), "")
        self.assertEqual(device.run_as("md5sum files/game/" + SOUNDFONT).split(" ")[0],
                         host_md5(os.path.join(device.ROOT, "app", "jni", "soundfont",
                                               "GeneralUser-GS.sf2")))

    def test_no_partial_files_left(self):
        self.assertEqual(device.run_as("find files -name *.part -o -name *.tmp").strip(), "")

    def test_save_kept(self):
        self.assertTrue(self.md5_before, "the probe wrote no save")
        self.assertEqual(save_md5(), self.md5_before)

    def test_game_boots(self):
        self.assertTrue(self.booted, "the probe didn't finish after the relaunch")
        self.assertProbePassed()

    def test_logcat_clean(self):
        self.assertLogClean(self.relaunch_since)
