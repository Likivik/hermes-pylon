#!/usr/bin/env python3
"""Every family the theme defines reaches the web entry's warm-up, through the seam.

The entry itself cannot be unit tested: it is composition plus browser globals. Its decisions therefore live
in `theme/FontPreload.kt`, where tests pin the mapping and the ordering. This check covers the one thing a
test cannot see — a family added to the theme and wired nowhere.

The rule is about *reachability*, not about literal preload calls. The entry now hands families to
`warmBeforeReady` through a `FontWarmer`, so demanding a `preload(...)` string would fail the day the seam is
renamed for a good reason. What must never change silently is that a theme family is forgotten.

`--self-check` proves the matcher can fail, and the check fails when it can derive no family at all: an
empty rule is not a pass, it is a rule that has stopped matching the code it was written for.
"""

from __future__ import annotations

import re
import sys
from pathlib import Path

ROOT = Path(__file__).resolve().parent.parent
THEME_FILE = ROOT / "ui/src/commonMain/kotlin/com/m57/hermescontrol/theme/Type.kt"
ENTRY_GLOBS = ("ui/src/wasmJsMain/**/*.kt", "ui/src/jsMain/**/*.kt")
SEAM_CALL = "warmBeforeReady("

FAMILY_FUN = re.compile(r"^fun\s+(\w+Family)\s*\(", re.MULTILINE)


def theme_families(theme_source: str) -> list[str]:
    """Every `*Family()` the theme defines, in file order, deduplicated."""
    seen: list[str] = []
    for name in FAMILY_FUN.findall(theme_source):
        if name not in seen:
            seen.append(name)
    return seen


def unreachable(families: list[str], entry_source: str) -> list[str]:
    """Families the entry never mentions, so it can neither map nor warm them."""
    return [name for name in families if f"{name}(" not in entry_source]


def missing_seam(entry_source: str) -> bool:
    """The entry must warm through the seam; a direct call would bypass the tested ordering."""
    return SEAM_CALL not in entry_source


def entry_source() -> str:
    chunks = []
    for pattern in ENTRY_GLOBS:
        for path in sorted(ROOT.glob(pattern)):
            chunks.append(path.read_text(encoding="utf-8"))
    return "\n".join(chunks)


def self_check() -> int:
    theme = """
fun onestFamily(): FontFamily = FontFamily(Font(Res.font.onest))
fun monoFamily(): FontFamily = FontFamily(Font(Res.font.mono))
"""
    complete = "val a = onestFamily()\nval b = monoFamily()\nwarmBeforeReady(listOf(a, b), warmer) { }"
    partial = "val a = onestFamily()\nwarmBeforeReady(listOf(a), warmer) { }"
    seamless = "val a = onestFamily()\nval b = monoFamily()\npreload(a)"

    families = theme_families(theme)
    checks = {
        "complete entry accepted": unreachable(families, complete) == [] and not missing_seam(complete),
        "forgotten family named": unreachable(families, partial) == ["monoFamily"],
        "seam bypass named": missing_seam(seamless),
    }
    failed = [name for name, ok in checks.items() if not ok]
    if failed:
        print(f"self-check FAILED: {', '.join(failed)}", file=sys.stderr)
        return 1
    print("ok: the matcher accepts a complete entry, names a forgotten family, and notices a bypassed seam")
    return 0


def main() -> int:
    if "--self-check" in sys.argv:
        return self_check()

    if not THEME_FILE.exists():
        print(f"missing theme file: {THEME_FILE}", file=sys.stderr)
        return 1

    families = theme_families(THEME_FILE.read_text(encoding="utf-8"))
    if not families:
        print(
            "FAIL: could not derive any family from theme/Type.kt — the rule has gone stale",
            file=sys.stderr,
        )
        return 1

    entry = entry_source()
    forgotten = unreachable(families, entry)
    bypassed = missing_seam(entry)

    if forgotten:
        print("FAIL: theme families the web entry never warms:", file=sys.stderr)
        for name in forgotten:
            print(f"  - {name}()", file=sys.stderr)
    if bypassed:
        print(
            f"FAIL: the web entry does not call {SEAM_CALL} — warming must go through the tested seam",
            file=sys.stderr,
        )
    if forgotten or bypassed:
        return 1

    print(f"ok: {len(families)} theme families reach the warm-up through the seam")
    return 0


if __name__ == "__main__":
    raise SystemExit(main())
