#!/usr/bin/env python3
"""A corner radius comes from theme/Shapes.kt, never from a number typed at a call site.

Materials 3 names five radii; the tree also grew 2, 6, 10, 20 and 26 dp by hand, so two cards
meant to match did not. `Radius` and `HermesShapes` are the only owners of a radius now, and a
literal next to `RoundedCornerShape` is a number nobody owns.

The tail is committed in `scripts/shape_tokens_baseline.json`. It may shrink; it may not grow.
`theme/` is exempt — that is where the tokens are declared.

Usage:
    python3 scripts/check_shape_tokens.py            # check (exit 1 on regression)
    python3 scripts/check_shape_tokens.py --update   # rewrite the baseline from the current tree
    python3 scripts/check_shape_tokens.py --verbose  # list every flagged call site
"""

from __future__ import annotations

import json
import re
import sys
from pathlib import Path

REPO = Path(__file__).resolve().parent.parent
BASELINE = REPO / "scripts" / "shape_tokens_baseline.json"

SOURCE_GLOBS = ("ui/src/**/*.kt", "shared/src/**/*.kt", "app/src/main/**/*.kt")

CALL = re.compile(r"RoundedCornerShape\s*\(")
# A dp literal, a positional percent (`RoundedCornerShape(50)`), or a named percent.
LITERAL = re.compile(r"\d+(?:\.\d+)?\.dp\b|percent\s*=\s*\d|\bRoundedCornerShape\(\s*\d+\s*\)")


def _args(source: str, open_index: int) -> str:
    """The text inside the parentheses that open at `open_index`."""
    depth = 0
    for i in range(open_index, len(source)):
        if source[i] == "(":
            depth += 1
        elif source[i] == ")":
            depth -= 1
            if depth == 0:
                return source[open_index + 1 : i]
    return ""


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
            source = path.read_text(encoding="utf-8")
            for match in CALL.finditer(source):
                args = _args(source, match.end() - 1)
                call = match.group(0) + args + ")"
                if not LITERAL.search(call):
                    continue
                line = source.count("\n", 0, match.start()) + 1
                hits.append(f"{path.relative_to(root)}:{line}")
    return sorted(hits)


def main() -> int:
    root = REPO
    hits = offenders(root)
    count = len(hits)
    if "--update" in sys.argv:
        BASELINE.write_text(json.dumps({"literal_radii": count}, indent=2) + "\n", encoding="utf-8")
        print(f"baseline written: {count} literal radii")
        return 0
    baseline = json.loads(BASELINE.read_text(encoding="utf-8"))["literal_radii"]
    if "--verbose" in sys.argv:
        for hit in hits:
            print(hit)
    if count > baseline:
        print(f"FAIL  corner radii are drifting — {count} literal call sites, baseline {baseline}")
        for hit in hits:
            print(f"  {hit}")
        print("Use theme/Shapes.kt (`Radius.*`). The baseline may only shrink.")
        return 1
    if count < baseline:
        print(f"FAIL  baseline is stale — {count} literal radii, baseline {baseline}")
        print("Run: python3 scripts/check_shape_tokens.py --update")
        return 1
    print(f"OK    {count} literal radii (baseline {baseline}), all in token-free code")
    return 0


if __name__ == "__main__":
    raise SystemExit(main())
