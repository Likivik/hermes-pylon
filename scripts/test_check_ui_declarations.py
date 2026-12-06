import unittest

from check_ui_declarations import scan, unreferenced


class ScanTest(unittest.TestCase):
    def test_flags_a_name_defined_twice(self) -> None:
        sources = {
            "a/A.kt": "private fun Banner() = Unit\n",
            "b/B.kt": "fun Banner() = Unit\n",
        }

        self.assertEqual(scan(sources), {"Banner": {"a/A.kt", "b/B.kt"}})

    def test_ignores_members_inside_a_class(self) -> None:
        sources = {
            "a/A.kt": "class Row {\n    fun measure() = Unit\n}\n",
            "b/B.kt": "class Column {\n    fun measure() = Unit\n}\n",
        }

        self.assertEqual(scan(sources), {})

    def test_counts_an_annotated_top_level_function(self) -> None:
        sources = {
            "a/A.kt": "@Composable\nfun Section() = Unit\n",
            "b/B.kt": "internal fun Section() = Unit\n",
        }

        self.assertEqual(scan(sources), {"Section": {"a/A.kt", "b/B.kt"}})

    def test_captures_the_member_name_not_the_receiver(self) -> None:
        sources = {
            "a/A.kt": "internal fun Model.refresh() = Unit\n",
            "b/B.kt": "internal fun Client.reload() = Unit\n",
        }

        self.assertEqual(scan(sources), {})

    def test_the_same_member_name_on_two_receivers_is_still_a_collision(self) -> None:
        # Deliberate: `fun JsonElement.parse` and `fun String.parse` are different jobs with one name,
        # which is exactly what a reader has to disambiguate. The fix is a rename, not an allowlist.
        sources = {
            "a/A.kt": "internal fun Long.floorDiv(other: Long) = this / other\n",
            "b/B.kt": "internal fun floorDiv(a: Int, b: Int): Int = a / b\n",
        }

        self.assertEqual(scan(sources), {"floorDiv": {"a/A.kt", "b/B.kt"}})


class UnreferencedTest(unittest.TestCase):
    def test_flags_a_component_no_other_file_calls(self) -> None:
        sources = {
            "skills/components/Badge.kt": "fun SourceBadge(source: String) = Unit\n",
            "skills/SkillsScreen.kt": "fun SkillsScreen() = Unit\n",
        }

        self.assertEqual(
            unreferenced(sources), [("skills/components/Badge.kt", "SourceBadge")]
        )

    def test_a_private_helper_is_not_reported(self) -> None:
        sources = {"chat/components/Scroll.kt": "private fun isAtBottom(): Boolean = true\n"}

        self.assertEqual(unreferenced(sources), [])

    def test_a_component_called_elsewhere_is_fine(self) -> None:
        sources = {
            "skills/components/Badge.kt": "fun SourceBadge(source: String) = Unit\n",
            "skills/SkillsScreen.kt": "fun SkillsScreen() { SourceBadge(\"hub\") }\n",
        }

        self.assertEqual(unreferenced(sources), [])


if __name__ == "__main__":
    unittest.main()
