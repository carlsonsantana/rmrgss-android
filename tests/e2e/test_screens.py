"""Other screen shapes and orientations (ADR 0023, 0046): the picture is letterboxed where the
pad's layout expects it, and the touch pad works there.

Each class boots the probe on one shape: landscape 16:9 (the emulator turned), then 20:9 (a
`wm size 1080x2400` override) in portrait and in landscape, where the pad fits in the side bars.
Tap points come from device.pad_layout, a copy of TouchGamepadView's default layout.
"""
import time

import base
import device

# Distance from the picture's edge of the inside / outside samples, in pixels.
SAMPLE_INSET = 12
# Room kept around each control when choosing samples outside the picture.
CONTROL_CLEARANCE = 10


def is_blue(rgb):
    """The probe's background (30_main.rb). Bars and picture render exact; a control drawn
    faintly over them (ADR 0023) lifts red and green to about 38, so keep the margins small."""
    r, g, b = rgb
    return b > 200 and r < 16 and g < 16


def is_black(rgb):
    return max(rgb) < 16


class ShapeChecks:
    """Mixed into a FixtureTestCase: SIZE (a `wm size` override, None for the real screen),
    QUARTER_TURNS (the rotation), EXPECTED (width, height) of the turned screen."""

    SIZE = None
    QUARTER_TURNS = 0
    EXPECTED = None

    @classmethod
    def setUpClass(cls):
        device.ensure_ready()
        cls.addClassCleanup(cls.restore_screen)
        super().setUpClass()
        if not device.wait_until(5, lambda: device.screen_size() == cls.EXPECTED):
            raise AssertionError("the game's screen is %dx%d (%s)" % (
                *device.screen_size(), device.rotation()))
        device.screenshot("fixture-" + cls.__name__)
        cls.screen = device.Screen()
        cls.layout = device.pad_layout(*cls.EXPECTED)

    @classmethod
    def before_start(cls):
        """Sets the shape with the launcher in front. It is portrait-only: the display turns when
        the game starts. Turned earlier, with a game in front, the display would turn back when
        that game is stopped, and Android would then reset user_rotation to portrait."""
        device.set_screen_size(cls.SIZE)
        if not device.rotate(0):
            raise AssertionError("the launcher isn't in portrait: %s" % device.rotation())
        device.set_rotation(cls.QUARTER_TURNS)

    @staticmethod
    def restore_screen():
        device.set_screen_size(None)
        device.rotate(0)

    def test_screen_shape(self):
        """The set-up itself: the game's window and the screenshot have the expected size."""
        self.assertEqual(device.screen_size(), self.EXPECTED)
        self.assertEqual((self.screen.width, self.screen.height), self.EXPECTED)

    def edge_samples(self):
        """[(inside point, outside point)] across the picture's edges that face the bars, at a
        quarter, half and three quarters along; outside points under a control are skipped."""
        left, top, right, bottom = self.layout["PICTURE"]
        w, h = self.EXPECTED
        pairs = []
        for f in (0.25, 0.5, 0.75):
            x = left + (right - left) * f
            y = top + (bottom - top) * f
            if top > SAMPLE_INSET:   # bars above and below
                pairs.append(((x, top + SAMPLE_INSET), (x, top - SAMPLE_INSET)))
                pairs.append(((x, bottom - SAMPLE_INSET), (x, bottom + SAMPLE_INSET)))
            if left > SAMPLE_INSET:  # bars left and right
                pairs.append(((left + SAMPLE_INSET, y), (left - SAMPLE_INSET, y)))
                pairs.append(((right - SAMPLE_INSET, y), (right + SAMPLE_INSET, y)))
        return [(inside, outside) for inside, outside in pairs
                if not self.under_control(outside) and not self.under_control(inside)
                and 0 <= outside[0] < w and 0 <= outside[1] < h]

    def under_control(self, point):
        x, y = point
        for name, box in self.layout.items():
            if name == "PICTURE":
                continue
            cx, cy, hw, hh = box
            if (abs(x - cx) <= hw + CONTROL_CLEARANCE
                    and abs(y - cy) <= hh + CONTROL_CLEARANCE):
                return True
        return False

    def test_picture_letterboxed(self):
        """The 4:3 picture fills exactly the box the pad's layout leaves for it: blue just inside
        each edge, black just outside (the screenshot is in build/e2e/)."""
        samples = self.edge_samples()
        self.assertGreaterEqual(len(samples), 4, "too few free sample points")
        for inside, outside in samples:
            with self.subTest(inside=inside):
                self.assertTrue(is_blue(self.screen.rgb(*inside)),
                                "not the picture at %s: %s" % (inside, self.screen.rgb(*inside)))
            with self.subTest(outside=outside):
                self.assertTrue(is_black(self.screen.rgb(*outside)),
                                "not a black bar at %s: %s" % (outside,
                                                               self.screen.rgb(*outside)))

    def test_pad_drawn_where_expected(self):
        """Each control's grey fill is where the layout puts it: sampled halfway between its
        centre and its lower right edge (clear of the label and the D-pad's arrows)."""
        for name in ("A", "B", "C", "X", "Y", "Z", "L", "R", "DPAD"):
            cx, cy, hw, hh = self.layout[name]
            rgb = self.screen.rgb(cx + hw * 0.5, cy + hh * 0.5)
            with self.subTest(control=name):
                self.assertFalse(is_black(rgb) or is_blue(rgb),
                                 "nothing drawn at %s's place: %s" % (name, rgb))

    def test_touch_pad(self):
        """Same buttons as the portrait test (test_input.py): B, C (= A on XP games), down."""
        device.clear_input()
        for button in ("B", "C", "DPAD_DOWN"):
            device.tap(button)
            time.sleep(0.6)
        time.sleep(1)
        self.assertEqual(device.input_seen(), ["B", "A", "DOWN"])

    def test_game_loop_running(self):
        self.assertGameRunning()


class Landscape16x9(ShapeChecks, base.FixtureTestCase):
    QUARTER_TURNS = 1
    EXPECTED = (1920, 1080)


class Portrait20x9(ShapeChecks, base.FixtureTestCase):
    SIZE = "1080x2400"
    EXPECTED = (1080, 2400)


class Landscape20x9(ShapeChecks, base.FixtureTestCase):
    """Wide enough bars: the pad shrinks into them and leaves the picture clear (ADR 0023)."""

    SIZE = "1080x2400"
    QUARTER_TURNS = 1
    EXPECTED = (2400, 1080)
