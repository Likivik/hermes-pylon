#!/usr/bin/env python3
"""Tests for check_viewmodel_factories.py — the guard is only worth having if it fails."""

from __future__ import annotations

import tempfile
import unittest
from pathlib import Path

import check_viewmodel_factories as guard

COMMON_SCREEN = "ui/src/commonMain/kotlin/com/m57/hermescontrol/ui/demo/DemoScreen.kt"
ANDROID_SCREEN = "ui/src/androidMain/kotlin/com/m57/hermescontrol/ui/demo/DemoScreen.kt"


def build(files: dict[str, str]) -> Path:
    root = Path(tempfile.mkdtemp())
    for rel, text in files.items():
        path = root / rel
        path.parent.mkdir(parents=True, exist_ok=True)
        path.write_text(text, encoding="utf-8")
    return root


class ViewModelFactoryGuardTest(unittest.TestCase):
    def test_explicit_factory_passes(self) -> None:
        root = build({COMMON_SCREEN: "fun Screen(vm: Vm = viewModel(factory = DemoFactory)) {}\n"})
        checked, problems = guard.find_violations(root)
        self.assertEqual([], problems)
        self.assertEqual(1, checked)

    def test_trailing_initializer_lambda_passes(self) -> None:
        root = build({COMMON_SCREEN: 'fun Screen(vm: Vm = viewModel(key = "k") { DemoVm() }) {}\n'})
        checked, problems = guard.find_violations(root)
        self.assertEqual([], problems)
        self.assertEqual(1, checked)

    def test_bare_view_model_fails(self) -> None:
        root = build({COMMON_SCREEN: "fun Screen(vm: Vm = viewModel()) {}\n"})
        checked, problems = guard.find_violations(root)
        self.assertEqual(1, checked)
        self.assertTrue(problems, "a bare viewModel() must be reported")
        self.assertIn("DemoScreen.kt:1", problems[0])

    def test_qualified_bare_view_model_fails(self) -> None:
        root = build(
            {
                COMMON_SCREEN: "fun Screen(vm: Vm = androidx.lifecycle.viewmodel.compose.viewModel()) {}\n"
            }
        )
        _, problems = guard.find_violations(root)
        self.assertTrue(problems)

    def test_commented_out_call_does_not_count(self) -> None:
        root = build({COMMON_SCREEN: "// fun Screen(vm: Vm = viewModel()) {}\n"})
        checked, problems = guard.find_violations(root)
        self.assertEqual(0, checked)
        self.assertEqual([], problems)

    def test_android_source_set_is_exempt(self) -> None:
        root = build({ANDROID_SCREEN: "fun Screen(vm: Vm = viewModel()) {}\n"})
        checked, problems = guard.find_violations(root)
        self.assertEqual(0, checked)
        self.assertEqual([], problems)

    def test_declaration_is_not_a_call(self) -> None:
        root = build({COMMON_SCREEN: "fun viewModel(owner: Owner): Vm = TODO()\n"})
        checked, problems = guard.find_violations(root)
        self.assertEqual(0, checked)
        self.assertEqual([], problems)

    def test_named_other_helper_does_not_match(self) -> None:
        root = build({COMMON_SCREEN: "fun Screen(vm: Vm = rememberDemoViewModel()) {}\n"})
        checked, problems = guard.find_violations(root)
        self.assertEqual(0, checked)
        self.assertEqual([], problems)

    def test_nested_call_args_are_balanced(self) -> None:
        root = build(
            {
                COMMON_SCREEN: (
                    "fun Screen(vm: Vm = viewModel(\n"
                    "    factory = viewModelFactory { initializer { DemoVm(foo = bar(1)) } },\n"
                    ")) {}\n"
                )
            }
        )
        checked, problems = guard.find_violations(root)
        self.assertEqual([], problems)
        self.assertEqual(1, checked)


if __name__ == "__main__":
    unittest.main()
