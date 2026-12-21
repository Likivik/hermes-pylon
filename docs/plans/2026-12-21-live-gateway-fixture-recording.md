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

## Stages

### R0 — version parity + recording harness (this PR)
- Boot the nix-env gateway locally (free port), query `/api/health`, compare
  version+commit against the container digest. If they differ, the plan records from the
  nix env as primary and treats the container as the CI path only.
- Add `record` mode to `tools/gen-rpc-fixtures.py`:
  `record --base-url URL --user seed --password … --out <staging-dir>`.
  Logs in (password-login + cookies), replays every committed fixture request in
  committed order, writes normalized envelopes to staging (never overwrites committed
  fixtures directly).
- Normalizer: keep shape/keys, scrub volatile fields (ids, timestamps, usage counters,
  hashes) with a documented allowlist; envelope gains `"recorded": true` +
  `"recordedFrom": {"version","commit"}`. Unit-test the normalizer.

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

### R2 — WS frame recording (separate PR)
- Python `websockets` script: login → connect → gateway ready → resume → prompt →
  approval/clarify frame capture; event-order-normalizing; validate P7 typed
  `ServerFrames` decoders against real frames.

### R3 — docs + optional CI
- Document the recording procedure (one command: pod up → seed → record → pod down).
- Optional manual workflow job: boot pinned container, record, fail on unexplained
  drift; never auto-commit fixtures.

## Conventions (unchanged)
- Gates: `PYLON_MIN_FREE_MB=0`, shared `.gradle-home`, `./tools/build.sh` only; kill
  stale gradle daemons first. One PR per stage; poll checks → CLEAN → squash merge.
- Disk is at 76% — one fresh container layer is fine; do not accumulate images.
- Recording is manual; CI drift tests stay hermetic.
- The verification pod from the R0 check (`pylon-test`) should be torn down after use
  with `bash deploy/test/pod.sh down` — recording (R1) has not started, and a long-lived
  pod accumulates mutated state; the plan already mandates a fresh container per
  recording run.
