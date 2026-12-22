"""Shared set-up for the e2e test classes (ADR 0045)."""
import time
import unittest

import device
import fixture

# The APK installed during this run, so a class can start from clean data without reinstalling.
_installed = None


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

    cls.since: device time just before the launch, for logcat checks.
    """

    BOOT_SECONDS = 60

    @classmethod
    def setUpClass(cls):
        device.ensure_ready()
        install_fresh(fixture.fixture_apk())
        cls.since = device.device_time()
        device.start_app()
        if not device.wait_until(cls.BOOT_SECONDS, device.results):
            raise AssertionError("the probe didn't finish its checks in %d s" % cls.BOOT_SECONDS)
        device.wait_until(10, device.heartbeat)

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
