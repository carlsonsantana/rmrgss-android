"""Rotating keeps the same process and the game running (ADR 0023)."""
import base
import device


class Rotation(base.FixtureTestCase):

    def setUp(self):
        self.pid = device.app_pid()
        self.addCleanup(device.rotate, 0)

    def rotate(self, quarter_turns):
        self.assertTrue(device.rotate(quarter_turns), "the display is still %s" % device.rotation())

    def assertSameGame(self):
        self.assertEqual(device.app_pid(), self.pid, "the process changed")
        self.assertEqual(device.heartbeat()[0], self.pid, "the game restarted")
        self.assertGameRunning()

    def test_landscape(self):
        self.rotate(1)
        device.screenshot("fixture-landscape")
        self.assertSameGame()

    def test_landscape_and_back_to_portrait(self):
        self.rotate(1)
        self.rotate(0)
        self.assertSameGame()
