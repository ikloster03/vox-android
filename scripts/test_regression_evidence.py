import tempfile
import unittest
from pathlib import Path
from regression_evidence import coverage, device, DEVICE


class RegressionEvidenceTest(unittest.TestCase):
    def setUp(self):
        folder = tempfile.TemporaryDirectory()
        self.addCleanup(folder.cleanup)
        self.root = Path(folder.name)

    def test_uncovered_policy_is_not_diluted_by_factory(self):
        report = self.root / "domain.xml"
        report.write_text("<report>" + "".join(
            f'<class name="vox/domain/{name}"><counter type="BRANCH" covered="{n}" '
            'missed="1"/></class>' for name, n in [
                ("ActionSafety", 0), ("ConsentSession", 1), ("PlanExecution", 1),
                ("ActionSafety_Factory", 9000)]
        ) + "</report>")
        self.assertEqual(coverage(report)["safety"]["ActionSafety"], {"covered": 0, "missed": 1})
        report.write_text("<report/>")
        with self.assertRaisesRegex(ValueError, "ActionSafety"):
            coverage(report)

    def test_disconnect_overrides_even_a_complete_report(self):
        with self.assertRaisesRegex(ValueError, "Missing device"):
            device(self.root, True)
        report = self.root / "TEST-device.xml"
        report.write_text("<testsuite>" + "".join(
            f'<testcase classname="ru.vox.assistant.DeviceRegressionTest" name="{name}"/>'
            for name in DEVICE) + "</testsuite>")
        self.assertEqual(device(self.root, True), sorted(DEVICE))
        with self.assertRaisesRegex(ValueError, "completed=False"):
            device(self.root, False)
        report.write_text(report.read_text().replace('/>', '><skipped/></testcase>', 1))
        with self.assertRaisesRegex(ValueError, "unsuccessful"):
            device(self.root, True)


if __name__ == "__main__":
    unittest.main()
