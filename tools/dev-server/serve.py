#!/usr/bin/env python3
"""Serve the built app, and proxy the API, auth and the websocket to the gateway.

This is the one server for local previews and for the test pod alike. There is deliberately no
second implementation of the same job.

Why this exists: a bare `http.server` can serve the bundle but the app then dials its own
origin for `/api` and `/ws`, finds nothing, and sits in "Reconnecting…" — so no browser test
can assert a connected socket. This makes the preview container behave like the real
deployment: static files from the dist, everything else forwarded.

Environment:
  DIST_ROOT            directory holding index.html and the wasm bundle (default /srv)
  PYLON_PROXY_TARGET   upstream origin, e.g. http://127.0.0.1:9119
  PORT                 listen port (default 8080)
  BIND                 listen address (default 127.0.0.1)
  PROXY_LOG            path for one JSON line per request; default: one under
                       $XDG_STATE_HOME/pylon (or ~/.local/state/pylon); set to
                       `off` to disable
  SERVE_LOG            path for the server's own stderr (startup refusal, tracebacks,
                       request lines); default: one under $XDG_STATE_HOME/pylon (or
                       ~/.local/state/pylon); set to `off` to disable
  PYLON_SOURCE_ROOT    checkout whose web source digest the build stamp must match
                       (default: the repo containing this file)
  PYLON_ALLOW_STALE_DIST
                       set to 1 only when there is no checkout to compare with
                       (the test container) or an old bundle is intentional

This server is deliberately host-agnostic: it binds localhost and is configured only by
environment variables. How localhost reaches a phone or another machine — tailscale serve,
an SSH tunnel, a LAN bind — is the caller's business, never this file's.
"""

from __future__ import annotations

import hashlib
import http.server
import io
import json
import os
import re
import socket
import socketserver
import subprocess
import sys
import threading
import time
import urllib.error
import urllib.parse
import urllib.request

DIST_ROOT = os.environ.get("DIST_ROOT", "/srv")

# Reported by GET /__pylon/served; consumed by tools/dev-server/served-bundle.sh.
SERVED_PATH = "/__pylon/served"
HASHED_WASM = re.compile(r"[0-9a-f]{20}\.wasm")

# A browser bundle is a build of one checkout, not a directory that happens to exist. The web build
# writes this stamp next to ui.js; startup compares it with the checkout that owns this file.
# The container bind-mounts only serve.py and /srv, so it has no source to compare with and must set
# the explicit override rather than silently serving a build nobody can identify.
BUILD_STAMP = "build-stamp.json"
ALLOW_STALE_ENV = "PYLON_ALLOW_STALE_DIST"
DEFAULT_SOURCE_ROOT = os.path.dirname(
    os.path.dirname(os.path.dirname(os.path.abspath(__file__)))
)
# Files and trees that produce the browser bundle. The digest is the freshness identity: it
# survives a jj commit id rewrite, and it changes when any actual web source changes.
SOURCE_FILES = (
    "build.gradle.kts",
    "settings.gradle.kts",
    "gradle.properties",
    "gradle/libs.versions.toml",
    "ui/build.gradle.kts",
    "shared/build.gradle.kts",
)
SOURCE_DIRS = ("ui/src", "shared/src")


def hashed_wasm(ui_js: str) -> list[str]:
    """The wasm files `ui.js` actually references.

    Only hashed asset names are files. `skiko.wasm`, `kotlin.wasm`, `module.wasm` are
    locateFile() string literals and never exist on disk, so a naive scan would ask the
    server for files nobody has.
    """
    return sorted(set(HASHED_WASM.findall(ui_js)))


def read_build_stamp(dist_root: str) -> dict[str, object] | None:
    """The stamp written by the web build, or None when it is missing or unreadable."""
    try:
        with open(os.path.join(dist_root, BUILD_STAMP), encoding="utf-8") as fh:
            payload = json.load(fh)
    except (OSError, ValueError):
        return None
    return payload if isinstance(payload, dict) else None


def source_digest(source_root: str) -> str:
    """SHA-256 over the browser bundle's source inputs, order-stable across platforms."""
    entries: list[str] = []
    for rel in SOURCE_FILES:
        if os.path.isfile(os.path.join(source_root, rel)):
            entries.append(rel)
    for rel_dir in SOURCE_DIRS:
        base = os.path.join(source_root, rel_dir)
        if not os.path.isdir(base):
            continue
        for dirpath, dirnames, filenames in os.walk(base):
            dirnames.sort()
            for filename in sorted(filenames):
                path = os.path.join(dirpath, filename)
                entries.append(os.path.relpath(path, source_root).replace(os.sep, "/"))
    digest = hashlib.sha256()
    for rel in sorted(set(entries)):
        digest.update(rel.encode("utf-8"))
        digest.update(b"\0")
        with open(os.path.join(source_root, *rel.split("/")), "rb") as fh:
            while chunk := fh.read(1024 * 1024):
                digest.update(chunk)
        digest.update(b"\0")
    return digest.hexdigest()


def source_state(source_root: str) -> tuple[str, bool] | None:
    """The checkout identity the bundle must match: (commit, dirty). None if it cannot be read.

    A jj workspace has no uncommitted state: every edit creates a new working-copy commit, so
    its commit id is the snapshot. A plain git checkout uses HEAD plus the dirty flag.
    """
    if os.path.isdir(os.path.join(source_root, ".jj")):
        try:
            result = subprocess.run(
                ["jj", "log", "-r", "@", "--no-graph", "-T", "commit_id"],
                cwd=source_root,
                capture_output=True,
                text=True,
                check=False,
            )
        except OSError:
            return None
        commit = result.stdout.strip()
        if result.returncode != 0 or not commit:
            return None
        return commit, False
    try:
        head = subprocess.run(
            ["git", "-C", source_root, "rev-parse", "HEAD"],
            capture_output=True,
            text=True,
            check=False,
        )
        status = subprocess.run(
            ["git", "-C", source_root, "status", "--porcelain"],
            capture_output=True,
            text=True,
            check=False,
        )
    except OSError:
        return None
    if head.returncode != 0 or status.returncode != 0:
        return None
    commit = head.stdout.strip()
    if not commit:
        return None
    return commit, bool(status.stdout.strip())


def freshness_problem(dist_root: str, source_root: str) -> str | None:
    """Why this dist must not be served from this checkout, or None when it is current."""
    stamp = read_build_stamp(dist_root)
    if stamp is None:
        return f"no readable {BUILD_STAMP} in {dist_root} — rebuild the web bundle"
    state = source_state(source_root)
    if state is None:
        return (
            f"cannot determine source state at {source_root} — mount the checkout, "
            f"set PYLON_SOURCE_ROOT, or explicitly set {ALLOW_STALE_ENV}=1"
        )
    expected = str(stamp.get("source_sha256") or "")
    if not expected:
        return f"{BUILD_STAMP} has no source_sha256 — rebuild the web bundle"
    actual = source_digest(source_root)
    if actual != expected:
        return (
            f"{BUILD_STAMP} source_sha256 {expected[:12] or '?'} does not match "
            f"source {actual[:12]} — rebuild the web bundle"
        )
    return None


TARGET = urllib.parse.urlsplit(os.environ.get("PYLON_PROXY_TARGET", "http://127.0.0.1:9119"))
TARGET_HOST = TARGET.hostname or "127.0.0.1"
TARGET_PORT = TARGET.port or 80
BIND = os.environ.get("BIND", "127.0.0.1")
_DISABLED_LOG_VALUES = {"off", "0", "none", "false"}


# Client error tap: the shell POSTs a redaction-safe summary here. It is answered locally and
# never proxied upstream — the gateway knows nothing about it.
CLIENT_ERROR_PATH = "/__pylon/client-error"
CLIENT_ERROR_MAX_BODY = 16 * 1024
# The shell redacts before POSTing, but the endpoint is reachable by anything on the preview
# origin. Redact again here so a raw or older client cannot write a credential-shaped
# assignment into PROXY_LOG. Keep the same key vocabulary as index.html.
CLIENT_ERROR_REDACT_KEYS = "ticket|token|key|secret|password|access_token|refresh_token|api_key"
CLIENT_ERROR_ASSIGNMENT = re.compile(
    r"(?i)\b(" + CLIENT_ERROR_REDACT_KEYS + r")\s*[:=]\s*"
    r"(?:\"(?:\\.|[^\"\\])*\"|'(?:\\.|[^'\\])*'|`(?:\\.|[^`\\])*`|[^\s,;&\"'`]+)"
)


def redact_client_error_text(text: str) -> str:
    """Mask secret-shaped assignments while preserving diagnostic IDs and safe fields."""
    return CLIENT_ERROR_ASSIGNMENT.sub(r"\1=[redacted]", text)


def resolve_proxy_log() -> str | None:
    """Where the request log goes, or None when switched off.

    On by default: this is a dev server, and the one time it is needed is the time nobody
    remembered to set an environment variable. `PROXY_LOG=off` disables it for callers
    that want silence (the test pod excepted — it points PROXY_LOG at its own file).
    """
    raw = os.environ.get("PROXY_LOG")
    if raw is not None:
        value = raw.strip()
        if value.lower() in _DISABLED_LOG_VALUES or not value:
            return None
        return value
    state = os.environ.get("XDG_STATE_HOME") or os.path.join(
        os.path.expanduser("~"), ".local", "state"
    )
    return os.path.join(state, "pylon", "dev-server-requests.log")


def resolve_serve_log() -> str | None:
    """Where the server's own stderr is captured, or None when switched off.

    Defaults beside the request log. Appended, not truncated: the interesting lines are
    usually from the run that just failed, and a second server started from the same
    shell must not erase why the first one refused to start.
    """
    raw = os.environ.get("SERVE_LOG")
    if raw is not None:
        value = raw.strip()
        if value.lower() in _DISABLED_LOG_VALUES or not value:
            return None
        return value
    state = os.environ.get("XDG_STATE_HOME") or os.path.join(
        os.path.expanduser("~"), ".local", "state"
    )
    return os.path.join(state, "pylon", "dev-server.log")


def install_stderr_capture(path: str | None) -> None:
    """Mirror stderr into `path` for the rest of this process's life.

    Called before `main()` so the startup refusal (missing DIST_ROOT, a busy port and its
    traceback) is in the file, not only on a terminal that may already be gone.
    """
    if not path:
        return
    try:
        os.makedirs(os.path.dirname(path) or ".", exist_ok=True)
        capture = open(path, "a", encoding="utf-8", buffering=1)
    except OSError as error:
        sys.stderr.write(f"dev-server: cannot open stderr log {path}: {error}\n")
        return

    original = sys.stderr

    class _Tee:
        encoding = getattr(original, "encoding", "utf-8")
        errors = getattr(original, "errors", "replace")

        def write(self, data: str) -> int:
            try:
                original.write(data)
            except Exception:  # noqa: BLE001 - a broken terminal must not break the server
                pass
            try:
                capture.write(data)
                capture.flush()
            except Exception:  # noqa: BLE001
                pass
            return len(data)

        def flush(self) -> None:
            for stream in (original, capture):
                try:
                    stream.flush()
                except Exception:  # noqa: BLE001
                    pass

        def isatty(self) -> bool:
            return bool(getattr(original, "isatty", lambda: False)())

        def fileno(self) -> int:
            return original.fileno()

        def writable(self) -> bool:
            return True

    sys.stderr = _Tee()


PROXY_LOG = resolve_proxy_log()
SERVE_LOG = resolve_serve_log()
_LOG_LOCK = threading.Lock()

# Paths the app expects to reach the backend on its own origin. Measured from the built bundle:
# the app calls `api/dashboard/...` (covered by /api), `/auth/...`, `/ws` and `/webhook` (25 refs).
# The bare `/dashboard` prefix is NOT used by the app and is not listed: it only ever answered
# `302 -> /login?next=...` on the retired dashboard, which put the gateway's own sign-in page on this origin.
PROXY_PREFIXES = ("/api", "/auth", "/ws", "/webhook")

# The shell names its own requirement. This server turns the token into a marker script; any other
# server leaves it in place, and the guard beside it stops the app with an explanation instead of
# letting it sit in "Reconnecting…". The bundle on disk keeps the token; only the served copy is marked.
GUARD_TOKEN = "<!--pylon-dev-server-->"
GUARD_MARKER = "<script>window.__PYLON_DEV_SERVER__ = 1;</script>"


class _NoRedirect(urllib.request.HTTPRedirectHandler):
    """Relay a redirect instead of following it.

    `/auth/login` answers 302 to the provider, and the browser has to make that hop itself: it is
    the one that holds the provider's session and comes back with the code. Following the redirect
    here would make this server the client of the round trip and hand the browser only the final
    hop — which is how a sign-in button ends up navigating to whatever the provider's edge answers.
    """

    def redirect_request(self, req, fp, code, msg, headers, newurl):  # noqa: ANN001 - stdlib signature
        return None


# An opener that stops at the first 3xx. `urlopen` follows, and that is the wrong shape for a proxy.
_OPENER = urllib.request.build_opener(_NoRedirect)

HOP_BY_HOP = {
    "connection",
    "keep-alive",
    "proxy-authenticate",
    "proxy-authorization",
    "te",
    "trailers",
    "transfer-encoding",
    "upgrade",
}

# send_response writes its own Server and Date and _proxy recomputes Content-Length;
# forwarding the upstream's copies emits them twice, and a second Content-Length is a
# protocol error (Playwright's APIRequestContext rejects the whole response).
RESPONSE_HEADERS_NOT_FORWARDED = HOP_BY_HOP | {"content-length", "server", "date"}


def log_event(**fields) -> None:
    """One JSON line per request, so host-side events can be joined with client logs.

    Every response carries `X-Pylon-Request-Id`; when the client sends one it is echoed back, so a
    browser log and this file can be matched. Errors stay diagnosable after the fact.
    """
    if not PROXY_LOG:
        return
    record = {"ts": time.time()}
    record.update({k: v for k, v in fields.items() if v is not None})
    line = json.dumps(record, ensure_ascii=False, default=str)
    with _LOG_LOCK:
        try:
            with open(PROXY_LOG, "a", encoding="utf-8") as fh:
                fh.write(line + "\n")
        except OSError as error:
            sys.stderr.write(f"dev-server: cannot write log: {error}\n")


def cache_control_for(path: str) -> str:
    """Hashed filenames may be cached forever; everything else must not be cached at all.

    `ui.js` and the HTML entry points are not content-hashed, but the wasm is. A browser that keeps a
    cached `ui.js` will pair it with a newer wasm and fail with a confusing load error.
    """
    name = os.path.basename(path.split("?", 1)[0])
    if re.search(r"[0-9a-f]{8,}", os.path.splitext(name)[0]):
        return "public, max-age=31536000, immutable"
    return "no-store"


class Handler(http.server.SimpleHTTPRequestHandler):
    # HTTP/1.1 keeps a connection alive for the browser's next request. The stdlib default of
    # HTTP/1.0 closes after every response, which forces a reconnect per asset.
    protocol_version = "HTTP/1.1"

    def __init__(self, *args, **kwargs):
        super().__init__(*args, directory=DIST_ROOT, **kwargs)

    def log_message(self, fmt: str, *args) -> None:
        sys.stderr.write("dev-server: %s\n" % (fmt % args))

    def end_headers(self) -> None:
        # Emitted on every response, including errors and proxied ones.
        if not getattr(self, "request_id", ""):
            incoming = self.headers.get("X-Pylon-Request-Id") if self.headers else None
            self.request_id = incoming or f"host-{int(time.time() * 1000)}"
        self.send_header("X-Pylon-Request-Id", self.request_id)
        # Only our own files get our cache policy. A proxied response already carries the
        # upstream's, and sending a second Cache-Control header would make it ambiguous.
        if not self._is_proxied():
            self.send_header("Cache-Control", cache_control_for(self.path))
        super().end_headers()

    def log_request(self, code: str = "-", size: str = "-") -> None:
        self.request_id = (self.headers.get("X-Pylon-Request-Id") if self.headers else None) or (
            getattr(self, "request_id", "") or f"host-{int(time.time() * 1000)}"
        )
        log_event(
            kind="static" if not self._is_proxied() else "proxy",
            method=self.command,
            path=self.path.split("?", 1)[0],
            status=str(code),
            req=self.request_id,
        )
        super().log_request(code, size)

    def _is_proxied(self) -> bool:
        return self.path.startswith(PROXY_PREFIXES)

    def _is_upgrade(self) -> bool:
        return (self.headers.get("Upgrade") or "").lower() == "websocket"

    def do_GET(self) -> None:
        if self.path.split("?", 1)[0] == SERVED_PATH:
            self._served_report()
        elif self._is_upgrade():
            self._relay_websocket()
        elif self._is_proxied():
            self._proxy()
        else:
            super().do_GET()

    def _served_report(self) -> None:
        """Answer what this process is actually serving.

        One caller needs it: `tools/dev-server/served-bundle.sh`, which compares the answer with
        the dist on disk. Re-deriving this in bash from `ui.js` would duplicate knowledge the
        server already holds, and would break the first time the loader changes.

        A zero-length wasm list is a 500, never a 200 with `[]`: an empty list makes the check
        vacuous and the script would pass while proving nothing.
        """
        ui_js = os.path.join(DIST_ROOT, "ui.js")
        payload: dict[str, object] = {"dist": os.path.abspath(DIST_ROOT)}
        stamp = read_build_stamp(DIST_ROOT)
        if stamp is not None:
            payload["build"] = {
                "commit": stamp.get("commit"),
                "dirty": stamp.get("dirty"),
                "source_sha256": stamp.get("source_sha256"),
                "built_at": stamp.get("built_at"),
            }
        status = 200
        if not os.path.isfile(ui_js):
            status = 500
            payload["error"] = "no ui.js in DIST_ROOT"
        else:
            with open(ui_js, "rb") as fh:
                raw = fh.read()
            payload["ui_js_sha256"] = hashlib.sha256(raw).hexdigest()
            # Only hashed asset names are files. `skiko.wasm`, `kotlin.wasm`, `module.wasm` are
            # locateFile() string literals and never exist on disk.
            wasm = hashed_wasm(raw.decode("utf-8", "replace"))
            payload["wasm"] = wasm
            index = os.path.join(DIST_ROOT, "index.html")
            if os.path.isfile(index):
                payload["index_mtime"] = time.strftime(
                    "%Y-%m-%dT%H:%M:%SZ", time.gmtime(os.path.getmtime(index))
                )
            if not wasm:
                status = 500
                payload["error"] = "ui.js names no hashed wasm"
        body = json.dumps(payload).encode() + b"\n"
        self.send_response(status)
        self.send_header("Content-Type", "application/json")
        self.send_header("Content-Length", str(len(body)))
        self.end_headers()
        self.wfile.write(body)

    def send_head(self):  # noqa: ANN201 - stdlib signature
        """Serve the shell with the dev-server marker substituted in.

        The app cannot tell whether the thing in front of it proxies `/api`; the document can. The
        token sits next to a guard script in `index.html`, so a copy served by anything else stops the
        app with an explanation instead of silently failing to connect.
        """
        target = self.translate_path(self.path)
        candidate = os.path.join(target, "index.html") if os.path.isdir(target) else target
        if os.path.basename(candidate) == "index.html" and os.path.isfile(candidate):
            with open(candidate, "rb") as fh:
                body = fh.read()
            if GUARD_TOKEN.encode() in body:
                body = body.replace(GUARD_TOKEN.encode(), GUARD_MARKER.encode(), 1)
                self.send_response(200)
                self.send_header("Content-Type", "text/html; charset=utf-8")
                self.send_header("Content-Length", str(len(body)))
                self.end_headers()
                return io.BytesIO(body)
        return super().send_head()

    def do_POST(self) -> None:
        if self.path.split("?", 1)[0] == CLIENT_ERROR_PATH:
            self._client_error()
        else:
            self._proxy()

    def _client_error(self) -> None:
        """Accept one redaction-safe client error summary; never proxy it upstream.

        The body is bounded and must be a JSON object. One JSON line lands in the
        request log (kind=client-error) so a failure the browser saw can be joined
        with the requests around it. Answers 204 with no body; anything else is 400.
        """
        try:
            length = int(self.headers.get("Content-Length") or 0)
        except ValueError:
            length = -1
        if length <= 0:
            self.send_error(400, "missing or invalid Content-Length")
            return
        if length > CLIENT_ERROR_MAX_BODY:
            # Drain a bounded prefix so a client still writing can reach the 400, then
            # close: unread bytes would desync the next request on a keep-alive socket.
            try:
                self.rfile.read(CLIENT_ERROR_MAX_BODY + 1)
            except OSError:
                pass
            self.close_connection = True
            self.send_error(400, "client-error body too large")
            return
        raw = self.rfile.read(length)
        try:
            payload = json.loads(raw.decode("utf-8"))
        except (UnicodeDecodeError, json.JSONDecodeError):
            self.send_error(400, "client-error body is not valid JSON")
            return
        if not isinstance(payload, dict):
            self.send_error(400, "client-error body must be a JSON object")
            return

        # Flatten to bounded scalars so one POST cannot blow up the log line.
        summary: dict[str, object] = {}
        for key, value in payload.items():
            if not isinstance(key, str) or len(summary) >= 16:
                continue
            name = key[:64]
            if isinstance(value, str):
                summary[name] = redact_client_error_text(value)[:2048]
            elif isinstance(value, bool) or value is None:
                summary[name] = value
            elif isinstance(value, (int, float)):
                summary[name] = value
        client_kind = summary.pop("kind", None)
        client_ts = summary.pop("ts", None)
        # Reserved keyword names in log_event: a payload must not collide with them.
        summary.pop("client_kind", None)
        summary.pop("client_ts", None)
        log_event(
            kind="client-error",
            client_kind=client_kind,
            client_ts=client_ts,
            **summary,
        )
        self.send_response(204)
        self.end_headers()

    do_PUT = do_POST
    do_DELETE = do_POST
    do_PATCH = do_POST

    def do_HEAD(self) -> None:
        if self._is_proxied():
            self._proxy()
        else:
            super().do_HEAD()

    def do_OPTIONS(self) -> None:
        self._proxy()

    def _upstream_request(self, body: bytes | None) -> urllib.request.Request:
        url = urllib.parse.urlunsplit(
            (TARGET.scheme, f"{TARGET_HOST}:{TARGET_PORT}", self.path, "", ""),
        )
        headers = {
            name: value
            for name, value in self.headers.items()
            if name.lower() not in HOP_BY_HOP and name.lower() != "host"
        }
        headers["Host"] = f"{TARGET_HOST}:{TARGET_PORT}"
        return urllib.request.Request(url, data=body, headers=headers, method=self.command)

    def _proxy(self) -> None:
        length = int(self.headers.get("Content-Length") or 0)
        body = self.rfile.read(length) if length else None
        try:
            with _OPENER.open(self._upstream_request(body), timeout=30) as upstream:
                payload = upstream.read()
                self.send_response(upstream.status)
                for name, value in upstream.headers.items():
                    if name.lower() not in RESPONSE_HEADERS_NOT_FORWARDED:
                        self.send_header(name, value)
                self.send_header("Content-Length", str(len(payload)))
                self.end_headers()
                if self.command != "HEAD":
                    self.wfile.write(payload)
        except urllib.error.HTTPError as error:
            payload = error.read()
            self.send_response(error.code)
            for name, value in error.headers.items():
                if name.lower() not in RESPONSE_HEADERS_NOT_FORWARDED:
                    self.send_header(name, value)
            self.send_header("Content-Length", str(len(payload)))
            self.end_headers()
            if self.command != "HEAD":
                self.wfile.write(payload)
        except OSError as error:
            # Say so: an unreachable upstream is a harness fault, not a 404 from the app.
            self.log_message("upstream %s failed: %s", self.path, error)
            self.send_error(502, "upstream unreachable")

    def _relay_websocket(self) -> None:
        # Logged at both ends on purpose: "relay never called" and "relay called, upstream
        # refused the handshake" are opposite bugs, and without these two lines the only
        # symptom is a client stuck on Reconnecting.
        self.log_message("ws relay entry: %s", self.path)
        upstream = socket.create_connection((TARGET_HOST, TARGET_PORT), timeout=30)
        try:
            request = f"GET {self.path} HTTP/1.1\r\n"
            # The gateway Webapp validates Origin against the origin it is reached on; forwarding
            # the preview's own origin gets a 403 before any handshake. Rewrite it to the
            # upstream's, which is what a same-origin deployment would send.
            upstream_origin = f"{TARGET.scheme}://{TARGET_HOST}:{TARGET_PORT}"
            for name, value in self.headers.items():
                if name.lower() == "host":
                    continue
                if name.lower() == "origin":
                    value = upstream_origin
                request += f"{name}: {value}\r\n"
            request += f"Host: {TARGET_HOST}:{TARGET_PORT}\r\n\r\n"
            upstream.sendall(request.encode("latin-1"))

            head = b""
            while b"\r\n\r\n" not in head:
                chunk = upstream.recv(4096)
                if not chunk:
                    self.send_error(502, "upstream closed during handshake")
                    return
                head += chunk
            header, _, early = head.partition(b"\r\n\r\n")
            self.wfile.write(header + b"\r\n\r\n")
            status_line = header.split(b"\r\n", 1)[0].decode("latin-1", "replace")
            self.log_message("ws relay upstream said: %s", status_line)
            # The server's first frame often arrives in the same packet as the handshake.
            # Dropping it desynchronises the protocol and the connection closes at once.
            if early:
                self.log_message("ws relay forwarded %d early bytes", len(early))
                self.wfile.write(early)
            self.wfile.flush()
            if b" 101 " not in header:
                self.log_message("ws relay rejection body: %r", early[:200])

            def upstream_to_client() -> None:
                try:
                    while True:
                        chunk = upstream.recv(65536)
                        if not chunk:
                            self.log_message("ws relay closed by upstream")
                            break
                        self.wfile.write(chunk)
                        self.wfile.flush()
                except OSError as error:
                    self.log_message("ws relay upstream read failed: %s", error)
                finally:
                    self.close_connection = True

            pump = threading.Thread(target=upstream_to_client, daemon=True)
            pump.start()

            # Read the client through `rfile`, not the socket: after the handshake the
            # browser's first frame may already sit in the handler's read buffer, and a
            # select() on the raw socket would never see it — so the gateway waits for a
            # frame that did arrive, times out and closes (measured, run 44022570983).
            while True:
                chunk = self.rfile.read1(65536)
                if not chunk:
                    self.log_message("ws relay closed by client")
                    break
                upstream.sendall(chunk)
        finally:
            upstream.close()


class Server(socketserver.ThreadingTCPServer):
    allow_reuse_address = True
    daemon_threads = True


def main() -> int:
    port = int(os.environ.get("PORT", "8080"))
    if SERVE_LOG:
        print(f"dev-server: stderr log {SERVE_LOG}")
    else:
        print("dev-server: stderr log off")
    if not os.path.isdir(DIST_ROOT):
        sys.stderr.write(f"dev-server: DIST_ROOT {DIST_ROOT} does not exist\n")
        return 2
    source_root = os.environ.get("PYLON_SOURCE_ROOT") or DEFAULT_SOURCE_ROOT
    problem = freshness_problem(DIST_ROOT, source_root)
    allow_stale = os.environ.get(ALLOW_STALE_ENV, "").strip().lower() in {
        "1",
        "true",
        "yes",
        "on",
    }
    if problem is not None:
        if allow_stale:
            sys.stderr.write(
                f"dev-server: WARNING stale dist allowed by {ALLOW_STALE_ENV}: {problem}\n"
            )
        else:
            sys.stderr.write(
                f"dev-server: refusing stale dist: {problem}\n"
                f"dev-server: rebuild with current source, or set {ALLOW_STALE_ENV}=1 "
                "to override explicitly\n"
            )
            return 3
    print(f"dev-server: serving {DIST_ROOT} on {BIND}:{port}, proxying to {TARGET_HOST}:{TARGET_PORT}")
    if PROXY_LOG:
        # One run, one file: each start truncates, so the log always describes this session.
        try:
            os.makedirs(os.path.dirname(PROXY_LOG) or ".", exist_ok=True)
            with open(PROXY_LOG, "w", encoding="utf-8"):
                pass
        except OSError as error:
            sys.stderr.write(f"dev-server: cannot create request log {PROXY_LOG}: {error}\n")
        print(f"dev-server: request log {PROXY_LOG}")
    else:
        print("dev-server: request log off")
    with Server((BIND, port), Handler) as server:
        server.serve_forever()
    return 0


if __name__ == "__main__":
    if len(sys.argv) > 1 and sys.argv[1] == "--source-digest":
        root = sys.argv[2] if len(sys.argv) > 2 else DEFAULT_SOURCE_ROOT
        print(source_digest(root))
        sys.exit(0)
    # Before main(): the capture must already be live when DIST_ROOT is refused or the
    # bind fails, so the reason survives on disk rather than only in the terminal.
    install_stderr_capture(SERVE_LOG)
    sys.exit(main())
