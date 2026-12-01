#!/usr/bin/env python3
"""The catalogue is the fixture's contract: enough sessions, long enough, every shape present.

These tests never touch podman. They pin the shape of the plan and the order of the provider
switches, because both are easy to break silently: a catalogue that drifts back to four turn
sessions, or a build that forgets to switch scripts, still "works" and seeds nothing useful.
"""

from __future__ import annotations

import subprocess
import unittest

import session_fixtures as fixtures


class CatalogueTest(unittest.TestCase):
    def test_at_least_twenty_sessions(self) -> None:
        self.assertGreaterEqual(len(fixtures.plan()), 20)

    def test_titles_are_unique_and_readable(self) -> None:
        titles = [title for title, _ in fixtures.plan()]
        self.assertEqual(len(titles), len(set(titles)))
        for title in titles:
            self.assertGreater(len(title), 3)

    def test_a_few_sessions_are_extremely_long(self) -> None:
        long_ones = [turns for _, turns in fixtures.plan() if turns >= 150]
        self.assertGreaterEqual(len(long_ones), 2, "paging needs sessions far past one page")

    def test_every_shape_is_seeded(self) -> None:
        scripts = [script for script, _, _ in fixtures.TOOL_TURNS]
        for expected in ("long-tool", "failing-tool", "long-stream", "image"):
            self.assertIn(expected, scripts)

    def test_prompts_differ_between_turns(self) -> None:
        first = fixtures.prompt_for(0, 0)
        second = fixtures.prompt_for(0, 1)
        self.assertNotEqual(first, second)


class FakePod:
    """Records calls and pretends the gateway grows a session per `hermes -z`."""

    def __init__(self) -> None:
        self.calls: list[str] = []
        self.scripts: list[str] = []
        self.remembered: list[str] = []
        self.ids: list[str] = []

    def exec(self, command, timeout=300, stdin=None):
        self.calls.append(command)
        if "hermes -z " in command:
            self.ids.append(f"local-{len(self.ids):04d}")
        return subprocess.CompletedProcess(args=command, returncode=0, stdout="ok", stderr="")

    def provider(self, script: str) -> None:
        self.scripts.append(script)

    def remember(self, ids) -> None:
        self.remembered = list(ids)


class BuildTest(unittest.TestCase):
    def test_build_creates_and_names_every_session(self) -> None:
        pod = FakePod()
        summary = fixtures.build(pod, lambda: list(pod.ids), workers=4)
        expected = fixtures.plan()
        self.assertEqual(summary["sessions"], len(expected))
        renames = [c for c in pod.calls if "sessions rename" in c]
        self.assertEqual(len(renames), len(expected))
        for title, _ in expected:
            self.assertTrue(any(title in call for call in renames), f"{title} never applied")

    def test_provider_is_switched_per_shape_and_restored(self) -> None:
        pod = FakePod()
        fixtures.build(pod, lambda: list(pod.ids), workers=4)
        self.assertEqual(pod.scripts[0], "markdown")
        self.assertEqual(pod.scripts[-1], "markdown", "the provider must be left usable")
        for script, _, _ in fixtures.TOOL_TURNS:
            self.assertIn(script, pod.scripts)

    def test_sessions_are_remembered_for_the_next_run(self) -> None:
        pod = FakePod()
        fixtures.build(pod, lambda: list(pod.ids), workers=4)
        self.assertEqual(len(pod.remembered), len(fixtures.plan()))

    def test_a_failed_turn_is_reported_not_swallowed(self) -> None:
        class Failing(FakePod):
            def exec(self, command, timeout=300, stdin=None):
                result = super().exec(command, timeout, stdin)
                if "hermes --resume" in command:
                    return subprocess.CompletedProcess(
                        args=command, returncode=1, stdout="", stderr="boom"
                    )
                return result

        pod = Failing()
        with self.assertRaises(SystemExit) as caught:
            fixtures.build(pod, lambda: list(pod.ids), workers=2)
        self.assertIn("fixture incomplete", str(caught.exception))


if __name__ == "__main__":
    unittest.main()


class WriterShapeTest(unittest.TestCase):
    """The rows we write must be the rows the gateway writes, or the UI proves nothing."""

    def test_tool_rows_pair_up(self) -> None:
        import json
        import random

        import store_writer

        tool_calls, call_id, output = store_writer.tool_pair(random.Random(1), 7)
        parsed = json.loads(tool_calls)
        self.assertEqual(parsed[0]["id"], call_id)
        self.assertEqual(parsed[0]["function"]["name"], "terminal")
        self.assertIn("output", json.loads(output))

    def test_answers_vary_in_shape(self) -> None:
        import random

        import store_writer

        rng = random.Random(3)
        answers = {store_writer.message_pair(rng, index, "Title")[1][:20] for index in range(10)}
        self.assertGreaterEqual(len(answers), 3, "a transcript of one shape tests one path")

    def test_every_answer_carries_markdown(self) -> None:
        import random

        import store_writer

        rng = random.Random(5)
        for index in range(10):
            _question, answer = store_writer.message_pair(rng, index, "Title")
            self.assertTrue(any(token in answer for token in ("```", "|", "- ", "##")), answer[:40])
