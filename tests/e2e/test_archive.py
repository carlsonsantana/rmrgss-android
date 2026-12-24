"""A game shipped as an encrypted Game.rgssad boots from it (ADR 0031, 0046), through
mkxp-z's own RGSSAD reader."""
import base
import device


class ArchiveGameBoots(base.FixtureTestCase):
    """The probe with Scripts.rxdata and all its media inside Game.rgssad (make-fixture.rb)."""

    VARIANT = "rgssad"

    def test_probe_checks(self):
        """Every check passes, reading its images and audio (and scripts) from the archive."""
        self.assertProbePassed()

    def test_logcat_clean(self):
        self.assertLogClean(self.since)

    def test_game_loop_running(self):
        self.assertGameRunning()
