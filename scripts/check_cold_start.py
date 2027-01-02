#!/usr/bin/env python3
"""Evaluate one AndroidX cold-start report and at most one independent retry."""

import argparse
import json
import math
from pathlib import Path
from statistics import median

PROFILE = {
    "api": 35,
    "abi": "x86_64",
    "device": "pixel_6",
    "target": "google_apis",
    "runner": "ubuntu-24.04",
}
METRIC = "timeToInitialDisplayMs"
ITERATIONS = 10
CLASS = "ru.vox.macrobenchmark.StartupBenchmark"
METHOD = "coldStartup"
DEFAULT_BUDGET = Path("config/performance/cold-start.json")


def require(ok, message):
    if not ok:
        raise ValueError(message)


def unique_object(pairs):
    result = {}
    for key, value in pairs:
        require(key not in result, f"duplicate JSON key {key}")
        result[key] = value
    return result


def read(path):
    data = json.loads(path.read_text(encoding="utf-8"), object_pairs_hook=unique_object)
    require(isinstance(data, dict), f"{path}: expected a JSON object")
    return data


def positive(value):
    return type(value) in (int, float) and math.isfinite(value) and value > 0


def load_budget(path):
    budget = read(path)
    require(budget["profile"] == PROFILE, "unrecognized reference profile")
    limit, image = budget["medianBudgetMs"], budget["fingerprint"]
    if budget["mode"] == "calibration":
        require(limit is None and image is None, "calibration requires null budget and image")
    else:
        require(budget["mode"] == "enforce", "unknown budget mode")
        require(positive(limit), "expected a positive medianBudgetMs")
        require(isinstance(image, str) and image.strip(), "missing reviewed fingerprint")
    return budget


def report_file(path):
    if path.is_file():
        return path
    matches = list(path.rglob("*-benchmarkData.json"))
    require(len(matches) == 1, f"{path}: expected one benchmarkData report, found {len(matches)}")
    return matches[0]


def attempt(path, profile, budget, previous):
    result = {"source": str(path), "status": "inconclusive"}
    try:
        actual = read(profile)
        require(actual == PROFILE, f"incomparable profile: {actual}")
        report = report_file(path)
        result["report"] = str(report)
        if previous and "report" in previous:
            require(not report.samefile(previous["report"]), "retry reused first report")
        data = read(report)
        build = data["context"]["build"]
        require(build["version"]["sdk"] == PROFILE["api"], "incomparable SDK")
        image = build["fingerprint"]
        require(isinstance(image, str) and image.strip(), "missing build fingerprint")
        result["fingerprint"] = image
        if budget["fingerprint"]:
            require(image == budget["fingerprint"], "unreviewed build fingerprint")
        if previous and "fingerprint" in previous:
            require(image == previous["fingerprint"], "image changed between attempts")

        rows = data["benchmarks"]
        require(isinstance(rows, list) and len(rows) == 1, "expected exactly one benchmark")
        row = rows[0]
        require(row["className"] == CLASS and row["name"] == METHOD, "wrong benchmark")
        require(row["repeatIterations"] == ITERATIONS, "unexpected repeatIterations")
        runs = row["metrics"][METRIC]["runs"]
        require(isinstance(runs, list), "missing raw sample array")
        result["count"] = len(runs)
        require(len(runs) == ITERATIONS, f"expected {ITERATIONS} samples")
        require(all(positive(value) for value in runs), "invalid startup duration")
        value = median(runs)
        require(positive(value), "invalid median")
        result["medianMs"] = value
        limit = budget["medianBudgetMs"]
        if limit is None:
            result["status"] = "calibration"
        else:
            result["status"] = "pass" if value <= limit else "over-budget"
    except (OSError, ValueError, KeyError, TypeError, OverflowError) as error:
        result["error"] = str(error)
    return result


def evaluate(args):
    summary = {"reference": PROFILE, "metric": METRIC, "attempts": [], "decision": "blocked"}
    try:
        budget = load_budget(args.budget)
    except (OSError, ValueError, KeyError, TypeError, OverflowError) as error:
        summary["error"] = f"{args.budget}: invalid budget: {error}"
        return 1, summary
    summary["budget"] = budget
    first = attempt(args.run, args.profile, budget, None)
    summary["attempts"].append(first)
    last = first
    if args.retry:
        if first["status"] in ("pass", "calibration"):
            summary["error"] = "unexpected retry after successful attempt"
            return 1, summary
        last = attempt(args.retry, args.profile, budget, first)
        summary["attempts"].append(last)
    if last["status"] in ("pass", "calibration"):
        summary["decision"] = last["status"]
        return 0, summary
    if not args.retry:
        summary["decision"] = "retry"
        return 2, summary
    return 1, summary


def main():
    parser = argparse.ArgumentParser(description=__doc__)
    parser.add_argument("--run", type=Path, required=True)
    parser.add_argument("--retry", type=Path)
    parser.add_argument("--profile", type=Path, required=True)
    parser.add_argument("--budget", type=Path, default=DEFAULT_BUDGET)
    parser.add_argument("--output", type=Path, required=True)
    args = parser.parse_args()
    code, summary = evaluate(args)
    text = json.dumps(summary, indent=2, allow_nan=False)
    print(text)
    args.output.parent.mkdir(parents=True, exist_ok=True)
    args.output.write_text(text + "\n", encoding="utf-8")
    return code


if __name__ == "__main__":
    raise SystemExit(main())
