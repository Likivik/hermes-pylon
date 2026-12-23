# Webapp backend probe — dashboard → gateway Webapp

Date: 2026-12-17. Hermes v0.23.4 on this host.

Question: Pylon talks to the deprecated standalone dashboard (`hermes dashboard`,
`:9119`). If we move to the gateway's Webapp (`webapp.enabled: true`), what
still works, what changes, and what does Pylon need to change?

## Docs found

- Deprecation: `docs/user-guide/features/web-dashboard` (hermesagent.com) —
  standalone `hermes dashboard` and `hermes serve` are deprecated; the gateway
  is the supported backend for Desktop, Webapp and mobile apps.
- Migration guide: "Moving a dashboard backend to the gateway" on the same
  page. Tooling:
  - `hermes gateway migrate --backends --apply --dry-run [--address HOST:PORT]`
  - `hermes gateway migrate --backends --apply` (same bind/port as the old
    backend; backs up `config.yaml`/`.env`; `--restore` undoes it)
  - exit 6 in containers/Nix → prints manual steps. Docker guide has the manual
    container recipe (disable the dashboard slot/service, set `webapp.*`,
    keep `HERMES_DASHBOARD_*` sign-in vars).
- Webapp auth: `docs/user-guide/features/webapp-auth`. Sign-in providers are
  the same four (Nous OAuth, OIDC, deployment session token, basic
  username/password). `webapp.public_url` — not `dashboard.public_url` /
  `HERMES_DASHBOARD_PUBLIC_URL` — drives callbacks and the Host/Origin guard.
  Non-loopback bind or public URL engages the sign-in gate; loopback with no
  public URL has no gate and needs a one-use launch link from `hermes webapp`.

## Dry run on this host

`hermes gateway migrate --backends --apply --dry-run --address 127.0.0.1:9119`:

- old backend: hand-started pid on 127.0.0.1:9119.
- new backend: gateway Webapp on the same bind and port.
- sign-in: required (providers basic, nous).
- `.env` copied names: `HERMES_DASHBOARD_BASIC_AUTH_USERNAME`,
  `HERMES_DASHBOARD_BASIC_AUTH_PASSWORD_HASH`; signing key generated
  (`HERMES_DASHBOARD_BASIC_AUTH_SECRET`).
- public URL would be copied to `webapp.public_url`:
  `https://serenity.oryx-galaxy.ts.net:8443`.
- Blockers here: gateway running outside a service (pid 4107677, 1 chat) and
  the command itself running inside `hermes-gateway.service` (needs `--detach`).
- Stated client impact: one re-sign-in per browser/app (new cookies); the
  browser gets the Webapp, not dashboard pages; old-protocol WebSocket clients
  and loopback page-token clients stop working.

## Probe setup

- Isolated home in scratch (`webapp.enabled: true`, `webapp.port: 19220`),
  gateway started in a private PID/mount namespace (`--force`) so the host
  gateway is untouched.
- Fresh Hermes v0.23.4: Webapp taken from the installed bundle (`--skip-build`).
- Dashboard side: the running standalone dashboard on `127.0.0.1:9119`.

## Route parity — 112/112 identical

Extracted every `/api/...` and `/auth/...` path literal Pylon uses (112 paths:
sessions, config, cron, profiles, channels/messaging, analytics, skills, files,
git, actions, plugins hub, curator, env, credentials, gateway restart/stop,
`/api/auth/ws-ticket`, `/auth/password-login`, `/auth/native/*`, ...) and
probed each with GET, unauthenticated, against both servers.

Result: **0 differences**. Both answer 401 (⇒ route exists and is auth-gated)
for 106 paths, 200 for 5 public ones, 400 for 1. `/api/dashboard/plugins/*`
and other dashboard-plugin routes still exist under the gateway Webapp — both
servers mount the same `hermes_cli.web_server` FastAPI app (~690 routes).

## What actually differs (probed live)

1. **Root / UI surface.** Dashboard `/` is 302 → `/login`; Webapp `/` is 200
   with the Webapp/Desktop bundle. Dashboard pages are not served at all.
2. **Sign-in gate & cookies.**
   - With loopback and no public URL: gate off; `hermes webapp` uses a one-use
     launch link; the page no longer embeds a session token (a tool that
     scraped the page token has no credential).
   - With a wildcard bind (our probe used `0.0.0.0`, matching the Tailscale
     setup): `/` → 302 `/login?next=%2F`; `/api/auth/providers` is public and
     returns `basic` + `nous`. `POST /auth/password-login`
     `{provider, username, password, next}` → 200 `{ok, next}` and sets
     cookies namespaced per gateway home:
     `hermes_session_at_<digest>`, `hermes_session_rt_<digest>`,
     `hermes_session_provider_<digest>`, plus the binding cookie
     `hermes_webapp_signin_<digest>`. The standalone dashboard keeps the bare
     names (`hermes_session_at`, ...). Any client that matches cookie names
     literally (instead of using a cookie jar) must tolerate the suffix.
   - On loopback *without* the gate, the password-login cookies did not grant
     `/api/*` access in this probe (session cookie alone was not enough without
     the gate's binding cookie). Pylon's cookie jar worked against the gate.
3. **Authenticated routes work unchanged with the gate cookies.** After
   password login on the gated probe: `/api/status`, `/api/sessions`,
   `/api/config`, `/api/profiles`, `/api/skills` all 200; profile-prefixed
   routes `/p/afterglow/`, `/p/afterglow/api/status`,
   `/p/afterglow/api/sessions` all 200; `POST /api/auth/ws-ticket` → 200
   `{ticket, ttl_seconds: 30}`.
4. **WebSocket auth.** `GET /api/ws?ticket=<ticket>` upgrade → **101**.
   `GET /api/ws?token=bogus` upgrade → **403** (query page tokens no longer
   accepted). Pylon already mints tickets via `/api/auth/ws-ticket` and passes
   `ticket` — so the socket handshake path is compatible as-is; the legacy
   token path is not.
5. **Native token endpoints.** `/auth/native/authorize` and
   `/auth/native/token` still exist with the same shapes (400/422 on empty
   input). Not exercised end-to-end here (needs an interactive browser/OAuth
   flow).
6. **Config keys.** Webapp reads `webapp.enabled/host/port/public_url`; the
   legacy `dashboard.*` / `HERMES_DASHBOARD_PUBLIC_URL` do not configure the
   Webapp (except `dashboard.basic_auth.*`, which the basic provider shares).
   On our host `webapp.public_url` must be set to the Tailscale URL
   (`:8445` for the preview proxy), or Host/Origin checks will reject callers.

## Authenticated full-path comparison

Second pass: the same 112 Pylon paths, GET, authenticated with a basic-provider
session, against a gated Webapp gateway (:19220) and a standalone dashboard
(:19221), each in its own isolated home.

- Both login 200; both root 302 → `/login`.
- Dashboard: 37×200, 6×503, 64×404, 4×422, 1×400.
- Webapp: 40×200, 67×404, 4×422, 1×400.
- Difference set: exactly 6 paths, all `503 {"detail":"Session store is not
  initialized. Start this profile's gateway to initialize it."}` on the
  dashboard side — `/api/sessions`, `/api/sessions/session_1`,
  `/api/sessions/bulk-delete`, `/api/sessions/long-session/messages`,
  `/api/analytics/usage`, `/api/analytics/models`. That is a probe artifact:
  the isolated standalone dashboard had no gateway process for its home,
  while the Webapp listener runs inside the gateway and has the session store
  (returns 200 with empty data, or 404 "Session not found"). On the real host
  the dashboard works because a gateway runs for the same home.
- All other 106 paths return the same status on both surfaces. Note the 64
  shared 404s come from Pylon path literals with placeholder IDs (e.g.
  `/api/sessions/session_1`) being probed with GET; route existence was
  established in the unauthenticated pass.
- Not covered: JSON-RPC methods over a live `/api/ws` connection, mutating
  verbs, and real-data parity. The probe homes are empty.

## What this means for Pylon

- Data/REST layer: no API changes expected; same app and routes. Main work is
  auth plumbing: accept gateway-namespaced cookies (jar), sign in via the
  Webapp gate, and drop any page-token scraping (loopback launch link replaces
  it; remote/tunnel uses login).
- WebSocket: already ticket-based (`/api/ws?ticket=`) — works unchanged; make
  sure no fallback path uses `?token=` on the Webapp.
- Preview rig: `tools/dev-server/serve.py` proxy target is unchanged
  (`127.0.0.1:9119`, now the gateway's Webapp). `deploy/test/pod.sh` was
  updated 2026-12-17: it no longer runs a `dashboard` container; the gateway
  container carries the basic-auth env (`HERMES_DASHBOARD_BASIC_AUTH_*`) and
  `webapp.enabled/host/port` config, and `webapp_up` restarts it onto the
  published port. Verified live: `up`, proxy login, `/api/*`, and
  `/api/auth/ws-ticket` all answer from the Webapp fixture (image v0.23.6).
- Not yet probed: Nous OAuth interactive flow, deployment-session-token
  provider, and Pylon's wasm/native client against the probe.

## Host rollout (2026-12-17)

- The host gateway now serves the Webapp on `127.0.0.1:9119` via the
  spectacle NixOS managed overlay (`/etc/hermes/default/config.yaml`,
  `HERMES_MANAGED_DIR` on the default gateway unit only); the standalone
  dashboard unit was retired in spectacle.
- Preview rig switched without code changes: `tools/dev-server/serve.py`
  still proxies `127.0.0.1:9119`; local `:8080` and tailnet `:8445` answer
  and login works. `webapp.public_url` is
  `https://serenity.oryx-galaxy.ts.net:8443` (tailnet 8443 health 200).
- Visual sign-off: done by Likivik (logged in, clicked around over tailnet).
- Still unprobed: Nous OAuth interactive flow and deployment-session-token
  provider.
