#!/usr/bin/env python3
"""Write a finished transcript straight into the gateway's session store. Runs inside the pod.

Why this exists: a turn costs ~2s of process startup, and a 1000-turn session is 35 minutes of
waiting for a transcript that could be written in a second. The transcript is the product here —
the app's job is to load and scroll it, not to have produced it.

The shapes are not invented. `messages` rows are written with the columns the gateway writes and
let its own triggers fill the rest (`message_uid`, `display_order`, FTS). Tool calls use the same
`tool_calls` JSON and `role='tool'` result rows the gateway produces, so what the UI renders is the
real shape. One genuine tool turn per shape is still run through the gateway afterwards, as a guard
that the shape has not drifted.

    python3 store_writer.py '{"sessions": [{"title": "...", "turns": 1000}], "seed": 7}'
"""

from __future__ import annotations

import json
import os
import random
import sqlite3
import sys
import time

DB = os.environ.get("PYLON_STORE", "/opt/data/state.db")

QUESTION = (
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

ANSWER_MARKDOWN = """## Short version

The change is three lines in `{module}`. Everything else is fallout.

| Step | File | Effect |
|---|---|---|
| 1 | `{module}` | joins the page before writing |
| 2 | `HermesDatabase` | version bumped, no migration |
| 3 | `serve.py` | proxies `/api` and `/auth` |

```kotlin
private fun join(page: List<Row>, older: List<Row>): List<Row> =
    (older + page).distinctBy {{ it.id }}
```

> The store cannot dedupe on its own: the primary key is the id, and an id carries a timestamp.

See [the issue](https://github.com/Likivik/hermes-pylon/issues/298) for the re-enable steps.
"""

ANSWER_CODE = """Here is the smallest version that works:

```python
def plan(offset: int, loaded: int, page: int) -> tuple[int, int]:
    start = max(0, offset - 3)
    return start, min(page, max(1, loaded - start))
```

Three things to notice:

1. `start` may be earlier than `offset`: three rows overlap on purpose.
2. `limit` shrinks as the window approaches zero.
3. Nothing here knows about the UI, which is why it is testable.
"""

ANSWER_TABLE = """| Case | Loaded | Round trip | What the user sees |
|---|---|---|---|
| first open | 0 | 150 | spinner, then the newest page |
| scroll up | 150 | 150 | the list holds position |
| top | 150 | 0 | "start of conversation" |
| switch | cached | 0 | transcript instantly, refresh behind it |
"""

ANSWER_LIST = """The risks, in the order I would worry about them:

- The anchor restore runs after the new page lands; if it runs before, the list jumps.
- `captureAnchorOffset` reads a lazy list that may not have composited yet.
- A failed page leaves the armed flag set, so the next scroll re-asks immediately.
- Deep links land on the newest page, never on the middle.
"""

ANSWER_LONG = "## The long version\n\n" + "\n\n".join(
    f"Paragraph {i}: the transcript is long on purpose. Scrolling, anchoring and paging only "
    f"break when there is something far away to scroll to, and one screen of text proves nothing."
    for i in range(1, 13)
)


def message_pair(rng: random.Random, index: int, title: str):
    """One user turn and the assistant's answer, in the shapes the app has to render."""
    question = rng.choice(QUESTION)
    kind = index % 10
    if kind == 3:
        answer = ANSWER_CODE
    elif kind == 6:
        answer = ANSWER_TABLE
    elif kind == 8:
        answer = ANSWER_LIST
    elif kind == 9:
        answer = ANSWER_LONG
    else:
        answer = ANSWER_MARKDOWN.format(module=f"{title.lower().replace(' ', '_')}.kt")
    return question, answer


def tool_pair(rng: random.Random, index: int):
    """An assistant tool call and its result row, exactly as the gateway stores them."""
    call_id = f"call_seed_{index:05d}"
    command = "printf 'x\\n' | head -200" if index % 2 == 0 else "exit 1"
    tool_calls = json.dumps([
        {
            "id": call_id,
            "call_id": call_id,
            "response_item_id": f"fc_seed_{index:05d}",
            "type": "function",
            "function": {"name": "terminal", "arguments": json.dumps({"command": command})},
        }
    ])
    if index % 2 == 0:
        output = json.dumps({"output": "\n".join(f"line {i} of tool output" for i in range(1, 201)),
                             "exit_code": 0, "error": None})
    else:
        output = json.dumps({"output": "", "exit_code": 1,
                             "error": "Command failed with exit code 1"})
    return tool_calls, call_id, output


def write(payload: dict) -> dict:
    """Append the rest of each transcript to a session the gateway itself created.

    The session row is not ours: it is written by a real turn, so every profile, billing and
    runtime column is the gateway's own. Only the messages are ours, and they go in through the
    same columns the gateway uses, letting its triggers fill uid, order and FTS.
    """
    rng = random.Random(payload.get("seed", 7))
    con = sqlite3.connect(DB, timeout=30)
    con.execute("pragma busy_timeout=20000")
    started = time.time()
    written = 0

    for spec in payload["sessions"]:
        sid = spec["id"]
        title = spec["title"]
        turns = int(spec["turns"])
        existing = con.execute(
            "select count(*), coalesce(max(timestamp), 0) from messages where session_id=?",
            (sid,),
        ).fetchone()
        have, last_ts = existing
        # A session is a handful of turns already; the rest are timestamps walking forward.
        stamp = max(last_ts, time.time() - turns * 60)
        tools = 0
        for turn in range(have // 2, turns):
            question, answer = message_pair(rng, turn, title)
            stamp += 60
            con.execute(
                "insert into messages (session_id, role, content, timestamp) values (?,?,?,?)",
                (sid, "user", question, stamp),
            )
            con.execute(
                "insert into messages (session_id, role, content, timestamp) values (?,?,?,?)",
                (sid, "assistant", answer, stamp + 20),
            )
            written += 2
            if turn % 25 == 7:
                tool_calls, call_id, output = tool_pair(rng, turn)
                con.execute(
                    "insert into messages (session_id, role, content, tool_calls, timestamp) values (?,?,?,?,?)",
                    (sid, "assistant", None, tool_calls, stamp + 30),
                )
                con.execute(
                    """insert into messages (session_id, role, tool_name, tool_call_id, content, timestamp)
                       values (?,?,?,?,?,?)""",
                    (sid, "tool", "terminal", call_id, output, stamp + 35),
                )
                written += 2
                tools += 1
        total = con.execute("select count(*) from messages where session_id=?", (sid,)).fetchone()[0]
        con.execute(
            "update sessions set message_count=?, last_activity_at=?, tool_call_count=tool_call_count+? where id=?",
            (total, stamp, tools, sid),
        )

    branch = payload.get("branch")
    if branch:
        sid = branch["session_id"]
        parent = branch["parent_session_id"]
        row = con.execute("select model_config from sessions where id=?", (sid,)).fetchone()
        config = json.loads(row[0] or "{}") if row and row[0] else {}
        config["_branched_from"] = parent
        con.execute(
            "update sessions set model_config=?, parent_session_id=?, pinned=1, "
            "source='local', created_source='local' where id=?",
            (json.dumps(config), parent, sid),
        )
        first_message = branch.get("first_message")
        if first_message:
            con.execute(
                """update messages set content=?
                   where id = (select id from messages
                               where session_id=? and role='user'
                               order by timestamp asc, id asc limit 1)""",
                (first_message, sid),
            )

    excluded = payload.get("excluded_session")
    if excluded:
        sid = excluded["session_id"]
        origin = {
            "platform": "telegram",
            "chat_id": "-1000000000000",
            "chat_name": "Seed excluded chat",
            "chat_type": "group",
            "user_id": "seed",
            "user_name": "Seed",
            "thread_id": None,
            "chat_topic": None,
        }
        con.execute(
            "update sessions set source='telegram', created_source='telegram', "
            "chat_id=?, chat_type='group', user_id='seed', "
            "session_key=?, origin_json=? where id=?",
            (
                "-1000000000000",
                "agent:main:telegram:group:-1000000000000:1",
                json.dumps(origin),
                sid,
            ),
        )

    zero = payload.get("zero_message_session")
    if zero:
        sid = zero["session_id"]
        con.execute("delete from messages where session_id=?", (sid,))
        con.execute(
            "update sessions set message_count=0, tool_call_count=0, title=?, "
            "title_source='user', source='local', created_source='local', "
            "parent_session_id=NULL, pinned=0 where id=?",
            (zero.get("title", f"Empty seed session {sid[-6:]}"), sid),
        )

    con.commit()
    con.close()
    return {"messages": written, "seconds": round(time.time() - started, 2)}


if __name__ == "__main__":
    payload = json.loads(sys.argv[1])
    result = write(payload)
    print(json.dumps({"result": result, "ids": [s.get("id") for s in payload["sessions"]]}))
