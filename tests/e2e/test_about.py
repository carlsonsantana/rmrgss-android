"""The About & licenses screen (ADR 0052): from the gear's editor, where the game stays paused,
and from the shortcut on the app's icon, which doesn't start the game."""
import json
import os
import time
import unittest
import zipfile

import base
import device
import fixture

ABOUT = "AboutActivity"
TITLE = "About & licenses"


def about_in_front():
    return device.wait_until(10, lambda: ABOUT in device.focus(), interval=0.5)


def texts():
    return [text for text, _ in device.ui_nodes()]


class LicensesInApk(unittest.TestCase):

    def test_every_license_text_is_in_the_apk(self):
        with zipfile.ZipFile(fixture.fixture_apk("base")) as apk:
            projects = json.loads(apk.read("assets/licenses.json").decode("utf-8"))
            self.assertEqual(projects[0]["name"], "RM RGSS")
            for project in projects:
                for path in project["files"]:
                    with self.subTest(project=project["name"], path=path):
                        with open(os.path.join(device.ROOT, path), "rb") as source:
                            self.assertEqual(apk.read("assets/licenses/" + path), source.read())


class FromEditor(base.FixtureTestCase):
    """Gear, About & licenses, a project's license; then Back to the editor and to the game."""

    @classmethod
    def setUpClass(cls):
        super().setUpClass()
        device.tap("GEAR")
        cls.button_found = device.tap_text(TITLE)
        cls.opened = about_in_front()
        cls.notices = "\n".join(texts())
        device.screenshot("fixture-about")
        cls.frame_before = device.frame()
        cls.project_found = device.tap_text("mkxp-z")
        cls.license = "\n".join(texts())
        device.screenshot("fixture-license")
        device.tap_text("Close")
        cls.frame_after = device.frame()
        device.back()
        time.sleep(2)
        cls.focus_after_back = device.focus()
        cls.editor_after_back = texts()
        cls.frame_in_editor = device.frame()
        device.back()
        time.sleep(2)

    def test_opens(self):
        self.assertTrue(self.button_found, "no button in the editor's panel")
        self.assertTrue(self.opened, "the screen didn't open")

    def test_shows_notices(self):
        for text in ("Copyright", "NO WARRANTY", "Source code: https://"):
            with self.subTest(text=text):
                self.assertIn(text, self.notices)

    def test_shows_license_text(self):
        self.assertTrue(self.project_found, "mkxp-z isn't in the list")
        self.assertIn("GNU GENERAL PUBLIC LICENSE", self.license)

    def test_back_returns_to_editor(self):
        self.assertIn(device.ACTIVITY_WINDOW, self.focus_after_back)
        self.assertIn("Edit touch controls", self.editor_after_back)

    def test_game_stays_paused(self):
        self.assertEqual(self.frame_after, self.frame_before)
        self.assertEqual(self.frame_in_editor, self.frame_before)

    def test_game_resumes_after_editor(self):
        self.assertGameRunning()


class FromShortcut(base.FixtureTestCase):
    """The shortcut's intent, sent with the flags launchers use, while the game isn't running and
    while it is in the background."""

    @classmethod
    def open_shortcut(cls):
        # NEW_TASK | CLEAR_TASK, what Android adds to manifest shortcuts.
        device.shell("am start -f 0x10008000 -a android.intent.action.VIEW -n %s/.%s" % (
            device.PKG, ABOUT))
        return about_in_front()

    @classmethod
    def setUpClass(cls):
        super().setUpClass()
        cls.shortcuts = device.shell("dumpsys shortcut " + device.PKG)
        cls.pid = device.app_pid()
        device.home()
        time.sleep(2)
        cls.opened_over_game = cls.open_shortcut()
        device.back()
        time.sleep(1)
        device.start_app()
        time.sleep(3)
        cls.pid_after = device.app_pid()
        cls.frames = (device.frame(), time.sleep(2), device.frame())
        device.stop_app()
        device.run_as("rm -f files/game/e2e-out/heartbeat.txt")
        cls.opened_alone = cls.open_shortcut()
        time.sleep(3)
        cls.heartbeat_alone = device.heartbeat()

    def test_registered(self):
        self.assertIn("id=licenses", self.shortcuts)

    def test_opens_without_starting_the_game(self):
        self.assertTrue(self.opened_alone)
        self.assertIsNone(self.heartbeat_alone, "the game started")

    def test_keeps_the_running_game(self):
        self.assertTrue(self.opened_over_game)
        self.assertEqual(self.pid_after, self.pid)
        self.assertGreater(self.frames[2], self.frames[0], "the game didn't resume")
