# Contract hardening after live-gateway recording

Follow-up to `docs/plans/2026-12-21-live-gateway-fixture-recording.md` (R0–R3 merged:
record mode, SupportedServers range, 33 recorded HTTP fixtures, WS recorder + recorded
WS fixtures, one-command `deploy/test/record.sh`).

Goal: close the remaining contract gaps the live probes exposed, in small PRs.
Reordered after review: live defects first, diagnostics after.

## Verified open items (2026-12-22)

1. **Live-defect risk:** nix-env gateway is 1.0.6 (`bfc3c81c`); recorded/tested floor
   is 1.0.8 (`a6a70598`). The connect policy's Refuse branch can fire against the only
   real deployment target.
2. **Generation-gated verbs:** live requires `execution_generation` for
   `session.redirect`/`session.steer` (4001) and rejects `session.interrupt` without
   it (`stale_generation`). Pylon sends it only when known and otherwise falls back to
   plain prompt — unverified that no path sends the verbs bare.
3. **Replay epoch source:** live replay needs the **per-session** `replay_epoch` (from
   `session.create`/event frames), not `gateway.ready`'s process epoch. Pylon's resume
   path must be audited or replays come back empty on 1.0.8.
4. **Retry semantics untested:** nobody has resent the *same* `submission_id` after a
   refusal; if the gateway dedupes on it, byte-identical retry could silently no-op —
   or silently skip a turn that was actually admitted.
5. Routes vs live `/openapi.json` were never cross-checked (358 paths live; typed
   HttpRoute descriptors cover only the recorded subset). WS verbs were pruned earlier
   on introspection evidence but never diffed against the live method list either.
6. `/api/health` itself has no recorded fixture; the connect-time support probe is
   tested only with a MockEngine body.
7. Manual CI recording job from R3 was optional and is not wired.

## Stages (one PR each)

### S1 — Live-defect closure: floor decision + generation-gated verbs

**Status: done (2026-12-22).**

- **Floor decision (soften, do not brick the nix-env target).** We did not boot the nix-env
  gateway (costly, and its untested status is the fact we are encoding). `SupportedServers`
  still derives `MIN_SERVER_VERSION = TESTED_THROUGH_VERSION = 1.0.8` from recorded-fixture
  provenance; the generator now also emits a documented `HARD_MIN = "0.0.0"` ("no hard
  refusal") and documents in the supported-range comment that nix-env 1.0.6 is
  known-untested-below. `ServerSupportPolicy.decide` only returns `Refuse` below an explicit
  evidence-backed hard floor; with the default `HARD_MIN = 0.0.0` no parseable version is
  refused. Every parseable version below the tested floor (including 1.0.6) yields
  `WarnOnce("server <v> below tested 1.0.8 — untested, continuing")`. Acceptance: tests
  cover 1.0.6 and the below-tested set (`1.0.7`, `1.0.6`, `1.0.5`, `1.0`, `0.9.9`) → `WarnOnce`,
  the health probe with a 1.0.6 body → `WarnOnce`, and an explicit non-zero hard floor as the
  only refuse path; no default configuration refuses the nix-env gateway.
- **Generation-gated verbs.** Audited every call site of `session.redirect`/`session.steer`/
  `session.interrupt` in shared/ui:
  - `session.redirect` is sent only from `ChatViewModel.sendMessage` through
    `sendRedirectForConnection`, gated on `executionGeneration != null`; when unknown the send
    path falls through to plain `prompt.submit`. The 4010/4001 fallback resends plain prompt.
  - `session.steer` has no call site (typed contract only).
  - `session.interrupt` is sent only from `ChatViewModel.interruptSession`; it now refuses to
    send (logs, returns) when `executionGeneration` is unknown.
  - `CorrectionParams` and `InterruptParams` make `execution_generation` non-nullable, and the
    transport APIs (`ChatTransport` / `HermesWsClient`) take a non-null `Int`, so a bare verb
    is unrepresentable through the typed path; there are no raw-map sends of these methods.
  - Acceptance: `RpcContractsTest` asserts redirect/steer/interrupt params always carry
    `execution_generation`; `ChatViewModelTest` asserts redirect without generation uses a
    plain prompt and interrupt without generation is not sent.

### S2 — Byte-identical retry, with a live dedupe experiment first

**Status: done (2026-12-22).**

- **Live experiment outcome (fresh pinned 1.0.8 pod, `pylon-s2-exp`, stdlib WS probe):**
  - *Admitted + byte-identical resend:* first `prompt.submit {session_id, text,
    submission_id: sub-bbb…}` was admitted (`status: queued`, admission_id A, sequence 78);
    the turn ran to `message.complete`. Resending the *identical* params (twice, including
    after a pause) returned the SAME admission receipt (`admission_id: A`, `sequence: 78`)
    with `status: terminal, outcome: completed` and `execution_generation: 2`; no new
    admission, no duplicate turn, and no replayed turn events (only `session.info` /
    `platforms.changed` chatter). So the gateway **dedupes by `submission_id`** and replays
    the existing admission receipt.
  - *Same id, different payload:* returned `4001 admission_conflict` (`field: request_id`,
    `detail: "this request id was already admitted with another payload"`). A `submission_id`
    is therefore bound to its payload; only an exact resend may reuse it.
  - *Refused before admission:* an invalid-params submit (unknown extra field) returned
    `4001 invalid_params` without consuming the id; a corrected submit with the same id was
    admitted normally. (Note: empty text is NOT refused by 1.0.8 — it was admitted and ran
    a turn.)
  - Source confirmation: `gateway/session_controls.py::submission` uses
    `submission_id` (or `input_id`) as the admission `request_id`, and
    `contracts/canonical_sessions.py` documents replay/`admission_conflict` on it.
- **Implemented rule driven by the experiment:** `PromptDeliveryTracker` owns the
  client-generated `submission_id` (`sub-` + 16 lowercase hex) with the pending prompt;
  `retryPrompt` resends the exact stored `session_id`, text and `submission_id`; a new user
  prompt mints a fresh id. `HermesWsClient.sendMessageForConnection` (and `ChatTransport`)
  accept the caller's `submissionId`. Because the gateway returns the existing admission
  receipt when it dedupes an admitted-but-unacked resend, the tracker must never rewrite the
  payload for a reused id; a deduped reply is still a receipt that clears the chip, and a
  `status: terminal` receipt has no replayed events, so `handlePromptAcknowledged` refreshes
  the current transcript to surface the existing turn instead of a silent no-op.
- **Acceptance:** `PromptDeliveryTrackerTest` asserts generation/format/uniqueness and that
  retry keeps the stored `submission_id`; `RpcContractsTest` asserts prompt params carry
  `submission_id`; `ChatViewModelTest` asserts retry sends the identical `session_id`/text/
  `submission_id` with a new JSON-RPC request id, a new prompt gets a new id, and a deduped
  terminal receipt refreshes the transcript/the chip clears.

### S3 — OpenAPI + WS verb cross-check (diagnostic)
- The route manifest is **emitted by the generator** (`gen-rpc-fixtures.py` already
  renders HttpRoute descriptors) — no Kotlin regex parsing. Add a sibling manifest for
  WS verbs from `WsContracts.all`.
- `tools/check_openapi_routes.py`: boot-agnostic; logs in, fetches `/openapi.json`,
  normalizes path templates, diffs against the manifest; same for the live WS method
  list (from the gateway contract/source snapshot in scratch or a live probe) against
  `WsContracts.all`. Prints covered / typed-mismatch / uncovered / live-only, with an
  optional `--write-report` to docs.
- Acceptance: the uncovered/live-only lists are committed into this plan; any
  covered-but-wrong route is fixed in the same PR; no new routes otherwise.

### S4 — Replay epoch audit
**Status: done (2026-12-22).**
- Trace pylon's resume/replay path end to end: confirm the per-session `replay_epoch`
  (from `session.create` result or event frames) is what `session.events.since` is
  called with, never `gateway.ready`'s process epoch. Acceptance: a test (recorded
  fixture or unit) asserting the resume path uses the per-session epoch; fix if not.
- Evidence: `WsMethods.SESSION_EVENTS_SINCE` + typed `SessionEventsSinceParams`
  (non-null `replay_epoch`, `last_seen`) and `WsContracts.sessionEventsSince` reusing the
  extended `SessionEventsSinceResult`; `ReplayEpochStore` records per-session cursors from
  `CanonicalSnapshot` (create/resume in `ChatRouter`) and typed replay results/events, and
  `sinceParams()` throws without a per-session epoch (there is no `GatewayReadyPayload`
  input at all). `ReplayEpochStoreTest` covers store-based params, refusal, and event
  frames; `WsFixturesDecodeTest.recorded_replay_result_decodes_through_the_typed_endpoint`
  decodes `session.events.since.result.json` via the typed endpoint and reuses its epoch.
  Manifests regenerated (`tools/ws_manifest.json` now 16 WS verbs).

### S6 — Optional manual CI record job
**Status: done (2026-12-22).**
- `.github/workflows/record-fixtures.yml` (`workflow_dispatch` only) boots the pinned pod via
  `deploy/test/record.sh` into staging, runs `http-fixtures --check`, `ws-fixtures --check`
  and `scripts/check_supported_range.py`, then diffs staging vs committed with
  `tools/check_recorded_drift.py`. Unexplained drift (staged envelope differs beyond the
  documented `fixture_normalize` scrub list with unchanged `recordedFrom` version/commit)
  fails; provenance changes and differing fixture ids are listed in the step summary for
  human adjudication; nothing is auto-committed or merged; `pod.sh down` runs in `always()`.
- Evidence: `tools/test_check_recorded_drift.py` unit tests cover clean, same-provenance
  drift (failure) and changed-provenance (report only).

### S5 — Fixture + probe closure
- Add a recorded `/api/health` envelope (recorded in the same recorder path) and use
  it in the support-probe test alongside the MockEngine case. Acceptance: the probe
  test runs against a real recorded body.

### S6 — Optional manual CI record job
- `workflow_dispatch` job: boot pinned pod, run `deploy/test/record.sh` to staging,
  run `ws-fixtures --check`/`http-fixtures --check`/`check_supported_range.py`.
- Acceptance: "unexplained drift" is defined as any check failure where the staged
  envelope differs from committed beyond the documented scrub list and the
  `recordedFrom` version/commit is unchanged; the job's summary lists the differing
  fixture ids; a human adjudicates (fixtures are never auto-committed, the job never
  merges). Status: done — see the S6 evidence below.

## Evidence log (2026-12-22)

### S3 — done (#481)
- `gen-rpc-fixtures.py route-manifest` emits `tools/route_manifest.json` (23 typed HttpRoute verb/path entries) and `tools/ws_manifest.json` (16 typed WS verbs after S4); `--check` covered.
- `tools/check_openapi_routes.py` (login + `/openapi.json` diff + WS manifest vs snapshot) ran against a live 1.0.8 pod: **HTTP 442 live operations vs 23 typed → covered 23, typed-mismatch 0, uncovered 0, live-only 419; WS 306 contract-source methods vs 15 typed → covered 15, uncovered 0, live-only 291.** The old "358 paths" figure is stale (389 paths / 442 ops live). WS live list came from a static extraction of the pinned 1.0.8 contract source (no live WS verb-introspection endpoint), noted in the checker output.

### S4 — done (#482)
- Audit (#481): pylon never called `session.events.since`; resume used `session.resume` → `CanonicalSnapshot` without storing epochs; `GatewayReadyPayload.replay_epoch` decoded and unused.
- Fix (#482): typed `session.events.since` verb/params/endpoint with required per-session `replay_epoch`; `ReplayEpochStore` populated from snapshots and replay results in `ChatRouter`; tests cover fixture decode and refusal to build params without a per-session epoch (the process epoch is never used). WS manifest 16 verbs.

### S5 — done (#481)
- `shared/src/commonTest/fixtures/http/health.json` recorded live (ok, version 1.0.8, displayVersion, commit a6a70598…, auth_required) with true provenance; recorder special-cases anonymous health; `HttpFixtureDriftTest` gains health (allowExtra displayVersion); `ServerSupportTest` probe now also runs against the recorded body; 34 fixtures; http-fixtures --check green.

### S6 — done (#482, optional stage implemented)
- `.github/workflows/record-fixtures.yml` (`workflow_dispatch` only): boots the pinned pod via `record.sh`, runs http/ws/supported-range checks, diffs staged vs committed via `tools/check_recorded_drift.py`, prints differing fixture ids, always tears the pod down, never commits or merges. Verified by unit tests only; workflow not run live.

## Conventions
- One PR per stage; gates: `PYLON_MIN_FREE_MB=0`, shared `.gradle-home`,
  `./tools/build.sh` only; fresh pod per recording run; `pod.sh down` after; no
  container/image pruning without explicit approval.
