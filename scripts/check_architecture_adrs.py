#!/usr/bin/env python3
"""Validate ADR front-matter, status values, supersession links, and relative links."""

from __future__ import annotations

import re
import sys
from pathlib import Path

ALLOWED_STATUS = {"Proposed", "Accepted", "Superseded", "Deprecated"}
REQUIRED_FIELDS = ("id", "title", "status", "date")
LINK_RE = re.compile(r"\[[^\]]*\]\(([^)]+)\)")
FRONT_MATTER_RE = re.compile(r"\A---\r?\n(.*?)\r?\n---\r?\n", re.DOTALL)


def is_skipped(path: Path, root: Path) -> bool:
    try:
        rel = path.relative_to(root)
    except ValueError:
        return False
    parts = rel.parts
    # Default tree: ignore deliberate failing fixtures.
    if "fixtures" in parts and "invalid" in parts:
        return True
    return False


def parse_front_matter(text: str) -> dict[str, str] | None:
    match = FRONT_MATTER_RE.match(text)
    if not match:
        return None
    block = match.group(1)
    data: dict[str, str] = {}
    for raw_line in block.splitlines():
        # Only top-level YAML keys (no indent). Nested fitness_checks entries are ignored.
        if not raw_line or raw_line[0] in (" ", "\t", "#", "-"):
            continue
        if ":" not in raw_line:
            continue
        key, value = raw_line.split(":", 1)
        key = key.strip()
        value = value.strip().strip('"').strip("'")
        if key not in data:
            data[key] = value
    return data


def collect_adrs(root: Path) -> list[Path]:
    files = sorted(root.rglob("adr-*.md"))
    if root.name == "invalid" or (root.parts and root.parts[-1] == "invalid"):
        return files
    return [p for p in files if not is_skipped(p, root)]


def resolve_id_index(adrs: list[Path]) -> dict[str, Path]:
    index: dict[str, Path] = {}
    for path in adrs:
        text = path.read_text(encoding="utf-8")
        fm = parse_front_matter(text) or {}
        adr_id = fm.get("id")
        if adr_id:
            index[adr_id] = path
    return index


def check_relative_links(path: Path, text: str, errors: list[str]) -> None:
    for match in LINK_RE.finditer(text):
        target = match.group(1).strip()
        if not target or target.startswith("#"):
            continue
        if re.match(r"^[a-z]+://", target, re.I):
            continue
        if target.startswith("mailto:"):
            continue
        # Strip anchors
        file_part = target.split("#", 1)[0]
        if not file_part:
            continue
        resolved = (path.parent / file_part).resolve()
        if not resolved.exists():
            errors.append(f"{path}: broken relative link: {target}")


def validate_file(path: Path, id_index: dict[str, Path], errors: list[str]) -> None:
    text = path.read_text(encoding="utf-8")
    fm = parse_front_matter(text)
    if fm is None:
        errors.append(f"{path}: missing YAML front-matter")
        return

    for field in REQUIRED_FIELDS:
        value = fm.get(field)
        if value is None or value in ("", "null"):
            errors.append(f"{path}: missing required front-matter field: {field}")

    status = fm.get("status")
    if status and status not in ("", "null") and status not in ALLOWED_STATUS:
        errors.append(
            f"{path}: invalid status '{status}' "
            f"(allowed: {', '.join(sorted(ALLOWED_STATUS))})"
        )

    if status == "Superseded":
        replacement = fm.get("superseded_by")
        if not replacement or replacement == "null":
            errors.append(f"{path}: Superseded ADR requires superseded_by")
        elif replacement not in id_index:
            errors.append(f"{path}: superseded_by '{replacement}' does not resolve")

    supersedes = fm.get("supersedes")
    if supersedes and supersedes != "null" and supersedes not in id_index:
        # Allow forward reference only within the scanned set.
        errors.append(f"{path}: supersedes '{supersedes}' does not resolve")

    check_relative_links(path, text, errors)


def main(argv: list[str]) -> int:
    if len(argv) != 2:
        print("usage: check_architecture_adrs.py <directory>", file=sys.stderr)
        return 2
    root = Path(argv[1]).resolve()
    if not root.is_dir():
        print(f"error: not a directory: {root}", file=sys.stderr)
        return 2

    adrs = collect_adrs(root)
    if not adrs:
        print(f"error: no adr-*.md files under {root}", file=sys.stderr)
        return 1

    errors: list[str] = []
    id_index = resolve_id_index(adrs)
    for path in adrs:
        validate_file(path, id_index, errors)

    if errors:
        print("Architecture ADR review failed:")
        for err in errors:
            print(f"  - {err}")
        return 1

    print(f"Architecture ADR review OK ({len(adrs)} file(s) under {root})")
    return 0


if __name__ == "__main__":
    sys.exit(main(sys.argv))
