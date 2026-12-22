"""Boot smoke test of the real game, <repo>/game: the path the fixture doesn't take (its own
Scripts.rxdata and default scripts, Game.rgssad, the game's own media)."""
import os
import time
import unittest

import base
import device
import fixture

BOOT_SECONDS = int(os.environ.get("REAL_BOOT_SECS", "25"))


@unittest.skipUnless(fixture.has_real_game(), "no game/Game.ini")
class RealGameBoots(unittest.TestCase):

    @classmethod
    def setUpClass(cls):
        device.ensure_ready()
        base.install_fresh(fixture.real_game_apk())
        cls.since = device.device_time()
        device.start_app()
        time.sleep(5)
        cls.pid = device.app_pid()
        time.sleep(BOOT_SECONDS)
        device.screenshot("real-game")

    @classmethod
    def tearDownClass(cls):
        device.stop_app()

    def test_still_running(self):
        self.assertTrue(self.pid, "the game wasn't running after 5 s")
        self.assertEqual(device.app_pid(), self.pid, "the process died or restarted")

    def test_no_error_dialog(self):
        """mkxp-z shows script errors in a dialog, which takes the focus."""
        self.assertIn(device.ACTIVITY_WINDOW, device.focus())

    def test_logcat_clean(self):
        problems = device.log_problems(self.since)
        self.assertEqual(problems, [], "logcat:\n" + "\n".join(problems[:5]))
