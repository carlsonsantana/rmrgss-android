"""assets/touch_buttons.json sets which touch buttons are on screen, and their keys, by
default (ADR 0051)."""
import json

import base
import device
import fixture
from test_editor import close_editor, open_editor, taps_seen

# Differs from the shipped file: B presses Enter (= RGSS C), and X and L are disabled.
BUTTONS = {
    "A": {"enabled": True, "key": "SHIFT_LEFT"},
    "B": {"enabled": True, "key": "ENTER"},
    "C": {"enabled": True, "key": "ENTER"},
    "X": {"enabled": False, "key": "A"},
    "Y": {"enabled": True, "key": "S"},
    "Z": {"enabled": True, "key": "D"},
    "L": {"enabled": False, "key": "Q"},
    "R": {"enabled": True, "key": "W"},
}


def apk_with(buttons, name):
    return fixture.with_asset(fixture.fixture_apk(), "touch_buttons.json",
                              json.dumps(buttons).encode(), name)


class ConfiguredButtons(base.FixtureTestCase):

    @classmethod
    def setUpClass(cls):
        device.ensure_ready()
        base.install_fresh(apk_with(BUTTONS, "fixture-buttons.apk"))
        cls.since = device.device_time()
        device.start_app()
        cls.wait_for_probe()
        cls.seen = taps_seen("A", "B", "X", "L", "R", "DPAD_DOWN")
        open_editor()
        cls.add_opened = device.tap_text("Add")
        cls.offered = [text for text, _ in device.ui_nodes() if text.startswith("Button ")]
        cls.added = device.tap_text("Button X")
        close_editor()
        cls.seen_added = taps_seen("X", "L")
        device.stop_app()
        cls.restarted = cls.relaunch()
        cls.seen_after_restart = taps_seen("X", "L")
        open_editor()
        cls.reset = (device.tap_text("Reset") and device.tap_text("Default layout")
                     and device.tap_text("Reset") and device.tap_text("Default keys"))
        close_editor()
        cls.seen_after_reset = taps_seen("B", "X", "L")

    def test_keys_and_disabled_buttons(self):
        """B gives C; X and L give nothing; the D-pad isn't affected."""
        self.assertEqual(self.seen, ["A", "C", "R", "DOWN"])

    def test_editor_offers_disabled_buttons(self):
        self.assertTrue(self.add_opened, "the Add button wasn't found")
        self.assertEqual(self.offered, ["Button X", "Button L"])

    def test_player_can_add_a_disabled_button(self):
        """X, once added, presses its key from the file; L stays off."""
        self.assertTrue(self.added, "Button X wasn't found")
        self.assertEqual(self.seen_added, ["X"])

    def test_added_button_kept_after_restart(self):
        self.assertTrue(self.restarted, "the probe didn't finish after the restart")
        self.assertEqual(self.seen_after_restart, ["X"])

    def test_reset_goes_back_to_the_configuration(self):
        self.assertTrue(self.reset, "a dialog or its entry wasn't found")
        self.assertEqual(self.seen_after_reset, ["C"])


class WrongConfiguration(base.FixtureTestCase):

    @classmethod
    def setUpClass(cls):
        device.ensure_ready()
        wrong = dict(BUTTONS, B={"enabled": True, "key": "ENTRE"})
        base.install_fresh(apk_with(wrong, "fixture-wrong-buttons.apk"))
        cls.since = device.device_time()
        device.start_app()

    def test_log_says_what_is_wrong(self):
        message = 'touch_buttons.json: unknown key "ENTRE"'
        self.assertTrue(device.wait_until(15, lambda: message in device.log_since(self.since)))
