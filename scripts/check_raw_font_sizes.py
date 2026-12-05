#!/usr/bin/env python3
"""A font size — and the machine font family — lives in theme/Type.kt, never at a call site.

Material 3 names 15 type roles; the app needed machine text, a LaTeX base, a chat heading ladder
and emoji sizes on top. Written per call site they drifted into 9, 11, 15 and 24 sp. Sizes now come
from `LocalPylonType` (or `PylonSpans` where composition is unavailable). This check fails when a
literal `.sp` appears outside `theme/`. The budget is the current tail and may only shrink.
"""

from __future__ import annotations

import re
import sys
from pathlib import Path

# Current number outside theme/. Only ever decrease.
MAX_RAW_SIZES = 0
MAX_RAW_FAMILIES = 0

SP_LITERAL = re.compile(r"\d+(?:\.\d+)?\.sp\b")

# Tracking and line height are part of a role too. Only a numeric literal is flagged: a derived value
# (`lineHeight = style.lineHeight`) is the role talking.
LINE_METRIC_LITERAL = re.compile(r"(?:lineHeight|letterSpacing)\s*=\s*\d+(?:\.\d+)?\.sp\b")

# `*Main` matches commonMain/wasmJsMain but NOT app/src/main (lowercase) — list it explicitly.
SOURCE_GLOBS = ("ui/src/**/*.kt", "shared/src/**/*.kt", "app/src/main/**/*.kt")

# The platform mono is Droid Sans Mono on Android and the browser default on web, so a code block
# wraps differently on phone and browser. The app bundles one machine font; naming the platform
# family at a call site silently reintroduces the difference.
FAMILY_LITERAL = re.compile(r"FontFamily\.Monospace\b")

# `Bold` on a role that is already SemiBold is not emphasis, it is noise: 89 call sites re-bolded
# titles and labels, so nothing stood out. The scale carries the weight; an emphasised value takes
# one step up (SemiBold), never a jump to Bold.
BOLD_LITERAL = re.compile(r"FontWeight\.(Bold|ExtraBold|Black)\b")

# Production source sets only: a test may assert against the platform family to prove it is unused.
FAMILY_GLOBS = (
    "ui/src/commonMain/**/*.kt",
    "ui/src/androidMain/**/*.kt",
    "ui/src/jvmMain/**/*.kt",
    "ui/src/wasmJsMain/**/*.kt",
    "shared/src/commonMain/**/*.kt",
    "app/src/main/**/*.kt",
)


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
                if SP_LITERAL.search(line) or LINE_METRIC_LITERAL.search(line):
                    hits.append(f"{path.relative_to(root)}:{number}: {line.strip()}")
    return sorted(hits)


def family_offenders(root: Path) -> list[str]:
    hits: list[str] = []
    for pattern in FAMILY_GLOBS:
        for path in sorted(root.glob(pattern)):
            if "build" in path.parts or "theme" in path.parts:
                continue
            for number, line in enumerate(path.read_text(encoding="utf-8").splitlines(), 1):
                if FAMILY_LITERAL.search(line) or BOLD_LITERAL.search(line):
                    hits.append(f"{path.relative_to(root)}:{number}: {line.strip()}")
    return sorted(hits)


def main() -> int:
    root = Path(__file__).resolve().parent.parent
    hits = offenders(root)
    families = family_offenders(root)
    if len(families) > MAX_RAW_FAMILIES:
        print(f"FAIL {len(families)} literal family/weight, budget is {MAX_RAW_FAMILIES}")
        print("  Read the role instead: LocalPylonType.current.mono / code / codeDense / inlineCode.")
        print("  For emphasis one step up, use FontWeight.SemiBold; the role owns the base weight.")
        for hit in families:
            print(f"  {hit}")
        return 1
    if len(hits) > MAX_RAW_SIZES:
        print(f"FAIL {len(hits)} literal sp values, budget is {MAX_RAW_SIZES}")
        print("  Read a role instead: LocalPylonType.current.code / codeDense / math / chatHeading(n) /")
        print("  emoji*, or MaterialTheme.typography.<role>; PylonSpans.inlineCode outside composition.")
        for hit in hits:
            print(f"  {hit}")
        return 1
    print(f"OK {len(hits)} literal sp values (budget {MAX_RAW_SIZES})")
    print(f"OK {len(families)} literal family/weight (budget {MAX_RAW_FAMILIES})")
    return 0


if __name__ == "__main__":
    sys.exit(main())
