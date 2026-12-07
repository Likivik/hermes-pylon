#!/usr/bin/env python3
"""Tests for scripts/check_dp_grid.py.

The guard has two jobs and both are tested by the behaviour that matters: a number appearing where it
does not belong, and a baseline that is allowed to shrink but not to grow.
"""

from __future__ import annotations

import importlib.util
import unittest
from pathlib import Path
from tempfile import TemporaryDirectory

SCRIPT = Path(__file__).resolve().parent / "check_dp_grid.py"
spec = importlib.util.spec_from_file_location("check_dp_grid", SCRIPT)
guard = importlib.util.module_from_spec(spec)
spec.loader.exec_module(guard)

PACKAGE = "com/m57/hermescontrol/"


def write_tree(root: Path, files: dict[str, str]) -> None:
    for name, body in files.items():
        path = root / PACKAGE / name
        path.parent.mkdir(parents=True, exist_ok=True)
        path.write_text(body)


class MeasureTest(unittest.TestCase):
    def setUp(self) -> None:
        self.tmp = TemporaryDirectory()
        self.addCleanup(self.tmp.cleanup)
        self.root = Path(self.tmp.name)

    def test_counts_literals_and_off_grid_separately(self) -> None:
        write_tree(self.root, {"ui/chat/ChatBubble.kt": "val a = 8.dp\nval b = 13.dp\nval c = 12.dp"})

        result = guard.measure(self.root)

        self.assertEqual(3, result["chat_files"]["ui/chat/ChatBubble.kt"])
        self.assertEqual(1, result["offgrid_total"])

    def test_grid_values_are_not_off_grid(self) -> None:
        write_tree(self.root, {"ui/x/A.kt": "val a = 4.dp\nval b = 16.dp\nval c = 24.dp"})

        self.assertEqual(0, guard.measure(self.root)["offgrid_total"])

    def test_theme_package_is_ignored(self) -> None:
        write_tree(self.root, {"theme/Spacing.kt": "val a = 13.dp"})

        self.assertEqual(0, guard.measure(self.root)["offgrid_total"])

    def test_strings_and_other_units_do_not_count(self) -> None:
        write_tree(self.root, {"ui/x/A.kt": 'val a = "13.dp"\nval b = 13.sp\nval c = 13f'})

        self.assertEqual(0, guard.measure(self.root)["offgrid_total"])


class CheckTest(unittest.TestCase):
    def test_a_new_off_grid_literal_fails(self) -> None:
        baseline = {"chat_files": {"ui/chat/ChatBubble.kt": 1}, "offgrid_total": 1, "offgrid_by_file": {"ui/chat/ChatBubble.kt": 1}}
        current = {"chat_files": {"ui/chat/ChatBubble.kt": 2}, "offgrid_total": 2, "offgrid_by_file": {"ui/chat/ChatBubble.kt": 2}}

        problems = guard.check(baseline, current)

        self.assertTrue(problems)
        self.assertTrue(any("ChatBubble" in p for p in problems))

    def test_removing_a_literal_passes(self) -> None:
        baseline = {"chat_files": {"ui/chat/ChatBubble.kt": 2}, "offgrid_total": 2, "offgrid_by_file": {"ui/chat/ChatBubble.kt": 2}}
        current = {"chat_files": {"ui/chat/ChatBubble.kt": 1}, "offgrid_total": 1, "offgrid_by_file": {"ui/chat/ChatBubble.kt": 1}}

        self.assertEqual([], guard.check(baseline, current))

    def test_once_the_baseline_reaches_zero_any_literal_fails(self) -> None:
        baseline = {"chat_files": {"ui/chat/ChatBubble.kt": 0}, "offgrid_total": 0, "offgrid_by_file": {}}
        current = {"chat_files": {"ui/chat/ChatBubble.kt": 1}, "offgrid_total": 1, "offgrid_by_file": {}}

        problems = guard.check(baseline, current)

        self.assertTrue(any("belongs in ChatMetrics.kt" in p for p in problems))

    def test_a_file_absent_from_the_baseline_is_treated_as_zero(self) -> None:
        baseline = {"chat_files": {}, "offgrid_total": 0, "offgrid_by_file": {}}
        current = {"chat_files": {"ui/chat/components/ChatComposer.kt": 2}, "offgrid_total": 2, "offgrid_by_file": {}}

        problems = guard.check(baseline, current)

        self.assertTrue(any("ChatComposer" in p for p in problems))

    def test_moving_an_off_grid_literal_to_another_file_fails(self) -> None:
        baseline = {"chat_files": {}, "offgrid_total": 1, "offgrid_by_file": {"ui/a/A.kt": 1}}
        current = {"chat_files": {}, "offgrid_total": 1, "offgrid_by_file": {"ui/b/B.kt": 1}}

        problems = guard.check(baseline, current)

        self.assertTrue(any("B.kt" in p for p in problems))

    def test_allow_listed_owner_file_may_hold_the_radius(self) -> None:
        name = "ui/chat/components/ChatMetrics.kt"
        baseline = {"chat_files": {name: 9}, "offgrid_total": 1, "offgrid_by_file": {"ui/x/Other.kt": 1}}
        current = {"chat_files": {name: 10}, "offgrid_total": 1, "offgrid_by_file": {"ui/x/Other.kt": 1}}

        self.assertEqual([], guard.check(baseline, current))


if __name__ == "__main__":
    unittest.main(verbosity=2)
