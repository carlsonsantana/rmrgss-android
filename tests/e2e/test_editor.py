"""The gear opens the touch pad editor, which pauses the game (ADR 0022)."""
import time

import base
import device


class GearEditor(base.FixtureTestCase):

    def setUp(self):
        self.editor_open = False
        self.addCleanup(self.close_editor)

    def open_editor(self):
        device.tap("GEAR")
        time.sleep(2)
        self.editor_open = True

    def close_editor(self):
        """Back = Done in the editor."""
        if self.editor_open:
            device.back()
            time.sleep(2)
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
