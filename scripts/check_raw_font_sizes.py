#!/usr/bin/env python3
"""A font size lives in theme/Type.kt, never at a call site.

Material 3 names 15 type roles; the app needed machine text, a LaTeX base, a chat heading ladder
and emoji sizes on top. Written per call site they drifted into 9, 11, 15 and 24 sp. Sizes now come
from `LocalPylonType` (or `PylonSpans` where composition is unavailable). This check fails when a
literal `.sp` appears outside `theme/`. The budget is the current tail and may only shrink.
"""

from __future__ import annotations

import re
import sys
from pathlib import Path

# Current number of literal sizes outside theme/. Only ever decrease.
MAX_RAW_SIZES = 0

SP_LITERAL = re.compile(r"\d+(?:\.\d+)?\.sp\b")

# `*Main` matches commonMain/wasmJsMain but NOT app/src/main (lowercase) — list it explicitly.
SOURCE_GLOBS = ("ui/src/**/*.kt", "shared/src/**/*.kt", "app/src/main/**/*.kt")


def offenders(root: Path) -> list[str]:
    hits: list[str] = []
    seen: set[Path] = set()
    for pattern in SOURCE_GLOBS:
        for path in sorted(root.glob(pattern)):
            if path in seen or "build" in path.parts:
                continue
            seen.add(path)
            if "theme" in path.parts:
                continue
            for number, line in enumerate(path.read_text(encoding="utf-8").splitlines(), 1):
                if SP_LITERAL.search(line):
                    hits.append(f"{path.relative_to(root)}:{number}: {line.strip()}")
    return sorted(hits)


def main() -> int:
    root = Path(__file__).resolve().parent.parent
    hits = offenders(root)
    if len(hits) > MAX_RAW_SIZES:
        print(f"FAIL {len(hits)} literal sp values, budget is {MAX_RAW_SIZES}")
        print("  Read a role instead: LocalPylonType.current.code / codeDense / math / chatHeading(n) /")
        print("  emoji*, or MaterialTheme.typography.<role>; PylonSpans.inlineCode outside composition.")
        for hit in hits:
            print(f"  {hit}")
        return 1
    print(f"OK {len(hits)} literal sp values (budget {MAX_RAW_SIZES})")
    return 0


if __name__ == "__main__":
    sys.exit(main())
