import unittest
from unittest import mock

import check_font_preload as guard


THEME = """
@Composable
fun pylonTypography(family: FontFamily = onestFamily()): Typography = Typography()

@Composable
fun rememberPylonType(): PylonType {
    val base = MaterialTheme.typography
    val mono = jetBrainsMonoFamily()
    return remember(base, mono) { PylonType(base, mono) }
}

@Composable
fun interFamily(): FontFamily = FontFamily(Font(Res.font.inter_variable))
"""


class FirstPaintFamiliesTest(unittest.TestCase):
    def test_reads_the_typography_default_and_the_machine_font(self) -> None:
        self.assertEqual(
            guard.first_paint_families(THEME),
            ["onestFamily", "jetBrainsMonoFamily"],
        )

    def test_ignores_a_family_only_reachable_through_the_font_preference(self) -> None:
        # `interFamily` is defined and offered in the preference switch, but nothing on the type scale
        # defaults to it, so preloading it would spend bytes on every launch for the minority.
        self.assertNotIn("interFamily", guard.first_paint_families(THEME))

    def test_returns_nothing_when_the_shape_it_expects_is_gone(self) -> None:
        self.assertEqual(guard.first_paint_families("fun unrelated() = 1"), [])


class PreloadedFamiliesTest(unittest.TestCase):
    def test_follows_the_alias_the_entry_must_use(self) -> None:
        entry = "val themeFamily = onestFamily()\npreload(themeFamily)"

        self.assertEqual(guard.preloaded_families(entry), {"onestFamily"})

    def test_follows_a_qualified_builder_name(self) -> None:
        entry = "val themeFamily = com.example.theme.onestFamily()\npreload(themeFamily)"

        self.assertEqual(guard.preloaded_families(entry), {"onestFamily"})

    def test_does_not_treat_an_alias_to_the_fallback_as_a_preloaded_family(self) -> None:
        entry = "val themeFamily = FontFamily.Default\npreload(themeFamily)"

        self.assertEqual(guard.missing(["onestFamily"], guard.preloaded_families(entry)), ["onestFamily"])


class GuardTest(unittest.TestCase):
    def test_reports_the_families_the_entry_forgot(self) -> None:
        self.assertEqual(
            guard.missing(["onestFamily", "monoFamily"], {"onestFamily"}),
            ["monoFamily"],
        )

    def test_fails_when_it_can_derive_no_family_at_all(self) -> None:
        # A rule that stopped matching the code is not a pass: silence would hide the day the theme is
        # renamed out from under this check.
        with mock.patch.object(guard, "THEME_FILE") as theme, mock.patch.object(
            guard, "entry_source", return_value="preload(onestFamily)"
        ):
            theme.exists.return_value = True
            theme.read_text.return_value = "fun unrelated() = 1"

            self.assertEqual(guard.main(), 1)

    def test_passes_when_every_first_paint_family_is_preloaded(self) -> None:
        with mock.patch.object(guard, "THEME_FILE") as theme, mock.patch.object(
            guard, "entry_source", return_value="preload(onestFamily)\npreload(jetBrainsMonoFamily)"
        ):
            theme.exists.return_value = True
            theme.read_text.return_value = THEME

            self.assertEqual(guard.main(), 0)


if __name__ == "__main__":
    unittest.main()
