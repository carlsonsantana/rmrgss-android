"""Speed (ADR 0047): start-up time, and the frame rate of generated scenes
(fixture/scripts/25_performance.rb).

The numbers depend on the computer and on how the emulator renders, so the limits here are loose:
they catch a big regression, not a small one. The measured numbers are printed and saved in
build/e2e/performance.json, to compare runs on the same machine.
"""
import json
import os

import base
import device
import fixture

PERF_SECONDS = 180


class Performance(base.FixtureTestCase):

    @classmethod
    def setUpClass(cls):
        device.ensure_ready()
        base.install_fresh(fixture.fixture_apk(cls.VARIANT))
        cls.since = device.device_time()
        cls.first_start = device.start_app_timed()   # extracts the game (ADR 0016)
        cls.wait_for_probe()
        device.stop_app()
        cls.next_start = device.start_app_timed()
        cls.wait_for_probe()
        device.send_command("perf")
        cls.scenes = device.wait_until(PERF_SECONDS, device.perf_results)
        cls.report()

    @classmethod
    def report(cls):
        numbers = {"renderer": cls.renderer(), "first_start_s": cls.first_start,
                   "next_start_s": cls.next_start,
                   "scenes": {name: {"fps": fps, "p95_ms": p95}
                              for name, (_, fps, p95) in cls.scenes.items()}}
        text = json.dumps(numbers, indent=2)
        with open(os.path.join(device.OUT, "performance.json"), "w") as f:
            f.write(text + "\n")
        print("\nperformance: " + text, flush=True)

    @classmethod
    def renderer(cls):
        """What draws: the numbers mean nothing without it."""
        for line in device.log_since(cls.since).splitlines():
            if "GL Renderer" in line:
                return line.split("GL Renderer", 1)[1].strip(" :")
        return "?"

    def scene(self, name):
        self.assertIn(name, self.scenes, "no result in %d s (stuck in: %s)" % (
            PERF_SECONDS, device.game_file("e2e-out/current.txt").strip() or "?"))
        return self.scenes[name]

    def assertFast(self, name, min_fps, max_p95_ms):
        _, fps, p95 = self.scene(name)
        self.assertGreaterEqual(fps, min_fps, "%s: mean FPS" % name)
        self.assertLessEqual(p95, max_p95_ms, "%s: 95th percentile frame time, ms" % name)

    def test_first_start(self):
        """From the launch to the game's first script, extracting the game on the way."""
        self.assertIsNotNone(self.first_start, "the game didn't start")
        self.assertLess(self.first_start, 10)

    def test_next_start(self):
        """The same with the game already extracted."""
        self.assertIsNotNone(self.next_start, "the game didn't start")
        self.assertLess(self.next_start, 5)

    def test_map_keeps_up(self):
        """An ordinary map scene runs at about RGSS1's 40 FPS."""
        self.assertFast("map-40fps", 30, 60)

    def test_map_unlimited(self):
        """The same scene without the frame limiter."""
        self.assertFast("map-unlimited", 25, 70)

    def test_sprites_unlimited(self):
        """200 rotated, zoomed, half of them additive sprites, without the frame limiter."""
        self.assertFast("sprites-unlimited", 20, 80)

    def test_control_is_slow(self):
        """100 ms of extra work per frame shows up, below every limit above."""
        _, fps, p95 = self.scene("control-slow")
        self.assertLessEqual(fps, 10)
        self.assertGreaterEqual(p95, 100)

    def test_logcat_clean(self):
        self.assertLogClean(self.since)
