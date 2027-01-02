"""Compare review baselines with the PR base and check Kover branch floors."""
import argparse
from collections import Counter
import json
from pathlib import Path
import subprocess
import xml.etree.ElementTree as ET

from regression_evidence import coverage

# Minimum covered / total branches measured in the stage 7 reference report.
FLOORS = {"ActionSafety": (12, 12), "ConsentSession": (6, 6), "PlanExecution": (20, 21)}
BASELINES = ("architecture-fitness/baselines", "config/detekt/baselines", "config/ktlint/baselines")


def entries(path, data):
    if path.endswith(".json"):
        rules = json.loads(data)
        if not isinstance(rules, list):
            raise ValueError(f"{path}: expected an array")
        return Counter(json.dumps(rule, sort_keys=True) for rule in rules)
    root = ET.fromstring(data)
    if root.tag == "SmellBaseline":
        return Counter((section.tag, item.text) for section in root for item in section.findall("ID"))
    if root.tag == "baseline":
        return Counter((file.attrib["name"], error.attrib["source"], error.attrib["line"],
                        error.attrib["column"]) for file in root.findall("file")
                       for error in file.findall("error"))
    raise ValueError(f"{path}: unknown baseline format")


def check_baselines(base):
    prior = subprocess.check_output(
        ["git", "ls-tree", "-r", "--name-only", base, "--", *BASELINES], text=True
    ).splitlines()
    for folder in BASELINES:
        for path in sorted(Path(folder).rglob("*")):
            if not path.is_file() or path.suffix not in {".xml", ".json"}:
                continue
            before = Counter()
            if str(path) in prior:
                before = entries(str(path), subprocess.check_output(["git", "show", f"{base}:{path}"]))
            added = entries(str(path), path.read_bytes()) - before
            if added:
                raise ValueError(f"{path}: unapproved baseline growth: {next(iter(added))}")


def check_report(report):
    results = coverage(report)
    for policy, (minimum, reference) in FLOORS.items():
        branch = results["transitions" if policy == "PlanExecution" else "safety"][policy]
        hit = branch["covered"]
        total = hit + branch["missed"]
        if hit * reference < minimum * total:
            raise ValueError(f"{report}: vox.domain.{policy} {hit}/{total} below "
                             f"{minimum}/{reference}. See domain-coverage artifact, html/index.html")


if __name__ == "__main__":
    parser = argparse.ArgumentParser()
    parser.add_argument("--base")
    parser.add_argument("--report", type=Path, required=True)
    args = parser.parse_args()
    try:
        if args.base:
            check_baselines(args.base)
        check_report(args.report)
    except (OSError, ValueError, ET.ParseError, KeyError) as error:
        raise SystemExit(f"Quality gate failed: {error}")
