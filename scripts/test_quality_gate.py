import os
from pathlib import Path
import subprocess
import tempfile
import unittest

from quality_gate import check_baselines, check_report, entries


class QualityGateTest(unittest.TestCase):
    def setUp(self):
        temp = tempfile.TemporaryDirectory()
        self.addCleanup(temp.cleanup)
        self.addCleanup(os.chdir, Path.cwd())
        os.chdir(temp.name)

    def test_equal_size_rule_swap_fails(self):
        path = Path("config/detekt/baselines/app.xml")
        path.parent.mkdir(parents=True)
        path.write_text("<SmellBaseline><CurrentIssues><ID>LongMethod:A.kt</ID>"
                        "</CurrentIssues></SmellBaseline>")
        subprocess.run(["git", "init", "-q"], check=True)
        subprocess.run(["git", "add", "."], check=True)
        subprocess.run(["git", "-c", "user.name=Fixture", "-c", "user.email=test@example.org",
                        "commit", "-qm", "test: reference"], check=True)
        check_baselines("HEAD")
        path.write_text(path.read_text().replace("A.kt", "B.kt"))
        with self.assertRaisesRegex(ValueError, "LongMethod:B.kt"):
            check_baselines("HEAD")

    def test_duplicate_lint_and_architecture_exceptions(self):
        row = '<error line="1" column="1" source="standard:rule"/>'
        xml = '<baseline><file name="A.kt">' + row * 2 + '</file></baseline>'
        self.assertEqual(2, sum(entries("lint.xml", xml).values()))
        self.assertTrue(entries("arch.json", '["data -> ui"]') - entries("arch.json", '[]'))

    def test_missing_and_below_floor(self):
        report = Path("domain.xml")
        with self.assertRaises(FileNotFoundError):
            check_report(report)
        report.write_text("<report>" + "".join(
            f'<class name="vox/domain/{name}"><counter type="BRANCH" covered="{n}" '
            f'missed="{m}"/></class>' for name, n, m in [
                ("ActionSafety", 12, 0), ("ConsentSession", 6, 0), ("PlanExecution", 20, 1)]
        ) + "</report>")
        check_report(report)
        report.write_text(report.read_text().replace('missed="0"', 'missed="1"', 1))
        with self.assertRaisesRegex(ValueError, "ActionSafety"):
            check_report(report)


if __name__ == "__main__":
    unittest.main()
