# Endpoint Sweep Plan (PR2)

**Goal:** raise typed contract coverage from the PR1 baseline to the full request surface in one follow-up PR, without changing PR1's request policies or adding a universal RPC interface.

## Scope

- **WS request surface:** all 272 response-expecting methods in `surface.ws.json`.
- **HTTP request surface:** all 442 operations in `surface.http.json`.
- **Out of scope:** WS notifications (82) and server-initiated requests (21) are not client requests; they stay on the event/server-request seams.
- **Unchanged:** `HermesWsClient` remains the policy facade, `GatewayEdge` remains the typed WS door, `HttpExecutor` remains the HTTP door, and PR1's `WsRpcEngine` stays engine-only.

## Baseline

- WS typed coverage: **30 / 272** methods.
- HTTP typed coverage: **23 / 442** routes.
- HTTP captured fixtures decoding through typed routes: **11 / 135**.
- Conformance allowlist: live-vs-vendor gaps only; do not grow it during the sweep.

## Architecture

1. **One sweep tool, two emitters.** Extend `tools/contracts` with a deterministic generator that reads the vendored OpenRPC/OpenAPI + normalized surface manifests and emits:
   - generated WS `RpcEndpoint<P,R>` contracts and DTOs under `data/ws/rpc/generated/`
   - generated HTTP `HttpRoute` descriptors and DTOs under `data/remote/generated/`
   - a coverage manifest used by compile-time/test-time completeness checks
2. **Generate contracts, not behavior.** Generated code contains only schemas, serializers, route templates, and path/body builders. Policy, retries, auth, binding, and timeout selection stay in the existing facade/executor layers.
3. **Generated wire DTOs, manual domain models.** Wire DTOs and serializers are generated from the vendored surfaces plus explicit live-gateway overrides; domain/UI models stay hand-written behind boundary mappers. Existing manual wire DTOs are migrated per domain and removed once call sites move; overrides are tracked with a reason, never silent `JsonElement` fallbacks. Detailed plan: [2026-12-24-wire-model-generation.md](2026-12-24-wire-model-generation.md).
4. **Special transports stay explicit.** Multipart, streaming, binary, and raw-body operations use an explicit route descriptor or an existing non-JSON seam. If the seam is missing, add it in this PR rather than hiding the endpoint behind a generic map.
5. **Drift gate owns generated output.** `check_drift.py` also fails when generated files differ from the vendored surface. Generated code is committed and reproducible.

## TDD order

1. **RED — completeness and decode matrix**
   - Add a test that walks `surface.ws.json` and `surface.http.json` and asserts every request method/operation has a registered typed contract.
   - Add a test that walks all HTTP capture fixtures and asserts each decodes through a typed route.
   - Expected: both fail with the current 30/272, 23/442, 11/135 baseline.
2. **GREEN — generator + one vertical slice**
   - Implement the generator and run it for **sessions** first.
   - Migrate sessions' typed call sites, add capture decode assertions, and make the WS/HTTP slices green.
   - Keep every existing policy test passing.
3. **Repeat by domain in one PR**
   - Waves: existing domains → captured domains → remaining contract-only domains.
   - Each domain commit must compile, keep the matrix monotonically increasing, and pass `:shared:jvmTest`, relevant app tests, and `ktlintCheck`.
4. **REFACTOR — remove manual duplication**
   - Move remaining hand-assembled path/query/params/builders onto generated descriptors.
   - Keep explicit fail-closed checks, replay admission, privileged binding, and notifications untouched.

## Merge gates

- `python3 tools/contracts/check_drift.py` passes.
- `docs/contract-coverage.md` reports **272/272 WS** and **442/442 HTTP**.
- All **135 captured HTTP fixtures** decode through typed routes.
- WS typed adapter tests cover every registered request method; existing client policy tests stay green.
- `ktlintCheck`, `:shared:jvmTest`, and the affected app unit tests pass.
- No new public universal `request()`; no engine redesign in this PR.
