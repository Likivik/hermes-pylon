#!/usr/bin/env python3
"""The percent-escape guard must fail on `%%` and pass on a clean tree."""

from __future__ import annotations

import tempfile
import unittest
from pathlib import Path

from check_percent_escapes import offenders


class PercentEscapeTest(unittest.TestCase):
    def test_flags_the_escaped_percent(self) -> None:
        with tempfile.TemporaryDirectory() as tmp:
            root = Path(tmp)
            resources = root / "ui/src/commonMain/composeResources/values"
            resources.mkdir(parents=True)
            (resources / "strings.xml").write_text(
                '<resources><string name="a">%1$d%%</string></resources>',
                encoding="utf-8",
            )
            hits = offenders(root)
            self.assertEqual(1, len(hits))
            self.assertIn("a", hits[0])

    def test_accepts_a_formatted_value(self) -> None:
        with tempfile.TemporaryDirectory() as tmp:
            root = Path(tmp)
            resources = root / "ui/src/androidMain/res/values-ru"
            resources.mkdir(parents=True)
            (resources / "strings.xml").write_text(
                '<resources><string name="a">%1$s used</string></resources>',
                encoding="utf-8",
            )
            self.assertEqual([], offenders(root))

    def test_accepts_a_lone_percent_sign(self) -> None:
        """`85%` in a resource is fine — only the `%%` escape is the trap."""
        with tempfile.TemporaryDirectory() as tmp:
            root = Path(tmp)
            resources = root / "ui/src/androidMain/res/values"
            resources.mkdir(parents=True)
            (resources / "strings.xml").write_text(
                '<resources><string name="a">85%</string></resources>',
                encoding="utf-8",
            )
            self.assertEqual([], offenders(root))


if __name__ == "__main__":
    unittest.main()
