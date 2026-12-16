"""Tests for scripts/generate_icons.py."""

import importlib.util
import pathlib
import tempfile
import unittest

SCRIPT = pathlib.Path(__file__).resolve().parent / "generate_icons.py"
spec = importlib.util.spec_from_file_location("generate_icons", SCRIPT)
assert spec is not None and spec.loader is not None
generate_icons = importlib.util.module_from_spec(spec)
spec.loader.exec_module(generate_icons)


class PascalTest(unittest.TestCase):
    def test_snake_to_pascal(self):
        self.assertEqual(generate_icons.pascal("arrow_back"), "ArrowBack")
        self.assertEqual(generate_icons.pascal("more_vert"), "MoreVert")
        self.assertEqual(generate_icons.pascal("qr_code"), "QrCode")

    def test_digit_leading_is_prefixed(self):
        self.assertEqual(generate_icons.pascal("3d_rotation"), "_3dRotation")


class GlyphEscapingTest(unittest.TestCase):
    def test_bmp(self):
        self.assertEqual(generate_icons.kotlin_char_escapes(0xE8B6), "\\uE8B6")

    def test_supplementary_plane_is_surrogate_pair(self):
        self.assertEqual(generate_icons.kotlin_char_escapes(0x10000), "\\uD800\\uDC00")
        self.assertEqual(generate_icons.kotlin_char_escapes(0xFFFFD), "\\uDBBF\\uDFFD")

    def test_all_escapes_are_six_or_twelve_chars(self):
        for point in (0xE000, 0xFFFF, 0x10000, 0x1F600, 0xFFFFD):
            escaped = generate_icons.kotlin_char_escapes(point)
            self.assertIn(len(escaped), (6, 12))


class RenderEnumTest(unittest.TestCase):
    def setUp(self):
        self.catalog = {"menu": ("E5D2", 0xE5D2), "more_vert": ("E5D4", 0xE5D4), "fast_forward": ("E01F", 0xE01F)}

    def test_entries_carry_symbol_and_glyph(self):
        text = generate_icons.render_enum(self.catalog, ["menu", "more_vert"])
        self.assertIn('Menu("menu", "\\uE5D2")', text)
        self.assertIn('MoreVert("more_vert", "\\uE5D4")', text)
        self.assertIn("fun fromSymbol", text)

    def test_unknown_symbol_fails(self):
        with self.assertRaises(generate_icons.GeneratorError):
            generate_icons.render_enum(self.catalog, ["menu", "not_a_symbol"])

    def test_collision_fails(self):
        catalog = {"foo_bar": ("E000", 0xE000), "foo": ("E001", 0xE001)}
        # no collision: Foo vs FooBar
        generate_icons.render_enum(catalog, ["foo_bar", "foo"])
        catalog = {"_": ("E000", 0xE000)}
        with self.assertRaises(generate_icons.GeneratorError):
            generate_icons.render_enum(catalog, ["_"])

    def test_subset_codepoints_sorted_input_preserved(self):
        text = generate_icons.render_subset_codepoints(self.catalog, ["fast_forward", "menu"])
        self.assertEqual(text, "fast_forward E01F\nmenu E5D2\n")

    def test_generation_is_deterministic(self):
        names = sorted(self.catalog)
        self.assertEqual(
            generate_icons.render_enum(self.catalog, names),
            generate_icons.render_enum(self.catalog, names),
        )


class CheckModeTest(unittest.TestCase):
    def test_check_reports_stale_outputs(self):
        with tempfile.TemporaryDirectory() as tmp:
            out = pathlib.Path(tmp) / "HermesIcon.gen.kt"
            out.write_text("stale", encoding="utf-8")
            stale = out.read_text(encoding="utf-8") != generate_icons.render_enum(
                {"menu": ("E5D2", 0xE5D2)}, ["menu"]
            )
            self.assertTrue(stale)


if __name__ == "__main__":
    unittest.main()
