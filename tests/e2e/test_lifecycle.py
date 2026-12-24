"""Quitting and relaunching (ADR 0015), leaving and coming back (Home, killed in the background:
ADR 0046), and that script errors are detected."""
import time

import base
import device


class QuitAndRelaunch(base.FixtureTestCase):
    """The game quits by itself (like a real game's Shutdown), then is launched again."""

    @classmethod
    def setUpClass(cls):
        super().setUpClass()
        cls.old_pid = device.app_pid()
        cls.quit_since = device.device_time()
        device.send_command("quit")
        cls.gone = bool(device.wait_until(15, lambda: not device.app_pid()))
        device.run_as("rm -f files/game/e2e-out/heartbeat.txt")
        device.start_app()
        cls.new_beat = device.wait_until(30, device.heartbeat)

    def test_quitting_ends_the_process(self):
        self.assertTrue(self.gone, "the process is still alive")

    def test_activity_ends_the_process_itself(self):
        """GameActivity.onDestroy exits, so a relaunch never reuses the engine's process."""
        self.assertIn("engine finished; ending process", device.log_since(self.quit_since))

    def test_relaunch_runs_in_a_new_process(self):
        self.assertTrue(self.new_beat, "no heartbeat after the relaunch")
        self.assertNotEqual(self.new_beat[0], self.old_pid)

    def test_logcat_clean(self):
        self.assertLogClean(self.quit_since)


class ScriptErrorsAreDetected(base.FixtureTestCase):
    """The real-game smoke test relies on these two oracles: prove each one spots an error."""

    @classmethod
    def setUpClass(cls):
        super().setUpClass()
        cls.error_since = device.device_time()
        device.send_command("raise")
        cls.problems = device.wait_until(10, lambda: device.log_problems(cls.error_since))
        device.wait_until(5, lambda: device.ACTIVITY_WINDOW not in device.focus())
        cls.focus = device.focus()
        device.screenshot("fixture-error")

    @classmethod
    def tearDownClass(cls):
        device.stop_app()   # dismisses mkxp-z's error dialog

    def test_error_found_in_logcat(self):
        self.assertTrue(self.problems, "a raised RuntimeError wasn't matched")

    def test_error_dialog_takes_the_focus(self):
        self.assertNotIn(device.PKG + "/", self.focus)


class HomeAndResume(base.FixtureTestCase):
    """Home, then back to the game: the same process, paused meanwhile, then running again."""

    @classmethod
    def setUpClass(cls):
        super().setUpClass()
        cls.pid = device.app_pid()
        cls.home_since = device.device_time()
        device.home()
        device.wait_until(5, lambda: device.ACTIVITY_WINDOW not in device.focus())
        time.sleep(1)
        cls.frame_in_background = device.frame()
        time.sleep(2)
        cls.frame_later_in_background = device.frame()
        device.start_app()
        cls.focused = bool(device.wait_until(
            10, lambda: device.ACTIVITY_WINDOW in device.focus()))
        time.sleep(1)

    def test_paused_in_background(self):
        self.assertEqual(self.frame_later_in_background, self.frame_in_background,
                         "the game kept running behind the launcher")

    def test_back_in_front(self):
        self.assertTrue(self.focused, "the game's activity didn't get the focus back")

    def test_same_process(self):
        self.assertEqual(device.app_pid(), self.pid, "the process changed")
        self.assertEqual(device.heartbeat()[0], self.pid, "the game restarted")

    def test_game_runs_again(self):
        self.assertGameRunning()

    def test_logcat_clean(self):
        self.assertLogClean(self.home_since)


class KilledInBackground(base.FixtureTestCase):
    """Android kills the app while it's in the background; the next launch starts over in a new
    process, with the save, and without copying the .rb files again."""

    @classmethod
    def setUpClass(cls):
        super().setUpClass()
        cls.save_line = next((line for line in device.results() if line.startswith("PASS save")),
                             "")
        cls.old_pid = device.app_pid()
        device.home()
        device.wait_until(5, lambda: device.ACTIVITY_WINDOW not in device.focus())
        time.sleep(1)
        device.kill_in_background()
        cls.gone = bool(device.wait_until(10, lambda: not device.app_pid()))
        cls.relaunch_since = device.device_time()
        cls.booted = cls.relaunch()

    def test_killed(self):
        self.assertTrue(self.gone, "am kill didn't end the process")

    def test_relaunch_runs_in_a_new_process(self):
        self.assertTrue(self.booted, "the probe didn't finish after the relaunch")
        self.assertNotEqual(device.heartbeat()[0], self.old_pid)

    def test_save_kept(self):
        """The first run wrote "PASS save (new <token>)"; the relaunch reads the same token."""
        self.assertRegex(self.save_line, r"^PASS save \(new ")
        token = self.save_line.split("(new ")[1]
        self.assertIn("PASS save (existing " + token, device.results())

    def test_scripts_not_copied_again(self):
        self.assertIn("game up to date", device.log_since(self.relaunch_since))

    def test_logcat_clean(self):
        self.assertLogClean(self.relaunch_since)
