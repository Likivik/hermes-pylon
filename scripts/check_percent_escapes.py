#!/usr/bin/env python3
"""A percent sign is built in Kotlin, never escaped inside a string resource.

`%%` is the `String.format` escape for a literal percent. Android honours it; Compose
Multiplatform's formatter does not, so a key written `%1$d%%` printed `85%` on Android and
`85%%` on web — one key, two truths, and only the browser showed the bug.

The fix is a rule, not a habit: resources take the finished label (`%1$s`) and
`formatPercent()` puts the sign on. This check fails if `%%` comes back, in any locale, in
either resource tree.

Budget is zero and must stay zero.
"""

from __future__ import annotations

import sys
from pathlib import Path

MAX_ESCAPED_PERCENTS = 0

RESOURCE_GLOBS = (
    "ui/src/commonMain/composeResources/values*/strings.xml",
    "ui/src/androidMain/res/values*/strings.xml",
    "*/src/*Main/composeResources/values*/strings.xml",
    "*/src/*Main/res/values*/strings.xml",
)


def offenders(root: Path) -> list[str]:
    seen: set[Path] = set()
    hits: list[str] = []
    for pattern in RESOURCE_GLOBS:
        for path in root.glob(pattern):
            if "build/" in path.parts or path in seen:
                continue
            seen.add(path)
            for number, line in enumerate(path.read_text(encoding="utf-8").splitlines(), 1):
                if "%%" in line:
                    hits.append(f"{path.relative_to(root)}:{number}: {line.strip()}")
    return sorted(hits)


def main() -> int:
    root = Path(__file__).resolve().parent.parent
    hits = offenders(root)
    if len(hits) > MAX_ESCAPED_PERCENTS:
        print(f"FAIL {len(hits)} escaped percent signs, budget is {MAX_ESCAPED_PERCENTS}")
        print("  Pass a formatted value instead: %1$s + formatPercent(value).")
        for hit in hits:
            print(f"  {hit}")
        return 1
    print(f"OK {len(hits)} escaped percent signs (budget {MAX_ESCAPED_PERCENTS})")
    return 0


if __name__ == "__main__":
    sys.exit(main())
