import unittest

from check_ui_budgets import check


class BudgetTest(unittest.TestCase):
    def test_under_budget_is_ok(self) -> None:
        self.assertEqual(check({"a.kt": "PylonDialog("}, {"PylonDialog(": 1}), [])

    def test_over_budget_fails(self) -> None:
        findings = check({"a.kt": "AlertDialog( AlertDialog("}, {"AlertDialog(": 1})

        self.assertEqual(findings, [("AlertDialog(", 2, 1)])

    def test_the_owner_does_not_count(self) -> None:
        self.assertEqual(check({"ui/common/PylonDialog.kt": "AlertDialog("}, {"AlertDialog(": 0}), [])


if __name__ == "__main__":
    unittest.main()
