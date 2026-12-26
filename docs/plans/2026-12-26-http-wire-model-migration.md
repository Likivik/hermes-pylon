# HTTP Wire-Model Migration Plan

**Status:** Reviewed 2026-12-26 against merged `main` (`ad376a86`, PR #494). This is the durable plan; it is committed with the first implementation PR.

**Goal:** Eliminate duplicate wire serializers on the **client-used HTTP boundary** by making generated wire DTOs the single serialization source of truth for every endpoint the client consumes, with hand-written domain models behind explicit mappers. Route-coverage gates stay as they are: **442/442** operations and **135/135** capture fixtures.

**Non-goals:**
- No runtime adapters for all 442 generated operations. Unused server surface stays a generated catalog entry.
- No UI/domain redesign and no changes to transport policy (`HttpExecutor`, `HermesHttpClient`, timeouts, cancellation, auth renewal, profile scoping).
- No universal unsafe `request()` helper and no generic adapter helper until duplication is proven.
- No hand edits to files under `generated/`; no silent `JsonElement`, enum, or `Long`→`Int` fallbacks.

## Verified Baseline

- `main` = `ad376a86` (PR #494 merged). `shared` contains 419 generated HTTP route descriptors, 442 manifest routeIds, and 135 capture fixtures.
- Client-used wire migration is done for **files, cron, sessions**; these still use manually declared `HttpRoute` objects with generated wire DTOs behind mappers.
- 43 files outside `generated/` still declare `@Serializable`; the two in `data/remote` are `AuthPayloads.kt` and `ServerSupport.kt`.
- `ChatApi.kt` (7 suspend methods) is a likely streaming/SSE seam and needs an explicit disposition.
- Generated route descriptors are `internal` inside the shared module; `HttpExecutor` and `HttpRoute` live in `data/remote`.

## Closed Decisions

- **DECIDED 2026-12-26:** The completion target is **zero duplicate wire serializers on the client-used HTTP boundary**, not runtime adapters for all 442 operations.
- **DECIDED 2026-12-26:** Work is inventory-driven. Waves are cohesive client domains sized by real call sites; URL prefixes are only a starting hypothesis.
- **DECIDED 2026-12-26:** Generated **wire DTOs** and generated **route descriptors** are separate workstreams. DTO migration follows the proven files/cron/sessions pattern; runtime route adoption requires a separate compatibility spike.
- **DECIDED 2026-12-26:** Every seam (raw login, file bytes, multipart upload, empty-body acknowledgement, streaming/SSE, admin `JsonObject`) is registered with reason, owner, and removal condition. Silent fallbacks are forbidden.
- **DECIDED 2026-12-26:** `@Serializable` is removed from a domain/request class only after all gateway call sites are migrated or intentionally deleted. Models used for persistence/IPC are not de-serialized blindly.
- **DECIDED 2026-12-26:** One PR per wave; each PR is independently reviewable, revertible, and green on all gates. No mixed refactor and behavior change.

## Open Questions

- Facade granularity: does `HermesApi.kt` stay a thin delegation layer or dissolve into domain facades over time?
- Route adoption: after the compatibility spike, do we switch the already-migrated files/cron/sessions routes to generated descriptors, or keep manual routes indefinitely?
- Chat API: is streaming handled as a typed seam beside the generated DTOs, or does it stay raw for the foreseeable future?
- Guard scope: is a serializer-usage guard warranted, or do compile failures plus code review suffice?

## Phase 0 — Inventory and Baseline

**Objective:** Produce the authoritative inventory that sizes every later wave, from a clean, rebased workspace.

**Preconditions:**
- Working copy is clean, on/above merged `main` (`ad376a86`). Verify with `jj st` and `jj log -r @|main`; `jj new main` first if not.
- The inventory artifact lands next to this plan as `docs/plans/2026-12-26-http-wire-migration-inventory.md`.

**Steps:**
1. Run and record the baseline gates from `main`:
   - `./gradlew :shared:jvmTest :ui:jvmTest testDebugUnitTest --continue -Dorg.gradle.workers.max=4`
   - `./gradlew ktlintCheck checkColorLiterals`
   - `./gradlew lintDebug`
   - `./gradlew :shared:wasmJsBrowserTest :ui:wasmJsBrowserTest --continue -Dorg.gradle.workers.max=4` (CI-only if no local Chrome)
   - `python3 tools/contracts/check_drift.py`
   - `python3 tools/gen-rpc-fixtures.py route-manifest --check`
   - `python3 tools/contracts/static_gaps.py --check`
   - `python3 scripts/check_route_scope.py`
   - `python3 scripts/check_swallowed_exceptions.py`
   - `python3 tools/contracts/generate_wire_contracts.py --check`
2. Enumerate all client call sites: `HermesApi`, `ChatApi`, direct `HttpExecutor` use, `serializer()`, `encodeToString`, `decodeFromString`, Ktor body conversion, and manually declared `HttpRoute` objects.
3. For every client-used endpoint record: client facade/caller, current request/response types, generated wire types, current route declaration, capture/fixture coverage, error/nullability behavior, and numeric/enum semantics.
4. Classify **every routeId** into exactly one bucket:
   - **migrated** — files/cron/sessions (and any completed wave);
   - **migrate** — client-used JSON endpoint with a generated wire DTO;
   - **seam** — raw/binary/multipart/empty-body/streaming/admin-JSON, with reason;
   - **no-call-site** — generated catalog entry only; no migration needed;
   - **defer** — client-used but explicitly postponed, with reason.
5. Explicitly dispose of `AuthPayloads.kt`, `ServerSupport.kt`, and `ChatApi.kt` in the inventory.
6. Check domain models for non-gateway serialization use (persistence, IPC, tests) before planning serializer removal.

**Acceptance criteria:**
- Inventory table covers every client-used endpoint and classifies all 442 routeIds.
- Baseline gates all pass on `main`.
- No production code changes; the only diff is the inventory document.

**Go/no-go:** proceed to Phase 1 only with the inventory committed and reviewed.

## Phase 1 — Vertical Compatibility Slice

**Objective:** Decide whether generated **route descriptors** can safely be used at runtime, using one small client-used domain.

**Scope:** One small representative slice covering: plain GET, JSON POST with body, path parameter, query parameter, and 204/empty-body response. Compare request path/query/body and response behavior against the existing implementation and captured fixtures.

**Steps:**
1. RED: capture-backed tests for the slice through the generated wire DTO and mapper — response decode, request encode, path/query construction, malformed payload, required-field failure, unknown-key behavior, gateway error mapping, and cancellation.
2. Implement the mappers and typed route wiring; keep generated types inside the remote boundary.
3. If adopting a generated descriptor, prove it preserves path parameters, query ordering/encoding, headers, body encoding, status handling, and error mapping; otherwise keep the manual `HttpRoute` with generated wire DTOs.
4. Port or delete obsolete direct-serialization tests; no duplicate test paths.
5. Run the full gate set; record the route-adoption decision in the inventory.

**Acceptance criteria:**
- All new and existing tests pass; no public API or error behavior change.
- A written adopt/reject decision for generated route descriptors, backed by test evidence.
- No duplicate serializer for any migrated payload.

**Go/no-go:** review the slice and decision before sizing Phase 2 waves.

## Phase 2+ — Inventory-Driven Domain Waves

**Objective:** Migrate remaining client-used domains, one cohesive PR per wave, sized by the Phase 0 inventory. URL-prefix groups (skills/plugins/MCP, ops/admin/platform, etc.) are starting hypotheses only — the inventory decides the batches, and it may shrink the total work if many routes have no call sites.

**Per-wave process:**
1. RED: failing boundary tests first — capture-backed response decode **and** request-encode round trips (path, query, body JSON, headers).
2. Deliberate semantics for absent, null, empty, default, enum, and numeric-width values; no silent `Long`→`Int` truncation or unknown-enum fallback without a documented compatibility reason.
3. Keep mappers pure and explicit; keep generated types confined to the remote boundary; preserve return types and error behavior.
4. Remove a manual serializer only after all usages are migrated or intentionally deleted; port/remove direct-serialization tests.
5. No UI changes except compile fixes; no unrelated cleanup.

**Per-wave acceptance checklist:**
- Red tests written before production changes.
- Exact request path/query/body assertions; capture-backed response decoding.
- Mapper semantics and negative tests (malformed payload, missing required field, unknown enum).
- Unchanged public domain API and error behavior.
- No duplicate serializer; no generated-type leakage into UI/domain packages.
- No silent exception swallowing or cancellation swallowing.
- No hand edits to generated files.
- All local and CI gates green, including Wasm via CI when Chrome is unavailable locally.
- Small reviewable diff; no unrelated refactors.

## Phase 3 — Final Hardening

**Objective:** Prove completion and prevent regression.

**Steps:**
1. Finalize the **seam register**: every remaining manual route and raw serializer has reason, owner, and removal condition. Do not duplicate the generator's manual-route allowlist in another script.
2. If a serializer-usage guard is added, make it precise — account for serializer references, route declarations, and body usage, modeled on the WS `ContractConformanceTest` manual⊆generated assertion and the tested `scripts/check_*.py` pattern. A broad annotation grep is not acceptable. Skip the guard if compile failures plus review suffice.
3. Verify generated output is reproducible (`generate_wire_contracts.py --check`), all captures decode through generated DTOs, and no client-used endpoint has both manual and generated serializers.
4. Confirm remaining `@Serializable` models are persistence/domain-only or registered seams.
5. Run the complete CI-equivalent set: unit, Wasm, ktlint, Android lint, release compile check, APK build, drift, manifests, static gaps, route scope, swallowed exceptions, generator check.

**Definition of Done:**
- Every client-used JSON HTTP endpoint uses generated wire DTOs behind explicit mappers.
- Zero duplicate wire serializers on the client-used boundary.
- Every remaining manual route/serializer is a registered seam with a reason.
- 442/442 route coverage and 135/135 capture coverage unchanged.
- All CI-equivalent gates green.

## Risks and Mitigations

- **Generated DTOs reject legacy live payloads.** Capture-backed tests plus reasoned entries in `wire-schema-overrides.json`; never a silent fallback.
- **Route adoption changes behavior invisibly.** Separate compatibility spike; manual `HttpRoute` stays unless proven identical.
- **Domain models hide non-gateway serialization.** Phase 0 usage census; compile failures surface the rest; no blind de-serialization.
- **Big-bang regression risk.** One domain per PR, green gates between waves, revertible diffs.
- **Numeric/enum drift.** Explicit mapper conversions with range and value tests; document every deliberate narrowing.

## PR Strategy and Operational Notes

- Rebase onto the latest `main` before attempting the final merge — GitHub refuses to merge a PR whose head is behind base.
- Auto-merge is disabled in this repository; use a watcher and merge manually when checks are green.
- Treat canceled CI jobs as runner flakes first: rerun before debugging phantom lint failures.
- `check_route_scope.py` already excludes generated directories; extend existing tested scripts rather than adding parallel guards.
- Never force-move a pushed bookmark without safety checks; plain `jj git push --bookmark ...` after rebasing.
