"""Regression cases for fixture failures that must never look like lint findings."""

import contextlib
import io
import subprocess
import tempfile
import unittest
from pathlib import Path
from unittest.mock import patch

import test_kotlin_quality_ratchet as fixtures


class FixtureFailureTest(unittest.TestCase):
    def setUp(self):
        directory = tempfile.TemporaryDirectory()
        self.addCleanup(directory.cleanup)
        self.tmp = Path(directory.name)

    def test_missing_ktlint_is_not_a_format_violation(self):
        error = "Error: Could not find or load main class com.pinterest.ktlint.Main"
        result = subprocess.CompletedProcess([], 1, "", error)
        with patch.object(fixtures, "ktlint_cmd", return_value=[]), patch.object(
            fixtures, "run", return_value=result
        ), contextlib.redirect_stderr(io.StringIO()), self.assertRaises(SystemExit):
            fixtures.case_bad_format(self.tmp)

    def test_unrelated_exemption_cannot_be_removed_as_legacy_hotspot(self):
        baseline = self.tmp / "input.xml"
        baseline.write_text(
            "<SmellBaseline><CurrentIssues><ID>NestedBlockDepth:LegacyComplex.kt"
            "$fun unrelated()</ID></CurrentIssues></SmellBaseline>"
        )
        with contextlib.redirect_stderr(io.StringIO()), self.assertRaises(SystemExit):
            fixtures.case_fix_legacy(baseline, self.tmp)
        self.assertFalse((self.tmp / "fixed-baseline.xml").exists())


if __name__ == "__main__":
    unittest.main()
