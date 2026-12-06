#!/usr/bin/env python3
"""Every enum field of ServerStoreState must decode leniently.

A stored enum is decoded by name. If a name arrives that this build does not know — an older client
reading a newer store — kotlinx throws, `ServerStoreSerializer` catches it and returns
`defaultValue`, and the user loses the base URL, the profiles and the pinned models over one field.
The fix is always the same annotation, so the rule is enforced rather than remembered.

Usage: python3 scripts/check_stored_enums.py [--repo-root PATH]
Exit 0 clean, 1 violations.
"""

from __future__ import annotations

import argparse
import re
import sys
from pathlib import Path

STATE = "shared/src/commonMain/kotlin/com/m57/hermescontrol/data/config/ServerStoreState.kt"
SHARED = "shared/src/commonMain/kotlin/com/m57/hermescontrol"

FIELD = re.compile(r"^\s*val\s+(\w+)\s*:\s*(\w+)")
ENUM = re.compile(r"^\s*(?:@\w+\s*)*enum class\s+(\w+)")


def _enum_names(root: Path) -> set[str]:
    names: set[str] = set()
    for path in (root / SHARED).rglob("*.kt"):
        for line in path.read_text(encoding="utf-8").splitlines():
            match = ENUM.match(line)
            if match:
                names.add(match.group(1))
    return names


def check(root: Path) -> list[str]:
    enums = _enum_names(root)
    violations: list[str] = []
    annotated = False
    for line in (root / STATE).read_text(encoding="utf-8").splitlines():
        if line.strip().startswith("@Serializable(with ="):
            annotated = True
            continue
        match = FIELD.match(line)
        if match:
            name, type_name = match.group(1), match.group(2)
            if type_name in enums and not annotated:
                violations.append(f"{STATE}:{name}")
            annotated = False
        elif line.strip():
            annotated = False
    return violations


def main() -> int:
    parser = argparse.ArgumentParser()
    parser.add_argument("--repo-root", default=Path(__file__).resolve().parent.parent)
    args = parser.parse_args()

    violations = check(Path(args.repo_root))
    for violation in violations:
        print(
            f"FAIL {violation}: raw enum in the store — annotate it with "
            f"@Serializable(with = <CoercingEnumSerializer>) or an unknown value will reset the store"
        )
    if violations:
        return 1
    print("OK every stored enum decodes leniently")
    return 0


if __name__ == "__main__":
    sys.exit(main())
