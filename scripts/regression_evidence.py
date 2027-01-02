"""Summarize domain branch coverage and validate instrumented test evidence."""
import argparse
import json
from pathlib import Path
import xml.etree.ElementTree as ET

SCOPES = {
    "safety": ("ActionSafety", "ConsentSession"),
    "transitions": ("PlanExecution",),
}
DEVICE = {"cleanInstall", "databaseReopen", "activityRecreation", "serviceTeardown"}


def coverage(report):
    root = ET.parse(report).getroot()
    classes = {node.attrib["name"].replace(".", "/"): node for node in root.iter("class")}
    result = {}
    for scope, policies in SCOPES.items():
        result[scope] = {}
        for policy in policies:
            name = "vox/domain/" + policy
            node = classes.get(name)
            if node is None:
                raise ValueError(f"{report}: missing policy {name}")
            counter = node.find("counter[@type='BRANCH']")
            if counter is None:
                raise ValueError(f"{report}: missing BRANCH for {name}")
            hit, missed = (int(counter.attrib[key]) for key in ("covered", "missed"))
            if min(hit, missed) < 0 or hit + missed == 0:
                raise ValueError(f"{report}: invalid BRANCH for {name}")
            result[scope][policy] = {"covered": hit, "missed": missed}
            print(f"{scope} {name}: {hit}/{hit+missed} branches, {missed} missed")
            for method in node.findall("method"):
                branch = method.find("counter[@type='BRANCH']")
                if branch is not None and int(branch.attrib["missed"]):
                    print(f"  {policy}.{method.get('name')}: "
                          f"{branch.get('missed')} missed")
    for source in root.iter("sourcefile"):
        for line in source.findall("line"):
            if int(line.get("mb", 0)):
                print(f"{source.get('name')}:{line.get('nr')}: {line.get('mb')} missed branches")
    return result


def device(directory, completed):
    found = set()
    for path in directory.rglob("TEST-*.xml"):
        suite = ET.parse(path).getroot()
        for test in suite.iter("testcase"):
            if test.get("classname") != "ru.vox.assistant.DeviceRegressionTest":
                continue
            if any(test.find(tag) is not None for tag in ("error", "failure", "skipped")):
                raise ValueError(f"{path}: unsuccessful {test.get('name')}")
            found.add(test.attrib["name"])
    if not completed or DEVICE - found:
        raise ValueError(f"Missing device evidence: completed={completed}, "
                         f"missing={sorted(DEVICE-found)}")
    return sorted(found)


def main():
    parser = argparse.ArgumentParser()
    parser.add_argument("kind", choices=("coverage", "device"))
    parser.add_argument("source", type=Path)
    parser.add_argument("output", type=Path)
    parser.add_argument("--outcome")
    args = parser.parse_args()
    args.output.parent.mkdir(exist_ok=True, parents=True)
    try:
        if args.kind == "coverage":
            data = coverage(args.source)
        else:
            data = device(args.source, args.outcome == "success")
    except (OSError, ValueError, KeyError, ET.ParseError) as error:
        args.output.write_text(json.dumps({"status": "incomplete", "reason": str(error)}))
        raise SystemExit(f"{args.kind} evidence incomplete: {error}")
    args.output.write_text(json.dumps({"status": "complete", "results": data}, indent=2))


if __name__ == "__main__":
    main()
