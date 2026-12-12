import unittest
from unittest import mock

import check_font_preload as guard


THEME = """
@Composable
fun onestFamily(): FontFamily = FontFamily(Font(Res.font.onest))
@Composable
fun interFamily(): FontFamily = FontFamily(Font(Res.font.inter))
@Composable
fun robotoFamily(): FontFamily = FontFamily(Font(Res.font.roboto))
@Composable
fun jetBrainsMonoFamily(): FontFamily = FontFamily(Font(Res.font.mono))
"""

GOOD_ENTRY = """
val onest = onestFamily()
val inter = interFamily()
val roboto = robotoFamily()
val mono = jetBrainsMonoFamily()
warmBeforeReady(listOf(onest, inter, roboto, mono), warmer) { }
"""


class ThemeFamiliesTest(unittest.TestCase):
    def test_lists_every_family_once_in_file_order(self) -> None:
        self.assertEqual(
            guard.theme_families(THEME),
            ["onestFamily", "interFamily", "robotoFamily", "jetBrainsMonoFamily"],
        )

    def test_returns_nothing_when_the_shape_it_expects_is_gone(self) -> None:
        self.assertEqual(guard.theme_families("fun unrelated() = 1"), [])


class ReachabilityTest(unittest.TestCase):
    def test_accepts_an_entry_that_reaches_every_family(self) -> None:
        self.assertEqual(guard.unreachable(guard.theme_families(THEME), GOOD_ENTRY), [])
        self.assertFalse(guard.missing_seam(GOOD_ENTRY))

    def test_names_a_family_the_entry_forgot(self) -> None:
        entry = GOOD_ENTRY.replace("val roboto = robotoFamily()\n", "").replace("roboto, ", "")

        self.assertEqual(guard.unreachable(guard.theme_families(THEME), entry), ["robotoFamily"])

    def test_notices_an_entry_that_bypasses_the_seam(self) -> None:
        entry = GOOD_ENTRY.replace("warmBeforeReady(", "preload(")

        self.assertTrue(guard.missing_seam(entry))

    def test_a_mention_inside_a_comment_still_counts_as_reachable_but_needs_the_seam(self) -> None:
        # The check is textual: it proves wiring, not behaviour. Behaviour is the JVM test's job.
        entry = "// onestFamily() is warmed elsewhere\nwarmBeforeReady(emptyList(), warmer) { }"

        self.assertEqual(guard.unreachable(["onestFamily"], entry), [])


class GuardTest(unittest.TestCase):
    def test_fails_when_the_theme_cannot_be_parsed(self) -> None:
        with mock.patch.object(guard, "THEME_FILE") as theme, mock.patch.object(
            guard, "entry_source", return_value=GOOD_ENTRY
        ):
            theme.exists.return_value = True
            theme.read_text.return_value = "fun unrelated() = 1"

            self.assertEqual(guard.main(), 1)

    def test_passes_when_every_family_is_reachable_through_the_seam(self) -> None:
        with mock.patch.object(guard, "THEME_FILE") as theme, mock.patch.object(
            guard, "entry_source", return_value=GOOD_ENTRY
        ):
            theme.exists.return_value = True
            theme.read_text.return_value = THEME

            self.assertEqual(guard.main(), 0)

    def test_fails_when_the_entry_forgets_a_family(self) -> None:
        entry = GOOD_ENTRY.replace("val roboto = robotoFamily()\n", "").replace("roboto, ", "")
        with mock.patch.object(guard, "THEME_FILE") as theme, mock.patch.object(
            guard, "entry_source", return_value=entry
        ):
            theme.exists.return_value = True
            theme.read_text.return_value = THEME

            self.assertEqual(guard.main(), 1)


if __name__ == "__main__":
    unittest.main()
