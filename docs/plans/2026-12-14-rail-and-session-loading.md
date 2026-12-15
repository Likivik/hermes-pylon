# Rail visibility and session loading — investigation, 2026-12-14

Not a plan, a report. Every claim below was read from `main` at `971a9603` (verified again after the
dev-server work). Nothing here is changed yet.

## 1. Why the rail is missing on mobile

**The rule, in full.** `ChatScreen` measures itself in a `BoxWithConstraints` and asks one function:

| width | pointer | mode |
|---|---|---|
| ≤ 0 (before first layout) | any | DRAWER |
| ≥ 840 dp | any | RAIL |
| 600–839 dp | fine | RAIL |
| 600–839 dp | coarse or unknown | DRAWER |
| < 600 dp | any | DRAWER |

So a phone in portrait is always DRAWER, by design, and in DRAWER the chat screen contains **no session
list at all** — the list lives in the app-level `ModalNavigationDrawer` (whose drag currently fires from anywhere on screen, not at the edge) and in the Sessions screen. That is
what "the rail is gone" looks like when the window is narrow: nothing replaces it inside chat.

**Two facts that make the current rule hard to defend.**

- `RailWidth` is **64 dp** — a pill strip of icon-sized cells, not a list. The KDoc in `ChatLayoutMode.kt`
  justifies the 840 dp threshold as "a rail only pays for itself at 300-odd dp", which no longer describes
  the component it gates. The reasoning was true of an earlier, wider rail.
- On wasm, `rememberFinePointer()` reads `mediaQuery { pointerPrecision }`. If the platform reports `Unknown`
  (which the code maps to coarse), every window between 600 and 839 dp loses the rail even on a desktop with
  a mouse. No test covers the browser's pointer report; the JVM tests inject the boolean.

**Consequence:** wanting the rail "on every size" is not a width tweak, it changes who owns the session
list on a phone. Either the rail becomes the list (and the drawer/Sessions screen becomes redundant in
chat), or the rail stays a desktop affordance and the phone keeps the drawer. There is no third option that
is not two lists in one screen.

## 2. Session loading — current, with stale remnants

The fetch path **was** rewritten and is not stale:

- `loadSessions()` sends the WS `session.list` RPC purely as a **trigger**; its rows are ignored on purpose
  ("the RPC round-trip stays as the trigger — the rest of the app still expects this handshake — but its rows
  are ignored: the rail's rows come from REST, which carries `last_active`").
- Rows come from `GET /api/sessions`, paged (`limit=100`, up to 3 pages), `order=recent`,
  `excludeSources=cron`, mapped by `railSessionOf(SessionInfo)`.
- Reconciliation is newest-wins via a monotonic token; a failure keeps the last-good rows and records the
  reason instead of blanking the rail.

Three remnants of the pre-rewrite shape are still in the tree:

1. `railSessions(raw: List<Map<String, Any?>>)` — the WS row mapper — survives with its own tests, and
   nothing calls it in production. Dead code that reads like the live path.
2. The WS `session.list` send is still issued on every `loadSessions()`, opening a round-trip whose reply is
   discarded. It exists only to satisfy a handshake the rest of the app no longer needs.
3. `ChatLayoutMode`'s KDoc still argues from the 300 dp rail.

## 3. The real defect: an empty list renders nothing

`applyRailUpdate(Loaded)` sets `railStatus = railLoadStatusOf(size, null)`, and `railLoadStatusOf(0, null)`
is `Empty`. `SessionRail` then does:

```kotlin
if (state.sessions.isEmpty()) {
    state.status.takeIf { it is RailLoadStatus.Unavailable }?.let { RailUnavailablePill(...) }
    return          // ← Empty and Loading fall through to here
}
```

So:

| state | what the rail draws |
|---|---|
| rows > 0 | the rail |
| failure with rows kept | the rail (last-good rows) |
| failure with no rows | a retry pill |
| **success with 0 rows** | **nothing** |
| **first load, still loading** | **nothing** |

A slow first load and a genuinely empty account are indistinguishable from "the feature was removed". There
is also no log on either path, so nothing in the console explains the absence.

## 4. What I would change, in order

1. Give `Empty` and `Loading` a body: a muted strip that says "No sessions yet" / a skeleton. One branch in
   `SessionRail`, one case in its test.
2. Log once when the rail is suppressed, with the status — the absence is currently invisible in logs.
3. Delete `railSessions(raw)` and its test, or document it as legacy if a gateway still needs it.
4. Decide the phone question before touching the threshold: rail everywhere means the chat screen owns the
   session list on every device, and the drawer stops being the phone's path to sessions.
5. Correct the `ChatLayoutMode` KDoc so the next reader is not reasoning about a 300 dp component.

## 5. What is not verified

- The actual `pointerPrecision` the wasm target reports on a real desktop browser. It needs a measurement,
  not a guess; the code path predicts `Unknown` → coarse.
- Whether the reader's gateway returns zero rows on `/api/sessions` (the shape of the bug) or rows that are
  all filtered as automations. Both end in `Empty`; the log line from item 2 would tell them apart.
