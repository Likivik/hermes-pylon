# Pylon Plugin Host Surface Plan

**Status:** Plan only, reviewed 2026-12-28; all open questions closed. Researched and verified against Pylon `main` at `5cb11c05ace1`, Hermes Agent `v1.1.1` (released 2026-12-24), `pedroberaldo87/Hermes-Warden` `main` at `0.1.8` (`0cb279bd518dc44c1eec7badc0d4134c8dc2547a`, 2026-12-20; latest tagged release `v0.1.4`, 2026-11-17), and `red4711/dropvault` `main` at `0.1.0` (`52efc8b5eb4ca5d653f510c93d6e1a285547f0a2`, 2026-12-22; no releases). Local nix-env gateway is **1.0.6** (`bfc3c81c`). Repo contract pin is now **v1.1.1** (updated 2026-12-28; `tools/contracts/pin.json`). Plan targets **v1.1.1** contracts while keeping a scratch v1.1.1 gateway for verification and no hard refusal while the single deployment is 1.0.6.

**Goal:** Make Pylon a complete Hermes plugin consumer without plugin-specific native code: plugin discovery and lifecycle, arbitrary plugin REST APIs, plugin pages, plugin WebSockets, server-request prompts, and a masked dialog host. Warden and Dropvault must be usable from a phone; Warden's agent-triggered prompts must never require a desktop window.

**Non-goals:**
- No Hermes server, gateway, Webapp, or plugin changes.
- No reimplementation of React or the Hermes plugin SDK in Compose.
- No arbitrary HTTP proxy. The only reachable hosts are the configured Hermes gateway and its plugin routes.
- No secret values in chat, model context, logs, analytics, crash reports, history, or persistent Pylon storage.
- No background plugin runner. Plugin code executes on the Hermes server; plugin UI executes inside the hosted Webapp page.
- No native Warden ticket/reveal clipboard feature in the first implementation. The Warden page in the WebView owns delivery tickets; native code handles unlock/login/confirm/secret prompts.
- No native OAuth client in Pylon. Plugin OAuth remains server-side PKCE as Hermes v1.1.1 already implements it in `plugin_oauth.py`.

## Verified Baseline

### Pylon

- `shared/src/commonMain/kotlin/com/m57/hermescontrol/data/ws/rpc/ServerFrames.kt` currently decodes and responds to `approval`, `clarify`, `sudo`, `secret`, `vault.unlock_prompt`, `vault.save_login`, and `vault.code`.
- `ui/src/commonMain/kotlin/com/m57/hermescontrol/ui/chat/ChatServerRequests.kt` already renders these frames and `ChatViewModel.respondToServerRequest` already sends replies.
- `shared/src/commonMain/kotlin/com/m57/hermescontrol/data/ws/HermesWsClient.kt` has `respondToServerRequest` and the binding checks for live socket/profile/session identity.
- `app/src/test/java/com/m57/hermescontrol/data/ws/HermesWsClientTest.kt` contains replay provenance tests around lines 448–532. The `assertNull` there is about rejecting unknown/unrelated/duplicate/stale/malformed `open_requests` replay, not about missing answering. Do not read it as “no server-request support.”
- Unknown server-request methods are decoded as `null` by `ServerFrames.decode` and therefore ignored by the chat surface. This is the real current gap.
- `client.capabilities` is present in the generated WS contract, but no non-generated call site exists in Pylon today.
- `ui/src/commonMain/kotlin/com/m57/hermescontrol/ui/plugins/PluginsScreen.kt` and `PluginsViewModel.kt` already render the dashboard plugin hub. There is no generic plugin page host, no generic plugin REST client, and no plugin WebSocket client.
- `shared/src/commonMain/kotlin/com/m57/hermescontrol/data/model/PluginInfo.kt` already models `dashboard_manifest`, `tab`, and `user_hidden`.
- `ui/src/commonMain/kotlin/com/m57/hermescontrol/data/remote/CookieSerialization.kt` preserves `httpOnly`, `secure`, `hostOnly`, and `sameSite` on cookies. So the encrypted cookie store can be mirrored into Android `CookieManager` without silently dropping HttpOnly.

### Hermes v1.1.1

- `tui_gateway/contracts/server_requests.py` defines these server requests: `clarify`, `setup_beat`, `approval`, `sudo`, `secret`, `vault.unlock_prompt`, `vault.save_login`, `vault.code`, `terminal.read`, `preview.read`, `window.read`, `preview.act`, `tour`, `theme.apply`, `theme.pick`, `plugin.request`, `device.authorize`, `device.exec`, `device.cancel`, `device.release`.
- `client.capabilities` exists in v1.0.6 and v1.1.1. The vendored v1.0.8 OpenRPC contract in `tools/contracts/vendor/openrpc.json` also contains it.
- Plugin discovery and lifecycle: dashboard plugins hub plus install/enable/disable/update/remove routes; capability consent is part of the install/update contract.
- Plugin pages: `web/src/App.tsx` in the Hermes v1.1.1 checkout builds Webapp routes from `dashboard_manifest.tab.path` and honors `tab.override` and `tab.hidden`. `web/src/pages/PluginsPage.tsx` links to those pages.
- Plugin API: plugin routers are mounted under `/api/plugins/<plugin-name>/`; the routes use the dashboard session cookie. Warden’s secret-bearing routes additionally refuse non-loopback plain HTTP, so the phone path must use HTTPS (Tailscale Serve is valid).
- Plugin WebSockets: plugin-scoped single-use tickets, redeemed through a plugin subprotocol, not the main gateway socket ticket.
- Plugin OAuth: `plugin_oauth.py` keeps OAuth server-side. Pylon should not become an OAuth redirect target.
- Plugin cards/media/packs: `plugin_cards.py`, `plugin_media.py`, and `plugin_packs.py` are server-side. Pylon may render or ignore cards; it does not need a native implementation for this plan.

### Warden

- Warden `main` manifest version is **0.1.8**.
- `hermes_warden/broker.py` sanitizer accepts only surface ids that start with `desktop` and are at most 64 characters. The JS page uses `desktop-` plus a random suffix.
- `desktop/plugin.js` polls `/api/plugins/hermes-warden/pending?surface=...`, then acks and answers `/prompts/{id}/ack` and `/prompts/{id}/answer`.
- Prompt kinds verified in `desktop/plugin.js`: `unlock`, `secret`, `confirm`, and `login`. `background: true` is sent only for `unlock` and `login`.

### Dropvault

- Dropvault `main` manifest version is **0.1.0**.
- It is a plugin page plus persisted plugin API and should work through the generic plugin page host without a custom adapter.

## Risks and Mitigations

- **Risk:** Warden’s hosted page and the native adapter both answer the same prompt.
  **Mitigation:** Native adapter uses a distinct surface id and pauses polling while the Warden page is open; Warden’s server-side surface arbitration remains authoritative.
- **Risk:** A plugin page uses `tab.override` to replace a built-in Webapp route, and Pylon accidentally hides a native screen.
  **DECIDED 2026-12-28:** Pylon never replaces its own screens. A manifest `tab.override` is ignored for Pylon navigation; the plugin page stays available only as a read-only link from plugin details. The hosted URL is the Webapp route (`tab.override` when present, otherwise `tab.path`).
- **Risk:** A gateway predates plugin page routes or returns 404/405 for the page route.
  **DECIDED 2026-12-28:** Show the plugin page entry only when the plugin hub has page metadata. If the WebView main-frame load returns 404 or 405, show `Plugin pages need a newer Hermes gateway` and close the host; do not try a fallback URL.
- **Risk:** Plugin OAuth redirects leak into Pylon.
  **DECIDED 2026-12-28:** Pylon does not register an OAuth redirect handler; plugin OAuth remains server-side PKCE. Pylon only shows auth-required state.

## Closed Decisions

- **DECIDED 2026-12-28:** Pylon is a gateway consumer only. Do not add plugin endpoints, prompt endpoints, or compatibility shims to Hermes.
- **DECIDED 2026-12-28:** Plugin management uses the existing generated HTTP plugin routes. Chat prompts use the gateway WebSocket server-request path. Keep the HTTP and WebSocket facades separate.
- **DECIDED 2026-12-28:** Generic plugin UI is a platform WebView/iframe host loading the Hermes Webapp plugin page from the configured gateway origin. Pylon does not translate plugin pages into Compose.
- **DECIDED 2026-12-28:** The first implementation target is Android WebView. Other KMP targets compile with a disabled host state until they get a real host; no fake fallback that claims a page works.
- **DECIDED 2026-12-28:** Advertise `server_requests: true` only after every supported existing frame and a safe response for every unsupported frame are covered by tests. Unknown server requests must never be silently dropped once advertised.
- **DECIDED 2026-12-28:** Warden’s automatic prompts need a small **Warden prompt adapter** because Warden has no generic prompt API. The plugin page remains generic; only the adapter knows Warden’s verified pending endpoint. Unknown prompt kinds fall back to opening the hosted Warden page; native code does not ack them.
- **DECIDED 2026-12-28:** Plugin secrets are memory-only. The native prompt state clears immediately after submit/cancel/expiry; no secret is put in logs, Snackbar text, analytics, saved UI state, or navigation arguments.
- **DECIDED 2026-12-28:** Contract pin moves from v1.0.8 to v1.1.1 before feature work. New plugin capabilities are feature-detected from actual responses and availability; do not add a hard version refusal while the single deployment is 1.0.6.

## Capability Matrix

| Plugin capability | Pylon treatment |
|---|---|
| Server-side tools, hooks, middleware, commands, memory/context providers | Already reached through normal gateway chat and RPC. Add regression tests for plugin command ownership and `clarify.owner`. |
| Plugin lifecycle, catalog, capability consent, settings, updates | Existing HTTP plugin domain extended to the v1.1.1 hub contract; UI completes missing consent/settings/page actions. |
| Plugin REST API | Scoped authenticated client under the configured gateway origin; no arbitrary URL/proxy API. |
| Plugin WebSocket API | Plugin-scoped ticket seam for hosted pages and future native plugin clients; never reuse a main gateway WS ticket. |
| Plugin pages/routes | Generic hosted WebView page from the plugin manifest; navigation entry per page, including hidden pages under plugin details. |
| Gateway server requests (`approval`, `clarify`, `sudo`, `secret`, `vault.*`) | Existing native masked prompt UI, now reachable because Pylon advertises `client.capabilities`. |
| `plugin.request` | Explicit `{ok:false, error:"Pylon is not a plugin desktop host"}` response if it ever reaches Pylon. No hanging request. |
| `setup_beat`, `terminal.read`, `preview.read`, `window.read`, `preview.act`, `tour`, `theme.apply`, `theme.pick` | Explicit typed refusal unless a real Pylon surface is added later. Never silently drop. |
| Device bridge (`device.authorize`, `device.exec`, `device.cancel`, `device.release`) | Do not advertise. Refuse if received. |
| Plugin OAuth | Server-side PKCE only. Pylon surfaces auth-required state, but never handles redirects. |
| Plugin cards | Render if the chat surface already receives them; otherwise ignore gracefully. No native protocol work in this plan. |
| Plugin media | Server-side. No Pylon work in this plan. |
| Plugin packs | Server-side. No Pylon work in this plan. |
| Warden agent prompts | Native Warden pending adapter for `unlock`, `secret`, `confirm`, `login`; masked dialog; other kinds open the Warden page without native ack. |
| Warden delivery tickets/reveal/clipboard | Handled inside the hosted Warden page, not by native Pylon in this plan. |
| Plugin page host on wasm/JVM | Unavailable state until a real host exists; compile-safe placeholder. |

## Phase 0 — Pin v1.1.1 and Capture Contract Fixtures

**Objective:** Align Pylon’s generated contracts and tests with the latest Hermes release before changing behavior.

1. Update `tools/contracts/pin.json` to `v1.1.1` using the existing contract vendor/regeneration workflow. Do not hand-edit files under `generated/`.
2. Regenerate HTTP and WS wire contracts, route metadata, and fixtures. Review the diff for plugin hub, plugin page assets, plugin socket ticket, `client.capabilities`, `server_requests`, `request.cancel`, and `plugin.request`.
3. Add or refresh redacted fixtures for:
   - `client.capabilities` request/result shape.
   - A `server_requests` replay in `open_requests` with a `secret` frame and `request.cancel`.
   - `/api/dashboard/plugins/hub` with a plugin that has pages, capability consent, and settings.
   - Warden `/pending` response with one prompt and zero tickets; fake values only.
4. Run the existing drift/static-gap/route-manifest checks and record the exact diff. If v1.1.1 removed or changed a Pylon-used route, stop and record it as a separate migration slice before plugin work.
5. Add a test that the generated plugin route catalog contains the dashboard hub, plugin API prefix, and Webapp plugin socket-ticket contract used by this plan.
6. **Scratch v1.1.1 gateway:** stand up a disposable gateway from the `/tmp/hermes-v1.1.1` checkout on a separate port and scratch home. Do not touch the deployed 1.0.6 gateway. Record the exact port, home path, and how to stop it.

**Acceptance:** `main` builds with the v1.1.1 pin; all contract checks pass; no hand-written wire serializer is introduced outside generated DTO/mappers; scratch gateway is documented.

## Phase 1 — Advertise Server Requests Safely

**Objective:** Turn on Hermes server→client requests without breaking chat when new prompt types arrive.

1. In `HermesWsClient`, send `client.capabilities` after each `gateway.ready`, before session RPCs that may trigger prompts. Use the generated contract and a typed method constant in `WsMethods`. Record the capability result per connection generation.
2. Add tests in `HermesWsClientTest` with a fake server that requires the capability before sending a `secret` request. Assert:
   - Pylon sends the capability exactly once per connection.
   - The server sees `server_requests: true`.
   - `open_requests` replay on `session.resume` reaches the prompt surface.
   - `request.cancel` clears the matching prompt.
   - A reconnect re-advertises on the new connection.
3. Audit every server-request method in the v1.1.1 contract. Keep the existing native prompt handlers for `approval`, `clarify`, `sudo`, `secret`, and `vault.*`.
4. Add explicit responses for unsupported methods that v1.1.1 can send to an advertised client:
   - `plugin.request` → `{ok:false, error:"Pylon is not a plugin desktop host"}` unless a hosted plugin page bridge handles it.
   - `setup_beat`, `terminal.read`, `preview.read`, `window.read`, `preview.act`, `tour`, `theme.apply`, `theme.pick` → implement if Pylon has a real surface for them; otherwise answer with a typed refusal rather than returning `null` or dropping the frame.
   - `device.authorize`, `device.exec`, `device.cancel`, `device.release` → do not advertise; refuse if received.
   - Unknown method → JSON-RPC error response; never leave the request dangling.
5. Preserve `ClarifyFrame.owner` in the UI model and show plugin command attribution when present. Add a test proving a plugin command’s `ctx.ask_choice` still resolves.
6. Add secret-safety tests: submitted secret value is absent from `UiState` after completion, absent from log output, absent from test fixtures, and dialog state is cleared on cancel/cancel frame/timeout.

**Acceptance:** Pylon advertises the capability only with complete handler coverage; all server-request tests pass; unsupported requests fail fast.

## Phase 2 — Scoped Plugin API and Plugin WebSocket Ticket Seam

**Objective:** Give plugin code a single safe way to call `/api/plugins/<plugin>/...` without becoming an open proxy.

1. Add a shared `PluginApi` domain beside the existing `HermesApi` plugin methods, built on `HttpExecutor` and the shared `PersistentCookieJar`. It must:
   - Accept only an installed plugin id resolved from the plugins hub.
   - Build `/api/plugins/{encodedPlugin}/{encodedPath}` from path segments; reject `..`, encoded separators, absolute URLs, schemes, query-based path escapes, and empty plugin ids.
   - Send only to the configured gateway origin; never follow redirects to another origin.
   - Bound response body size and timeouts; map non-2xx plugin envelopes to typed errors.
   - Log only method, plugin id, route template, status code, and duration. Never log bodies, headers, cookies, query values, or secrets.
2. Add a `PluginSocketTicket` domain for plugin WebSockets:
   - Mint through the Webapp socket-ticket route with `socket=plugin` and the plugin id.
   - Redeem the single-use ticket only for that plugin namespace.
   - Keep this ticket path separate from `HermesWsClient`’s main gateway ticket.
   - The first consumer is the hosted plugin page; a native plugin socket client is optional future work.
3. Add `PluginApiTest` with a mock engine covering path escaping, traversal rejection, 401 session expiry, non-JSON error body, oversized response, redirect to another origin, and no-secret-logging assertions.
4. Add Warden HTTPS policy: secret-bearing plugin API calls fail closed on remote plain HTTP. Loopback HTTP is allowed in development; Tailscale Serve HTTPS is the normal phone path.

**Acceptance:** Plugin API tests pass on JVM; no API surface can target an arbitrary host; plugin WS tickets are single-use and plugin-scoped.

## Phase 3 — Generic Plugin Page Host

**Objective:** Render arbitrary Hermes plugin pages without per-plugin Compose code.

1. Extend the plugin hub mapping/model (`PluginInfo` and its remote domain) to retain page metadata from the v1.1.1 hub: page id/title/icon/entry/route/profile scope and hidden flag. Add mapper tests for missing/legacy fields.
2. Add a Plugins section entry for every page and an “Open plugin page” action in plugin details. Hidden pages remain reachable from details so Warden’s hidden tab is usable.
3. Add `PluginPageDestination(pluginId, pageId)` to `NavigationKeys` and wire it through `ScreenGraphEntries`; back navigation returns to the previous app screen, not a blank WebView history entry.
4. Introduce `PluginPageHost` as a common UI seam with a platform implementation:
   - Android: Compose `AndroidView` wrapping `WebView`.
   - URL policy: only `https://<configured-gateway>` (or loopback HTTP in dev) plus the manifest page path; no arbitrary redirects, `file:`, `content:`, `javascript:` navigation, or third-party origins. External links open in the system browser.
   - Load the Hermes Webapp plugin page from the gateway origin. The page runs its own SDK and plugin JavaScript.
   - Disable file access, mixed content, universal access from file URLs, WebView debugging in release, and JavaScript console/network logging in release.
   - Do not expose a JavaScript bridge with cookies, tokens, filesystem, clipboard, or secret access. The WebView uses its normal DOM APIs only.
5. Sync authentication:
   - Before loading, copy the active gateway’s session cookies from the existing encrypted `PersistentCookieJar` into Android `CookieManager` for the exact gateway origin; include HttpOnly cookies through `setCookie`.
   - Do not create a second plaintext cookie store. Clear WebView cookies on logout, server switch, and account invalidation.
   - If the session expires, return to the existing login flow; the plugin page must show its own unauthorized state, not leak a token in a URL.
6. Feature detection:
   - Android shows the WebView host when a page descriptor exists and the gateway exposes plugin pages.
   - wasm/JVM compile with the common unavailable state until an iframe/desktop host exists. No “open external browser” action that silently drops the session.
7. Tests:
   - `PluginPageUrlPolicyTest`: allowed origin/path, rejected redirect, rejected scheme, sibling host, path traversal.
   - `PluginPageCookieSyncTest`: fake cookie source and fake WebView host verify exact-origin cookies and clear-on-logout.
   - Compose/navigation tests with a fake page host for page entry, hidden page access, and back behavior.
   - Device gate: open Warden and Dropvault pages against a TLS preview gateway, verify login cookie works and no secret is logged.

**Acceptance:** A plugin page appears from the hub and renders authenticated in Android WebView; no plugin-specific UI code; all URL and cookie tests pass.

## Phase 4 — Warden Native Prompt Adapter

**Objective:** Let a Warden tool trigger a masked prompt on the phone while the user is in chat, without a desktop window.

1. Add a common `PluginPromptClient` contract for prompt observation/ack/answer/cancel so the UI is not coupled to Warden. Keep the built-in server-request prompt path separate; do not merge their state machines.
2. Implement `WardenPromptClient` on top of `PluginApi` using verified Warden `0.1.8` routes:
   - Surface id: `desktop-pylon-<stable-install-id>` (Warden sanitizer requires the `desktop` prefix; max 64 characters).
   - `GET /pending?surface=...` with a bounded timeout and backoff.
   - `POST /prompts/{id}/ack` when the masked dialog is actually shown.
   - `POST /prompts/{id}/answer` with `{values, surface}` or `{cancel:true, surface}`; pass `background:true` for `unlock` and `login` as Warden’s page does.
   - Never claim tickets; ticket/reveal stays in the hosted Warden page.
3. Lifecycle rules:
   - Poll only while the app is foregrounded, a gateway session is active, the plugin is installed and enabled, and HTTPS/loopback policy passes.
   - Stop polling on background, logout, server switch, or connection loss; cancel in-memory prompt state.
   - Use a distinct surface id from the hosted Warden page and pause native polling while that page is open, so Warden never sees two competing surfaces for the same prompt.
   - Deduplicate by prompt id; clear the dialog immediately after submit/cancel/expiry; keep only the minimal in-memory value until the HTTP request finishes.
   - On unknown prompt kind or malformed payload, stop native polling for that prompt and open/navigate to the Warden plugin page; never ack a prompt the native dialog cannot render.
4. UI:
   - Reuse the visual and security rules of `SecretPromptDialog`/vault prompts: password masking, no autofill, no clipboard action, no reveal toggle, explicit Cancel, error retry, busy state, expiry.
   - Map verified Warden prompt kinds `unlock`, `secret`, `confirm`, and `login`. For `login`, preserve Warden’s method/email fields only when present in the verified prompt payload; if the payload needs a field Pylon does not render, fall back to the Warden page.
   - Show Warden name/icon and the requested origin/title; never show a raw secret in a notification or Snackbar.
5. Tests:
   - `WardenPromptClientTest` with fake HTTP fixtures: no broker, one prompt, ack then answer, cancel, `background` flag, unknown kind fallback, timeout, 401, foreground/background stop, duplicate poll.
   - UI tests: masked input, no autofill, cancel, error, state cleared on success/failure.
   - Secret-leak test: spy logger and state snapshots after submit contain no value.

**Acceptance:** With Warden `0.1.8` running behind HTTPS, a chat-triggered Warden unlock/login/confirm/secret prompt appears in Pylon with masked input and resolves the request; cancelling clears it; no secret reaches logs or persisted state.

## Phase 5 — Management Parity and Remaining Plugin Capabilities

**Objective:** Finish the “rest of plugin capabilities” that are not page or prompt rendering.

1. Audit `PluginsScreen`/`PluginsViewModel` against the v1.1.1 hub DTO and add missing actions/fields:
   - Capability consent before install/update, showing declared capabilities and scan findings, with an explicit accept/reject path.
   - Plugin settings/config schema editing through the existing plugin settings contract.
   - Catalog/search, rescan, auto-update/update-all, inspect details, enable/disable, update, remove.
   - Page list and a “view page” action from each plugin entry.
2. Verify plugin-provided slash commands and plugin-owned clarify prompts survive the new capability handshake; show owner attribution.
3. Treat `plugin.request` as explicitly unsupported unless a plugin page bridge is added in a later plan. Do not advertise desktop/device bridge capabilities.
4. Add a regression test for plugin install/update consent refusal: a plugin with risky capabilities must not be silently updated.
5. Document in the plugin UI which capability requires a newer gateway and show an unavailable state when the installed Hermes version lacks it.

**Acceptance:** Plugin management reaches parity with the dashboard hub for the v1.1.1 fields Pylon can render; plugin commands and prompts still work; no unsupported capability looks enabled.

## Phase 6 — Rollout and Verification Gates

**Objective:** Land the work in two vertical PRs with evidence; use one PR only if the contract-pin diff is small enough for a single review.

1. PR slices:
   - **PR 1 — plugin transport and management foundation:** pin v1.1.1 + fixtures; `client.capabilities` handshake + unsupported server-request responses; scoped `PluginApi` + plugin WS ticket seam; plugin hub consent/settings/page metadata and management parity.
   - **PR 2 — plugin UI surface:** plugin page host + navigation + authenticated WebView cookie sync; Warden pending prompt adapter + masked prompt UI.
2. Each PR must run the repository gates in `references/build-and-verify.md` and the contract checks in `tools/contracts/`; no generated files hand-edited; no new strings with secret values in test fixtures.
3. Preview verification on a v1.1.1 gateway over Tailscale HTTPS:
   - Install/enable Warden `0.1.8` and Dropvault `0.1.0`.
   - Open both plugin pages in Pylon; verify authenticated cookie sync and logout clearing.
   - Trigger Warden unlock/login/confirm/secret from chat; verify masked dialog, success, cancel, timeout, and no secret in logs.
   - Trigger a built-in gateway `secret`/vault prompt; verify existing native dialog works with `client.capabilities` advertised.
   - Disconnect WebSocket and reconnect; verify capability re-advertised and open prompt replay works.
4. Final acceptance inventory: every capability row in the matrix is either implemented with a test, explicitly declined with a test, or marked unavailable on targets without a host.

**Acceptance:** All slices merged and green; the preview checklist passes with latest Hermes v1.1.1; no plugin-specific code exists outside the documented Warden adapter and URL/route allowlists.
