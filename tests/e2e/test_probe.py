"""The probe's own checks (fixture/scripts/20_checks.rb): what the build ADRs promise to keep."""
import base
import device


class ProbeChecks(base.FixtureTestCase):

    def test_probe_checks(self):
        """Every check line (Ruby, images, names, fonts, audio, movie, preloads, save) passes."""
        self.assertProbePassed()

    def test_logcat_clean(self):
        """No crash, script error or undecodable audio (audio errors only reach logcat)."""
        self.assertLogClean(self.since)

    def test_game_loop_running(self):
        self.assertGameRunning()
        device.screenshot("fixture")
