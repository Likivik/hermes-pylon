#!/usr/bin/env python3
"""Unit tests for tools/recorder_auth.py against a fake HTTP gateway."""

from __future__ import annotations

import http.server
import json
import pathlib
import sys
import tempfile
import threading
import unittest

sys.path.insert(0, str(pathlib.Path(__file__).resolve().parent))
import recorder_auth  # noqa: E402


class _FakeGateway:
    """Tiny HTTP server: configurable password-login script and cookie validation."""

    def __init__(self, login_statuses: list[int]) -> None:
        self.login_statuses = list(login_statuses)
        self.login_calls = 0
        self.status_calls = 0
        self.last_cookie = ""
        owner = self

        class Handler(http.server.BaseHTTPRequestHandler):
            def log_message(self, format, *args):  # noqa: A002 - silence test server
                pass

            def do_POST(self):  # noqa: N802
                length = int(self.headers.get("content-length") or 0)
                self.rfile.read(length)
                if self.path != "/auth/password-login":
                    self.send_response(404)
                    self.end_headers()
                    return
                owner.login_calls += 1
                status = (
                    owner.login_statuses.pop(0)
                    if owner.login_statuses
                    else 429
                )
                if status == 200:
                    self.send_response(200)
                    self.send_header("content-type", "application/json")
                    self.send_header("Set-Cookie", "pylon_session=token-1; Path=/; HttpOnly")
                    self.end_headers()
                    self.wfile.write(b'{"ok": true}')
                else:
                    self.send_response(status)
                    self.send_header("Retry-After", "0")
                    self.end_headers()
                    self.wfile.write(b'{"detail": "too many login attempts"}')

            def do_GET(self):  # noqa: N802
                if self.path != "/api/status":
                    self.send_response(404)
                    self.end_headers()
                    return
                owner.status_calls += 1
                cookie = self.headers.get("cookie", "")
                owner.last_cookie = cookie
                if "pylon_session=token-1" in cookie:
                    self.send_response(200)
                    self.end_headers()
                    self.wfile.write(b'{"ok": true}')
                else:
                    self.send_response(401)
                    self.end_headers()
                    self.wfile.write(b'{"detail": "Unauthorized"}')

        self.server = http.server.HTTPServer(("127.0.0.1", 0), Handler)
        self.base_url = f"http://127.0.0.1:{self.server.server_port}"
        self.thread = threading.Thread(target=self.server.serve_forever, daemon=True)
        self.thread.start()

    def close(self) -> None:
        self.server.shutdown()
        self.server.server_close()


class RecorderAuthTest(unittest.TestCase):
    def test_retries_429_then_succeeds_and_persists_cookie(self) -> None:
        gateway = _FakeGateway([429, 200])
        tmp = tempfile.TemporaryDirectory()
        cache = pathlib.Path(tmp.name) / "cookies.json"
        sleeps: list[float] = []
        try:
            cookies = recorder_auth.login(
                gateway.base_url, "seed", "pw", cache, sleep=sleeps.append
            )
            self.assertEqual(cookies, {"pylon_session": "token-1"})
            self.assertEqual(2, gateway.login_calls)
            self.assertEqual([0.0], sleeps)
            self.assertEqual(0o600, cache.stat().st_mode & 0o777)
        finally:
            gateway.close()
            tmp.cleanup()

    def test_cookie_is_reused_on_later_call_with_no_second_post(self) -> None:
        gateway = _FakeGateway([200])
        tmp = tempfile.TemporaryDirectory()
        cache = pathlib.Path(tmp.name) / "cookies.json"
        try:
            first = recorder_auth.ensure_cookies(
                gateway.base_url, "seed", "pw", cache, sleep=lambda _: None
            )
            self.assertEqual({"pylon_session": "token-1"}, first)
            self.assertEqual(1, gateway.login_calls)
            second = recorder_auth.ensure_cookies(
                gateway.base_url, "seed", "pw", cache, sleep=lambda _: None
            )
            self.assertEqual(first, second)
            self.assertEqual(1, gateway.login_calls)
            self.assertEqual(1, gateway.status_calls)
            self.assertIn("pylon_session=token-1", gateway.last_cookie)
        finally:
            gateway.close()
            tmp.cleanup()

    def test_five_429s_fail_with_clear_error(self) -> None:
        gateway = _FakeGateway([429, 429, 429, 429, 429])
        tmp = tempfile.TemporaryDirectory()
        cache = pathlib.Path(tmp.name) / "cookies.json"
        sleeps: list[float] = []
        try:
            with self.assertRaises(recorder_auth.AuthError) as ctx:
                recorder_auth.login(
                    gateway.base_url, "seed", "pw", cache, sleep=sleeps.append
                )
            self.assertIn("429", str(ctx.exception))
            self.assertIn("5 attempts", str(ctx.exception))
            self.assertEqual(5, gateway.login_calls)
            self.assertEqual(4, len(sleeps))
            # Backoff honours Retry-After: 0 from the fake server.
            self.assertEqual([0.0, 0.0, 0.0, 0.0], sleeps)
            self.assertFalse(cache.exists())
        finally:
            gateway.close()
            tmp.cleanup()

    def test_rejected_cached_cookie_falls_back_to_fresh_login(self) -> None:
        gateway = _FakeGateway([200])
        tmp = tempfile.TemporaryDirectory()
        cache = pathlib.Path(tmp.name) / "cookies.json"
        try:
            recorder_auth.save_cookies(
                cache, gateway.base_url, {"pylon_session": "stale-token"}
            )
            cookies = recorder_auth.ensure_cookies(
                gateway.base_url, "seed", "pw", cache, sleep=lambda _: None
            )
            self.assertEqual({"pylon_session": "token-1"}, cookies)
            self.assertEqual(1, gateway.status_calls)
            self.assertEqual(1, gateway.login_calls)
        finally:
            gateway.close()
            tmp.cleanup()

    def test_backoff_without_retry_after_is_exponential(self) -> None:
        delays = [recorder_auth._backoff_delay(i, {}) for i in range(1, 5)]
        self.assertEqual([2.0, 4.0, 8.0, 16.0], delays)


if __name__ == "__main__":
    unittest.main()
