#!/usr/bin/env python3
"""Keep JUnit 4 out of the test suite, one file at a time.

The migration to Jupiter is only finished if it stays finished: a new test written with
`import org.junit.Test` would quietly re-enter the suite through the vintage engine, and the
count of JUnit 4 files would grow while everyone believes the migration is done.

The budget is a ratchet. `.junit4-budget.json` records how many test files may still import JUnit 4;
this fails when a run shows more than that, and also when it shows fewer, because a budget that
never shrinks is a budget nobody maintained.

    python3 scripts/check_junit_boundary.py
    python3 scripts/check_junit_boundary.py --self-test
    python3 scripts/check_junit_boundary.py --update   # lower the budget after a migration step
"""

from __future__ import annotations

import argparse
import json
import re
import sys
import tempfile
from pathlib import Path

BUDGET = Path(".junit4-budget.json")
ROOTS = ("app/src/test", "shared/src/commonTest", "ui/src/commonTest")
JUNIT4_IMPORT = re.compile(r"^import org\.junit\.(?!jupiter)(Test|Before|After|BeforeClass|AfterClass|Ignore|Assert)\b", re.M)


def count(root: Path) -> int:
    files = 0
    for base in ROOTS:
        d = root / base
        if not d.exists():
            continue
        for f in d.rglob("*.kt"):
            if JUNIT4_IMPORT.search(f.read_text()):
                files += 1
    return files


def main(argv: list[str]) -> int:
    ap = argparse.ArgumentParser()
    ap.add_argument("--root", type=Path, default=Path("."))
    ap.add_argument("--self-test", action="store_true")
    ap.add_argument("--update", action="store_true")
    a = ap.parse_args(argv)

    if a.self_test:
        with tempfile.TemporaryDirectory() as tmp:
            root = Path(tmp)
            (root / "app/src/test").mkdir(parents=True)
            (root / "app/src/test/Legacy.kt").write_text("import org.junit.Test\n")
            (root / "app/src/test/Modern.kt").write_text("import org.junit.jupiter.api.Test\n")
            checks = [
                (count(root) == 1, "counts only JUnit 4 imports"),
                (not JUNIT4_IMPORT.search("import org.junit.jupiter.api.Assertions.assertEquals"), "jupiter imports ignored"),
            ]
            for ok, label in checks:
                print(("PASS " if ok else "FAIL ") + label)
            return 0 if all(ok for ok, _ in checks) else 1

    actual = count(a.root)
    budget_file = a.root / BUDGET
    if a.update:
        budget_file.write_text(json.dumps({"junit4_files": actual}, indent=2) + "\n")
        print(f"budget lowered to {actual} JUnit 4 files")
        return 0
    if not budget_file.exists():
        print(f"FAIL no budget file at {BUDGET}; run --update once to record the current {actual}")
        return 1
    allowed = json.loads(budget_file.read_text())["junit4_files"]
    if actual > allowed:
        print(f"FAIL {actual} JUnit 4 test files, budget {allowed}: write the new test in Jupiter, or migrate the old one")
        return 1
    if actual < allowed:
        print(f"OK {actual} JUnit 4 test files, budget {allowed} — lower it: --update")
        return 0
    print(f"OK {actual} JUnit 4 test files, budget {allowed}")
    return 0


if __name__ == "__main__":
    sys.exit(main(sys.argv[1:]))
