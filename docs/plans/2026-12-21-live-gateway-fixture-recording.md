# Live Gateway Fixture Recording (H0 follow-up)

Goal: replace self-referential HTTP/WS fixtures with envelopes recorded from a real
Hermes gateway, so drift tests guard gateway truth instead of pylon echo. Client-side
only — the gateway image is never modified; recording only exercises its endpoints.

## Verified facts (2026-12-21, live on this host)

- `deploy/test/pod.sh` boots a fresh rootless pod from the CI-pinned digest
  `docker.io/nousresearch/hermes-agent@sha256:9e2becbb…` (same digest as
  `.github/workflows/browser-files-optional.yml`); gateway answers on
  `http://127.0.0.1:19119/api/health`.
- `GET /api/health` → `{"ok":true,"version":"1.0.8","commit":"a6a70598…","auth_required":true}` (test pod bumped to the latest digest 2026-12-21; the previous CI pin reported 0.23.6 — the version drift this plan exists to catch).
- **The earlier "OpenAPI is HTML" finding was wrong** — it was an unauthenticated
  fallback. After `POST /auth/password-login` (`{"provider":"basic","username":…,"password":…}`
  + session cookies), `GET /openapi.json` returns a real schema: 358 paths,
  66 matching session/cron/files. The HTTP contract can be generated from the live
  schema, not only from pylon's own tests.
- Container packaging metadata reports version `0.0.0`; **deployment-target parity is
  unproven** (nix env `v5dbgpbxr…` reports `0.0.0` too). Parity must be established by
  comparing `/api/health` version+commit between the nix-env gateway and the container
  gateway before trusting container recordings as deployment truth.
- **Parity divergence (checked 2026-12-22):** the nix-env gateway (deployment target)
  reports `version=1.0.6`, `commit=bfc3c81caa2837c53baa6930c3c9a458b1c0acc0`, while the
  CI container digest `docker.io/nousresearch/hermes-agent@sha256:9e2becbb852d515be0261ae813bffbfc5bd0389446e90e7518f93b4d58be90a0`
  reports `version=1.0.8`, `commit=a6a705983d77be85fa50121eb5f7768f4f6c321d`. They
  differ. Per the R0 decision below, recordings are taken from the container (the pod
  harness / CI path) and both versions are recorded here; the nix env stays the
  deployment target until it is bumped.
- **Fixture vocabulary (inspected all 33 committed files, 2026-12-22):** every fixture
  has exactly the 9 required envelope keys (`id`, `method`, `path_template`, `request`,
  `status`, `gateway_version`, `source`, `shape`, `body`). There are no optional
  `query` / `request_body` / `headers` fields: the query string is embedded in
  `request`, non-GET request bodies are not stored in the fixture at all (the recorder
  synthesizes them in `tools/gen-rpc-fixtures.py`, mirroring the specs in
  `HttpFixtureDriftTest`), `files.upload-stream` is a multipart upload with a tiny
  deterministic payload, and `files.download` bodies are represented as
  `{"bytes": "<base64>"}`. Error fixtures carry FastAPI `{"detail": ...}` bodies.
- **Recording evidence (2026-12-22, fresh pod from the 1.0.8 digest, seeded via
  `deploy/test/seed.py`):** `record` replayed all 33 fixtures: 28 status-clean, 5 failed:
  `auth.password-login.ok` (expected 204, live returns 200 `{"ok":true,"next":"/"}`, no
  body); `cron.jobs.create` (expected 200, live 400 `"agent cron jobs require a
  prompt, skill, or script"` — the fixture/spec body has only name+schedule);
  `files.upload` and `files.mkdir` (expected 200, live 403 `"Path outside managed files
  root"` — fixture paths `/x` and `/d` are outside the locked managed root `/opt/data`);
  `files.delete` (expected 200, live 404 because its `/x` target cannot be pre-created
  with the same synthetic path). Staged envelopes carry `recorded: true` and
  `recordedFrom: {"version","commit","imageDigest"}`; they are not committed in R0 and
  the 9-key validator in `gen-rpc-fixtures.py` will need a provenance allowance in R1.
  Seeding order note: `profiles` restarts the gateway, so `seed.py` run in one shot can
  lose the `sessions` domain to a connection reset; wait for `/api/health` `ok:true`
  and run `seed.py sessions` after the restart.

## Stages

### R0 — version parity + recording harness (this PR)
- Parity checked: the nix-env gateway (deployment target) and the CI container digest
  differ (1.0.6/`bfc3c81c` vs 1.0.8/`a6a70598`); see Verified facts. Recording targets the
  container (the pod harness / CI path) and both versions are recorded explicitly.
- Add `record` mode to `tools/gen-rpc-fixtures.py`:
  `record --base-url URL --user seed --password … --out <staging-dir> [--image-digest …] [--dry-run]`.
  Logs in (password-login + cookies), resolves seeded state aliases (sessions, cron jobs,
  files under `/opt/data/seed`; fresh sessions are discovered via `GET /api/sessions`;
  uses a stale revision fence for the 409 delete fixture), replays every committed
  fixture in sorted order, and writes normalized envelopes to staging (refuses to write
  into the committed fixture directory).
- Normalizer (`tools/fixture_normalize.py`, stdlib-only, unit-tested in
  `tools/test_fixture_normalize.py`): keeps shape/keys/types, scrubs volatile fields
  (ids, timestamps, usage counters, hashes/etags, revision/generation) with a documented
  scrub list; envelope gains `"recorded": true` + `"recordedFrom": {"version","commit","imageDigest"}`
  and stamps `gateway_version` from `/api/health`. Staged recordings are not committed in
  R0; R1 reconciles them against the 33 committed fixtures.
- Note: committed fixtures carry no request bodies; the recorder synthesizes the
  non-GET bodies in code (documented in `FIXTURE_REQUEST_BODIES` and per-fixture
  builders).

### R0.5 — supported-server range declaration
A generated `SupportedServers` object in `shared` (not `ui` — WS and HTTP both consume
it) carrying `MIN_SERVER_VERSION`, `TESTED_THROUGH_VERSION`, `TESTED_COMMIT`, generated
from the recorded fixtures' `recordedFrom` provenance in the same generation step that
writes `GeneratedHttpFixtures.kt`. Never hand-typed — generated constants cannot drift.
Initially: floor = tested version `1.0.8`, commit `a6a70598`.

- **Version source:** the server's self-reported `version`+`commit` from `/api/health`
  (post-auth, which is how pylon already connects). Packaging metadata is documented as
  untrustworthy — both container and nix env report `0.0.0`. The WS `gateway.ready`
  frame does NOT currently carry a version field (verified against the fixture: payload
  keys are skin / change_events / replay_epoch / heartbeat / session_authority /
  reply_surface / skin_etag / skin_profile / profile_skins / resumed_handshake /
  future_gateway_field); if the gateway adds one, prefer it for the WS path so one
  source serves both transports.
- **Connect-time decision matrix:** below floor → refuse with an actionable message
  ("server X, pylon supports ≥ Y"); within tested range → silent; above tested-through →
  connect + warn once (never brick against unseen future servers); unknown/unparseable
  → warn, don't block. The comparator is semver-aware but tolerant: unparseable strings
  degrade to the unknown branch instead of erroring (`0.0.0` is the field proof that
  strict parsing misfires).
- **Enforcement stays capability-based:** the version string is a coarse preflight only;
  real guards are drift tests and route/verb probes. Explicitly stated so nobody later
  "hardens" this into a hard gate.
- **CI guard:** `gen-rpc-fixtures.py http-fixtures --check` (or a sibling
  `check_supported_range.py`) fails if the declared range doesn't match the recorded
  fixtures' provenance — widening support must be an evidenced change.
- **UI (small, optional):** one diagnostics line with server version + support status.
- **Tests:** comparator unit tests (below/within/above/unknown/unparseable) and a
  decision-matrix test for the connect-time policy.

R0.5 evidence: `tools/gen-rpc-fixtures.py http-fixtures` now renders both
`GeneratedHttpFixtures.kt` (commonTest) and `SupportedServers.kt`
(`shared/src/commonMain`), deriving `MIN_SERVER_VERSION` / `TESTED_THROUGH_VERSION`
from the recorded fixtures' `recordedFrom.version` (floor = tested = `1.0.8`,
commit `a6a705983d77be85fa50121eb5f7768f4f6c321d`, image digest empty because no
recording carried one) — `http-fixtures --check` covers both files. The nix-env
deployment target reports `1.0.6` (`bfc3c81c`); it is **untested-below** — the
floor `1.0.8` is the recorded/tested floor, not a claim that `1.0.6` is supported.
`ServerVersion` / `ServerSupportPolicy` / `ServerSupport` live in
`shared/src/commonMain/.../data/remote/ServerSupport.kt`: tolerant `major[.minor[.patch]]`
parsing (pre-release/malformed/`0.0.0`/missing → `Unknown`), the decision matrix
(below floor → `Refuse("server X, pylon supports >= Y")`, within → `Ok`, above →
`WarnOnce`, unknown → `Unknown`), and a single non-fatal `ServerSupport.check(api)`
entry point over `GET /api/health` (`HermesApi.getHealth()`); connect read
`/api/status` before, which has `version` but no `commit`. Unknown never blocks
login; this remains a coarse preflight (enforcement stays capability-based). UI
diagnostics line skipped (optional, avoided UI risk). No recorded `1.0.8`/`1.0.6`
fixture existed for `/api/health`, so the probe test uses a MockEngine body.
Guard: `scripts/check_supported_range.py` (+ `test_check_supported_range.py`)
fails when the constants diverge from recorded fixture provenance; wired into
`.github/workflows/unit.yml` next to `http-fixtures --check`. Kotlin tests:
`shared/src/commonTest/.../ServerSupportTest.kt` (comparator, decision matrix,
probe non-fatality, generated-range provenance drift).

### R1 — HTTP recording + reconciliation
- Seed deterministic state via `deploy/test/seed.py` (documented order); use a fixed
  tiny upload payload for `files.upload`/`upload-stream`; fresh container per recording
  run (never reuse exited containers — stale digests and mutated state).
- Replay all 33 fixtures; diff staged recordings against committed ones; triage every
  diff: fix pylon decoders, or accept the new envelope (with justification in the PR).
  Fixtures that intentionally capture error shapes (401 etc.) are recorded as real
  error envelopes.
- Cross-check route list against `/openapi.json` (358 paths) so the capability matrix
  and any missing typed routes come from the live schema.
- Acceptance: recorded set committed, hermetic `http-fixtures --check` still green,
  drift tests pass against the recorded set.

R1 evidence: recording run on a fresh 1.0.8 pod (digest `9e2becbb…`, volume seeded via `deploy/test/seed.py`) replayed 33/33 fixtures status-clean; recorded envelopes committed with provenance (`recorded`, `recordedFrom{version:1.0.8, commit:a6a70598}`); login fixture moved to 200 (pylon login is status-only); recorder paths moved under `/opt/data/seed/`, cron create carries `prompt`. DTOs gained fields the live responses exposed (`SessionInfo.model_config/system_prompt/system_prompt_hash`, lenient boolean `pinned`, cron/profile/model/status extras).

### R2 — WS frame recording (separate PR)
- Python `websockets` script: login → connect → gateway ready → resume → prompt →
  approval/clarify frame capture; event-order-normalizing; validate P7 typed
  `ServerFrames` decoders against real frames.

R2 evidence: `tools/record_ws_fixtures.py` (stdlib RFC6455 client, login + ws-ticket) records
`ready` (1 frame), `turn` (98 frames, one JSON per frame), `replay` (1 `session.events.since`
result with `last_seen = latest_seq - 1`), `approval` (14 frames incl. `approval.request`) and
`clarify` (12 frames incl. `clarify.request`) on a fresh 1.0.8 pod seeded via
`deploy/test/seed.py` (files/env/cron/webhooks/profiles). Staging envelopes carry
`recorded: true` + `recordedFrom{version:1.0.8, commit:a6a70598, imageDigest:sha256:9e2becbb…}`
and scrub volatile ids/timestamps with `tools/fixture_normalize.py`. Committed recorded fixtures:
`gateway.ready.event.json`, `session.info.event.json`, `session.events.since.result.json`,
`approval.request.event.json`, `clarify.request.event.json` (legacy `server-frame.*` kept).
Live drift found: `gateway.ready` skin is `default` with a full 30-color palette (no
`future_gateway_field`/`profile_skins.work`; `skin.description`/`skin.profile` absent);
`session.info` carries `stored_session_id/pending/authority_epoch/queue_held/desktop_protocol/
running/execution_generation/revision` plus the live settings snapshot; `session.events.since`
adds `last_sequence`, `replay_epoch`, `snapshot_required` and reports `count: 0` while returning
one event; approval/clarify prompts are `approval.request`/`clarify.request` events (outer
`session_id`, `prompt_id`, `execution_generation`, `timeout_s`, `created_at`, `deadline_at`)
not legacy `approval`/`clarify` JSON-RPC server requests. `SessionEventsSinceResult` gained
`lastSequence`, `replayEpoch`, `snapshotRequired`; `tools/gen-rpc-fixtures.py ws-fixtures`
generates `GeneratedWsFixtures.kt` and `WsFixturesDecodeTest` decodes recorded and legacy
fixtures through `EventParser`/`ServerFrames`.
- One-command procedure: `deploy/test/record.sh [staging-dir]` (pod up → seed → record HTTP →
record WS ready/turn/replay → provider approval → record approval → provider clarify → record
clarify → pod down; the trap tears the pod down on failure).

### R3 — docs + optional CI
- Document the recording procedure (one command: pod up → seed → record → pod down).
- Optional manual workflow job: boot pinned container, record, fail on unexplained
  drift; never auto-commit fixtures.

R3 doc line: the one-command procedure is `deploy/test/record.sh` (documented in the R2
evidence above); it records HTTP + WS into a staging directory and always runs
`deploy/test/pod.sh down` via an EXIT trap.

## Conventions (unchanged)
- Gates: `PYLON_MIN_FREE_MB=0`, shared `.gradle-home`, `./tools/build.sh` only; kill
  stale gradle daemons first. One PR per stage; poll checks → CLEAN → squash merge.
- Disk is at 76% — one fresh container layer is fine; do not accumulate images.
- Recording is manual; CI drift tests stay hermetic.
- The verification pod from the R0 check (`pylon-test`) should be torn down after use
  with `bash deploy/test/pod.sh down` — recording (R1) has not started, and a long-lived
  pod accumulates mutated state; the plan already mandates a fresh container per
  recording run.
