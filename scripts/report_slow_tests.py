#!/usr/bin/env python3
"""Rank test classes by wall-clock, so "the suite is slow" becomes a list.

Gradle writes one JUnit XML per test class, and until now CI used them only on failure. That
meant the only slow-suite statement we could make was a total, which cannot tell a slow class
from a large one. This reads the XML every run produces and prints the classes that own the
minutes.

    python3 scripts/report_slow_tests.py build/test-results --top 15
    python3 scripts/report_slow_tests.py --self-test

Reporting only: it always exits 0. A timing number that can fail a build is a number people
learn to route around.
"""

from __future__ import annotations

import argparse
import sys
import tempfile
from pathlib import Path

# The input is Gradle's own JUnit output on the build machine, never a fetched document: no DTDs,
# no external entities, no user-controlled bytes. defusedxml is used when present anyway, because
# "trusted today" is not a property that survives a refactor.
try:  # pragma: no cover - depends on the environment
    from defusedxml import ElementTree as ET  # type: ignore[assignment]
except ImportError:  # pragma: no cover
    import xml.etree.ElementTree as ET  # noqa: S405

DEFAULT_ROOTS = ("app/build/test-results", "shared/build/test-results", "ui/build/test-results")


def collect(roots: list[Path]) -> list[tuple[float, int, str]]:
    """(seconds, test count, class name) for every suite XML found under the roots."""
    rows: list[tuple[float, int, str]] = []
    for root in roots:
        if not root.exists():
            continue
        for xml in root.rglob("*.xml"):
            try:
                node = ET.parse(xml).getroot()
            except ET.ParseError:
                continue
            if node.tag != "testsuite":
                continue
            try:
                seconds = float(node.get("time") or 0.0)
                count = int(node.get("tests") or 0)
            except ValueError:
                continue
            rows.append((seconds, count, node.get("name") or xml.stem))
    return rows


def render(rows: list[tuple[float, int, str]], top: int) -> str:
    if not rows:
        return "No JUnit XML found: nothing to rank."
    ordered = sorted(rows, reverse=True)
    total = sum(r[0] for r in ordered)
    count = sum(r[1] for r in ordered)
    lines = [
        f"{len(ordered)} classes, {count} tests, {total / 60:.1f} min of test time",
        "",
        f"{'seconds':>8}  {'tests':>6}  class",
    ]
    for seconds, tests, name in ordered[:top]:
        share = (seconds / total * 100) if total else 0.0
        lines.append(f"{seconds:8.1f}  {tests:6d}  {name}  ({share:.0f}%)")
    head = sum(r[0] for r in ordered[:top])
    if len(ordered) > top and total:
        lines.append("")
        lines.append(f"top {top} carry {head / total * 100:.0f}% of the time")
    return "\n".join(lines)


def self_test() -> int:
    """Prove the report ranks by duration and survives an unreadable file."""
    with tempfile.TemporaryDirectory() as tmp:
        root = Path(tmp)
        (root / "a.xml").write_text('<testsuite name="Slow" tests="3" time="120.0"/>')
        (root / "b.xml").write_text('<testsuite name="Quick" tests="40" time="2.5"/>')
        (root / "broken.xml").write_text("<testsuite name=")
        out = render(collect([root]), top=5)
        checks = [
            ("Slow" in out and "Quick" in out, "both classes listed"),
            (out.index("Slow") < out.index("Quick"), "slow class first"),
            ("2 classes" in out, "broken file skipped"),
            ("1.0 min" in out or "2.0 min" in out, "total minutes printed"),
        ]
        for ok, label in checks:
            print(("PASS " if ok else "FAIL ") + label)
        return 0 if all(ok for ok, _ in checks) else 1


def main(argv: list[str]) -> int:
    parser = argparse.ArgumentParser(description=__doc__)
    parser.add_argument("roots", nargs="*", type=Path, default=[Path(r) for r in DEFAULT_ROOTS])
    parser.add_argument("--top", type=int, default=15)
    parser.add_argument("--self-test", action="store_true")
    args = parser.parse_args(argv)
    if args.self_test:
        return self_test()
    print(render(collect(args.roots or [Path(r) for r in DEFAULT_ROOTS]), args.top))
    return 0


if __name__ == "__main__":
    sys.exit(main(sys.argv[1:]))
