#!/usr/bin/env python3
"""Every font family the theme can hand to a text style is preloaded by the web entry.

Why this guard exists: the wasm entry preloaded `FontFamily.Default` and the icon subset by hand. The
theme, meanwhile, draws everything in its own bundled family. A family that is registered in
`theme/Type.kt` and never preloaded is invisible until the day text appears in a fallback face for a
frame — the kind of defect nobody files a bug for, because it looks like a slow network.

The rule is mechanical on purpose: a `fun *_Family()` in the theme that returns a `FontFamily` must have
a `preload(` call naming it in the web entry. A new family therefore fails this check the moment it is
added, instead of failing quietly at first paint.

`--self-check` proves the matcher can fail: it runs the rule over two inline fixtures, one clean and one
missing a preload, and exits non-zero if they are not classified correctly.
"""

from __future__ import annotations

import re
import sys
from pathlib import Path

ROOT = Path(__file__).resolve().parent.parent
THEME_FILE = ROOT / "ui/src/commonMain/kotlin/com/m57/hermescontrol/theme/Type.kt"
ENTRY_GLOBS = ("ui/src/wasmJsMain/**/*.kt", "ui/src/jsMain/**/*.kt")

FAMILY_FUN = re.compile(r"^fun\s+(\w+Family)\s*\([^)]*\)\s*:", re.MULTILINE)
TYPOGRAPHY_DEFAULT = re.compile(r"fun\s+pylonTypography\s*\(\s*family:\s*FontFamily\s*=\s*(\w+Family)\s*\(")
MONO_FAMILY = re.compile(r"val\s+mono\s*=\s*(\w+Family)\s*\(")
PRELOAD_ARG = re.compile(r"preload\s*\(\s*(\w+)\s*\)")
FAMILY_ALIAS = re.compile(r"val\s+(\w+)\s*=\s*[\w.]*?(\w+Family)\s*\(")


def theme_families(theme_source: str) -> list[str]:
    """The `*Family()` functions the theme defines, in file order, deduplicated."""
    seen: list[str] = []
    for name in FAMILY_FUN.findall(theme_source):
        if name not in seen:
            seen.append(name)
    return seen


def first_paint_families(theme_source: str) -> list[str]:
    """
    The families the type scale reaches for before anyone chooses a font: the typography builder's
    default argument, and the machine font the code style uses.

    Families only reachable through the user's font preference are deliberately excluded: the app starts
    in the default family, so preloading an alternative nobody selected spends bytes on every launch to
    help the one launch that wants it.
    """
    names: list[str] = []
    for pattern in (TYPOGRAPHY_DEFAULT, MONO_FAMILY):
        match = pattern.search(theme_source)
        if match and match.group(1) not in names:
            names.append(match.group(1))
    return names


def preloaded_families(entry_source: str) -> set[str]:
    """
    Which families the entry preloads, following one level of aliasing.

    The entry cannot call the composable family builders inside a coroutine, so it builds them in
    composition and preloads the values: `val themeFamily = onestFamily()` … `preload(themeFamily)`. The
    alias is part of the contract, not an accident, so the matcher follows it.
    """
    aliases = dict(FAMILY_ALIAS.findall(entry_source))
    resolved: set[str] = set()
    for arg in PRELOAD_ARG.findall(entry_source):
        resolved.add(aliases.get(arg, arg))
    return resolved


def missing(families: list[str], preloaded: set[str]) -> list[str]:
    return [f for f in families if f not in preloaded]


def entry_source() -> str:
    chunks = []
    for pattern in ENTRY_GLOBS:
        for path in sorted(ROOT.glob(pattern)):
            chunks.append(path.read_text(encoding="utf-8"))
    return "\n".join(chunks)


def self_check() -> int:
    theme = """
fun onestFamily(): FontFamily = FontFamily(Font(Res.font.onest_variable))
fun monoFamily(): FontFamily = FontFamily(Font(Res.font.mono))
"""
    good_entry = (
        "val a = onestFamily()\nval b = monoFamily()\n"
        "runCatching { fontResolver.preload(a) }\nrunCatching { fontResolver.preload(b) }"
    )
    bad_entry = "val a = onestFamily()\nrunCatching { fontResolver.preload(a) }"

    families = theme_families(theme)
    ok = missing(families, preloaded_families(good_entry)) == []
    catches = missing(families, preloaded_families(bad_entry)) == ["monoFamily"]
    if not (ok and catches):
        print(f"self-check FAILED: clean={ok} catches_missing={catches}", file=sys.stderr)
        return 1
    print("ok: the matcher accepts a complete list and names the missing family")
    return 0


def main() -> int:
    if "--self-check" in sys.argv:
        return self_check()

    if not THEME_FILE.exists():
        print(f"missing theme file: {THEME_FILE}", file=sys.stderr)
        return 1

    theme_source = THEME_FILE.read_text(encoding="utf-8")
    families = first_paint_families(theme_source)
    if not families:
        # A guard that finds nothing to check must say so: an empty rule is not a pass, it is a rule
        # that has stopped matching the code it was written for.
        print(
            "FAIL: could not derive any first-paint family from theme/Type.kt — the rule has gone stale",
            file=sys.stderr,
        )
        return 1
    preloaded = preloaded_families(entry_source())
    absent = missing(families, preloaded)

    if absent:
        print("FAIL: first-paint font families with no preload in the web entry:", file=sys.stderr)
        for name in absent:
            print(f"  - {name}()", file=sys.stderr)
        print(
            "  add `runCatching { fontResolver.preload(<name>()) }` to the web entry's warm-up",
            file=sys.stderr,
        )
        return 1

    print(f"ok: {len(families)} first-paint families are preloaded by the web entry")
    return 0


if __name__ == "__main__":
    raise SystemExit(main())
