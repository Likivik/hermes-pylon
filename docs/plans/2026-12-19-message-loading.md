# Message loading redesign — plan, 2026-12-19

Scope: hermes-pylon client only. The hermes agent/gateway, its WS protocol and its REST API are **not
modified** (user constraint: never patch Hermes itself).

## Context

Chat history arrives from four cooperating sources: the local message cache, the `session.resume` ack's
`messages` snapshot, REST pages (`order=latest` + offset for the newest window, plain offset for older
pages), and the WS event stream for live paint — with a 5 s REST sync poll as a fourth tail writer.
State is spread across `ChatHistory` (reads, fences, jobs), `TranscriptController`/`TranscriptReducer`
(state writes), `ChatHistoryLoader` (the two REST reads) and `ChatViewModel` (`latestPaging`,
`loadedMessageOffset`, cache retirement). Paging is size-based: `MESSAGE_PAGE_SIZE = 150`,
`OLDER_PAGE_OVERLAP = 3`, seam bookkeeping in `FirstPagePlan.kt` / `OlderPageRequest.kt` / `SyncRequest.kt`.

Consequences observed in code:

1. **Unread badge inflation.** The scroll-to-bottom FAB badge accumulates
   `pendingCount += messages.size - lastMessageCount` while the reader is scrolled up. Loading an older
   page (150 prepended rows) inflates the badge as if 150 unread messages had arrived.
2. **No joinable identity across sources.** Every source pair needs bespoke merge/seam logic:
   the `latest`-vs-offset duality, 3-row overlap arithmetic, `activeCacheMessageIds` retirement.
3. **Peer writers.** The 5 s REST poll and the WS stream both write the tail; a standing race class.

Reference implementations studied (2026-12-19): hermes-webui pages a growing tail window (30 → server
ceiling 500) and then switches to `msg_before` backward pages keyed by the oldest absolute index; its
"new message" cue is a **boolean**, so older prepends cannot inflate it; it prefetches older pages near
the top and restores the viewport by first-visible-row anchor. The Hermes CLI/TUI reads the store
directly over its own JSON-RPC (no REST), hydrates the lineage only if it fits `max_resume_messages`
(else tip only) and caps the in-memory transcript at 800 rows — no paging at all. The Hermes Webapp
chat is a TUI in xterm over a PTY socket; no message list exists. Only pylon has a badge; webui is the
model for paging mechanics, pylon's own FAB design stays.

## Key availability (verified, 2026-12-19)

- **REST rows carry a stable id.** `SessionMessage` has `message_uid` (the store's durable identity,
  survives compaction) and `id` (SQLite rowid). Every REST path — newest window, older pages — gets both.
- **Resume payload carries `row_id`** for at least some rows; `parseResumeMessages` already prefers
  `sessionId-row-<n>` over the positional fallback (`resume-<session>-<index>`) when present.
- **WS frames carry no message id.** `MessageStart`/`MessageToken`/`MessageComplete`/`MessageDone` have
  only text and session id. A finalized streamed reply therefore cannot key directly to the server row;
  it keys by fingerprint until the next authoritative REST read confirms it (dedup risk below).

## Design

One keyed transcript log; one REST paged reader; WS live-only; unread derived from a last-seen key.

### D1. Keyed transcript log

- Every `ChatMessage` carries a stable `key`. Server-provided `message_uid`/`row_id` where available;
  otherwise a deterministic synthetic key from origin + session + position, which never joins across
  sources.
- The transcript is an ordered key-indexed structure. All sources upsert **by key** — idempotent.
  `TranscriptMerge.join` (already key-based, `MergePlacement.AppendNewer`) becomes the only merge
  primitive; the 3-row overlap arithmetic and `returned − overlap` bookkeeping are deleted.
- Page continuity is verified by checking that a fetched page's edge keys meet the log's edge; on drift
  (a gap), re-anchor with a fresh read instead of repairing offsets.

### D2. One REST paged reader

- A single component owns every REST history read: first window, older pages, catch-up, and
  `message_count`. Nothing else calls `ChatHistoryLoader`.
- Its API is key-addressed: `newestWindow(limit)`, `older(limit)` (rows before the current oldest key),
  `after(key, limit)` (catch-up), `count()`. Internally it still speaks `order=latest&offset=` — the
  translation is private, no server change.
- The reader keeps two edge cursors (oldest/newest loaded key) plus `hasOlder` (from `message_count`
  and window fullness). `latestPaging` and `loadedMessageOffset` arithmetic are deleted.
- Every in-flight read carries a generation; stale responses are dropped (the existing fence pattern).

### D3. Cache tiers hydrate, never compete

- Open ladder stays: local cache → resume snapshot → first authoritative REST read.
- Cache/resume rows enter the log by key but are marked provisional; the first authoritative read
  **replaces** the provisional span it covers instead of merging as a peer.
- `activeCacheMessageIds` retirement collapses into "authoritative rows supersede provisional rows
  with the same key".

### D4. WS is live-only; poll is fallback

- WS keeps control (submit/interrupt/resume), token deltas, tool progress, approvals. A streaming reply
  is one pending entry, keyed at finalize — it counts as exactly one message.
- The 5 s REST sync poll runs **only while the WS is disconnected**. While WS is up, catch-up via
  `after(key, limit)` runs on reconnect, not on a timer.
- Because WS finalizations key by fingerprint, dedup risk at the REST seam is real: two fingerprints
  (same role, content, timestamp) collide, or one misses. Mitigation: WS-finalized rows stay
  non-provisional (a refresh already in flight must not drop a reply that arrived after it started);
  the next authoritative read joins them through the merge's content seam (local row meeting its
  stored copy), so a wrong fingerprint still heals without losing live rows.

### D5. Derived unread

- State gains `lastSeenKey`, updated whenever the reader is at/following the bottom.
- Badge = number of keyed messages newer than `lastSeenKey`. Older prepends sit behind `lastSeenKey`
  by construction and cannot change it. A streamed reply counts once, at key time. Tap →
  `resumeFollowing()` → `lastSeenKey` advances. "99+" cap and FAB visibility rules unchanged.
- The count-delta accumulation in `ChatScrollController.onTailChanged` is deleted.

## Rollout

Slices, each shippable and test-covered (fake `ChatGateway` + `ScriptedGateway`):

1. **Key plumbing (D1):** add `key` to `ChatMessage`, thread it through `ServerMessageMapper`,
   `parseResumeMessages` and the cache read; key-based upsert behind `TranscriptMerge.join`.
   Tests: same-message re-delivery across sources dedupes.
2. **Badge fix first (D5, minimal):** derive the badge from the tail position of the last older
   prepend (or `lastSeenKey` alone) so older pages stop counting. Smallest user-visible win;
   can ship before the rest.
3. **Reader extraction (D2):** wrap `ChatHistoryLoader`; migrate first-load + older-load; delete
   `latestPaging`/offset arithmetic. Tests: `FirstPagePlanTest`/`OlderPageRequestTest`/
   `HistoryPagingTest` rewritten against the reader; seam tests (gap, overlap, drift).
4. **Sync demotion (D4):** gate the 5 s poll on WS-down; reconnect catch-up. Tests: WS-up → no poll;
   WS-down → poll; reconnect → one catch-up read.
5. **Cache-tier precedence (D3):** provisional marking + authoritative replace. Tests: provisional
   rows never survive as peers of authoritative rows.
6. **Polish (optional):** older-page prefetch near the top (~600 px / 1.5 viewports, webui pattern);
   viewport anchor restore on prepend (extend `captureAnchorOffset`).

Slices 3–5 are independent of each other once 1 lands.

## Risks

- **Fingerprint keys on the WS seam** (verified limitation): dedup at finalize is heuristic. The
  authoritative-read replacement in D3/D4 makes a wrong fingerprint self-healing, but the plan accepts
  one transient duplicate-or-miss window per streamed reply.
- **Ordering vs identity:** forks/compaction can reorder keys relative to delivery order. Keys
  identify, they never sort; order stays server-delivered sequence within a page.
- **Regression surface:** `ChatHistory` fences, `TranscriptClaim`, generation/owner-token machinery
  guard late answers crossing session switches. The reader reuses those fences rather than new ones.
- **Sync demotion:** if WS misses events with no replay, a WS-only tail can drift. Reconnect catch-up
  is mandatory in slice 4; the poll stays as a dead-man's-switch with a low floor.

## Design check

TLA+ model of the protocol skeleton: `docs/design/tla/MessageLoading.tla` (TLC 1.8.0). Safety only —
"eventually catches up" is out of scope. Bounds: 4 server keys, page 2, 2 concurrent reads, 2 session
switches. Sources modelled: server appends (environment), WS delivery of the next key (provisional),
and fenced reads (first / older / catch-up). Reads survive a session switch; the generation fence is
the only thing rejecting them. Unread is a state variable **recomputed as a derived value** after every
row-adding action — `badge = |{k loaded : k > lastSeen}|` — which is the D5 rule made executable.

Invariants: no duplicate keys; provisional never coexists with authoritative for one key; every row
carries the current generation; loaded span gap-free; no keys beyond the server's newest; badge equals
derived unread.

Outcomes (2026-12-19):

- **Base spec: no violation found** at the stated bounds (13,500 states generated, 3,900 distinct,
  depth 21). Bounded check, not a proof.
- **Mutation 1 (badge = accumulating counter, the shipped bug): `BadgeCorrect` violated**, shortest
  trace: first load seeds keys {1,2,3} with `lastSeen = 3`; `StartOlder` + `ResolveOlder` prepend
  older rows behind `lastSeen`; badge climbs to 1 while derived unread is 0 — the FAB inflation,
  reproduced.
- **Mutation 2 (generation fence dropped): `FencedGeneration` violated** — a read minted for session
  gen 1 resolves after a session switch and paints its rows into the gen-2 transcript.

The model also forced two design clarifications now reflected above: an authoritative read over
existing rows must fetch the **contiguous newer span** (a newest-window read over a hydrated cache
opens a seam gap — D1's re-anchor rule), and every row-adding source must recompute unread from the
key set rather than tally increments (any per-source tally double-counts or misses).

## Verification

- Unit: key-upsert dedupe across all source pairs; seam verification (overlap/gap/drift); reader
  paging (first/older/after/count); badge derivation (older-prepend leaves badge unchanged — regression
  for the current bug; streamed reply counts once; clears at bottom; 99+ cap).
- `ScriptedGateway` e2e: open with cache; open with resume snapshot; older page while scrolled up;
  WS-down poll; WS-reconnect catch-up.
- Manual matrix: long session (>600 rows) paging several pages; short session (<150 rows, no
  `hasOlder`); session with compacted lineage.
- Invariant: `TranscriptPagingInvariantTest` stays green throughout; no change to the hermes-agent repo.
