#!/usr/bin/env python3
"""The raw-font-size guard must fail on a literal sp and ignore the theme."""

from __future__ import annotations

import tempfile
import unittest
from pathlib import Path

from check_raw_font_sizes import offenders


def tree(tmp: str, relative: str, body: str) -> Path:
    path = Path(tmp) / relative
    path.parent.mkdir(parents=True, exist_ok=True)
    path.write_text(body, encoding="utf-8")
    return Path(tmp)


class RawFontSizeTest(unittest.TestCase):
    def test_flags_a_literal_size(self) -> None:
        with tempfile.TemporaryDirectory() as tmp:
            root = tree(tmp, "ui/src/commonMain/kotlin/A.kt", "Text(x, fontSize = 11.sp)")
            self.assertEqual(1, len(offenders(root)))

    def test_flags_a_heading_when_branch(self) -> None:
        with tempfile.TemporaryDirectory() as tmp:
            root = tree(tmp, "ui/src/commonMain/kotlin/A.kt", "1 -> 22.sp\n2 -> 20.sp")
            self.assertEqual(2, len(offenders(root)))

    def test_flags_the_app_module(self) -> None:
        """`app/src/main` is lowercase: a `*Main` glob would silently skip it."""
        with tempfile.TemporaryDirectory() as tmp:
            root = tree(tmp, "app/src/main/java/A.kt", "fontSize = 14.sp")
            self.assertEqual(1, len(offenders(root)))

    def test_ignores_the_theme(self) -> None:
        with tempfile.TemporaryDirectory() as tmp:
            root = tree(tmp, "ui/src/commonMain/kotlin/theme/Type.kt", "fontSize = 11.sp")
            self.assertEqual([], offenders(root))

    def test_ignores_a_derived_size(self) -> None:
        with tempfile.TemporaryDirectory() as tmp:
            root = tree(tmp, "ui/src/commonMain/kotlin/A.kt", "fontSize = style.fontSize")
            self.assertEqual([], offenders(root))


if __name__ == "__main__":
    unittest.main()
