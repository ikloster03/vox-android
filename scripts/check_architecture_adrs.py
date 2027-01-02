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


def parse_front_matter(path: Path, text: str, errors: list[str]) -> dict[str, str] | None:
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
        if key in data:
            errors.append(f"{path}: duplicate field: {key}")
        data[key] = value
    return data


def check_history(records: dict[str, dict[str, str]], errors: list[str]) -> None:
    replacements = {}
    for key, fields in records.items():
        replaced = fields.get("status") == "Superseded"
        for link, inverse in (("superseded_by", "supersedes"), ("supersedes", "superseded_by")):
            target = fields.get(link)
            if not target or target == "null":
                if replaced and link == "superseded_by":
                    errors.append(f"{key}: Superseded ADR requires superseded_by")
                continue
            if link == "superseded_by":
                replacements[key] = target
                if not replaced:
                    errors.append(f"{key}: superseded_by requires Superseded status")
            if target not in records:
                errors.append(f"{key}: {link} '{target}' does not resolve")
            elif records[target].get(inverse) != key:
                errors.append(f"{key}: expected reciprocal {inverse} on {target}")

    # A reciprocal chain can still loop back on itself.
    visited = set()
    for current in replacements:
        chain = set()
        while current in replacements and current not in visited:
            if current in chain:
                errors.append(f"{current}: supersession cycle")
                break
            chain.add(current)
            current = replacements[current]
        visited.update(chain)


def check_relative_links(path: Path, text: str, errors: list[str]) -> set[Path]:
    links = set()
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
        links.add(resolved)
        if not resolved.exists():
            errors.append(f"{path}: broken relative link: {target}")

    return links


def validate_fields(path: Path, fm: dict[str, str], errors: list[str]) -> None:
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


def main(argv: list[str]) -> int:
    if len(argv) != 2:
        print("usage: check_architecture_adrs.py <directory>", file=sys.stderr)
        return 2
    root = Path(argv[1]).resolve()
    if not root.is_dir():
        print(f"error: not a directory: {root}", file=sys.stderr)
        return 2

    errors: list[str] = []
    records: dict[str, dict[str, str]] = {}
    index = root / "README.md"
    indexed = set()
    adrs = []
    for path in sorted(root.rglob("*.md")):
        # Running directly against fixtures/invalid still validates every fixture.
        if (root / "fixtures" / "invalid") in path.parents:
            continue
        text = path.read_text(encoding="utf-8")
        links = check_relative_links(path, text, errors)
        if path == index:
            indexed = links
        if not path.match("adr-*.md"):
            continue
        adrs.append(path)
        fields = parse_front_matter(path, text, errors)
        if fields is None:
            errors.append(f"{path}: missing YAML front-matter")
            continue
        validate_fields(path, fields, errors)
        key = fields.get("id")
        if key in records:
            errors.append(f"{path}: duplicate id: {key}")
        elif key:
            records[key] = fields

    if not adrs:
        errors.append(f"no adr-*.md files under {root}")
    for path in adrs:
        if path.resolve() not in indexed:
            errors.append(f"{path}: not linked from README.md")
    check_history(records, errors)

    if errors:
        print("Architecture ADR review failed:")
        for err in errors:
            print(f"  - {err}")
        return 1

    print(f"Architecture ADR review OK ({len(adrs)} file(s) under {root})")
    return 0


if __name__ == "__main__":
    sys.exit(main(sys.argv))
