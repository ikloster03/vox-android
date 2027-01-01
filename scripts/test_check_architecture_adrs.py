"""Integration tests for the same ADR gate used by CI."""
import subprocess
import tempfile
import unittest
from pathlib import Path

SCRIPT = Path(__file__).resolve().with_name("check-architecture-adrs.sh")
DOCS = SCRIPT.parents[1] / "docs" / "architecture"


class AdrGateTest(unittest.TestCase):
    def setUp(self):
        temp = tempfile.TemporaryDirectory()
        self.addCleanup(temp.cleanup)
        self.root = Path(temp.name)
        self.index = self.root / "README.md"
        self.index.write_text("[old](adr-old.md) [new](adr-new.md)")
        self.record("old", "Superseded", "superseded_by: new")
        self.record("new", "Accepted", "supersedes: old")

    def record(self, name, status, links="", identifier=None):
        (self.root / f"adr-{name}.md").write_text(
            f"---\nid: {identifier or name}\ntitle: Test\ndate: 2026-01-01\n"
            f"status: {status}\n{links}\n---\n"
        )

    def check_gate(self, *expected, root=None):
        run = subprocess.run([SCRIPT, root or self.root], capture_output=True, text=True)
        self.assertEqual(run.returncode, int(bool(expected)), run.stdout + run.stderr)
        for message in expected:
            self.assertIn(message, run.stdout)

    def test_valid_history(self):
        self.check_gate()

    def test_invalid_fixtures(self):
        self.check_gate("missing required front-matter field: status", "invalid status",
                        "broken relative link", root=DOCS / "fixtures/invalid")

    def test_index_and_traces(self):
        self.index.write_text("[old](adr-old.md) [trace](missing.md)")
        (self.root / "trace.md").write_text("[dead](gone.md)")
        self.check_gate("missing.md", "gone.md", "not linked from README.md")

    def test_duplicate_id(self):
        self.record("other", "Accepted", identifier="new")
        self.check_gate("duplicate id")

    def test_ambiguous_status(self):
        self.record("new", "Accepted", "supersedes: old\nstatus: Deprecated")
        self.check_gate("duplicate field: status")

    def test_conflicting_replacement(self):
        self.record("new", "Accepted")
        self.check_gate("reciprocal")

    def test_self_reference(self):
        self.record("old", "Superseded", "superseded_by: old\nsupersedes: old")
        self.check_gate("cycle")

    def test_cycle(self):
        self.record("old", "Superseded", "superseded_by: new\nsupersedes: new")
        self.record("new", "Superseded", "superseded_by: old\nsupersedes: old")
        self.check_gate("cycle")


if __name__ == "__main__":
    unittest.main()
