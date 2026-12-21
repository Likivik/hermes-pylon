# HTTP gateway fixtures

One JSON envelope per recorded gateway exchange. These files are the human-editable source of truth for
the HTTP half of the typed-gateway edge; `tools/gen-rpc-fixtures.py http-fixtures` compiles them into
`shared/src/commonTest/kotlin/com/m57/hermescontrol/data/remote/GeneratedHttpFixtures.kt`, which
`HttpFixtureDriftTest` consumes. They are compiled rather than read at runtime because `commonTest`
runs on `wasmJs` as well as the JVM and has no filesystem access.

## Naming and layout

- Flat directory; the filename stem **is** the fixture `id` (the generator rejects a mismatch).
- `<domain>.<action>[.<variant>].json`, lowercase, dots, no spaces — for example `status.get.json`,
  `sessions.messages.tool-content.json`, `auth.password-login.invalid.json`.
- One exchange per file. Error responses (`status >= 400`) carry the FastAPI `{"detail": ...}` body and
  are checked for status + verbatim error-body preservation, not DTO key drift.

## Envelope

```json
{
  "id": "sessions.messages",
  "method": "GET",
  "path_template": "/api/sessions/{session_id}/messages",
  "request": "GET /api/sessions/2026/abc/messages?limit=50&offset=0",
  "status": 200,
  "gateway_version": "synthetic",
  "source": "mockwebserver",
  "shape": "object",
  "body": { "messages": [] }
}
```

- `id` — matches the filename stem; unique.
- `method` — `GET`, `POST`, `PUT`, `PATCH` or `DELETE`.
- `path_template` — route shape with `{param}` placeholders (the comparison target for future typed
  routes). Not matched against a pattern yet.
- `request` — the exact wire request line (`method + path + query`) a fixed sample `HermesApi` call
  must produce. The drift test asserts byte-equality through `MockEngine`, so session-id slashes stay
  slashes, spaces are `%20`, and null query parameters are omitted.
- `status` — the HTTP status; the drift test's `MockEngine` answers with it.
- `gateway_version` — `"1.0.6"` for a live recording, or `"synthetic"` for a body seeded from an
  existing test literal. The generator copies the per-entry stamp verbatim.
- `source` — `recorded` (live gateway), `mockwebserver` (lifted from
  `HermesGatewayApiMockWebServerTest`/`McpApiContractTest`), or `inline-test` (lifted from a
  MockEngine/model test literal, or a minimal DTO-shaped seed when no HTTP test existed).
- `shape` — `object`, `list`, `map` or `any`; selects the key-drift comparison. `any` (and an empty
  body string) is used for `Unit` responses that are never decoded.
- `body` — the response JSON verbatim, pretty-printed with 2-space indent. The generator re-serialises
  it with `json.dumps(indent=2, ensure_ascii=False)` before emitting the Kotlin snapshot.

## Regenerating and checking

```bash
python3 tools/gen-rpc-fixtures.py http-fixtures          # write GeneratedHttpFixtures.kt
python3 tools/gen-rpc-fixtures.py http-fixtures --check  # exit 1 with a diff when stale (CI)
```

Re-running the generator on unchanged envelopes is a no-op on disk. CI runs the `--check` step next to
the WS audit; it needs no gateway environment.

## Recording or extending

- Prefer an existing payload from `HermesGatewayApiMockWebServerTest`, `McpApiContractTest`,
  `HermesApiTest` (shared or app) or a model serialization test; copy it into a new envelope once and
  leave the original test untouched.
- Keep the sample arguments in `HttpFixtureDriftTest`'s spec table consistent with `request`.
- Live capture is a follow-up: log in with `POST /auth/password-login`, GET the Tier-0 routes, stamp
  `gateway_version` from `GET /api/status`, and set `source: "recorded"` when overwriting an envelope.
- When a gateway adds a field the DTO deliberately ignores (for example `ModelInfoResponse`'s
  `capabilities`), list it in that spec's `allowExtra` set in `HttpFixtureDriftTest`. The allowlist is
  review-visible on purpose: every ignored key should be a decision, not an oversight.
