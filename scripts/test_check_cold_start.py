"""Synthetic AndroidX 1.3.4 output. No timing here is a production budget."""

import json
from pathlib import Path
import subprocess
import sys
import tempfile
import unittest

ROOT = Path(__file__).resolve().parents[1]
SCRIPT = ROOT / "scripts/check_cold_start.py"
PROFILE = dict(api=35, abi="x86_64", device="pixel_6", target="google_apis", runner="ubuntu-24.04")


def write(path, value):
    path.write_text(json.dumps(value), encoding="utf-8")


class ColdStartGateTest(unittest.TestCase):
    def setUp(self):
        temp = tempfile.TemporaryDirectory()
        self.addCleanup(temp.cleanup)
        self.root = Path(temp.name)
        self.first = self.root / "one"
        self.second = self.root / "two"
        self.first.mkdir()
        self.second.mkdir()
        self.profile = self.root / "profile.json"
        write(self.profile, PROFILE)
        self.budget = self.root / "budget.json"
        self.reference = dict(profile=PROFILE, mode="enforce", fingerprint="avd", medianBudgetMs=100)
        write(self.budget, self.reference)

    def report(self, folder, runs, *, image="avd", sdk=35, name="coldStartup"):
        row = {
            "className": "ru.vox.macrobenchmark.StartupBenchmark",
            "name": name,
            "repeatIterations": 10,
            "metrics": {"timeToInitialDisplayMs": {"runs": runs, "median": 1}},
        }
        path = folder / "ru.vox.macrobenchmark-benchmarkData.json"
        write(path, {
            "context": {"build": {"version": {"sdk": sdk}, "fingerprint": image}},
            "benchmarks": [row],
        })
        return path

    def gate(self, expected, retry=None):
        output = self.root / "evidence/summary.json"
        command = [
            sys.executable, str(SCRIPT), "--run", str(self.first), "--profile", str(self.profile),
            "--output", str(output), "--budget", str(self.budget),
        ]
        if retry:
            command += ["--retry", str(retry)]
        process = subprocess.run(command, capture_output=True, text=True, check=False)
        self.assertEqual(expected, process.returncode, process.stderr + process.stdout)
        summary = json.loads(output.read_text())
        self.assertEqual(summary, json.loads(process.stdout))
        self.assertEqual(PROFILE, summary["reference"])
        return summary

    def test_explicit_calibration_records_without_threshold(self):
        self.budget = ROOT / "config/performance/cold-start.json"
        self.report(self.first, [10000] * 10)
        result = self.gate(0)
        self.assertEqual("calibration", result["decision"])
        self.assertIsNone(result["budget"]["medianBudgetMs"])
        self.assertEqual(10, result["attempts"][0]["count"])

    def test_inclusive_even_median_recomputed_from_runs(self):
        self.report(self.first, [110, 90] * 5)
        self.assertEqual(100, self.gate(0)["attempts"][0]["medianMs"])
        self.assertEqual("blocked", self.gate(1, self.second)["decision"])

    def test_regression_retries_once_and_preserves_both_medians(self):
        self.report(self.first, [200] * 10)
        self.assertEqual("retry", self.gate(2)["decision"])
        self.report(self.second, [101] * 10)
        result = self.gate(1, self.second)
        self.assertEqual("blocked", result["decision"])
        self.assertEqual([200, 101], [run["medianMs"] for run in result["attempts"]])
        self.assertIn("reused", self.gate(1, self.first)["attempts"][1]["error"])
        self.report(self.second, [99] * 10)
        self.assertEqual("pass", self.gate(0, self.second)["decision"])

    def test_missing_ambiguous_malformed_and_recovered(self):
        self.assertEqual("retry", self.gate(2)["decision"])
        self.assertEqual("blocked", self.gate(1, self.second)["decision"])
        self.report(self.second, [80] * 10)
        self.assertEqual("pass", self.gate(0, self.second)["decision"])
        duplicate = self.first / "duplicate-benchmarkData.json"
        duplicate.write_text("{", encoding="utf-8")
        self.gate(2)
        self.report(self.first, [80] * 10)
        self.assertIn("found 2", self.gate(2)["attempts"][0]["error"])

    def test_incomparable_profile_image_sdk_or_method(self):
        for overrides in (dict(image="other"), dict(sdk=34), dict(name="warmStartup")):
            with self.subTest(overrides):
                self.report(self.first, [80] * 10, **overrides)
                self.gate(2)
        self.report(self.first, [80] * 10)
        self.report(self.second, [80] * 10)
        write(self.profile, dict(PROFILE, runner="ubuntu-latest"))
        self.gate(1, self.second)

    def test_incomplete_or_invalid_samples(self):
        for invalid in ([], [10] * 9, [[2]] * 10, [False], [0], [-1], ["9"], [float("nan")]):
            with self.subTest(invalid):
                runs = invalid if len(invalid) != 1 else invalid * 10
                self.report(self.first, runs)
                self.gate(2)

    def test_missing_or_invalid_budget_never_falls_back_to_calibration(self):
        self.budget.unlink()
        self.gate(1)
        for value in (None, -1, 0, True, float("inf")):
            write(self.budget, dict(self.reference, medianBudgetMs=value))
            self.gate(1)


if __name__ == "__main__":
    unittest.main()
