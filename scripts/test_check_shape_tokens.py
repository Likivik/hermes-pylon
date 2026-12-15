#!/usr/bin/env python3
"""The shape guard must fail on a literal radius, and ignore the theme that declares them."""

from __future__ import annotations

import tempfile
import unittest
from pathlib import Path

from check_shape_tokens import offenders


def tree(tmp: str, relative: str, body: str) -> Path:
    path = Path(tmp) / relative
    path.parent.mkdir(parents=True, exist_ok=True)
    path.write_text(body, encoding="utf-8")
    return Path(tmp)


class ShapeTokenTest(unittest.TestCase):
    def test_flags_a_dp_literal(self) -> None:
        with tempfile.TemporaryDirectory() as tmp:
            root = tree(tmp, "ui/src/commonMain/kotlin/A.kt", "RoundedCornerShape(10.dp)")
            self.assertEqual(1, len(offenders(root)))

    def test_flags_a_positional_percent(self) -> None:
        with tempfile.TemporaryDirectory() as tmp:
            root = tree(tmp, "ui/src/commonMain/kotlin/A.kt", "RoundedCornerShape(50)")
            self.assertEqual(1, len(offenders(root)))

    def test_flags_a_named_percent(self) -> None:
        with tempfile.TemporaryDirectory() as tmp:
            root = tree(tmp, "ui/src/commonMain/kotlin/A.kt", "RoundedCornerShape(percent = 50)")
            self.assertEqual(1, len(offenders(root)))

    def test_flags_a_multi_line_literal(self) -> None:
        with tempfile.TemporaryDirectory() as tmp:
            body = "RoundedCornerShape(\n    topStart = 6.dp,\n    topEnd = 6.dp,\n)"
            root = tree(tmp, "ui/src/commonMain/kotlin/A.kt", body)
            self.assertEqual(1, len(offenders(root)))

    def test_accepts_the_token(self) -> None:
        with tempfile.TemporaryDirectory() as tmp:
            root = tree(tmp, "ui/src/commonMain/kotlin/A.kt", "RoundedCornerShape(Radius.medium)")
            self.assertEqual([], offenders(root))

    def test_accepts_a_named_constant(self) -> None:
        with tempfile.TemporaryDirectory() as tmp:
            root = tree(tmp, "ui/src/commonMain/kotlin/A.kt", "RoundedCornerShape(ChatMetrics.BUBBLE_RADIUS)")
            self.assertEqual([], offenders(root))

    def test_ignores_the_theme(self) -> None:
        with tempfile.TemporaryDirectory() as tmp:
            root = tree(tmp, "ui/src/commonMain/kotlin/theme/Shapes.kt", "RoundedCornerShape(12.dp)")
            self.assertEqual([], offenders(root))


if __name__ == "__main__":
    unittest.main()
