"""The gear opens the touch pad editor, which pauses the game; its changes reach the game,
survive a restart, and Reset undoes them (ADR 0022, 0046).

The editor's panel and dialogs are Android views, found by their text with uiautomator
(device.tap_text); the pad's controls are tapped at their default places (device.tap).
"""
import time

import base
import device

# The touch pad's preferences (GamepadConfig): B's key, and whether C is hidden.
PREF_KEY_B = 'name="key1"'
PREF_HIDE_C = 'name="hide2"'
# Android's KEYCODE_Z, the key B is remapped to.
KEYCODE_Z = 54


def open_editor():
    device.tap("GEAR")
    time.sleep(2)


def close_editor():
    """Back = Done in the editor (when no dialog is open)."""
    device.back()
    time.sleep(2)


def remap(button, key):
    """In the open editor: tap BUTTON, Change key, KEY. KEY must be on the picker's first
    screen, which opens scrolled to the button's current key. True if every step was found."""
    device.tap(button)
    return device.tap_text("Change key") and device.tap_text(key)


def remove(control):
    """In the open editor: tap CONTROL, Remove. True if the dialog was found."""
    device.tap(control)
    return device.tap_text("Remove")


def taps_seen(*buttons):
    """Taps the pad's BUTTONS (in play, not in the editor); the RGSS buttons the game saw."""
    device.clear_input()
    for button in buttons:
        device.tap(button)
        time.sleep(0.6)
    time.sleep(1)
    return device.input_seen()


class GearEditor(base.FixtureTestCase):

    def setUp(self):
        self.editor_open = False
        self.addCleanup(self.close_editor)

    def open_editor(self):
        open_editor()
        self.editor_open = True

    def close_editor(self):
        if self.editor_open:
            close_editor()
            self.editor_open = False

    def test_editor_pauses_game(self):
        self.open_editor()
        device.screenshot("fixture-editor")
        before = device.frame()
        time.sleep(2)
        self.assertEqual(device.frame(), before, "the game kept running under the editor")

    def test_back_closes_editor_and_game_resumes(self):
        self.open_editor()
        self.close_editor()
        self.assertGameRunning()

    def test_back_in_editor_does_not_reach_game(self):
        self.open_editor()
        device.clear_input()
        self.close_editor()
        self.assertEqual(device.input_seen(), [])


class RemapSurvivesRestart(base.FixtureTestCase):
    """B is remapped from the X key (RGSS B) to Z (which XP games read as A), then the game is
    restarted."""

    @classmethod
    def setUpClass(cls):
        super().setUpClass()
        open_editor()
        cls.dialogs_found = remap("B", "Z")
        close_editor()
        cls.prefs = device.touch_pad_prefs()
        cls.seen = taps_seen("B")
        device.stop_app()
        cls.restarted = cls.relaunch()
        cls.seen_after_restart = taps_seen("B")

    def test_editor_dialogs_found(self):
        self.assertTrue(self.dialogs_found, "a dialog or its entry wasn't found")

    def test_saved(self):
        self.assertIn('<int %s value="%d" />' % (PREF_KEY_B, KEYCODE_Z), self.prefs)

    def test_game_sees_new_key(self):
        self.assertEqual(self.seen, ["A"])

    def test_kept_after_restart(self):
        self.assertTrue(self.restarted, "the probe didn't finish after the restart")
        self.assertEqual(self.seen_after_restart, ["A"])


class ResetRestoresDefaults(base.FixtureTestCase):
    """B remapped and C removed, then Reset: default keys, then default layout."""

    @classmethod
    def setUpClass(cls):
        super().setUpClass()
        open_editor()
        changed = remap("B", "Z") and remove("C")
        close_editor()
        cls.seen_changed = taps_seen("B", "C")
        open_editor()
        reset = (device.tap_text("Reset") and device.tap_text("Default keys")
                 and device.tap_text("Reset") and device.tap_text("Default layout"))
        close_editor()
        cls.dialogs_found = changed and reset
        cls.seen_reset = taps_seen("B", "C")
        cls.prefs = device.touch_pad_prefs()

    def test_editor_dialogs_found(self):
        self.assertTrue(self.dialogs_found, "a dialog or its entry wasn't found")

    def test_changes_reach_the_game(self):
        """B presses Z (= A), and the removed C presses nothing."""
        self.assertEqual(self.seen_changed, ["A"])

    def test_reset_restores_default_keys_and_layout(self):
        self.assertEqual(self.seen_reset, ["B", "C"])

    def test_reset_clears_saved_setup(self):
        self.assertNotIn(PREF_KEY_B, self.prefs)
        self.assertNotIn(PREF_HIDE_C, self.prefs)
