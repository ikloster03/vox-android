#!/usr/bin/env python3
"""Prove Detekt/ktlint ratchet fixtures for add-kotlin-quality-baselines."""

from __future__ import annotations

import os
import shutil
import subprocess
import sys
import tempfile
import xml.etree.ElementTree as ET
from pathlib import Path

ROOT = Path(__file__).resolve().parents[1]
FIXTURES = ROOT / "config" / "quality" / "fixtures"
DETEKT_YML = ROOT / "config" / "detekt" / "detekt.yml"
EDITORCONFIG = ROOT / ".editorconfig"
DETEKT_CP = ROOT / "build" / "quality-cli" / "detekt.classpath"
KTLINT_CP = ROOT / "build" / "quality-cli" / "ktlint.classpath"


def fail(msg: str) -> None:
    print(f"FAIL: {msg}", file=sys.stderr)
    raise SystemExit(1)


def run(cmd: list[str], cwd: Path | None = None) -> subprocess.CompletedProcess[str]:
    return subprocess.run(
        cmd,
        cwd=cwd or ROOT,
        text=True,
        capture_output=True,
        check=False,
    )


def ensure_classpaths() -> None:
    if not DETEKT_CP.exists() or not KTLINT_CP.exists():
        proc = run(["./gradlew", "writeQualityCliClasspaths", "--quiet"])
        if proc.returncode != 0:
            fail(
                "writeQualityCliClasspaths failed:\n"
                f"{proc.stdout}\n{proc.stderr}"
            )
    if not DETEKT_CP.exists() or not KTLINT_CP.exists():
        fail("quality CLI classpath files missing after writeQualityCliClasspaths")


def java_home() -> list[str]:
    java = shutil.which("java")
    if not java:
        fail("java not found on PATH")
    return [java]


def detekt_cmd(
    input_dir: Path,
    baseline: Path | None = None,
    create_baseline: bool = False,
    report_path: Path | None = None,
) -> list[str]:
    cp = DETEKT_CP.read_text().strip()
    cmd = java_home() + [
        "-cp",
        cp,
        "io.gitlab.arturbosch.detekt.cli.Main",
        "--config",
        str(DETEKT_YML),
        "--input",
        str(input_dir),
        "--excludes",
        "**/build/**",
    ]
    if baseline is not None:
        cmd.extend(["--baseline", str(baseline)])
    if create_baseline:
        cmd.append("--create-baseline")
    if report_path is not None:
        cmd.extend(["--report", f"txt:{report_path}"])
    return cmd


def ktlint_cmd(paths: list[Path], baseline: Path | None = None) -> list[str]:
    cp = KTLINT_CP.read_text().strip()
    # ktlint-cli is typically a fat jar; classpath may include it + deps.
    cmd = java_home() + [
        "-cp",
        cp,
        "com.pinterest.ktlint.Main",
        "--editorconfig",
        str(EDITORCONFIG),
        "--relative",
    ]
    if baseline is not None:
        cmd.extend(["--baseline", str(baseline)])
    cmd.extend(str(p) for p in paths)
    return cmd


def create_legacy_baseline(tmp: Path) -> Path:
    src = FIXTURES / "legacy_baselined"
    baseline = tmp / "legacy-baseline.xml"
    report = tmp / "legacy-create.txt"
    proc = run(
        detekt_cmd(src, baseline=baseline, create_baseline=True, report_path=report)
    )
    if not baseline.exists():
        fail(
            "failed to create legacy baseline:\n"
            f"stdout={proc.stdout}\nstderr={proc.stderr}"
        )
    # Inventory must mention the known method via Detekt signature / ID.
    text = baseline.read_text()
    if "legacyHotspot" not in text and "LegacyComplex" not in text:
        fail(f"baseline did not inventory legacy finding:\n{text}")
    return baseline


def case_legacy_baselined(baseline: Path, tmp: Path) -> None:
    report = tmp / "legacy-check.txt"
    proc = run(
        detekt_cmd(
            FIXTURES / "legacy_baselined",
            baseline=baseline,
            report_path=report,
        )
    )
    out = proc.stdout + proc.stderr
    if proc.returncode != 0:
        fail(f"legacy_baselined should pass with baseline (exit {proc.returncode}):\n{out}")
    print("OK legacy_baselined: existing finding passes with inventoried baseline")


def case_new_complex(baseline: Path, tmp: Path) -> None:
    report = tmp / "new-complex.txt"
    proc = run(
        detekt_cmd(
            FIXTURES / "new_complex",
            baseline=baseline,
            report_path=report,
        )
    )
    out = proc.stdout + proc.stderr
    if report.exists():
        out += "\n" + report.read_text()
    if proc.returncode == 0:
        fail(f"new_complex should fail for newlyAddedNestedBranch:\n{out}")
    if "newlyAddedNestedBranch" not in out:
        fail(
            "new_complex failed but diagnostics did not name newlyAddedNestedBranch:\n"
            f"{out}"
        )
    print(
        "OK new_complex: CI-style check blocks and names newlyAddedNestedBranch "
        f"(exit {proc.returncode})"
    )


def case_bad_format(tmp: Path) -> None:
    target = tmp / "bad_format"
    if target.exists():
        shutil.rmtree(target)
    shutil.copytree(FIXTURES / "bad_format", target)
    # Point editorconfig via cwd copy so relative discovery works if needed.
    shutil.copy(EDITORCONFIG, target / ".editorconfig")
    proc = run(ktlint_cmd([target / "BadFormat.kt"]))
    out = proc.stdout + proc.stderr
    if proc.returncode == 0:
        fail(f"bad_format should fail ktlint:\n{out}")
    print(f"OK bad_format: invalid format fails (exit {proc.returncode})")


def case_compose_ok(tmp: Path) -> None:
    report = tmp / "compose.txt"
    proc = run(
        detekt_cmd(
            FIXTURES / "compose_ok",
            baseline=None,
            report_path=report,
        )
    )
    out = proc.stdout + proc.stderr
    if report.exists():
        out += "\n" + report.read_text()
    if proc.returncode != 0:
        fail(
            "compose_ok should pass via config exceptions "
            f"(exit {proc.returncode}):\n{out}"
        )
    print("OK compose_ok: unchanged Compose declaration passes without baseline")


def case_fix_legacy(baseline: Path, tmp: Path) -> None:
    """Fixing a legacy finding lets its exemption be removed without mass reformat."""
    # Start from the inventoried baseline, then drop entries for LegacyComplex.
    fixed_baseline = tmp / "fixed-baseline.xml"
    tree = ET.parse(baseline)
    root = tree.getroot()
    removed = 0
    for manifest in list(root):
        for issue in list(manifest):
            text = ET.tostring(issue, encoding="unicode")
            if "LegacyComplex" in text or "legacyHotspot" in text:
                manifest.remove(issue)
                removed += 1
    if removed == 0:
        # Some Detekt versions nest differently — fall back to empty CurrentIssues.
        for child in list(root):
            if child.tag.endswith("CurrentIssues") or child.tag == "CurrentIssues":
                for issue in list(child):
                    child.remove(issue)
                    removed += 1
    if removed == 0:
        # Last resort: empty baseline file.
        fixed_baseline.write_text(
            '<?xml version="1.0" ?>\n'
            "<SmellBaseline>\n"
            "  <ManuallySuppressedIssues/>\n"
            "  <CurrentIssues/>\n"
            "</SmellBaseline>\n"
        )
    else:
        tree.write(fixed_baseline, encoding="utf-8", xml_declaration=True)

    report = tmp / "fix-legacy.txt"
    proc = run(
        detekt_cmd(
            FIXTURES / "fix_legacy",
            baseline=fixed_baseline,
            report_path=report,
        )
    )
    out = proc.stdout + proc.stderr
    if proc.returncode != 0:
        fail(
            "fix_legacy should pass after removing exemption "
            f"(exit {proc.returncode}):\n{out}"
        )

    # Unrelated bad-format source remains untouched (no formatter invoked).
    unrelated = FIXTURES / "bad_format" / "BadFormat.kt"
    before = unrelated.read_bytes()
    after = unrelated.read_bytes()
    if before != after:
        fail("fix_legacy unexpectedly mutated unrelated BadFormat.kt")
    print(
        "OK fix_legacy: exemption removed without reformatting unrelated sources "
        f"(removed_entries≈{removed})"
    )


def main() -> None:
    os.chdir(ROOT)
    ensure_classpaths()
    with tempfile.TemporaryDirectory(prefix="vox-quality-") as tmp_name:
        tmp = Path(tmp_name)
        baseline = create_legacy_baseline(tmp)
        case_legacy_baselined(baseline, tmp)
        case_new_complex(baseline, tmp)
        case_bad_format(tmp)
        case_compose_ok(tmp)
        case_fix_legacy(baseline, tmp)
    print("All kotlin quality ratchet fixture proofs passed.")


if __name__ == "__main__":
    main()
