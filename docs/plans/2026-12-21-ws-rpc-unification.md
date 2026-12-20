# WS-RPC unification, stage two: one typed door to the gateway

Plan written 2026-12-21 against the running gateway env
`v5dbgpbxryhdh1l4llmngbkywv6pibqb` (Hermes Agent v1.0.6 deployment, read-only introspection of
`tui_gateway.contracts.registry` and `gateway/` handler sources). Inventory numbers were re-derived
from the code that day and must be regenerated after every `hermes update` (the snapshot generator
from the 2026-12-20 plan does this for params; stage 2 extends it).

Predecessor: `docs/plans/2026-12-20-ws-rpc-contracts.md` (typed corrections, refusal policy,
drift snapshot, canonical prompts). That work is merged; this plan covers what it left open.

## 0. Verified inventory (2026-12-21, env v5dbg…)

Gateway registries (imported from the installed env, not read from docs):

- `METHODS` (legacy dispatch): ~250 verbs. Everything pylon sends that is NOT canonical lives here.
- `CANONICAL_METHODS`: ~60 verbs with pydantic params (`extra="forbid"`). `canonical_param_problems`
  refuses unknown keys; for verbs that are also legacy shared methods it exempts *missing* keys —
  value/authority checks stay in handlers (this is why the redirect bug surfaced in
  `session_busy_controls.correct`, not the validator).
- `sudo.respond` / `secret.respond` / vault prompts are **not RPC methods in either registry**:
  they are server→client request frames (`PERSON_METHODS` in `gateway/session_prompt_hooks.py`)
  answered with a JSON-RPC response frame (or `clarify.lock` for batch clarify).
- `approval.cancel` is registered in **neither** registry: the gateway has no dispatcher for it.
  Cancel works today only through the approval server-request frame (a `deny` response frame); a
  bare `approval.cancel` RPC is method-not-found.
- `auth.check` / `gateway.status` are registered in neither registry; pylon never sends them
  (auth goes over HTTP), so their constants are dead code.

Pylon today (grepped 2026-12-21):

- 38 `WsMethods` constants; method strings also appear inline at call sites.
- Typed `RpcEndpoint`s exist for exactly 6 verbs: prompt.submit, session.interrupt,
  session.redirect, session.steer, clarify.respond, approval.respond (params side; result side
  typed for corrections and prompt answers).
- Every other send builds a raw `Map<String, Any>` at its call site; the drift test only walks the
  6 typed endpoints.
- Inbound: `EventParser` decodes 32 event types with hand-rolled key reads; only the prompt events
  (`approval.request` / `clarify.request` / settled/expire) carry contract-verified shapes.
- Transport call sites: 35 across shared/ui; 6 of them go through typed params, the rest pass raw
  maps or use the dedicated typed helpers.
- Transport disciplines that must survive any refactor: fire-and-forget `send` (queued + retry on
  reconnect), awaited `request`, foreground-bound `requestForConnection` /
  `requestForProfileConnectionAwaited`, `privilegedRequest` (binding-validated, injected
  session/request ids), `respondToServerRequest` (response frames), the resume fence, replay
  dedup, and the optimistic-send pipeline.

## 1. Design

### A. Typed endpoints are the only door

Every verb pylon sends gets a `RpcEndpoint<P, R>` in `RpcContracts.kt` — params and result both
typed, declared once, next to `WsMethods`. `WsMethods` stops being an API: it keeps only the
canonical string constants the endpoints reference. Raw `Map<String, Any>` params builders are
deleted call site by call site.

Target registry per verb: canonical where canonical, legacy otherwise (see table). Legacy verbs get
plain data-class params too — they just don't enter the canonical drift snapshot.

### B. One facade, four doors preserved

`GatewayRpc` (new, `data/ws/rpc/`) exposes exactly the disciplines that exist today, so no call
site can accidentally cross a safety boundary:

- `fireAndForget(endpoint, params, onSent)` → today's `send` (queue + reconnect retry).
- `await(endpoint, params, timeout)` → today's `request`.
- `bound(endpoint, connectionBinding, params)` → today's `requestForConnection` (fail-closed on
  socket/profile/generation change).
- `answerFrame(serverRequestBinding, result)` → today's `respondToServerRequest`.

`privilegedRequest` survives only for the person-frame fallback path and shrinks to it. The facade
is a thin rename-and-route: the queue/await/fence/replay machinery in `HermesWsClient` is untouched
in the first stages. `ChatTransport` keeps its shape; its `send`/`request` overloads take endpoints.

### C. Profile on every canonical call

Canonical params carry an optional `profile`. Today pylon omits it and the gateway falls back to
the selected profile. Decision: typed params include `profile` and the transport injects the
selected profile id, so a future multi-profile connection cannot silently misroute. Verified safe:
omitted == selected today, so injecting the same value changes nothing on the wire for this
gateway.

### D. Typed server frames and typed events

- Server→client frames (`sudo`, `secret`, `vault.*`, `clarify`, `approval`): typed frame models in
  `data/ws/rpc/frames.kt` with result payloads; `ChatServerRequests` parses through them instead of
  raw maps. The `respondToServerRequest` results get typed builders.
- Inbound events: contract-critical events get typed decoders with generated fixtures — prompt
  events (`approval.request`, `clarify.request`, `*.settled`, `*.expire`), snapshot/replay
  (`session.snapshot`, replay batches), turn lifecycle (`message.*`, `turn.*`). Cosmetic ones
  (status updates, metrics acks) stay `Map` payloads on purpose.
- The snapshot generator (`tools/gen-rpc-fixtures.py`) grows an `--events` mode that walks the
  gateway's publish sites; the drift test extends from params-only to params + results + events.

### E. Optimistic-send retry chip (last open pillar from the 12-20 plan)

State machine per sent user text: `Pending → Acknowledged | Refused(code) | Superseded`.
On `Refused`: the refusal policy table decides; `FallbackPrompt` is corrections-only (already
built). Every other refusal keeps the bubble with a "Not delivered — retry" chip that resends the
exact same typed params. Invariant: no code path discards user text. Non-correction verbs that can
be safely resent get a `retryable = true` row in the policy table (reads and idempotent mutations
only; prompt.submit resends only if no receipt event arrived).

## 2. Method-by-method targets (verified against the dump)

| Verb | Registry | Notes for typing |
|---|---|---|
| prompt.submit | canonical | typed; result shape must be captured in fixtures |
| session.create / resume / list / info / events.since | canonical | typed |
| session.interrupt / redirect / steer | canonical | already typed |
| session.delete | canonical | typed |
| session.archive | legacy (`archived, session_key, …`) | legacy shape |
| session.branch | legacy (`count, idempotency_key, name`) | legacy shape |
| session.title | legacy (`title, voice_chat`) | legacy shape |
| session.status / close / usage / active_list | legacy | typed, legacy |
| config.set / get | canonical | typed |
| approval.respond | canonical | already typed |
| approval.cancel | **unregistered** | no endpoint; cancel stays a response-frame `deny` on the approval frame; the bare-RPC fallback is removed with a surfaced error |
| clarify.respond / clarify.lock | canonical | respond typed; lock typed when batch clarify returns |
| sudo / secret / vault.* | frames, not RPC | typed frames (D); pylon's no-binding `privilegedRequest` fallback for them hits method-not-found — replace with a surfaced error |
| command.dispatch / slash.exec | legacy | typed, legacy |
| projects.project_sessions / tree | legacy | typed, legacy |
| subagent.* | legacy | typed, legacy |
| session.events.stats / most_recent / set_hidden / workspace.move | legacy | typed when the UI needs them |
| auth.check / gateway.status | **unregistered**, never sent | delete the dead constants |
| client.capabilities / client.activity | legacy | typed when hello/handshake work lands |

Dead constants (counted 2026-12-21): of the 38 `WsMethods` entries, 2 are referenced nowhere
(`SESSION_HISTORY`, `SESSION_STATUS`); the rest are either passed to a send/request call (directly
or through a typed endpoint) or matched in reply handling. Delete unreferenced constants with their
verbs' migrations; keep the strings that event parsing or server frames reference.

## 3. Stages (one PR each)

- **Stage 0 — audit script.** Extend `tools/gen-rpc-fixtures.py` with an `audit` mode: for every
  method string in pylon, print registry presence, canonical keys, and pylon call-site shape.
  Checked into CI as an informational job. No behavior change.
- **Stage 1 — facade.** Add `GatewayRpc` delegating to the four existing paths; migrate
  `ChatTransport` to endpoints for the already-typed 6 verbs. Pure refactor, tests unchanged.
- **Stage 2 — read verbs.** Typed params + results for session list/info/resume/create and
  config.get/set; fixtures for their result shapes. Highest call-site count.
- **Stage 3 — session mutations.** delete/archive/branch/title/status/active_list/usage/events.since;
  `approval.cancel` typed with the legacy-only annotation.
- **Stage 4 — frames + person prompts.** Typed server frames; delete the unreachable
  `privilegedRequest` person fallbacks (surface an error instead); typed `clarify.lock`.
- **Stage 5 — events.** Typed decoders + generated fixtures for prompt, snapshot/replay, and turn
  lifecycle events; drift test extended.
- **Stage 6 — cleanup + retry chip.** Unreferenced constants removed; optimistic-send state machine and
  retry chip; policy table gains `retryable` rows.

## 4. Tests

- Drift test covers every typed endpoint (params + result serializers) against generated snapshots.
- Fixture round-trips for each new typed result and each typed event decoder.
- Facade tests: each discipline keeps its failure-closed semantics (bound paths refuse stale
  bindings; queue paths never carry approvals).
- Retry chip: refusal keeps text, retry resends byte-identical params, corrections keep the
  existing fallback tests green.

## 5. Resolved decisions (2026-12-21)

1. Target registry per verb = wherever the installed gateway registers it (table above); no
   cross-registry guessing.
2. Person prompts — sudo, secret, vault, and approval cancel — are frames, not RPCs; the
   unreachable bare-RPC fallbacks (method-not-found on this gateway) are removed, not typed.
3. `approval.cancel` gets no endpoint: it is unregistered in both registries. Cancel is the
   frame-path `deny` response, which already works.
4. `profile` injected by the transport on canonical calls.
5. Single deployment target (v1.0.6) stands: no dual-shape legacy shims.
6. Cosmetic events stay untyped by design; the drift boundary is prompts + snapshots + turn
   lifecycle + every typed endpoint.

## 6. Risks

- Result shapes are only observable via live calls or handler source; the audit script (stage 0)
  must capture them before stage 2 types results, or results stay `JsonElement` until proven.
- The facade must stay a rename-and-route; any "improvement" to queue/fence semantics in the same
  PR as a migration defeats review.
- Fixture generation depends on the nix env path; it already takes `--site`, and CI gets a pinned
  path via the existing env var.
