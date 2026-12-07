#!/usr/bin/env python3
"""Fail when an icon's size is expressed where it cannot reach the glyph.

`HermesSymbol` and `MaterialSymbol` draw the symbol as a `Text` whose point size is the `size`
argument. The layout box comes from the caller's `modifier`, and a smaller box does not scale the
glyph — it clips it. `HermesSymbol(icon = …, modifier = Modifier.size(16.dp))` therefore asked for a
16 dp icon and got a 24 dp glyph magnified and cut at the edge: measured at 14–20 dp, half the icon's
pixels were the wrong picture.

So the rule is mechanical: an icon call may size itself **only** through `size = …`; its modifier is
for placement (padding, `testTag`, clickable parents). This check is the wrapper's guarantee in
executable form — the wrapper pins the box to `size`, and this keeps the next call site from
reintroducing the old shape.

    python3 scripts/check_icon_sizes.py             # exit 0/1
    python3 scripts/check_icon_sizes.py --self-test  # prove the check can fail
"""

from __future__ import annotations

import argparse
import re
import sys
import tempfile
from pathlib import Path

ROOTS = (Path("ui/src"), Path("app/src"), Path("shared/src"))
# Test sources are not UI: they write deliberate bad shapes to prove the wrapper refuses them.
SKIP = ("jvmTest", "commonTest", "androidTest", "/build/")
NAMES = ("HermesSymbol", "MaterialSymbol")
# Anything that fixes the layout size before the glyph gets a say.
LAYOUT_SIZE = re.compile(r"\.(size|width|height|sizeIn|fillMaxSize)\(")


def split_args(text: str) -> list[str]:
    """Split a Kotlin argument list on top-level commas only."""
    out: list[str] = []
    depth = 0
    current = ""
    for char in text:
        if char in "([{":
            depth += 1
        elif char in ")]}":
            depth -= 1
        if char == "," and depth == 0:
            out.append(current)
            current = ""
        else:
            current += char
    if current.strip():
        out.append(current)
    return [part.strip() for part in out if part.strip()]


def call_args(source: str, open_paren: int) -> str:
    """The text between the call's parentheses, matched by depth."""
    depth = 1
    index = open_paren + 1
    while index < len(source) and depth:
        if source[index] == "(":
            depth += 1
        elif source[index] == ")":
            depth -= 1
        index += 1
    return source[open_paren + 1 : index - 1]


def modifier_of(args: str) -> str:
    for part in split_args(args):
        if re.match(r"^modifier\s*=", part):
            return part.split("=", 1)[1]
    return ""


def findings(sources: dict[str, str]) -> list[tuple[str, int, str, str]]:
    """`(path, line, call, modifier)` for every icon whose modifier fixes a layout size."""
    found: list[tuple[str, int, str, str]] = []
    for path, source in sorted(sources.items()):
        for name in NAMES:
            for match in re.finditer(r"(?<![.\w])" + name + r"\s*\(", source):
                args = call_args(source, match.end() - 1)
                modifier = modifier_of(args)
                if modifier and LAYOUT_SIZE.search(modifier):
                    line = source[: match.start()].count("\n") + 1
                    found.append((path, line, name, " ".join(modifier.split())))
    return found


def sources() -> dict[str, str]:
    out: dict[str, str] = {}
    for root in ROOTS:
        if not root.is_dir():
            continue
        for path in sorted(root.rglob("*.kt")):
            if any(part in str(path) for part in SKIP):
                continue
            out[str(path)] = path.read_text(encoding="utf-8", errors="replace")
    return out


def self_test() -> int:
    bad = (
        "HermesSymbol(\n"
        "    icon = HermesIcon.Add,\n"
        "    contentDescription = null,\n"
        "    modifier = Modifier.size(16.dp),\n"
        ")\n"
    )
    good = (
        "HermesSymbol(\n"
        "    icon = HermesIcon.Add,\n"
        "    contentDescription = null,\n"
        "    modifier = Modifier.padding(end = 4.dp),\n"
        "    size = 16.dp,\n"
        ")\n"
    )
    flagged = findings({"Bad.kt": bad, "Good.kt": good})
    if len(flagged) != 1 or flagged[0][0] != "Bad.kt":
        print(f"SELF-TEST FAILED: expected exactly Bad.kt, got {flagged}", file=sys.stderr)
        return 1
    with tempfile.TemporaryDirectory() as tmp:
        root = Path(tmp) / "ui/src"
        root.mkdir(parents=True)
        (root / "Sized.kt").write_text(bad, encoding="utf-8")
        (root / "Placed.kt").write_text(good, encoding="utf-8")
        on_disk = findings({str(p): p.read_text(encoding="utf-8") for p in root.glob("*.kt")})
        if len(on_disk) != 1:
            print(f"SELF-TEST FAILED: directory walk found {len(on_disk)} findings", file=sys.stderr)
            return 1
    print("self-test ok: a sized modifier is flagged, a placed modifier is not")
    return 0


def main(argv: list[str]) -> int:
    parser = argparse.ArgumentParser()
    parser.add_argument("--self-test", action="store_true")
    args = parser.parse_args(argv)

    if args.self_test:
        return self_test()

    bad = findings(sources())
    if bad:
        for path, line, name, modifier in bad:
            print(f"FAIL {path}:{line}: {name} sizes itself with `{modifier}`", file=sys.stderr)
        print(
            f"{len(bad)} icon call sites fix their size with a modifier. Move the size into `size = …`; "
            "the modifier is for placement only.",
            file=sys.stderr,
        )
        return 1
    print("ok: every icon call sizes itself through `size = …`")
    return 0


if __name__ == "__main__":
    raise SystemExit(main(sys.argv[1:]))
