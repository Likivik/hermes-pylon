#!/usr/bin/env python3
"""Fail when a chat/shared component names an icon the subset font does not carry.

The subset font (`material_symbols_subset.ttf`, ~200 KB) covers exactly the names in the
`HermesIcon` enum. Any other name falls through to the full variable font — **10.7 MB** — which
the browser fetches on demand. `EmptyState` defaulted to `icon = "inbox"`, `inbox` was not in the
subset, so the very first empty screen of a fresh chat pulled the whole font for one glyph: a
multi-second tofu window on a phone over a tailnet, and 11 MB of payload.

So the rule is mechanical: every string literal in UI code that is a Material Symbols name (it
appears in the full catalog) must also appear in the subset codepoints file. Names reached through
`HermesIcon` are covered by construction. The rule deliberately matches *any* literal, not only
`icon = "..."`: symbols also travel through conditionals (`name = if (x) "expand_more" else ...`),
positional arguments, and display-config tables, and each of those was a hole.

    python3 scripts/check_icon_literals.py            # exit 0/1
    python3 scripts/check_icon_literals.py --self-test # prove the check can fail
"""

from __future__ import annotations

import argparse
import re
import sys
import tempfile
from pathlib import Path

ENUM = Path("ui/src/commonMain/kotlin/com/m57/hermescontrol/ui/icons/HermesIcon.gen.kt")
UI_ROOT = Path("ui/src")
# An icon name written as a literal where a typed HermesIcon belongs. Dynamic
# names (profile saves, the symbol picker) go through `icon = ""` / variables.
LITERAL = re.compile(r'\bicon\s*=\s*"([^"]+)"|MaterialSymbol\(\s*(?:name\s*=\s*)?"([^"]+)"')


def read_names(path: Path) -> set[str]:
    if not path.is_file():
        raise SystemExit(f"missing generated enum: {path}")
    return set(re.findall(r'\("([a-z][a-z_0-9]*)",', path.read_text(encoding="utf-8")))


def offenders(root: Path, names: set[str]) -> list[str]:
    found: list[str] = []
    for path in sorted(root.rglob("*.kt")):
        if path.name == "HermesIcon.gen.kt" or path.name == "MaterialSymbols.kt":
            continue
        for number, line in enumerate(path.read_text(encoding="utf-8", errors="replace").splitlines(), 1):
            if line.lstrip().startswith("//") or line.lstrip().startswith("*"):
                continue
            for match in LITERAL.finditer(line):
                name = match.group(1) or match.group(2)
                if name and name not in names:
                    found.append(
                        f"{path}:{number}: icon literal '{name}' — use HermesIcon.{name} (typed)"
                    )
    return found


def main(argv: list[str]) -> int:
    parser = argparse.ArgumentParser()
    parser.add_argument("--self-test", action="store_true")
    args = parser.parse_args(argv)

    if args.self_test:
        with tempfile.TemporaryDirectory() as tmp:
            fake_root = Path(tmp)
            (fake_root / "Bogus.kt").write_text('EmptyState(icon = "check_box")\n', encoding="utf-8")
            bad = offenders(fake_root, set())
            if not bad:
                print("SELF-TEST FAILED: the check did not flag an unknown icon", file=sys.stderr)
                return 1
            print(f"self-test ok: {bad[0].split(': ')[-1]}")
        return 0

    names = read_names(ENUM)
    bad = offenders(UI_ROOT, names)
    if bad:
        for line in bad:
            print(f"FAIL {line}", file=sys.stderr)
        print(
            "icon literals belong in the closed HermesIcon set; migrate the call site",
            file=sys.stderr,
        )
        return 1
    print(f"ok: no icon-name string literals outside the generated {len(names)}-entry HermesIcon enum")
    return 0


if __name__ == "__main__":
    raise SystemExit(main(sys.argv[1:]))
