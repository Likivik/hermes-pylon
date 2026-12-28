#!/usr/bin/env python3
"""Tests for check_swallowed_exceptions.py.

The ratchet is the mechanism: it must fail on a new silent swallow, pass at the budget,
and refuse a stale budget in either direction.
"""

from __future__ import annotations

import tempfile
import unittest
from pathlib import Path

import check_swallowed_exceptions as guard

PLATFORM = "ui/src/wasmJsMain/kotlin/com/m57/hermescontrol/Swallow.kt"


def build(files: dict[str, str]) -> Path:
    root = Path(tempfile.mkdtemp())
    for rel, text in files.items():
        path = root / rel
        path.parent.mkdir(parents=True, exist_ok=True)
        path.write_text(text, encoding="utf-8")
    return root


class SwallowRatchetTest(unittest.TestCase):
    def test_logged_site_is_classified(self) -> None:
        root = build({PLATFORM: "fun f() { runCatching { work() }.onFailure { HermesLog.w(\"t\", \"x\") } }\n"})
        self.assertEqual([], guard.unclassified_sites(root))

    def test_marked_site_is_classified(self) -> None:
        root = build({PLATFORM: "fun f() {\n    // inventory: intentional-ignore\n    runCatching { work() }\n}\n"})
        self.assertEqual([], guard.unclassified_sites(root))

    def test_bare_site_is_unclassified(self) -> None:
        root = build({PLATFORM: "fun f() { runCatching { work() } }\n"})
        self.assertEqual(1, len(guard.unclassified_sites(root)))

    def test_budget_exact_passes(self) -> None:
        root = build({PLATFORM: "fun f() { runCatching { work() } }\n"})
        problems, _ = guard.check(root, 1)
        self.assertEqual([], problems)

    def test_new_swallow_fails(self) -> None:
        root = build({PLATFORM: "fun f() { runCatching { a() }; runCatching { b() } }\n"})
        problems, notes = guard.check(root, 1)
        self.assertTrue(problems, "a new silent swallow must fail the gate")
        self.assertTrue(notes)

    def test_stale_budget_fails(self) -> None:
        root = build({PLATFORM: "fun f() { runCatching { work() }.onFailure { HermesLog.w(\"t\", \"x\") } }\n"})
        problems, _ = guard.check(root, 1)
        self.assertTrue(problems, "a budget above the real count must fail so it cannot rot")

    def test_test_sources_are_ignored(self) -> None:
        root = build({"ui/src/commonTest/kotlin/X.kt": "fun f() { runCatching { work() } }\n"})
        self.assertEqual([], guard.unclassified_sites(root))


class SuspendShapeTest(unittest.TestCase):
    def test_a_catch_inside_a_suspend_fun_is_unswept(self) -> None:
        root = build({PLATFORM: "suspend fun f() {\n    runCatching { work() }\n}\n"})

        self.assertEqual(1, len(guard.unswept_in_suspend_sites(root)))

    def test_rethrowing_cancellation_clears_the_site(self) -> None:
        root = build(
            {
                PLATFORM: (
                    "suspend fun f() {\n"
                    "    try { work() } catch (e: CancellationException) { throw e } catch (e: Exception) { }\n"
                    "}\n"
                    "suspend fun g() {\n"
                    "    // inventory: rethrows-cancellation\n"
                    "    runCatching { work() }\n"
                    "}\n"
                )
            }
        )

        self.assertEqual([], guard.unswept_in_suspend_sites(root))

    def test_a_catch_outside_suspend_code_is_not_counted_here(self) -> None:
        root = build({PLATFORM: "fun f() { runCatching { work() } }\n"})

        self.assertEqual([], guard.unswept_in_suspend_sites(root))

    def test_a_new_unswept_site_fails_the_gate(self) -> None:
        root = build({PLATFORM: "suspend fun f() { runCatching { work() } }\n"})

        problems, notes = guard.check(root, 0, suspend_budget=0)

        self.assertTrue(problems, "suspending code with a blanket catch must fail")
        self.assertTrue(notes)

    def test_a_stale_suspend_budget_fails(self) -> None:
        root = build({PLATFORM: "suspend fun f() { runCatching { work() }.onFailure { HermesLog.w(\"t\", \"x\") } }\n"})

        problems, _ = guard.check(root, 0, suspend_budget=2)

        self.assertTrue(problems, "a budget above the real count must fail so it cannot rot")


class VisibleExceptionTest(unittest.TestCase):
    def test_unlogged_on_failure_exception_to_ui_fails(self) -> None:
        root = build(
            {
                PLATFORM: (
                    "fun f() {\n"
                    "    runCatching { work() }.onFailure { e ->\n"
                    "        _uiState.update { it.copy(errorMessage = UiFailure.expected(e.message ?: \"x\")) }\n"
                    "    }\n"
                    "}\n"
                )
            }
        )

        self.assertEqual(1, len(guard.visible_exception_sites(root)))

    def test_unlogged_get_or_else_exception_to_ui_fails(self) -> None:
        root = build(
            {
                PLATFORM: (
                    "fun f() {\n"
                    "    val failure = runCatching { work() }.getOrElse { e ->\n"
                    "        UiFailure.expected(e.message ?: \"x\")\n"
                    "    }\n"
                    "}\n"
                )
            }
        )

        self.assertEqual(1, len(guard.visible_exception_sites(root)))

    def test_unlogged_catch_exception_to_ui_fails(self) -> None:
        root = build(
            {
                PLATFORM: (
                    "fun f() {\n"
                    "    try { work() } catch (e: Exception) {\n"
                    "        _uiState.update { it.copy(errorMessage = UiFailure.expected(e.message ?: \"x\")) }\n"
                    "    }\n"
                    "}\n"
                )
            }
        )

        self.assertEqual(1, len(guard.visible_exception_sites(root)))

    def test_on_failure_state_error_message_assignment_fails(self) -> None:
        root = build(
            {
                PLATFORM: (
                    "fun f() {\n"
                    "    runCatching { work() }.onFailure { state.errorMessage = it.message }\n"
                    "}\n"
                )
            }
        )

        self.assertEqual(1, len(guard.visible_exception_sites(root)))

    def test_get_or_else_error_state_message_fails(self) -> None:
        root = build(
            {
                PLATFORM: (
                    "fun f() {\n"
                    "    runCatching { work() }.getOrElse { ErrorState(message = it.message) }\n"
                    "}\n"
                )
            }
        )

        self.assertEqual(1, len(guard.visible_exception_sites(root)))

    def test_catch_toast_message_assignment_fails(self) -> None:
        root = build(
            {
                PLATFORM: (
                    "fun f() {\n"
                    "    try { work() } catch (e: Exception) { toast = e.message }\n"
                    "}\n"
                )
            }
        )

        self.assertEqual(1, len(guard.visible_exception_sites(root)))

    def test_typed_catch_validation_message_stays_quiet(self) -> None:
        root = build(
            {
                PLATFORM: (
                    "fun f() {\n"
                    "    try { work() } catch (e: IllegalArgumentException) {\n"
                    "        _uiState.update { it.copy(errorMessage = e.message) }\n"
                    "    }\n"
                    "}\n"
                )
            }
        )

        self.assertEqual([], guard.visible_exception_sites(root))

    def test_visible_problem_states_the_mandated_remediation(self) -> None:
        root = build(
            {
                PLATFORM: (
                    "fun f() {\n"
                    "    try { work() } catch (e: Exception) { toast = e.message }\n"
                    "}\n"
                )
            }
        )

        problems, _ = guard.check(root, 0, visible_budget=0)

        self.assertIn(
            "visible technical exception needs UiFailure.unexpected, "
            "or mark an expected domain outcome inventory: expected-ui-error",
            "\n".join(problems),
        )

    def test_ui_failure_unexpected_passes(self) -> None:
        root = build(
            {
                PLATFORM: (
                    "fun f() {\n"
                    "    try { work() } catch (e: Exception) {\n"
                    "        _uiState.update {\n"
                    "            it.copy(error = UiFailure.unexpected(\"ui\", \"work\", e, \"Failed\"))\n"
                    "        }\n"
                    "    }\n"
                    "}\n"
                )
            }
        )

        self.assertEqual([], guard.visible_exception_sites(root))

    def test_expected_ui_error_marker_passes_only_for_expected_outcome(self) -> None:
        root = build(
            {
                PLATFORM: (
                    "fun expected() {\n"
                    "    try { work() } catch (e: IllegalArgumentException) {\n"
                    "        // inventory: expected-ui-error — invalid input is a user outcome\n"
                    "        _uiState.update { it.copy(errorMessage = UiFailure.expected(e.message ?: \"x\")) }\n"
                    "    }\n"
                    "}\n"
                    "fun unexpected() {\n"
                    "    try { work() } catch (e: Exception) {\n"
                    "        // inventory: expected-ui-error\n"
                    "        _uiState.update { it.copy(errorMessage = UiFailure.expected(e.message ?: \"x\")) }\n"
                    "    }\n"
                    "}\n"
                )
            }
        )

        self.assertEqual(1, len(guard.visible_exception_sites(root)))

    def test_expected_ui_error_marker_requires_a_typed_branch_on_result(self) -> None:
        root = build(
            {
                PLATFORM: (
                    "fun untyped() {\n"
                    "    runCatching { work() }.onFailure { e ->\n"
                    "        // inventory: expected-ui-error\n"
                    "        _uiState.update { it.copy(errorMessage = UiFailure.expected(e.message ?: \"x\")) }\n"
                    "    }\n"
                    "}\n"
                )
            }
        )

        self.assertEqual(1, len(guard.visible_exception_sites(root)))

    def test_logged_exception_to_ui_passes(self) -> None:
        root = build(
            {
                PLATFORM: (
                    "fun f() {\n"
                    "    try { work() } catch (e: Exception) {\n"
                    "        HermesLog.w(\"T\", \"work failed (${e::class.simpleName})\")\n"
                    "        _uiState.update { it.copy(errorMessage = UiFailure.expected(e.message ?: \"x\")) }\n"
                    "    }\n"
                    "}\n"
                )
            }
        )

        self.assertEqual([], guard.visible_exception_sites(root))

    def test_interpolated_exception_message_with_prefix_fails(self) -> None:
        root = build(
            {
                PLATFORM: (
                    "fun f() {\n"
                    "    try { work() } catch (e: Exception) {\n"
                    "        _uiState.update {\n"
                    "            it.copy(toastMessage = \"Kill failed: ${e.message ?: e::class.simpleName ?: \\\"error\\\"}\")\n"
                    "        }\n"
                    "    }\n"
                    "}\n"
                )
            }
        )

        self.assertEqual(1, len(guard.visible_exception_sites(root)))

    def test_nested_list_of_exception_message_in_show_toast_fails(self) -> None:
        root = build(
            {
                PLATFORM: (
                    "fun f() {\n"
                    "    try { work() } catch (e: Exception) {\n"
                    "        actions.showToast(\n"
                    "            FilesUiText(Res.string.files_error_open, listOf(e.message.orEmpty())),\n"
                    "        )\n"
                    "    }\n"
                    "}\n"
                )
            }
        )

        self.assertEqual(1, len(guard.visible_exception_sites(root)))

    def test_on_failure_nested_it_message_in_show_toast_fails(self) -> None:
        root = build(
            {
                PLATFORM: (
                    "fun f() {\n"
                    "    platform.open().onFailure {\n"
                    "        actions.showToast(\n"
                    "            FilesUiText(Res.string.files_error_open, listOf(it.message.orEmpty())),\n"
                    "        )\n"
                    "    }\n"
                    "}\n"
                )
            }
        )

        self.assertEqual(1, len(guard.visible_exception_sites(root)))

    def test_show_toast_with_safe_message_passes(self) -> None:
        root = build(
            {
                PLATFORM: (
                    "fun f() {\n"
                    "    platform.open().onFailure {\n"
                    "        actions.showToast(FilesUiText(Res.string.files_error_open_failed, listOf(\"Could not open file\")))\n"
                    "    }\n"
                    "}\n"
                )
            }
        )

        self.assertEqual([], guard.visible_exception_sites(root))

    def test_handled_inventory_does_not_excuse_raw_technical_exception_to_ui(self) -> None:
        root = build(
            {
                PLATFORM: (
                    "fun f() {\n"
                    "    try { work() } catch (e: Exception) {\n"
                    "        // inventory: handled — old excuse\n"
                    "        _uiState.update { it.copy(errorMessage = UiFailure.expected(\"Failed: ${e.message}\")) }\n"
                    "    }\n"
                    "}\n"
                )
            }
        )

        self.assertEqual(1, len(guard.visible_exception_sites(root)))

    def test_cancellation_rethrow_passes(self) -> None:
        root = build(
            {
                PLATFORM: (
                    "fun f() {\n"
                    "    try { work() } catch (e: CancellationException) {\n"
                    "        throw e\n"
                    "    }\n"
                    "}\n"
                )
            }
        )

        self.assertEqual([], guard.visible_exception_sites(root))

    def test_raw_error_state_message_fails(self) -> None:
        root = build({PLATFORM: "fun f() { ErrorState(message = \"failed\") }\n"})

        self.assertEqual(1, len(guard.raw_error_state_sites(root)))

    def test_error_state_with_ui_failure_passes(self) -> None:
        root = build({PLATFORM: "fun f(failure: UiFailure) { ErrorState(failure = failure) }\n"})

        self.assertEqual([], guard.raw_error_state_sites(root))

    def test_visible_exception_ratchet_fails_both_directions(self) -> None:
        dirty = build(
            {
                PLATFORM: (
                    "fun f() {\n"
                    "    runCatching { work() }.onFailure { e ->\n"
                    "        UiFailure.expected(e.message ?: \"x\")\n"
                    "    }\n"
                    "}\n"
                )
            }
        )
        clean = build({PLATFORM: "fun f() { work() }\n"})

        over, _ = guard.check(dirty, 0, visible_budget=0)
        stale, _ = guard.check(clean, 0, visible_budget=1)

        self.assertTrue(over, "a new visible exception site must fail the gate")
        self.assertTrue(stale, "a visible-exception budget above the real count must fail")

    def test_raw_error_state_ratchet_fails_both_directions(self) -> None:
        dirty = build({PLATFORM: "fun f() { ErrorState(message = \"failed\") }\n"})
        clean = build({PLATFORM: "fun f() { work() }\n"})

        over, _ = guard.check(dirty, 0, raw_error_budget=0)
        stale, _ = guard.check(clean, 0, raw_error_budget=1)

        self.assertTrue(over, "a raw ErrorState message must fail the gate")
        self.assertTrue(stale, "a raw-ErrorState budget above the real count must fail")


if __name__ == "__main__":
    unittest.main()
