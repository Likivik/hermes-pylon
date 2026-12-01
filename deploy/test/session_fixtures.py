#!/usr/bin/env python3
"""The chat fixture: many sessions, of realistic lengths, with the shapes the app renders.

Two things drive the design.

Length. Real sessions on this account run to a median of 129k prompt tokens and a p90 of 229k,
which is hundreds of messages. Two-turn sessions exercise neither the paging code nor the scroll
anchoring — the parts that only break when a list is long.

Shapes. A session of plain prose proves nothing about tool output, failures, streaming or images.
Every session is grown with text turns; the tool shapes are added afterwards by switching the stub
provider's script. It serves one script per process, so the switches are grouped, not interleaved.

The turns are real: `hermes -z` and `hermes --resume` against the gateway with the scripted
provider, so the message shapes are the gateway's own.
"""

from __future__ import annotations

import concurrent.futures
import json
import shlex
import subprocess

STATE_PATH = "/opt/data/pylon_seed_sessions.json"

# Longest first: the extremes start immediately, and the short sessions fill the tail of the run
# instead of queueing behind a 200-turn monster.
CATALOGUE: tuple[tuple[str, int], ...] = (
    ("Refactor the chat paging", 1000),
    ("Overnight build triage", 600),
    ("Room schema baseline", 80),
    ("Wasm boot guard", 70),
    ("Session rail design", 60),
    ("Gateway auth debugging", 30),
    ("Room migration plan", 28),
    ("Compose scroll anchoring", 25),
    ("Dev server proxy", 22),
    ("Release checklist", 20),
    ("Tailnet preview", 8),
    ("Ktlint failures", 8),
    ("Gradle cache in CI", 7),
    ("Podman pod notes", 7),
    ("Banner test investigation", 6),
    ("Markdown rendering", 6),
    ("Tool output collapse", 5),
    ("Emoji picker", 5),
    ("Image attachments", 4),
    ("Voice input", 4),
)

# Extra turns, grouped by provider script so the provider restarts once per group.
TOOL_TURNS: tuple[tuple[str, int, str], ...] = (
    ("long-tool", 5, "Show me the tail of the build log, all of it."),
    ("failing-tool", 4, "Run the failing command so I can see how errors render."),
    ("long-stream", 3, "Write the long answer, paragraph by paragraph."),
    ("image", 2, "Show me the screenshot you took earlier."),
)

PROMPTS: tuple[str, ...] = (
    "Walk me through what you changed in the last commit.",
    "Summarise the open questions from yesterday's notes.",
    "Give me the short version first, then the detail.",
    "What would break if we dropped this field?",
    "Draft the reply to that review comment.",
    "Compare the two approaches in a table.",
    "Which file owns that behaviour?",
    "Write the test that would have caught it.",
    "Explain it as if I had not read the code.",
    "Now do the same for the Android side.",
    "What is still missing before this is shippable?",
    "List the risks, ordered by how likely they are.",
    "Give me the command, not the explanation.",
    "Is that consistent with what the docs say?",
    "What did the last run actually print?",
    "Trim that down to five lines.",
)


def plan() -> list[tuple[str, int]]:
    return list(CATALOGUE)


def prompt_for(session_index: int, turn_index: int) -> str:
    return f"{PROMPTS[(session_index * 3 + turn_index) % len(PROMPTS)]} (turn {turn_index + 1})"


class Pod:
    """The podman surface the fixture needs; tests replace this."""

    def __init__(self, name: str) -> None:
        self.name = name

    def exec(self, command: str, timeout: int = 300, stdin: str | None = None) -> subprocess.CompletedProcess:
        return subprocess.run(
            ["podman", "exec", "-i", f"{self.name}-gateway", "sh", "-c", command],
            capture_output=True,
            text=True,
            timeout=timeout,
            input=stdin,
        )

    def provider(self, script: str) -> None:
        subprocess.run(
            ["deploy/test/pod.sh", "provider", script],
            check=True,
            capture_output=True,
            text=True,
        )

    def remember(self, ids: list[str]) -> None:
        self.exec(f"cat > {STATE_PATH}", stdin=json.dumps(ids))


def create_session(pod: Pod, list_ids, title: str, first_prompt: str) -> str:
    """Create one session, name it, and return its id.

    Creation is sequential on purpose: the CLI prints the answer, not the id, so the only way to
    learn which session was just created is to diff the listing around the call. Two in flight
    would make that ambiguous.
    """
    before = set(list_ids())
    result = pod.exec(f"timeout 240 hermes -z {shlex.quote(first_prompt)}", timeout=300)
    if result.returncode != 0:
        raise SystemExit(f"session create failed: {result.stderr[-300:]}")
    new = [sid for sid in list_ids() if sid not in before]
    if len(new) != 1:
        raise SystemExit(f"expected one new session, saw {len(new)}")
    session_id = new[0]
    pod.exec(f"hermes sessions rename {shlex.quote(session_id)} {shlex.quote(title)} 2>&1 | tail -1")
    return session_id


def grow(pod: Pod, session_id: str, index: int, turns: int) -> None:
    for turn in range(1, turns):
        result = pod.exec(
            f"timeout 240 hermes --resume {shlex.quote(session_id)} -z {shlex.quote(prompt_for(index, turn))}",
            timeout=300,
        )
        if result.returncode != 0:
            raise SystemExit(f"turn {turn} failed: {result.stderr[-200:]}")


def build(pod: Pod, list_ids, workers: int = 8) -> dict:
    """Build the whole fixture. Returns a summary; raises if any turn failed."""
    plans = plan()
    failures: list[str] = []

    pod.provider("markdown")
    sessions: list[tuple[str, int, int]] = []
    for index, (title, turns) in enumerate(plans):
        session_id = create_session(pod, list_ids, title, prompt_for(index, 0))
        sessions.append((session_id, index, turns))

    with concurrent.futures.ThreadPoolExecutor(max_workers=workers) as pool:
        running = {
            pool.submit(grow, pod, sid, index, turns): (sid, index)
            for sid, index, turns in sessions
        }
        for future in concurrent.futures.as_completed(running):
            sid, index = running[future]
            try:
                future.result()
            except SystemExit as exc:
                failures.append(f"{plans[index][0]}: {exc}")

    for script, count, prompt in TOOL_TURNS:
        pod.provider(script)
        for session_id, _index, _turns in sessions[:count]:
            result = pod.exec(
                f"timeout 240 hermes --resume {shlex.quote(session_id)} -z {shlex.quote(prompt)}",
                timeout=300,
            )
            if result.returncode != 0:
                failures.append(f"{session_id[:8]} ({script}): {result.stderr[-200:]}")

    pod.provider("markdown")
    pod.remember([sid for sid, _, _ in sessions])

    if failures:
        raise SystemExit("fixture incomplete: " + "; ".join(failures[:5]))
    return {"sessions": len(sessions), "turns": sum(t for _, _, t in sessions)}
