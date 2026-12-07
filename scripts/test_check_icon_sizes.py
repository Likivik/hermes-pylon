import unittest

from check_icon_sizes import findings


def one(source: str, name: str = "A.kt") -> list[tuple[str, int, str, str]]:
    return findings({name: source})


class IconSizeTest(unittest.TestCase):
    def test_a_size_modifier_is_flagged(self) -> None:
        source = "HermesSymbol(icon = HermesIcon.Add, contentDescription = null, modifier = Modifier.size(16.dp))"

        self.assertEqual(one(source), [("A.kt", 1, "HermesSymbol", "Modifier.size(16.dp)")])

    def test_the_size_argument_is_the_way(self) -> None:
        source = "HermesSymbol(icon = HermesIcon.Add, contentDescription = null, size = 16.dp)"

        self.assertEqual(one(source), [])

    def test_a_placement_modifier_is_allowed(self) -> None:
        source = (
            "MaterialSymbol(name = icon.symbol, contentDescription = null, "
            "modifier = Modifier.padding(end = Spacing.xs), size = 20.dp)"
        )

        self.assertEqual(one(source), [])

    def test_a_width_modifier_is_flagged(self) -> None:
        source = "HermesSymbol(icon = HermesIcon.Save, contentDescription = null, modifier = Modifier.width(16.dp))"

        self.assertEqual(one(source), [("A.kt", 1, "HermesSymbol", "Modifier.width(16.dp)")])

    def test_a_multiline_call_is_flagged_once(self) -> None:
        source = (
            "HermesSymbol(\n"
            "    icon = HermesIcon.Add,\n"
            "    modifier =\n"
            "        Modifier\n"
            "            .height(28.dp)\n"
            '            .testTag("reasoning_chip"),\n'
            ")\n"
        )

        self.assertEqual(len(one(source)), 1)

    def test_the_wrapper_delegation_is_not_flagged(self) -> None:
        source = "MaterialSymbol(name = icon.symbol, modifier = modifier, size = size, tint = tint)"

        self.assertEqual(one(source), [])

    def test_a_lookalike_name_is_not_matched(self) -> None:
        source = "NotHermesSymbol(modifier = Modifier.size(16.dp))"

        self.assertEqual(one(source), [])


if __name__ == "__main__":
    unittest.main()
