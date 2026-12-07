#!/usr/bin/env python3
"""Guard: chat geometry lives in one file, and off-grid literals only ever shrink.

Two rules, because they answer two different questions.

1. **Location.** `ChatMetrics.kt` is the only chat file allowed to name a dp value. The files that hold
   chat geometry today carry a per-file ceiling of literal `dp` counts that may only fall (to zero, for
   the three this change touches). A number that is not in `ChatMetrics.kt` is a number nobody owns.

2. **Drift.** Across the rest of the UI, literals that are not multiples of 4 dp are counted against a
   committed baseline. The baseline may shrink; it may not grow. 317 off-grid literals are a fact of the
   tree, not a standard.

An allow-list exists for exactly one file, and it carries a reason: Telegram's message corner radius is
17 dp, which is deliberately off the 4 dp grid, and `ChatMetrics.kt` is where that exception is declared.

Usage:
    python3 scripts/check_dp_grid.py            # check (exit 1 on regression)
    python3 scripts/check_dp_grid.py --update   # rewrite the baseline from the current tree
    python3 scripts/check_dp_grid.py --verbose  # print every file with a non-zero count
"""

from __future__ import annotations

import json
import re
import sys
from pathlib import Path

REPO = Path(__file__).resolve().parent.parent
UI_ROOT = REPO / "ui" / "src" / "commonMain" / "kotlin"
BASELINE = REPO / "scripts" / "dp_grid_baseline.json"

# Files whose geometry must come from ChatMetrics.kt, and the ceiling each may keep.
CHAT_GEOMETRY_FILES = {
    "ui/chat/ChatBubble.kt": 0,
    "ui/chat/components/ChatComposer.kt": 0,
    "ui/chat/components/ChatMessageList.kt": 0,
}
# Allowed to keep literals: it is the owner, and it declares the off-grid radius.
ALLOW_LIST = {"ui/chat/components/ChatMetrics.kt": "Telegram's corner radius is 17 dp, deliberately off grid"}

DP_LITERAL = re.compile(r"(?<![\w.])(\d+(?:\.\d+)?)\.dp\b")


def relative(path: Path) -> str:
    marker = "com/m57/hermescontrol/"
    text = path.as_posix()
    return text.split(marker, 1)[1] if marker in text else path.name


def scan(root: Path = UI_ROOT) -> dict:
    """Every literal dp value in UI code, grouped by file (relative to the package root)."""
    found: dict[str, list[float]] = {}
    for path in sorted(root.rglob("*.kt")):
        if "/theme/" in path.as_posix():
            continue
        # String contents are not geometry: "13.dp" in a message must not count.
        source = re.sub(r'"(?:[^"\\]|\\.)*"', '""', path.read_text())
        values = [float(m.group(1)) for m in DP_LITERAL.finditer(source)]
        if values:
            found[relative(path)] = values
    return found


def off_grid(values: list[float]) -> list[float]:
    return [v for v in values if v % 4 != 0]


def measure(root: Path = UI_ROOT) -> dict:
    files = scan(root)
    by_file = {name: len(off_grid(values)) for name, values in files.items()}
    # The owner file is exempt from the counts: it is where the exceptions are declared, so counting it
    # would make every new documented constant look like drift.
    counted = {name: n for name, n in by_file.items() if name not in ALLOW_LIST}
    return {
        "chat_files": {
            name: sum(1 for _ in files.get(name, [])) for name in CHAT_GEOMETRY_FILES
        },
        "offgrid_total": sum(counted.values()),
        "offgrid_by_file": {name: n for name, n in sorted(counted.items()) if n},
    }


def check(baseline: dict, current: dict) -> list[str]:
    problems: list[str] = []
    # The baseline is the authority: it may be lowered and never raised. Before the migration lands it
    # records today's counts; after it lands it records zero, and then any literal is a regression.
    for name, ceiling in CHAT_GEOMETRY_FILES.items():
        if name in ALLOW_LIST:
            continue
        have = current["chat_files"].get(name, 0)
        was = baseline["chat_files"].get(name, ceiling)
        if have > was:
            where = "" if was == 0 else f" (target {ceiling})"
            problems.append(
                f"{name}: {have} literal dp, allowed {was}{where} — chat geometry belongs in ChatMetrics.kt"
            )
    if current["offgrid_total"] > baseline["offgrid_total"]:
        problems.append(
            f"off-grid literals grew: {current['offgrid_total']} > {baseline['offgrid_total']}"
        )
    for name, count in current["offgrid_by_file"].items():
        if name in ALLOW_LIST:
            continue
        allowed = baseline["offgrid_by_file"].get(name, 0)
        if count > allowed:
            problems.append(f"{name}: {count} off-grid dp, baseline {allowed}")
    return problems


def load() -> dict:
    return json.loads(BASELINE.read_text())


def save(current: dict) -> None:
    BASELINE.write_text(json.dumps(current, indent=2, sort_keys=True) + "\n")


def main(argv: list[str]) -> int:
    current = measure()
    if "--update" in argv:
        save(current)
        print(f"baseline written: {current['offgrid_total']} off-grid, chat {current['chat_files']}")
        return 0

    base = load()
    problems = check(base, current)
    if "--verbose" in argv:
        for name, values in scan().items():
            off = off_grid(values)
            print(f"{len(values):>4} dp  {len(off):>4} off-grid  {name}")
    if problems:
        print("FAIL  chat geometry is drifting", file=sys.stderr)
        for problem in problems:
            print(f"  {problem}", file=sys.stderr)
        print(
            f"  totals: off-grid {current['offgrid_total']} (baseline {base['offgrid_total']}), "
            f"chat {current['chat_files']}",
            file=sys.stderr,
        )
        return 1
    print(
        f"OK   off-grid {current['offgrid_total']} <= {base['offgrid_total']}, "
        f"chat literals {sum(current['chat_files'].values())}"
    )
    return 0


if __name__ == "__main__":
    sys.exit(main(sys.argv[1:]))
