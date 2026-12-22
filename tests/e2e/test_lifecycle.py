"""Quitting and relaunching (ADR 0015), and that script errors are detected."""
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
