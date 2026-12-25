# Generated Wire Models Plan

**Goal:** make generated wire DTOs the single source of truth for HTTP and WS serialization, while keeping domain/UI models hand-written behind explicit boundary mappers.

## Boundary

```text
vendor OpenRPC/OpenAPI + live conformance overrides
        ↓ generate
wire DTOs / endpoint descriptors
        ↓ decode + map explicitly
domain models (manual, UI-facing)
        ↓
UI / repositories / use cases
```

- **Generated wire layer:** `@Serializable` request/result DTOs, endpoint descriptors, and path/body builders. No behavior, no computed properties, no UI convenience fields.
- **Manual domain layer:** UI-facing types, computed helpers, defaults, and invariants stay hand-written.
- **Overrides:** only where the live gateway differs from the vendored schema. Each override records its reason and corresponds to the existing conformance allowlist; no silent `JsonElement` fallbacks.

## TDD sequence

1. **RED — generated decode + mapping matrix**
   - Add a test that decodes every captured HTTP fixture through generated wire DTOs and then maps to its domain model.
   - Add a WS fixture/contract test that decodes generated result DTOs and maps to domain models.
   - Expected: fails until the generated wire layer exists and the domain mapper is written.
2. **GREEN — first vertical slice**
   - Generate DTOs for **sessions** first: wire DTOs, mapper, serializers, and endpoint contracts.
   - Replace manual serializers on that slice only; keep existing domain behavior tests green.
3. **Wave migration**
   - Repeat per domain with the sweep: generate wire DTOs → add mapper → replace route/endpoint serializers → delete superseded manual wire DTOs.
   - Do not keep two serializers for the same wire payload; one source of truth per endpoint.
4. **REFACTOR**
   - Remove `@Serializable` from manual types that become domain-only.
   - Add a compile/static check that generated wire packages do not leak into UI/domain packages.
   - Keep dto-to-domain mapping tests alongside capture tests.

## Guardrails

- Generated files carry a header and are reproducible; `check_drift.py` fails on drift or stale generated output.
- Existing manual models are migrated, not shadowed; delete old DTOs in the same domain commit.
- Special cases (multipart, streaming, binary, raw JSON) use explicit typed seams or documented overrides.
- Domain models may keep `JsonElement` where the UI truly needs open-ended shape; that decision is explicit, not generated fallback.
- No change to `WsRpcEngine` policies, `GatewayEdge`, or `HttpExecutor` behavior in this work.

## Verification

- All 135 captured HTTP fixtures decode through generated wire DTOs and map to domain models.
- WS generated result DTOs decode under the existing contract tests.
- No duplicate serializers remain for migrated endpoints.
- `python3 tools/contracts/check_drift.py`, `:shared:jvmTest`, relevant app tests, and `ktlintCheck` pass.
