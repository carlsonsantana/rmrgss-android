"""The app's own text follows Android's language, also when it changes while the game runs
(ADR 0053). Arabic is mirrored, but not the touch pad."""
import time

import base
import device
from test_about import about_in_front, texts
from test_editor import close_editor, open_editor, taps_seen


class LanguageTestCase(base.FixtureTestCase):
    """The game starts in English, then Android's language changes to LANGUAGE."""

    LANGUAGE = None

    @classmethod
    def setUpClass(cls):
        super().setUpClass()
        cls.pid = device.app_pid()
        cls.addClassCleanup(device.set_language, device.LANGUAGE)
        if not device.set_language(cls.LANGUAGE):
            raise AssertionError("the emulator's language didn't change")


class Portuguese(LanguageTestCase):

    LANGUAGE = "pt-BR"

    @classmethod
    def setUpClass(cls):
        super().setUpClass()
        open_editor()
        cls.panel = texts()
        device.tap("A")
        cls.key_opened = device.tap_text("Mudar tecla")
        cls.keys = texts()
        device.back()
        cls.about_opened = device.tap_text("Sobre e licenças") and about_in_front()
        cls.about = "\n".join(texts())
        device.back()
        time.sleep(1)
        close_editor()

    def test_editor(self):
        for text in ("Editar controles de toque", "Adicionar", "Redefinir", "Concluir"):
            with self.subTest(text=text):
                self.assertIn(text, self.panel)

    def test_key_names(self):
        self.assertTrue(self.key_opened, "the key picker didn't open")
        self.assertIn("Tecla do botão A", self.keys)
        self.assertIn("Shift (esquerda)", self.keys)

    def test_about(self):
        self.assertTrue(self.about_opened, "the About screen didn't open")
        self.assertIn("Abrir a página do código-fonte", self.about)

    def test_legal_notice_stays_in_english(self):
        self.assertIn("ABSOLUTELY NO WARRANTY", self.about)

    def test_game_keeps_running(self):
        self.assertEqual(device.app_pid(), self.pid)
        self.assertGameRunning()


class Arabic(LanguageTestCase):

    LANGUAGE = "ar"

    @classmethod
    def setUpClass(cls):
        super().setUpClass()
        open_editor()
        cls.panel = dict(device.ui_nodes())
        device.screenshot("fixture-arabic")
        close_editor()
        cls.seen = taps_seen("A", "C", "L", "R", "DPAD_DOWN")
        open_editor()
        cls.about_opened = device.tap_text("حول التطبيق") and about_in_front()
        device.back()
        time.sleep(1)
        close_editor()

    def test_panel_is_mirrored(self):
        """Add, the first of the row's buttons, is on the right."""
        add, done = self.panel.get("إضافة"), self.panel.get("تم")
        self.assertTrue(add and done, "the panel isn't in Arabic: %s" % list(self.panel))
        self.assertGreater(add[0], done[0])

    def test_touch_pad_is_not_mirrored(self):
        self.assertEqual(self.seen, ["A", "C", "L", "R", "DOWN"])

    def test_about_opens(self):
        self.assertTrue(self.about_opened)
