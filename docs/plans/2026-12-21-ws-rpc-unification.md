# One typed gateway edge: WS-RPC and HTTP unification (stage two)

Plan written 2026-12-21 against the installed gateway env
`v5dbgpbxryhdh1l4llmngbkywv6pibqb` (Hermes Agent v1.0.6 deployment; WS registries introspected
read-only from `tui_gateway.contracts.registry` and `gateway/` handler sources; HTTP side counted
from the pylon code). Every number below was counted on 2026-12-21 and must be regenerated from
the same tools after every `hermes update`.

Predecessor: `docs/plans/2026-12-20-ws-rpc-contracts.md` (typed corrections, refusal policy, drift
snapshot, canonical prompts). That work is merged. This plan covers what it left open — and extends
the same discipline to the HTTP API so the app talks to the gateway through one coherent edge.

## 0. Verified inventory (2026-12-21)

### 0.1 Gateway registries (WS)

- `METHODS` (legacy dispatch): ~250 verbs. Everything pylon sends that is NOT canonical lives here.
- `CANONICAL_METHODS`: ~60 verbs with pydantic params (`extra="forbid"`). `canonical_param_problems`
  refuses unknown keys; verbs that are also legacy shared methods are exempt from *missing* keys, so
  value/authority checks stay in handlers (this is why the redirect bug surfaced in
  `session_busy_controls.correct`, not the validator).
- `sudo.respond`, `secret.respond`, vault prompts and `approval.cancel` are **not registered in
  either registry**: they are server→client request frames answered with a response frame (or
  `clarify.lock` for batch clarify). A bare RPC for any of them is method-not-found.
- `auth.check` / `gateway.status` are registered nowhere and pylon never sends them.

### 0.2 Pylon WS side

- 38 `WsMethods` constants; 2 referenced nowhere (`SESSION_HISTORY`, `SESSION_STATUS`); the rest
  are passed to a send/request call or matched in reply handling.
- Typed `RpcEndpoint`s exist for 6 verbs: prompt.submit, session.interrupt, session.redirect,
  session.steer, clarify.respond, approval.respond (params side; results typed for corrections and
  prompt answers).
- `EventParser` decodes 32 event types with hand-rolled key reads; only the prompt events
  (`approval.request` / `clarify.request` / settled / expire) carry contract-verified shapes.
- 35 transport call sites in shared/ui; the drift test walks only the 6 typed endpoints.
- Disciplines that must survive any refactor: fire-and-forget `send` (queue + reconnect retry),
  awaited `request`, foreground-bound `requestForConnection` / `requestForProfileConnectionAwaited`,
  `privilegedRequest` (binding-validated, injected ids), `respondToServerRequest` (response frames),
  resume fence, replay dedup, optimistic send.

### 0.3 Pylon HTTP side

- `shared/.../data/remote/`: 12 files. `HermesApi.kt` is 1,118 lines with **154 functions** in one
  class (sessions, cron, skills, plugins, kanban, files, config, profiles, memory, models, mcp,
  webhooks, analytics, …), implementing the 15-function `ChatApi` seam.
- 64 calls go straight to `client.get/post/put/patch/delete` while the rest use the private
  `get`/`post` helpers: two paths for the same thing, each with its own decode/empty handling.
  `decode(` appears 20×, `empty(` 44×, `queryPath(` 23×.
- `GatewayResponse<T>` (code, T?, raw failure string) is the universal result; FastAPI
  `{"detail": ...}` errors stay an unparsed string, and retry/auth policy lives in `safeApiCall`.
- 48 model files / 2,514 lines of hand-written DTOs in `data/model`.
- Tests exist per function (`HermesApiTest`), a real mock-server suite
  (`HermesGatewayApiMockWebServerTest`) and a contract test for MCP (`McpApiContractTest`) — but
  there is no generated HTTP contract snapshot and no drift check for the rest.
- The HTTP API's server-side route definitions are **not present in the installed env** (no
  `web_routers` package there), so an HTTP snapshot needs a live-gateway probe (OpenAPI if served,
  otherwise recorded fixtures) — see stage H0.

## 1. Design: one edge, two transports

### A. Typed descriptors are the only door

- **WS:** every verb pylon sends gets an `RpcEndpoint<P, R>` in `RpcContracts.kt` — params and
  result typed, declared once next to the method string. `WsMethods` stops being an API: it keeps
  only the string constants endpoints reference; raw `Map<String, Any>` builders are deleted call
  site by call site. Target registry per verb = wherever the installed gateway registers it.
- **HTTP:** `HttpRoute<P, R>` — method, path template, path-param encoder, query serializer, body
  serializer, result serializer — declared once per endpoint in a domain file. Every raw
  `client.*` call collapses into one executor that performs decode/empty once.
- No code generation and no third-party HTTP framework: hand-written typed descriptors + generated
  contract **snapshots** (below) give the same safety in plain Kotlin.

### B. Shared error taxonomy — refusals are values, for both protocols

```
GatewayError
  ├─ Refused(code, message, detail, retryable)   // gateway said no; UI can decide
  ├─ Unavailable(reason)                          // socket/HTTP/timeout
  └─ Malformed(text)                              // body/schema decode failure
```

- WS: `RpcRefusal` maps into `Refused`; the existing policy table keeps deciding fallback vs
  surface; a `retryable` row set feeds the retry chip.
- HTTP: `GatewayResponse.failureText` is parsed (`{"detail": str | {...}}`) into
  `Refused(code, message)`; 5xx/timeouts keep the existing retry policy.
- One policy table drives both transports: same retry/surface decisions, same banner vocabulary.

### C. One facilitation surface, four WS doors preserved

`GatewayEdge` (new, `data/edge/`) exposes exactly the disciplines that exist today, so no call
site can accidentally cross a safety boundary:

- `fireAndForget(endpoint, params, onSent)` → today's `send` (queue + reconnect retry).
- `await(endpoint, params, timeout)` → today's `request`.
- `bound(endpoint, connectionBinding, params)` → today's `requestForConnection` (fail-closed on
  socket/profile/generation change).
- `answerFrame(serverRequestBinding, result)` → today's `respondToServerRequest`.
- `http(route, params)` → `GatewayResult<R> = Success(R) | Refused | Unavailable | Malformed`.

`privilegedRequest` survives only for the person-frame fallback path and shrinks to it. The edge
is a thin rename-and-route: the queue/await/fence/replay machinery in `HermesWsClient` is untouched
in the first stages. `GatewayResponse` survives as a compatibility adapter; new code uses
`GatewayResult`.

### D. Contract snapshots cover both transports

- Extend `tools/gen-rpc-fixtures.py` into `tools/gen-gateway-contracts.py`:
  - `ws` mode (exists): canonical params/result field sets per verb from the installed env.
  - `http` mode: probe a live gateway for its schema (OpenAPI `/openapi.json` if served; otherwise
    record path/method/status/body-shape fixtures from a gateway instance) and emit generated
    Kotlin descriptor tables.
- Drift tests: WS — every typed endpoint's params/result keys ⊆ snapshot (exists); HTTP — every
  `HttpRoute`'s path, method and result keys ⊆ snapshot.
- Snapshots are checked in and regenerated after `hermes update`, like the existing one.

### E. Structure: split by domain, edge owns the shared rules

- `HermesApi` splits into domain files (`SessionsHttp`, `ConfigHttp`, `FilesHttp`, `CronHttp`,
  `PluginsHttp`, …) behind the same public class, which keeps delegating: callers do not change in
  the split PR.
- Session/fence/profile rules move to the edge: profile injection for canonical WS calls (verified
  safe: omitted == selected today), session-id path rules (slashes preserved, issue #468), delete
  fence query params — once, not per call.
- `data/edge/`: `GatewayError`, `GatewayPolicy` (refusal → action, shared), `GatewayEdge`,
  `GatewayResult`.

### F. Typed server frames and typed events

- Server→client frames (`sudo`, `secret`, `vault.*`, `clarify`, `approval`): typed frame models in
  `data/ws/rpc/frames.kt` with typed response builders; `ChatServerRequests` parses through them.
- Contract-critical inbound events get typed decoders with generated fixtures: prompt events,
  snapshot/replay, turn lifecycle. Cosmetic events (status updates, metrics acks) stay maps by
  design.

### G. Optimistic-send retry chip (last open pillar from 12-20)

State per sent user text: `Pending → Acknowledged | Refused(code) | Superseded`. On `Refused` the
shared policy table decides: corrections fall back (already built); every other refusal keeps the
bubble with a "Not delivered — retry" chip that resends byte-identical params. Invariant: no code
path discards user text. Non-correction verbs that can be safely resent get a `retryable = true` row
(reads and idempotent mutations only; prompt.submit resends only if no receipt event arrived).

## 2. WS method targets (verified against the registry dump)

| Verb | Registry | Target |
|---|---|---|
| prompt.submit | canonical | typed (done) |
| session.create / resume / list / info / events.since | canonical | typed |
| session.interrupt / redirect / steer | canonical | typed (done) |
| session.delete | legacy | typed, legacy shape |
| session.archive / branch / title / status / close / usage / active_list | legacy | typed, legacy shape |
| config.set / get | canonical | typed |
| approval.respond | canonical | typed (done) |
| clarify.respond / clarify.lock | canonical | respond done; lock typed with batch clarify |
| approval.cancel | **unregistered** | no endpoint; cancel stays a response-frame `deny`; the bare-RPC fallback is removed with a surfaced error |
| sudo / secret / vault.* | frames, not RPC | typed frames (F); the no-binding `privilegedRequest` fallback hits method-not-found and is replaced with a surfaced error |
| command.dispatch / slash.exec | legacy | typed, legacy shape |
| projects.project_sessions / tree | legacy | typed, legacy shape |
| subagent.* | legacy | typed, legacy shape |
| session.events.stats / most_recent / set_hidden / workspace.move | legacy | typed when the UI needs them |
| client.capabilities / client.activity | legacy | typed when hello/handshake work lands |
| auth.check / gateway.status | **unregistered**, never sent | delete the dead constants |

Dead constants (counted 2026-12-21): of the 38 `WsMethods` entries, 2 are referenced nowhere
(`SESSION_HISTORY`, `SESSION_STATUS`); delete unreferenced constants with their verbs' migrations;
keep the strings that event parsing or server frames reference.

## 3. HTTP domains (split targets, counted 2026-12-21)

One `HermesApi` today → domain files, each carrying its typed routes:

1. Sessions (list, get, messages, search, rename, delete, prune, bulk-delete, stats, mutation
   snapshot, latest descendant) + `ChatApi` seam.
2. Config / profiles / env vars / models / auxiliary models.
3. Files (managed file ops, upload/download, directories).
4. Cron (jobs CRUD + pause/resume/trigger).
5. Skills / memory / curator / hooks / plugins / kanban / MCP / webhooks / analytics / doctor /
   achievements.
6. Auth + status + probe/ticket minting (kept on `HermesHttpConfig.Probe`).

## 4. Stages (one PR each, ordered by user value; ~8 PRs)

- **P1 — contracts tool** *(done 2026-12-21, #457)*.  One PR with both modes: `ws audit` (every WS method string with registry
  presence and pylon call-site shape) and `http probe` (live-gateway schema probe; recorded
  MockWebServer fixtures are the default fallback if the probe needs auth/costs more than an hour).
  Informational CI job, no behavior change.
- **P2 — `GatewayEdge` + error taxonomy** *(in review)*.  `GatewayError`/`GatewayResult`/`GatewayPolicy` in
  `data/edge/`; WS refusal mapping switched onto it; the edge delegates to the four existing
  transport paths and the 6 typed verbs go through it. One pure rename-and-route PR, not two.
- **P3 — WS read verbs** *(typed params and results for session resume/create/list + config.set — #459/#460/#461; session.info/config.get/events.since unused by pylon)*.  session.list/info/resume/create, config.get/set, events.since: typed
  params + results, fixtures for result shapes.
- **P4 — WS mutations + dead fallbacks** *(typed delete/branch/title/close/active_list + approval.cancel/sudo/secret bare-RPC fallbacks removed — #462)*.  delete/archive/branch/title/status/active_list/usage;
  remove the unregistered `approval.cancel` / sudo / secret bare-RPC fallbacks (surface an error
  instead).
- **P5 — HTTP executor + typed errors** *(single HttpExecutor for every HermesApi call — #462)*.  All 64 raw `client.*` calls routed through one executor;
  `GatewayResponse.failureText` parsed into `GatewayError.Refused`; `safeApiCall` switched to the
  shared taxonomy (decision 10: the caller classifies 401s).
- **P6 — HTTP typed routes** *(typed GatewayError mapping + 401 fork — #461; typed sessions HttpRoute descriptors + sessions domain split with drift test — #463; typed cron/files HttpRoute descriptors + domain splits with drift test; remaining HermesApi domains remain)*.  `HttpRoute<P, R>` descriptors per domain with result keys checked
  against the P1 snapshot; biggest domains first (sessions, files, cron). `HermesApi` is split
  lazily here: a domain's functions move into their file as their routes get typed — no standalone
  full-split PR.
- **P7 — frames + snapshot/replay events** *(typed ServerFrames + snapshot/replay payload decoders with fixtures — #462)*.  Typed server frames; typed decoders + fixtures for
  snapshot/replay events only — prompt events are already typed; turn-lifecycle typing is deferred
  until `EventParser` shows actual misparses (highest complexity, lowest evidence).
- **P8 — drift CI + retry chip + cleanup** *(in progress: HTTP fixture drift already in CI (#461), four unreferenced WsMethods constants removed, duplicated DTO prune remains)*. Retry chip (prompt send tracker, receipt-gated byte-identical resend, UI chip) landed in #464.  HTTP snapshot drift test in CI, duplicated DTO prune,
  unreferenced constants removed, optimistic-send state machine + retry chip with `retryable` rows.

Process rules for this plan: create the PR with `gh pr merge --auto --squash` immediately (no CI
polling); while PR N runs CI, stage PR N+1 as a child commit and push after the merge; full local
gate once per PR at the end only.

## 5. Tests

- Drift test covers every typed WS endpoint (params + result serializers) and every typed HTTP
  route against generated snapshots.
- Fixture round-trips for each new typed result and each typed event decoder.
- Facade tests: each discipline keeps its failure-closed semantics (bound paths refuse stale
  bindings; queue paths never carry approvals).
- HTTP: existing `HermesApiTest`, mock-server suite and `McpApiContractTest` stay green through the
  split; new executor tests pin error parsing and retry classification.
- Retry chip: refusal keeps text, retry resends byte-identical params, corrections keep the
  existing fallback tests green.

## 6. Resolved decisions (2026-12-21)

1. Target registry per WS verb = wherever the installed gateway registers it (table §2); no
   cross-registry guessing.
2. Person prompts — sudo, secret, vault, and approval cancel — are frames, not RPCs; the
   unreachable bare-RPC fallbacks (method-not-found on this gateway) are removed, not typed.
3. `approval.cancel` gets no endpoint: it is unregistered in both registries. Cancel is the
   frame-path `deny` response, which already works.
4. `profile` injected by the edge on canonical WS calls; omitted == selected today, so the wire
   does not change.
5. No code generation and no third-party HTTP framework: hand-written typed descriptors + generated
   contract snapshots.
6. `GatewayResponse` survives as a compatibility adapter; new code uses `GatewayResult`.
7. Single deployment target (v1.0.6) stands: no dual-shape legacy shims.
8. Cosmetic events and purely informational HTTP endpoints stay untyped by design; the drift
   boundary is every typed endpoint, every typed HTTP route, prompts, snapshots, snapshot/replay.
9. The HTTP snapshot source is decided in P1 by probing the live gateway; if the probe needs an
   authenticated session or costs more than an hour, recorded fixtures from the existing
   mock-server suite are the default source of truth and carry a gateway-version stamp.
10. Probed 2026-12-21: the local gateway answers `/openapi.json` with HTTP 200 HTML (SPA
    fallback, no schema), so recorded fixtures from the mock-server suite are the default HTTP
    snapshot source; the probe stays in the tool for gateways that do serve a schema.
11. The 401 fork is caller-classified: `safeApiCall` reads 401 as session-expired (sign-out /
    refresh) while password login reads it as wrong password. `GatewayError` carries enough context
    for both; login stays off the shared sign-out path.
12. The retry chip's byte-identical resend is capped by the receipt rule: `prompt.submit` resends
    only when no receipt event arrived for its submission; otherwise the turn may already exist
    and a resend would duplicate it.

## 7. Risks

- WS result shapes for legacy verbs are only observable via live calls or handler source: typed
  results must wait for the S0/S3 fixtures, or stay `JsonElement` until proven.
- The WS facade must stay a rename-and-route; improving queue/fence semantics inside a migration
  PR defeats review.
- The HTTP split touches 154 functions; the per-function tests and the mock-server suite are the
  safety net — split before any signature change.
- Fixture/snapshot generation depends on the nix env path (`--site`) and a reachable gateway for
  HTTP; CI pins both or skips the drift job with a loud message.
