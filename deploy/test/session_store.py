#!/usr/bin/env python3
"""Build the chat fixture from the store side, keeping one real tool turn as a guard.

The split: transcripts are written straight into the gateway's `state.db` in a second, because the
app's job is to load and scroll them; and one genuine tool turn per shape still goes through the
gateway, because the store can drift and a renderer that only ever sees our rows would not notice.

`store_writer.py` runs inside the pod. This module plans, ships it, and checks the result.
"""

from __future__ import annotations

import json
import shlex
import subprocess
import time

import session_fixtures as fixtures

WRITER = "deploy/test/store_writer.py"
REMOTE = "/tmp/pylon_store_writer.py"

# One session takes the real turn for each shape: the guard that our rows still match what the
# gateway writes when it does the work itself.
GUARDS: tuple[tuple[str, str], ...] = (
    ("long-tool", "Show me the tail of the build log, all of it."),
    ("failing-tool", "Run the failing command so I can see how errors render."),
)


def build(pod: fixtures.Pod, list_ids, remember) -> dict:
    """Create each session for real, then fill it from the store side, then prove two shapes."""
    pod.provider("markdown")
    sessions: list[dict] = []
    for index, (title, turns) in enumerate(fixtures.plan()):
        session_id = fixtures.create_session(pod, list_ids, title, fixtures.prompt_for(index, 0))
        sessions.append({"id": session_id, "title": title, "turns": turns})

    branch = {
        "session_id": sessions[0]["id"],
        "parent_session_id": sessions[1]["id"],
        "first_message": "2026 branch seed",
    }
    payload = json.dumps(
        {
            "sessions": sessions,
            "branch": branch,
            "excluded_session": {"session_id": sessions[2]["id"]},
            "zero_message_session": {
                "session_id": sessions[-1]["id"],
                "title": f"Empty seed session {sessions[-1]['id'][-6:]}",
            },
            "seed": 7,
        }
    )
    source = open(WRITER, encoding="utf-8").read()
    pod.exec(f"cat > {REMOTE}", stdin=source)
    result = pod.exec(f"python3 {REMOTE} {shlex.quote(payload)}", timeout=900)
    if result.returncode != 0:
        raise SystemExit(f"store writer failed: {result.stderr[-400:]}")
    written = json.loads(result.stdout)["result"]

    # A writer that silently writes nothing is the failure this fixture has already produced once:
    # the sessions existed, every title was right, and each transcript held two messages.
    zero_id = sessions[-1]["id"]
    landed = counts(pod, [s["id"] for s in sessions])
    short = [
        s
        for s in sessions
        if landed.get(s["id"], 0) < (0 if s["id"] == zero_id else s["turns"] * 2)
    ]
    if short:
        raise SystemExit(
            "transcripts missing after the write: "
            + ", ".join(f"{s['title']} ({landed.get(s['id'], 0)}/{s['turns'] * 2})" for s in short[:5])
        )

    # The gateway caches transcripts in memory. Rows written behind its back are invisible until it
    # restarts: the session shows its title and an empty pane, which reads like a broken app.
    restart_gateway(pod)

    failures: list[str] = []
    # The guards resume a session for real, and a resumed session gets compacted: the store keeps
    # the rows but marks them inactive, and the app then shows a short history. So the guard runs on
    # the shortest session, never on the long ones the paging audit needs.
    guard_target = min((s for s in sessions if s["id"] != zero_id), key=lambda s: s["turns"])["id"]
    for script, prompt in GUARDS:
        pod.provider(script)
        turn = pod.exec(
            f"timeout 240 hermes --resume {shlex.quote(guard_target)} -z {shlex.quote(prompt)}",
            timeout=300,
        )
        if turn.returncode != 0:
            failures.append(f"{script}: {turn.stderr[-200:]}")
    pod.provider("markdown")
    remember([s["id"] for s in sessions])

    if failures:
        raise SystemExit("guards failed: " + "; ".join(failures))
    return {"sessions": len(sessions), "messages": written["messages"],
            "seconds": written["seconds"]}


def restart_gateway(pod: fixtures.Pod) -> None:
    subprocess.run(["podman", "restart", f"{pod.name}-gateway"], check=True, capture_output=True)
    deadline = time.time() + 90
    while time.time() < deadline:
        probe = subprocess.run(
            ["curl", "-s", "-o", "/dev/null", "-w", "%{http_code}", "--max-time", "3",
             "http://127.0.0.1:19119/api/status"],
            capture_output=True, text=True,
        )
        if probe.stdout.strip() == "200":
            return
        time.sleep(2)
    raise SystemExit("gateway did not come back after the restart")


def counts(pod: fixtures.Pod, ids: list[str]) -> dict:
    """Row counts straight from the store, so a claim about size is checkable."""
    query = (
        "import sqlite3,json,sys;"
        "con=sqlite3.connect('file:/opt/data/state.db?mode=ro',uri=True);"
        "ids=json.loads(sys.argv[1]);"
        "print(json.dumps({i: con.execute('select count(*) from messages where session_id=?',(i,)).fetchone()[0] for i in ids}))"
    )
    result = pod.exec(f"python3 -c {shlex.quote(query)} {shlex.quote(json.dumps(ids))}", timeout=120)
    if result.returncode != 0:
        raise SystemExit(f"count failed: {result.stderr[-200:]}")
    return json.loads(result.stdout)
