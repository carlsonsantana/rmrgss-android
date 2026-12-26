"""Keyboard, touch pad and Back reach the game as RGSS buttons (ADR 0017, 0020)."""
import time

import base
import device


class Input(base.FixtureTestCase):

    def setUp(self):
        device.clear_input()

    def seen_after(self, seconds=1.0):
        time.sleep(seconds)
        return device.input_seen()

    def test_keyboard(self):
        """mkxp-z's RGSS1 bindings: Enter = C, Esc = B."""
        device.keypress("DOWN", "ENTER", "ESC")
        self.assertEqual(self.seen_after(), ["DOWN", "C", "B"])

    def test_touch_pad(self):
        """With the default keys, every touch button is the RGSS button of its name (ADR 0020)."""
        for button in ("A", "B", "C", "X", "Y", "Z", "L", "R", "DPAD_DOWN"):
            device.tap(button)
            time.sleep(0.6)
        self.assertEqual(self.seen_after(), ["A", "B", "C", "X", "Y", "Z", "L", "R", "DOWN"])

    def test_back_is_b(self):
        """Android Back = Esc = B, stretched to a real press by KeyInjector."""
        device.back()
        self.assertEqual(self.seen_after(), ["B"])
