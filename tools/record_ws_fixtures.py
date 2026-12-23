#!/usr/bin/env python3
"""Record WebSocket frames from a live Hermes gateway into normalized fixtures.

Pure standard library (RFC6455 client + cookie login + ws-ticket). The gateway is
never modified: this only drives its public endpoints.

Scenarios
---------
ready     first `gateway.ready` frame after connect
turn      prompt.submit -> all turn events until `message.complete` (+ trailing grace)
replay    `session.events.since` with `last_seen` near the latest sequence
approval  prompt that triggers an `approval.request` (provider script `approval`)
clarify   prompt that triggers a `clarify.request` (provider script `clarify`)

`approval` and `clarify` require the scripted test provider to be serving the matching
script first (see `deploy/test/record.sh` and `deploy/test/pod.sh provider <script>`).

Output
------
Writes one JSON file per captured frame/sequence under `--out/ws/<scenario>/`:

    {
      "id": "turn.004.message.delta",
      "scenario": "turn",
      "frame_kind": "message.delta",
      "source": "recorded",
      "gateway_version": "1.0.8",
      "recorded": true,
      "recordedFrom": {"version": "1.0.8", "commit": "...", "imageDigest": "..."},
      "frame": { ... normalized live frame ... }
    }

Volatile ids/timestamps are scrubbed with `tools/fixture_normalize.py::normalize_body`.
`--out` is a staging directory only; refusing to write inside the committed fixture tree.

Usage
-----
    tools/record_ws_fixtures.py --base-url http://127.0.0.1:19119 \\
        --user seed --password PW --out /tmp/ws-staging \\
        --image-digest sha256:... [--scenario ready --scenario turn ...]
"""

from __future__ import annotations

import argparse
import base64
import hashlib
import http.cookiejar
import json
import os
import pathlib
import socket
import struct
import sys
import time
import urllib.error
import urllib.parse
import urllib.request

ROOT = pathlib.Path(__file__).resolve().parent.parent
sys.path.insert(0, str(pathlib.Path(__file__).resolve().parent))
import fixture_normalize  # noqa: E402
import recorder_auth  # noqa: E402

COMMITTED_FIXTURE_DIR = ROOT / "shared/src/commonTest/fixtures/ws"
SCENARIOS = ("ready", "turn", "replay", "approval", "clarify", "projects_tree", "vault")
DEFAULT_SCENARIOS = ("ready", "turn", "replay", "projects_tree", "vault")


def default_cookie_cache() -> str | None:
    stage = os.environ.get("STAGE")
    return str(pathlib.Path(stage) / ".auth-cookies.json") if stage else None


class Ws:
    """Minimal stdlib RFC6455 client (masked text frames, ping/pong, close)."""

    def __init__(self, url: str, cookies: str):
        u = urllib.parse.urlparse(url)
        self.host = u.hostname or "127.0.0.1"
        self.port = u.port or 80
        path = u.path or "/"
        if u.query:
            path += "?" + u.query
        self.buf = b""
        self.sock = socket.create_connection((self.host, self.port), timeout=10)
        key = base64.b64encode(os.urandom(16)).decode()
        req = (
            f"GET {path} HTTP/1.1\r\n"
            f"Host: {self.host}:{self.port}\r\n"
            "Upgrade: websocket\r\n"
            "Connection: Upgrade\r\n"
            f"Sec-WebSocket-Key: {key}\r\n"
            "Sec-WebSocket-Version: 13\r\n"
            f"Cookie: {cookies}\r\n"
            "\r\n"
        )
        self.sock.sendall(req.encode())
        while b"\r\n\r\n" not in self.buf:
            chunk = self.sock.recv(4096)
            if not chunk:
                raise SystemExit("closed during handshake")
            self.buf += chunk
        head, self.buf = self.buf.split(b"\r\n\r\n", 1)
        lines = head.decode("latin-1").split("\r\n")
        if "101" not in lines[0]:
            raise SystemExit(f"handshake failed: {head!r}")
        accept = ""
        for line in lines[1:]:
            if line.lower().startswith("sec-websocket-accept:"):
                accept = line.split(":", 1)[1].strip()
        expect = base64.b64encode(
            hashlib.sha1((key + "258EAFA5-E914-47DA-95CA-C5AB0DC85B11").encode()).digest()
        ).decode()
        if accept != expect:
            raise SystemExit("bad accept")

    def _read(self, n: int) -> bytes:
        while len(self.buf) < n:
            chunk = self.sock.recv(65536)
            if not chunk:
                raise EOFError("socket closed")
            self.buf += chunk
        out, self.buf = self.buf[:n], self.buf[n:]
        return out

    def send(self, text: str) -> None:
        payload = text.encode("utf-8")
        mask = os.urandom(4)
        header = bytearray([0x81])
        n = len(payload)
        if n < 126:
            header.append(0x80 | n)
        elif n < 65536:
            header.append(0x80 | 126)
            header += struct.pack("!H", n)
        else:
            header.append(0x80 | 127)
            header += struct.pack("!Q", n)
        header += mask
        masked = bytes(b ^ mask[i % 4] for i, b in enumerate(payload))
        self.sock.sendall(bytes(header) + masked)

    def send_json(self, obj: object) -> None:
        self.send(json.dumps(obj))

    def recv(self, timeout: float = 5.0) -> object:
        self.sock.settimeout(timeout)
        while True:
            h = self._read(2)
            b1, b2 = h[0], h[1]
            opcode = b1 & 0x0F
            masked = bool(b2 & 0x80)
            n = b2 & 0x7F
            if n == 126:
                n = struct.unpack("!H", self._read(2))[0]
            elif n == 127:
                n = struct.unpack("!Q", self._read(8))[0]
            mask = self._read(4) if masked else b""
            payload = self._read(n)
            if masked:
                payload = bytes(b ^ mask[i % 4] for i, b in enumerate(payload))
            if opcode == 0x8:
                return {"__close__": payload.decode("utf-8", errors="replace")}
            if opcode == 0x9:
                self.sock.sendall(bytes([0x8A, 0x80]) + b"\0\0\0\0")
                continue
            if opcode == 0x1:
                return json.loads(payload.decode("utf-8"))
            if opcode == 0xA:
                continue

    def close(self) -> None:
        try:
            self.sock.close()
        except OSError:
            pass


class Gateway:
    def __init__(
        self,
        base_url: str,
        user: str,
        password: str,
        cookie_cache: str | pathlib.Path | None = None,
    ):
        self.base = base_url.rstrip("/")
        self.user = user
        self.password = password
        self.cookie_cache = cookie_cache
        self.cookies: dict[str, str] = {}

    def http(self, method: str, path: str, body: object | None = None, *, authed: bool = True) -> tuple[int, object]:
        data = json.dumps(body).encode() if body is not None else None
        for attempt in range(2):
            req = urllib.request.Request(self.base + path, data=data, method=method)
            if body is not None:
                req.add_header("content-type", "application/json")
            if authed and self.cookies:
                req.add_header("cookie", recorder_auth.cookie_header(self.cookies))
            try:
                with urllib.request.urlopen(req, timeout=15) as r:  # noqa: S310
                    raw = r.read()
                    return r.status, json.loads(raw) if raw else None
            except urllib.error.HTTPError as e:
                error_body = e.read().decode(errors="replace")
                if e.code == 401 and authed and attempt == 0:
                    recorder_auth.invalidate_cookies(self.cookie_cache)
                    self.login(force=True)
                    continue
                return e.code, error_body
        return 500, "auth retry exhausted"

    def login(self, *, force: bool = False) -> None:
        if force:
            self.cookies = recorder_auth.login(
                self.base, self.user, self.password, self.cookie_cache
            )
            return
        if self.cookies:
            return
        try:
            self.cookies = recorder_auth.ensure_cookies(
                self.base, self.user, self.password, self.cookie_cache
            )
        except recorder_auth.AuthError as exc:
            raise SystemExit(f"login failed: {exc}") from exc

    def health(self) -> dict:
        status, body = self.http("GET", "/api/health")
        if status != 200 or not isinstance(body, dict):
            raise SystemExit(f"GET /api/health -> {status}: {body}")
        return body

    def ws_ticket(self) -> str:
        status, body = self.http("POST", "/api/auth/ws-ticket", {})
        if status >= 300 or not isinstance(body, dict) or not body.get("ticket"):
            raise SystemExit(f"POST /api/auth/ws-ticket -> {status}: {body}")
        return str(body["ticket"])

    def connect(self) -> Ws:
        cookies = recorder_auth.cookie_header(self.cookies)
        parsed = urllib.parse.urlparse(self.base)
        ws_scheme = "wss" if parsed.scheme == "https" else "ws"
        host = parsed.netloc
        url = f"{ws_scheme}://{host}/api/ws?ticket={self.ws_ticket()}&profile=default"
        return Ws(url, cookies)


def provenance_for(health: dict, image_digest: str | None) -> dict[str, str]:
    version = health.get("version")
    commit = health.get("commit")
    if not isinstance(version, str) or not version.strip():
        raise SystemExit("GET /api/health carried no version")
    if not isinstance(commit, str) or not commit.strip():
        raise SystemExit("GET /api/health carried no commit")
    prov = {"version": version, "commit": commit}
    if image_digest:
        prov["imageDigest"] = image_digest
    return prov


def recv_frame(ws: Ws, timeout: float) -> dict | None:
    try:
        frame = ws.recv(timeout)
    except (socket.timeout, TimeoutError, EOFError, OSError):
        return None
    if not isinstance(frame, dict) or "__close__" in frame:
        return None
    return frame


def wait_for_id(ws: Ws, request_id: str, timeout: float = 15.0) -> tuple[dict | None, list[dict]]:
    deadline = time.time() + timeout
    frames: list[dict] = []
    while time.time() < deadline:
        frame = recv_frame(ws, max(0.1, min(1.0, deadline - time.time())))
        if frame is None:
            continue
        frames.append(frame)
        if frame.get("id") == request_id:
            return frame, frames
    return None, frames


def event_type(frame: dict) -> str | None:
    if frame.get("method") != "event":
        return None
    params = frame.get("params")
    if not isinstance(params, dict):
        return None
    type_ = params.get("type")
    return type_ if isinstance(type_, str) else None


class Recorder:
    def __init__(
        self,
        out: pathlib.Path,
        provenance: dict[str, str],
        base_url: str,
        user: str,
        password: str,
        cookie_cache: str | pathlib.Path | None = None,
    ):
        self.out = out
        self.provenance = provenance
        self.base_url = base_url
        self.user = user
        self.password = password
        self.cookie_cache = cookie_cache
        self.empty_seeds = {"ready": 0, "turn": 0, "replay": 0, "approval": 0, "clarify": 0, "projects_tree": 0, "vault": 0}

    def write(self, scenario: str, index: int, frame: dict, *, name_hint: str | None = None) -> pathlib.Path:
        kind = name_hint or event_type(frame) or (
            "result" if "result" in frame else "response" if frame.get("id") is not None else "frame"
        )
        safe = "".join(ch if ch.isalnum() or ch in "._-" else "_" for ch in kind)
        fixture_id = f"{scenario}.{index:03d}.{safe}"
        role = fixture_normalize.frame_kind(frame)
        normalized = fixture_normalize.normalize_body(frame)
        envelope = {
            "id": fixture_id,
            "scenario": scenario,
            "frame_kind": role,
            "source": "recorded",
            "gateway_version": self.provenance["version"],
            "recorded": True,
            "recordedFrom": self.provenance,
            "frame": normalized,
        }
        scenario_dir = self.out / "ws" / scenario
        scenario_dir.mkdir(parents=True, exist_ok=True)
        path = scenario_dir / f"{index:03d}.{safe}.json"
        path.write_text(json.dumps(envelope, indent=2, ensure_ascii=False) + "\n", encoding="utf-8")
        return path

    def open_session(self) -> tuple[Ws, dict, dict]:
        gateway = Gateway(self.base_url, self.user, self.password, self.cookie_cache)
        gateway.login()
        ws = gateway.connect()
        ready = recv_frame(ws, 10.0)
        if ready is None or event_type(ready) != "gateway.ready":
            ws.close()
            raise SystemExit("first frame was not gateway.ready")
        ws.send_json(
            {"jsonrpc": "2.0", "id": "1", "method": "client.capabilities", "params": {"server_requests": True}}
        )
        caps, _ = wait_for_id(ws, "1")
        if caps is None:
            ws.close()
            raise SystemExit("no response to client.capabilities")
        ws.send_json({"jsonrpc": "2.0", "id": "2", "method": "session.create", "params": {"source": "gui"}})
        created, _ = wait_for_id(ws, "2")
        if created is None or not isinstance(created.get("result"), dict):
            ws.close()
            raise SystemExit("session.create returned no result")
        return ws, ready, created

    def scenario_projects_tree(self) -> int:
        gateway = Gateway(self.base_url, self.user, self.password, self.cookie_cache)
        gateway.login()
        ws = gateway.connect()
        try:
            ready = recv_frame(ws, 10.0)
            if ready is None or event_type(ready) != "gateway.ready":
                raise SystemExit("first frame was not gateway.ready")
            ws.send_json(
                {
                    "jsonrpc": "2.0",
                    "id": "1",
                    "method": "client.capabilities",
                    "params": {"server_requests": True},
                }
            )
            caps, _ = wait_for_id(ws, "1")
            if caps is None:
                raise SystemExit("no response to client.capabilities")
            ws.send_json({"jsonrpc": "2.0", "id": "2", "method": "projects.tree", "params": {}})
            tree, _ = wait_for_id(ws, "2", 20.0)
            if tree is None or not isinstance(tree.get("result"), dict):
                raise SystemExit("projects.tree returned no result")
            self.write("projects_tree", 1, tree, name_hint="projects.tree.result")
            return 1
        finally:
            ws.close()

    def scenario_vault(self) -> int:
        gateway = Gateway(self.base_url, self.user, self.password, self.cookie_cache)
        gateway.login()
        ws = gateway.connect()
        try:
            ready = recv_frame(ws, 10.0)
            if ready is None or event_type(ready) != "gateway.ready":
                raise SystemExit("first frame was not gateway.ready")
            ws.send_json(
                {
                    "jsonrpc": "2.0",
                    "id": "1",
                    "method": "client.capabilities",
                    "params": {"server_requests": True},
                }
            )
            caps, _ = wait_for_id(ws, "1")
            if caps is None:
                raise SystemExit("no response to client.capabilities")
            written = 0
            calls = (
                ("2", "vault.sources", "vault.sources.result"),
                ("3", "vault.list", "vault.list.result"),
                ("4", "vault.lock", "vault.lock.result"),
            )
            for request_id, method_name, name_hint in calls:
                ws.send_json(
                    {"jsonrpc": "2.0", "id": request_id, "method": method_name, "params": {}}
                )
                frame, _ = wait_for_id(ws, request_id, 20.0)
                if frame is None or "result" not in frame:
                    raise SystemExit(f"{method_name} returned no result")
                written += 1
                self.write("vault", written, frame, name_hint=name_hint)
            return written
        finally:
            ws.close()

    def scenario_ready(self) -> int:
        gateway = Gateway(self.base_url, self.user, self.password, self.cookie_cache)
        gateway.login()
        ws = gateway.connect()
        try:
            ready = recv_frame(ws, 10.0)
            if ready is None or event_type(ready) != "gateway.ready":
                raise SystemExit("first frame was not gateway.ready")
            self.write("ready", 1, ready, name_hint="gateway.ready")
            return 1
        finally:
            ws.close()

    def scenario_turn(self) -> tuple[int, list[dict]]:
        ws, _ready, created = self.open_session()
        try:
            sid = created["result"]["session_id"]
            epoch = created["result"].get("replay_epoch")
            ws.send_json(
                {
                    "jsonrpc": "2.0",
                    "id": "3",
                    "method": "prompt.submit",
                    "params": {
                        "session_id": sid,
                        "text": "say hello",
                        "submission_id": "r2-record-turn",
                    },
                }
            )
            frames: list[dict] = []
            deadline = time.time() + 30.0
            complete_at: float | None = None
            while time.time() < deadline:
                frame = recv_frame(ws, 1.0 if complete_at is None else 0.5)
                if frame is None:
                    if complete_at is not None and time.time() - complete_at > 1.0:
                        break
                    continue
                if event_type(frame):
                    frames.append(frame)
                    if event_type(frame) == "message.complete" and complete_at is None:
                        complete_at = time.time()
                elif complete_at is not None and time.time() - complete_at > 1.0:
                    break
            if not any(event_type(f) == "message.complete" for f in frames):
                raise SystemExit("turn: never saw message.complete")
            for i, frame in enumerate(frames, start=1):
                self.write("turn", i, frame)
            return len(frames), [
                {
                    "session_id": sid,
                    "replay_epoch": epoch,
                }
            ]
        finally:
            ws.close()

    def scenario_replay(self) -> int:
        ws, _ready, created = self.open_session()
        try:
            result = created["result"]
            sid = result["session_id"]
            epoch = result.get("replay_epoch")
            # Seed a finished turn so replay is non-empty, then page near the latest seq.
            ws.send_json(
                {
                    "jsonrpc": "2.0",
                    "id": "3",
                    "method": "prompt.submit",
                    "params": {
                        "session_id": sid,
                        "text": "say hello",
                        "submission_id": "r2-record-replay",
                    },
                }
            )
            deadline = time.time() + 30.0
            while time.time() < deadline:
                frame = recv_frame(ws, 1.0)
                if frame is not None and event_type(frame) == "message.complete":
                    break
            # First ask for everything to learn latest_seq.
            ws.send_json(
                {
                    "jsonrpc": "2.0",
                    "id": "4",
                    "method": "session.events.since",
                    "params": {"session_id": sid, "replay_epoch": epoch, "last_seen": 0},
                }
            )
            probe, _ = wait_for_id(ws, "4", timeout=15.0)
            if probe is None or not isinstance(probe.get("result"), dict):
                raise SystemExit("session.events.since returned no result")
            latest = probe["result"].get("latest_seq")
            if not isinstance(latest, int) or latest <= 0:
                raise SystemExit(f"session.events.since latest_seq invalid: {latest!r}")
            last_seen = max(0, latest - 1)
            ws.send_json(
                {
                    "jsonrpc": "2.0",
                    "id": "5",
                    "method": "session.events.since",
                    "params": {"session_id": sid, "replay_epoch": epoch, "last_seen": last_seen},
                }
            )
            replay, _ = wait_for_id(ws, "5", timeout=15.0)
            if replay is None or not isinstance(replay.get("result"), dict):
                raise SystemExit("second session.events.since returned no result")
            events = replay["result"].get("events")
            if not isinstance(events, list) or not events:
                raise SystemExit(f"session.events.since returned empty events (last_seen={last_seen})")
            self.write("replay", 1, replay, name_hint="session.events.since.result")
            return 1
        finally:
            ws.close()

    def scenario_prompt_event(self, scenario: str, prompt_text: str, target_event: str) -> int:
        ws, _ready, created = self.open_session()
        try:
            sid = created["result"]["session_id"]
            ws.send_json(
                {
                    "jsonrpc": "2.0",
                    "id": "3",
                    "method": "prompt.submit",
                    "params": {
                        "session_id": sid,
                        "text": prompt_text,
                        "submission_id": f"r2-record-{scenario}",
                    },
                }
            )
            frames: list[dict] = []
            deadline = time.time() + 30.0
            while time.time() < deadline:
                frame = recv_frame(ws, 1.0)
                if frame is None:
                    continue
                if event_type(frame):
                    frames.append(frame)
                    if event_type(frame) == target_event:
                        break
            if not any(event_type(f) == target_event for f in frames):
                raise SystemExit(
                    f"{scenario}: never saw {target_event} "
                    f"(did you run `deploy/test/pod.sh provider {scenario}` first?)"
                )
            # Write the prompt event plus surrounding context once, one file per frame.
            for i, frame in enumerate(frames, start=1):
                self.write(scenario, i, frame)
            return len(frames)
        finally:
            ws.close()


def main(argv: list[str] | None = None) -> int:
    parser = argparse.ArgumentParser(description=__doc__, formatter_class=argparse.RawDescriptionHelpFormatter)
    parser.add_argument("--base-url", default="http://127.0.0.1:19119")
    parser.add_argument("--user", default="seed")
    parser.add_argument("--password", required=False, default=os.environ.get("PYLON_TEST_PASSWORD", ""))
    parser.add_argument("--out", required=True, help="staging directory (refuses the committed fixture tree)")
    parser.add_argument("--image-digest", default="")
    parser.add_argument(
        "--cookie-cache",
        default=None,
        help="shared auth cookie cache (default: $STAGE/.auth-cookies.json when STAGE is set)",
    )
    parser.add_argument(
        "--scenario",
        action="append",
        choices=SCENARIOS,
        help="scenario to run (repeatable); default: ready, turn, replay",
    )
    args = parser.parse_args(argv)
    if not args.password:
        raise SystemExit("--password or PYLON_TEST_PASSWORD is required")

    out = pathlib.Path(args.out).resolve()
    committed = COMMITTED_FIXTURE_DIR.resolve()
    if out == committed or committed in out.parents:
        raise SystemExit(f"refusing to write into the committed fixture directory: {committed}")
    out.mkdir(parents=True, exist_ok=True)

    cookie_cache = args.cookie_cache or default_cookie_cache()
    gateway = Gateway(args.base_url, args.user, args.password, cookie_cache)
    gateway.login()
    health = gateway.health()
    provenance = provenance_for(health, args.image_digest or None)

    scenarios = args.scenario or list(DEFAULT_SCENARIOS)
    recorder = Recorder(out, provenance, args.base_url, args.user, args.password, cookie_cache)
    counts: dict[str, int] = {}
    for scenario in scenarios:
        if scenario == "ready":
            counts["ready"] = recorder.scenario_ready()
        elif scenario == "turn":
            counts["turn"], _meta = recorder.scenario_turn()
        elif scenario == "replay":
            counts["replay"] = recorder.scenario_replay()
        elif scenario == "approval":
            counts["approval"] = recorder.scenario_prompt_event(
                "approval", "run a dangerous command", "approval.request"
            )
        elif scenario == "clarify":
            counts["clarify"] = recorder.scenario_prompt_event("clarify", "ask me a question", "clarify.request")
        elif scenario == "projects_tree":
            counts["projects_tree"] = recorder.scenario_projects_tree()
        elif scenario == "vault":
            counts["vault"] = recorder.scenario_vault()
        else:  # pragma: no cover - argparse restricts
            raise SystemExit(f"unknown scenario: {scenario}")

    print(
        json.dumps(
            {
                "out": str(out),
                "gatewayVersion": provenance["version"],
                "gatewayCommit": provenance["commit"],
                "frames": counts,
            },
            indent=2,
        )
    )
    return 0


if __name__ == "__main__":
    raise SystemExit(main())
