"""Rotating keeps the same process and the game running (ADR 0023)."""
import time

import base
import device


class Rotation(base.FixtureTestCase):

    def setUp(self):
        self.pid = device.app_pid()
        self.addCleanup(self.rotate_now, 0, "ROTATION_0")

    @staticmethod
    def rotate_now(quarter_turns, expected):
        """Rotates and waits for it: a new request during a rotation can be lost."""
        device.set_rotation(quarter_turns)
        done = device.wait_until(10, lambda: device.rotation() == expected, interval=0.5)
        time.sleep(1.5)   # the app relays out after the display has turned
        return done

    def rotate(self, quarter_turns, expected):
        self.assertTrue(self.rotate_now(quarter_turns, expected),
                        "the display is still %s" % device.rotation())

    def assertSameGame(self):
        self.assertEqual(device.app_pid(), self.pid, "the process changed")
        self.assertEqual(device.heartbeat()[0], self.pid, "the game restarted")
        self.assertGameRunning()

    def test_landscape(self):
        self.rotate(1, "ROTATION_90")
        device.screenshot("fixture-landscape")
        self.assertSameGame()

    def test_landscape_and_back_to_portrait(self):
        self.rotate(1, "ROTATION_90")
        self.rotate(0, "ROTATION_0")
        self.assertSameGame()
