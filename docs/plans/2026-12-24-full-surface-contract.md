# Full-surface Hermes contract for Pylon — vend, verify, cover

Date: 2026-12-24 · Status: proposed · Owner: Pylon (consumer-side only; no Hermes changes)

## Goal

Make Pylon's contract with Hermes **total and machine-checked**:

1. The **entire** Hermes HTTP + WS surface becomes a vendored, versioned, committed artifact
   (the denominator).
2. Pylon's **coverage** against that surface is measured and reported: implemented / missing /
   extra / schema-mismatch.
3. Every captured payload **decodes through Pylon's real Kotlin decoders** in tests, so a
   `first_branch_message`-class type drift (String on wire, `Int?` in Pylon — the current live
   bug) can never ship silently again.

## Non-goals

- No Hermes-side changes, no upstream PRs, no dependency on upstream issue #172288 landing.
- No automatic Kotlin DTO codegen (rejected for now — see options).
- No change to the hand-maintained client registries as the *runtime* source of truth; they
  become the thing we *check*, not the thing we replace.
- Nothing here runs builds/CI without an explicit user go-ahead (hot-reload rule).

## Why now (evidence)

- WS: Hermes publishes `apps/shared/src/gateway-contract.openrpc.json` (OpenRPC 1.3.2,
  ~1.4 MB, generated from `tui_gateway/contracts/` Pydantic models) per release tag, with an
  upstream staleness test. Authoritative and complete for the native gateway verbs.
- HTTP: no committed OpenAPI (upstream issue #172288, open, outside author, no PR). FastAPI
  serves a runtime `/openapi.json` (auth-gated; PR #50717 proposes relocating it under
  `/api/`), but many handlers return plain dicts / `JSONResponse`, so response schemas are
  empty or generic. The runtime doc covers paths, verbs, params and request bodies well.
- Pylon today: hand-maintained `HttpRoute` descriptors (one home: `shared/…/data/remote/`,
  per-domain `Routes.all`) and `WsMethods`/`RequestBindings` (one home: `shared/…/data/ws/`);
  recorded fixtures for a Pylon-subset of scenarios; `tools/check_recorded_drift.py` compares
  staged vs committed fixtures but (a) records no project-tree/branch scenario, (b) never
  decodes through Kotlin models, (c) has no full-surface denominator to diff against. Hence
  the live bug was invisible to every existing check.

## Options considered

| | Approach | Strength | Weakness | Verdict |
|---|---|---|---|---|
| A | Vendor upstream artifacts (OpenRPC tag + runtime OpenAPI dump) | Cheap, authoritative skeleton; covers request shapes + WS fully | Untyped dict responses → no response truth | **Adopt as skeleton** |
| B | Full wire capture + schema inference from a seeded pinned container | Ground truth for actual response shapes incl. plain-dict routes | Needs seeding discipline + volatility scrubbing | **Adopt as response truth** |
| C | Static analysis of Hermes router sources (read-only, from the pinned tag tarball) | Precise about unions/optional fields captures may miss | Brittle to upstream refactor | **Adopt targeted** (gap checklist only) |
| D | Generate Kotlin DTOs from schemas | Max type safety, kills hand-maintenance | Huge migration, wasmJs codegen churn, every release rewrites models | **Reject** — keep hand models, but check them |

Chosen blend: **A = denominator, B = response truth, C = gap checklist, D rejected**.
Coverage and drift are computed by comparing Pylon's registries + decoders against A+B.

## Artifacts (committed)

Single homes, mirroring the existing client split:

- `tools/contracts/vendor/openrpc.json` — vendored from the pinned Hermes release tag, with
  `recordedFrom {version, commit}` provenance (same convention as recorded fixtures).
- `tools/contracts/vendor/openapi.json` — runtime dump from the pinned container (probe both
  `/openapi.json` and `/api/openapi.json`; PR #50717 relocates it).
- `tools/contracts/surface.http.json` — normalized HTTP surface: path templates, verbs,
  params, request schemas (derived from the OpenAPI dump; route id = `METHOD /path/template`).
- `tools/contracts/surface.ws.json` — normalized WS surface: methods, params/result schemas,
  notifications, server-requests (derived from OpenRPC).
- `tools/contracts/gaps.json` — human-reviewed checklist of routes the captures cannot
  exercise (destructive, external/LLM-dependent, nondeterministic) plus static-analysis
  candidates; each entry carries a reason and a review decision.
- Captures: `shared/src/commonTest/fixtures/contract/http/<route-id>.json` and
  `…/contract/ws/<method>.json` — normalized exemplar payloads + inferred JSON Schemas.
  Kept under `commonTest` so JVM tests read them directly; one directory for HTTP, one for WS.

## Pipeline (tooling, all local + CI-runnable)

1. `tools/contracts/vendor.py --tag <tag>` — fetch OpenRPC (+ source tarball for static
   analysis) at the pin; write vendored artifacts with provenance.
2. `tools/contracts/dump_openapi.py` — boot the pinned pod (reuse `deploy/test/pod.sh`),
   authenticate, dump both doc URLs, normalize → `surface.http.json`.
3. `tools/contracts/capture.py` — boot pod with the kitchen-sink seed (see below); walk
   `surface.http.json`; GETs directly, mutations via seeded ids then read-back; normalize
   (extend `tools/fixture_normalize.py` + `tools/fixture_volatility.json`); merge variants
   into `anyOf` schemas; write captures. WS side: extend `tools/record_ws_fixtures.py` to
   cover the verb list from `surface.ws.json`, incl. a projects.tree scenario with a branched
   session (the live bug's missing scenario).
4. `tools/contracts/static_gaps.py` — parse router sources from the vendored tarball; list
   handlers returning raw dicts/`JSONResponse` and polymorphic serializers; emit review
   candidates into `gaps.json`.
5. `tools/contracts/coverage.py` — diff `surface.*.json` against Pylon's registries
   (`Routes.all` per domain, `WsMethods`) → `docs/contract-coverage.md`: implemented / missing
   / extra / path-shape-mismatch. This doubles as the feature-gap list for what Pylon should
   support next.
6. `tools/contracts/check_drift.py` — re-run vendor+dump+capture on the current pin, diff
   against committed artifacts; fail on unexplained drift (provenance-unchanged pattern from
   `check_recorded_drift.py`).

### Kitchen-sink seed (extends `deploy/test/seed.py`)

Projects incl. one with a **branched session whose branch message starts with a digit**, a
pinned/shelved session, an empty project, a messaging-source session (excluded-from-tree
path), cron jobs with both schedule representations, kanban board + workflow states, files
empty and non-empty, plugin installed and absent, vault locked and unlocked, a session with
zero messages and one with tool-content messages. Fixed ids; timestamps normalized in the
scrub list (container clock pinned if libfaketime is available in the image).

Destructive/external routes: capture request shape + one idempotent representative; mark
`destructive: true` in the surface manifest; LLM-dependent endpoints excluded with reason.

## Kotlin-side verification (the part that catches the bug class)

1. **Schema conformance (static):** a JVM test walks kotlinx `SerialDescriptor`s of every
   bound model (via `RequestBindings`/`RpcContracts` for WS, `HttpRoute` generics for HTTP)
   and diffs element names, optionality and primitive kinds against the vendored schemas'
   properties. Unknown/missing/renamed fields and `Int`-vs-`String` kind mismatches fail.
   Intentional divergences (fields Pylon deliberately ignores) live in a committed allowlist
   with reasons. **Limitation found during implementation:** OpenRPC 1.0.8 marks the
   project-tree session object `additionalProperties: true` and omits the branch fields
   entirely, so schema conformance alone would *not* catch the current
   `first_branch_message` bug. The capture-decode step below is mandatory for undeclared
   fields; the branch fix gets its own decode regression fixture in PR 1.
2. **Capture decode (dynamic):** `ContractDecodeTest` decodes every capture — requests and
   responses — through the actual decoders (`HermesJson` / route deserializers), not
   `JsonElement` passthrough. Any capture failing to decode is RED.
3. **Coverage report:** generated doc listing every Hermes route/method and Pylon status;
   committed and refreshed by the drift job so PRs show coverage movement.

JVM-only execution for the contract tests (wasmJs browser tests keep the existing subset);
   keeps runtime and flakiness bounded.

## PR slicing (2 PRs)

- **PR 1 — contract denominator + conformance:** vendoring tools, `surface.*.json`, coverage
  report, the schema-conformance JVM test, and the **fix for `first_branch_message`** driven
  TDD-style (RED: conformance test fails on `INT` vs `string`; GREEN: model becomes
  `String?` + a project-tree capture fixture with a digit-leading branch message proves the
  decode). This PR alone would have caught the live bug.
- **PR 2 — capture & decode everything:** capture tooling + kitchen-sink seed, WS scenario
  expansion (projects.tree incl. branch), `ContractDecodeTest` over all captures, static gap
  checklist, drift CI job (workflow file lands here; nothing runs without an explicit go).

## Acceptance criteria

- `check_drift.py` green on the current pin; demonstrably RED when a field type changes
  upstream (validated by locally reverting the `first_branch_message` fix).
- Coverage report enumerates the full Hermes HTTP + WS surface with Pylon status.
- Conformance + capture-decode tests both fail on the pre-fix model and pass after.
- No changes outside the Pylon repo; no assumptions beyond published artifacts and the
  pinned image's runtime behavior.

## Risks & mitigations

- OpenRPC may under-cover some params/results → capture layer + gap checklist backstop.
- Capture nondeterminism → centralized normalization + volatility list; provenance-gated
  drift failures, human adjudication on pin changes (existing pattern).
- Descriptor-vs-schema conformance false positives → committed allowlist with reasons.
- Kitchen-sink seed growth over time → seed stays the single canonical state, versioned with
  the pin; additions are additive.

## Open questions

- Keep the full-surface captures in `commonTest` (test-only visibility) vs a `contract/`
  top-level dir consumed by both tests and tooling — lean commonTest, revisit if tooling
  needs them at runtime.
- Whether to add the WS `projects.tree` scenario to the hand-picked recorded fixtures proper
  (PR 2) or only to the contract captures — lean both, since it is the regression that
  started this.
