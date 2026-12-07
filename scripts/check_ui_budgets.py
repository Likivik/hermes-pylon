#!/usr/bin/env python3
"""Budgets for UI shapes that have one owner.

This is a ratchet, not a proof. It counts total occurrences of a shape across the UI: it catches
growth, not substitution. A new hand-built dialog that replaces a deleted one keeps the total the
same and stays invisible here. The guard for duplication is check_ui_declarations.py; this one is
only "the count must not go up".
"""

import sys
from pathlib import Path

ROOT = Path("ui/src/commonMain/kotlin")

# Owner files are allowed to use the shape — that is what they are for.
OWNERS = {"PylonDialog.kt", "SettingsSwitchRow.kt", "SettingsChoiceRow.kt"}

BUDGETS = {
    # PylonDialog exists; remaining raw AlertDialogs must not grow.
    "AlertDialog(": 42,
    # SettingsSwitchRow exists; the hand-built switch row must not come back.
    "checkedThumbColor = MaterialTheme.colorScheme.primary": 0,
    # SettingsChoiceRow exists; a hand-built segmented row must not come back.
    "SingleChoiceSegmentedButtonRow(": 1,
}


def read_sources() -> dict[str, str]:
    return {str(p): p.read_text() for p in ROOT.rglob("*.kt")}


def check(sources: dict[str, str], budgets: dict[str, int]) -> list[tuple[str, int, int]]:
    findings = []
    for needle, budget in budgets.items():
        count = sum(
            text.count(needle) for path, text in sources.items() if Path(path).name not in OWNERS
        )
        if count > budget:
            findings.append((needle, count, budget))
    return findings


def main() -> int:
    findings = check(read_sources(), BUDGETS)
    for needle, count, budget in findings:
        print(f"FAIL {needle}: {count} > budget {budget}")
    if findings:
        print("Use the one owner (PylonDialog, SettingsSwitchRow) or lower the budget. Never raise it.")
        return 1
    print(f"OK   {len(BUDGETS)} shapes within budget")
    return 0


if __name__ == "__main__":
    sys.exit(main())
