"""Shared set-up for the e2e test classes (ADR 0045)."""
import time
import unittest

import device
import fixture

# The APK installed during this run, so a class can start from clean data without reinstalling.
_installed = None


def installed_over(apk):
    """Records that a test installed APK over the app (an update), keeping its data."""
    global _installed
    _installed = apk


def install_fresh(apk):
    """Leaves APK installed with no app data (no saves, default pad layout), not running."""
    global _installed
    if _installed == apk:
        device.clear_data()
    else:
        _installed = None
        device.uninstall()
        device.install(apk)
        _installed = apk


class FixtureTestCase(unittest.TestCase):
    """Each class starts on a fresh fixture game whose probe has finished its checks.

    cls.VARIANT: which fixture (fixture.py); cls.since: device time just before the launch,
    for logcat checks.
    """

    BOOT_SECONDS = 60
    VARIANT = "base"

    @classmethod
    def setUpClass(cls):
        device.ensure_ready()
        install_fresh(fixture.fixture_apk(cls.VARIANT))
        cls.before_start()
        cls.since = device.device_time()
        device.start_app()
        cls.wait_for_probe()

    @classmethod
    def before_start(cls):
        """For subclasses: set-up needed once the app is installed and stopped, before it starts."""

    @classmethod
    def wait_for_probe(cls):
        """Waits for the probe's results, then its first heartbeat."""
        if not device.wait_until(cls.BOOT_SECONDS, device.results):
            raise AssertionError("the probe didn't finish its checks in %d s (stuck in: %s)" % (
                cls.BOOT_SECONDS, device.game_file("e2e-out/current.txt").strip() or "?"))
        device.wait_until(10, device.heartbeat)

    @classmethod
    def relaunch(cls):
        """Starts the app again after it ended, and waits for a new probe run and heartbeat.
        Returns True if the probe finished its checks again."""
        device.run_as("rm -f files/game/e2e-out/results.txt files/game/e2e-out/heartbeat.txt")
        device.start_app()
        done = bool(device.wait_until(cls.BOOT_SECONDS, device.results))
        device.wait_until(10, device.heartbeat)
        return done

    def assertProbePassed(self):
        """Every probe check line is a PASS, one subtest per check."""
        lines = device.results()
        checks = [line for line in lines if line.startswith(("PASS ", "FAIL "))]
        self.assertTrue(checks, "no check results")
        for line in checks:
            status, _, rest = line.partition(" ")
            name = rest.split(":")[0].split(" (")[0]
            with self.subTest(check=name):
                if status == "FAIL":
                    self.fail(rest)

    def assertLogClean(self, since):
        problems = device.log_problems(since)
        self.assertEqual(problems, [], "logcat:\n" + "\n".join(problems[:5]))

    def assertGameRunning(self, seconds=1.5):
        """The probe's frame count advances."""
        before = device.frame()
        time.sleep(seconds)
        after = device.frame()
        self.assertIsNotNone(before, "no heartbeat")
        self.assertIsNotNone(after, "no heartbeat")
        self.assertGreater(after, before, "the game loop isn't running")
