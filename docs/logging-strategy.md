# Logging strategy

Status: implemented. Applies to `:shared`, `:ui` (android/jvm/wasmJs), `:app`, and the
dev server/browser shell.

## What exists

`HermesLog` is the single logging facade for shared code. It keeps the always-on
in-memory ring, applies redaction once, and hands the rendered line to Kermit.
Kermit 2.2.0 supplies the per-platform writers (`logcat` on Android, `console` on
web, stdout on JVM); the app does not carry a second logging facade or a custom
platform sink for normal output. The facade's engine is Kermit's `Logger`, kept
behind an internal seam so a test can swap in a logger with `TestLogWriter`.

Call sites record through `HermesLog.record(...)` (or the `d/i/w/e` helpers). One
record is a `LogRecord` with:

- `component` — short, stable, greppable (`net`, `ws`, `ui`, `fatal`).
- `severity` — `VERBOSE`, `DEBUG`, `INFO`, `WARN`, `ERROR`.
- `message` — the operation label, never a raw exception message.
- `errorType` — the throwable's simple class name only.
- `requestId` — the correlation id shared with the host.
- `diagnosticId` — the full `pf-…` failure id, when the record is a failure.
- `attributes` — a small flat map, already redacted and capped by the facade.

`LogRecord.render()` is the one line diagnostics, share bundles, tests and the
browser console all read:

```
net ERROR decode plugins error=SerializationException req=… diag=pf-… status=500
```

`HermesLog.setDebugLogging(...)` sets Kermit's `minSeverity`: `Verbose` in debug
builds, `Info` in release. Android reads it from `FLAG_DEBUGGABLE`; JVM and web
read `BuildFlags.isDebug`. The ring is independent of that gate and keeps every
record at its own threshold, so a release build still has field evidence.
Installing extra `LogSink`s is optional; the ring and Kermit are always present.

`NetworkLog` writes transport outcomes as records in `component=net`: a transport
failure is `WARN`, an HTTP outcome is `INFO`. URLs pass through `LogRedaction.url`
(query and fragment are dropped) before they reach the message.

## Diagnostic IDs and `UiFailure`

A technical failure gets exactly one `FailureReport`, minted by
`reportUnexpectedFailure`: `diagnosticId = "pf-" + Uuid.random()` and one
`HermesLog.record` in the same call. There is no second ID and no second record
for the same failure.

- The **full** ID is retained on `FailureReport`, the `LogRecord`,
  `UiFailure.diagnosticId`, logs and Copy details. Grep the host log and the
  copied line for it verbatim.
- The **short** form (`pf-` plus the first eight id characters) is what the UI
  shows next to Copy details; it is a display convenience, not what gets recorded.
- `FailureReport`'s constructor is internal to `:shared`, so a technical failure
  cannot be manufactured with a made-up ID.

`UiFailure` is the screen-facing failure value:

- `UiFailure.expected(message, details)` — an expected domain/validation refusal.
  No record, no report, no ID. It is normal product behaviour, not a failure.
- `UiFailure.unexpected(component, operation, error, message)` — records one
  `ERROR` through `reportUnexpectedFailure` and carries the returned report. The
  caller supplies the user-safe message; the raw exception text stays out.
- `UiFailure.fromNetwork(result, message)` — for technical network failures
  (`Connection`, `Unknown`, `Http` 429/5xx) it reuses the report already recorded
  by `safeApiCall`; it does not log again. A technical failure without a report is
  an internal contract violation and throws. Expected HTTP/domain refusals stay
  quiet and keep their safe domain text.

`UiFailure.copyDetails(records = HermesLog.records.value)` is the Copy details
action. It looks up the already-recorded, already-redacted `LogRecord` for the
full ID and returns its `render()` (or `diagnosticId=<id>` if the ring has rolled
past it). It never logs and never adds fields that bypass the sink boundary.

## Exact-once ownership

Every failure has one owner that records it; everything downstream carries the
report instead of logging it again.

| Where the failure originates | Who records it | What the UI gets |
| --- | --- | --- |
| Terminal network call in `safeApiCall` | Network boundary, once | `NetworkResult.Failure` with `FailureReport` |
| Expected HTTP/domain refusal in `safeApiCall` | Nobody | `NetworkResult.Failure` with `report = null` |
| UI code's unexpected exception | `UiFailure.unexpected` | `UiFailure` with the new report |
| Uncaught exception on JVM/Android | `FatalFailureReporter` | Fatal record with `component=fatal` |
| Browser/uncaught error on wasm | Browser shell error tap | `kind=client-error` in the dev log + persistent error surface |

Rules that follow from the table:

- `safeApiCall` reports only the terminal attempt. Retries and cancellation never
  produce a record; a successful retry produces none either.
- `UiFailure.fromNetwork` and every ViewModel must not call
  `reportUnexpectedFailure` for an error that already carries a report.
- A handled failure is caught and converted into a typed result before it reaches
  the platform's default uncaught handler. Global handlers exist for uncaught
  failures only; a handled network error must never appear as a fatal record.
- The test suite pins the guards for this: a failure carries one report, and the
  same diagnostic id appears in the ring and the rendered line.

## Severity and expected outcomes

| Outcome | Severity | Recorded? |
| --- | --- | --- |
| HTTP 4xx other than 429 (expected refusal) | — | No |
| Auth expiry after renewal/sign-out | — | No failure record (expected flow) |
| Terminal HTTP 429 or 5xx | `WARN` | Yes; `status=<code>` attribute, never the body |
| Terminal transport/`IOException` | `WARN` | Yes; `error=IOException` |
| Deserialization failure (`SerializationException`) | `ERROR` | Yes; `error=SerializationException` |
| Any other unexpected exception in `safeApiCall` | `ERROR` | Yes; simple error type only |
| Cancelled call | — | No (re-thrown) |
| Uncaught JVM/Android exception | `ERROR` | Yes; `component=fatal`, operation `uncaught failure` |
| Browser uncaught error/console.error | `client-error` | Browser tap → dev-server log |

`WARN` means the operation failed in a recoverable/degraded way (a retry may
work, or the server refused transiently); `ERROR` means the operation failed in a
way the user sees and code could not interpret. A handled failure does not
become fatal just because a screen chooses to show an error state.

## Redaction

Redaction belongs to the boundary, not to call sites.

- `HermesLog.record` runs `LogRedaction.attributes`: secret-named attributes
  (`authorization`, `cookie`, `token`, `ticket`, `password`, `api_key`, …) are
  replaced with `<redacted len=N>`, values capped at 200 chars, at most 12
  attributes. No sink or call site can bypass it.
- Failure records carry operation, error type, status/attributes and the
  diagnostic ID. The throwable message and response body are not included.
- `LogRedaction.url` strips query and fragment wholesale before `NetworkLog`
  records a URL.
- The browser shell redacts
  `ticket|token|key|secret|password|access_token|refresh_token|api_key` from
  query and assignment shapes in its client-error summary (`token=…` →
  `token=[redacted]`) and never reads cookies, localStorage, or credentials.
- `POST /__pylon/client-error` redacts the same assignment shapes again before
  writing `PROXY_LOG`, so an older/raw client cannot leak a secret-shaped value
  through the endpoint. The shell's `diag=pf-…` and the separate `diagnosticId`
  field are preserved unchanged.
- Diagnostics bundles contain only the already-rendered ring records plus build
  facts; they are not a raw state dump.

## Fatal handlers

`FatalFailureReporter` (shared) builds one `ERROR` record with
`component=fatal`, operation `uncaught failure`, and the throwable's simple type.
It never throws: a failure while reporting cannot replace or swallow the original
crash. The platform installer on JVM/Android installs it as the process default
uncaught-exception handler before startup work, then delegates to the previous
handler so the crash still terminates and is still visible. It is installed by
both the Android application entry and the JVM desktop entry.

Wasm has no process-wide uncaught-exception hook. The browser shell installs the
error tap before the app loads: `error` (capture), `unhandledrejection`,
`console.error` and resource errors. After the boot overlay is gone, a fatal page
error gets a persistent `#pylon-error` surface instead of a silent black screen.
The tap keeps a bounded in-page ring and a bounded number of POSTs.

## Wasm console and the preview tap

On wasmJs, Kermit's default writer calls `console.error` (and the matching
console method for other severities). The rendered `LogRecord` line therefore
appears in DevTools exactly once: component, severity, operation, `error=…`,
`request=…`, `diag=pf-…`. `shared/src/wasmJsTest/.../NetworkFailureConsoleTest`
is the characterization test for the real `safeApiCall` serialization path on
that console; it changes no production code.

The shell wraps `console.error` so each call is also recorded by the error tap.
The tap posts a JSON summary to `POST /__pylon/client-error` on the same origin
with `credentials: "omit"` and `cache: "no-store"`. It:

- preserves an existing `diag=pf-…` from the rendered line, or mints one `pf-…`
  for a browser event that has none;
- caps message/stack/field lengths and the in-page ring;
- strips query parameters and redacts secret-shaped assignments;
- never includes cookies, tokens, localStorage or request bodies.

The dev server answers `/__pylon/client-error` locally; it never proxies it to
the gateway. The body is bounded (16 KiB), must be a JSON object, is flattened to
bounded scalar fields and appended to `PROXY_LOG` as one line with
`kind=client-error`, `client_kind` (e.g. `console.error`), `client_ts` and the
redacted summary. Invalid/oversized bodies get `400`; a valid one gets `204`.

The same request log carries one JSON line per proxy/static request with query
strings stripped and a `req` id, so a browser failure and the requests around it
join on the diagnostic id or request id. The server's own stderr (including
startup refusals and tracebacks) is captured separately in `SERVE_LOG`; it is
not the client-error channel and is not uploaded as browser evidence.

## CI evidence

- `unit.yml` uploads `jvm-test-results` with `if: always()`, 7-day retention and
  `if-no-files-found: ignore`: XML results and HTML reports for
  `app/build/test-results/testDebugUnitTest`,
  `app/build/reports/tests/testDebugUnitTest`,
  `shared/build/test-results/jvmTest`, `shared/build/reports/tests/jvmTest`,
  `ui/build/test-results/jvmTest`, `ui/build/reports/tests/jvmTest`. The existing
  `wasm-test-reports` artifact is retained as-is (14 days).
- `browser-files-optional.yml` uploads `browser-files-evidence` with
  `if: always()`, 7-day retention and `if-no-files-found: ignore`: Playwright
  `test-results/` and `playwright-report/`, plus only the redacted Pylon
  `dev-server-requests.log` (request + `client-error` lines) copied out of the
  dist container. Raw gateway logs are printed to the job console on failure but
  are never uploaded.
- Existing Android artifacts are unchanged.

## What this is not

Not a metrics/tracing system and not general crash reporting beyond the fatal
record. Bodies, WebSocket frames and high-volume request detail do not belong in
the ring by default; the ring is bounded and must never be able to take the app
down.
