"""The probe's own checks (fixture/scripts/20_checks.rb): what the build ADRs promise to keep."""
import base
import device


class ProbeChecks(base.FixtureTestCase):

    def test_probe_checks(self):
        """Every check line (Ruby, images, ZIP, fonts, audio, preloads, save) is a PASS."""
        lines = device.results()
        checks = [line for line in lines if line.startswith(("PASS ", "FAIL "))]
        self.assertTrue(checks, "no check results")
        for line in checks:
            status, _, rest = line.partition(" ")
            name = rest.split(":")[0].split(" (")[0]
            with self.subTest(check=name):
                if status == "FAIL":
                    self.fail(rest)

    def test_logcat_clean(self):
        """No crash, script error or undecodable audio (audio errors only reach logcat)."""
        self.assertLogClean(self.since)

    def test_game_loop_running(self):
        self.assertGameRunning()
        device.screenshot("fixture")
