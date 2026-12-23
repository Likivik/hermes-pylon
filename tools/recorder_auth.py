#!/usr/bin/env python3
"""Shared recorder authentication: 429 backoff + cookie cache reuse.

`deploy/test/record.sh` invokes the HTTP and WS recorders several times against the
same freshly booted pod. Each invocation used to POST /auth/password-login, which trips
the gateway's login rate limit (HTTP 429). This module logs in once, persists the
session cookies with mode 600, and lets later invocations reuse them while they are
still valid; a rejected (401) cache falls back to a fresh login through the same
backoff.

Pure standard library.
"""

from __future__ import annotations

import email.utils
import http.cookies
import json
import os
import pathlib
import time
import urllib.error
import urllib.request
from typing import Any, Callable

MAX_ATTEMPTS = 5
BACKOFF_START = 2.0
BACKOFF_MAX = 32.0
DEFAULT_TIMEOUT = 15.0


class AuthError(Exception):
    """Raised when login cannot succeed (bad credentials, or 429 after all retries)."""


def _parse_set_cookie(headers: Any) -> dict[str, str]:
    cookies: dict[str, str] = {}
    if headers is None:
        return cookies
    values = headers.get_all("Set-Cookie") if hasattr(headers, "get_all") else None
    for raw in values or []:
        jar = http.cookies.SimpleCookie()
        try:
            jar.load(raw)
        except http.cookies.CookieError:
            continue
        for name, morsel in jar.items():
            cookies[name] = morsel.value
    return cookies


def _retry_after_seconds(headers: Any) -> float | None:
    if headers is None:
        return None
    raw = headers.get("Retry-After")
    if not raw:
        return None
    raw = raw.strip()
    try:
        return max(0.0, float(raw))
    except ValueError:
        pass
    try:
        when = email.utils.parsedate_to_datetime(raw)
    except (TypeError, ValueError):
        return None
    if when is None:
        return None
    return max(0.0, when.timestamp() - time.time())


def _backoff_delay(attempt: int, headers: Any) -> float:
    retry_after = _retry_after_seconds(headers)
    if retry_after is not None:
        return retry_after
    return min(BACKOFF_MAX, BACKOFF_START * (2 ** (attempt - 1)))


def _post_login(
    base_url: str, user: str, password: str, timeout: float
) -> tuple[int, Any, bytes]:
    url = base_url.rstrip("/") + "/auth/password-login"
    body = json.dumps(
        {"provider": "basic", "username": user, "password": password}
    ).encode()
    request = urllib.request.Request(url, data=body, method="POST")
    request.add_header("content-type", "application/json")
    try:
        with urllib.request.urlopen(request, timeout=timeout) as response:  # noqa: S310
            return response.status, response.headers, response.read()
    except urllib.error.HTTPError as error:
        return error.code, error.headers, error.read()
    except urllib.error.URLError as error:
        raise AuthError(f"login request failed: {error.reason}") from error


def load_cookies(cookie_cache: os.PathLike[str] | str | None, base_url: str) -> dict[str, str] | None:
    if not cookie_cache:
        return None
    path = pathlib.Path(cookie_cache)
    if not path.is_file():
        return None
    try:
        data = json.loads(path.read_text(encoding="utf-8"))
    except (OSError, json.JSONDecodeError):
        return None
    if not isinstance(data, dict) or data.get("baseUrl") != base_url.rstrip("/"):
        return None
    cookies = data.get("cookies")
    if not isinstance(cookies, dict) or not cookies:
        return None
    return {str(k): str(v) for k, v in cookies.items()}


def save_cookies(
    cookie_cache: os.PathLike[str] | str | None, base_url: str, cookies: dict[str, str]
) -> None:
    if not cookie_cache:
        return
    path = pathlib.Path(cookie_cache)
    path.parent.mkdir(parents=True, exist_ok=True)
    payload = json.dumps(
        {"baseUrl": base_url.rstrip("/"), "cookies": cookies}, indent=2, sort_keys=True
    ) + "\n"
    fd = os.open(path, os.O_WRONLY | os.O_CREAT | os.O_TRUNC, 0o600)
    try:
        with os.fdopen(fd, "w", encoding="utf-8") as handle:
            handle.write(payload)
    finally:
        try:
            os.chmod(path, 0o600)
        except OSError:
            pass


def invalidate_cookies(cookie_cache: os.PathLike[str] | str | None) -> None:
    if not cookie_cache:
        return
    try:
        pathlib.Path(cookie_cache).unlink()
    except FileNotFoundError:
        pass


def cookie_header(cookies: dict[str, str]) -> str:
    return "; ".join(f"{name}={value}" for name, value in cookies.items())


def login(
    base_url: str,
    user: str,
    password: str,
    cookie_cache: os.PathLike[str] | str | None = None,
    *,
    timeout: float = DEFAULT_TIMEOUT,
    max_attempts: int = MAX_ATTEMPTS,
    sleep: Callable[[float], None] = time.sleep,
) -> dict[str, str]:
    """POST /auth/password-login, retrying 429 with Retry-After / exponential backoff.

    Persists the resulting cookies to ``cookie_cache`` (mode 600) when given.
    Raises AuthError after ``max_attempts`` attempts or on non-429 failure.
    """
    base = base_url.rstrip("/")
    last_status = 0
    for attempt in range(1, max_attempts + 1):
        status, headers, raw = _post_login(base, user, password, timeout)
        last_status = status
        if status < 300:
            cookies = _parse_set_cookie(headers)
            if not cookies:
                raise AuthError("login returned no session cookies")
            save_cookies(cookie_cache, base, cookies)
            return cookies
        if status == 429 and attempt < max_attempts:
            delay = _backoff_delay(attempt, headers)
            sleep(delay)
            continue
        if status == 429:
            raise AuthError(
                f"login rate limited (HTTP 429) after {attempt} attempts "
                f"at {base}/auth/password-login"
            )
        raise AuthError(
            f"login failed: HTTP {status} "
            f"{raw.decode('utf-8', errors='replace')[:200]}"
        )
    raise AuthError(f"login failed: HTTP {last_status} after {max_attempts} attempts")


def _validate_cookies(
    base_url: str, cookies: dict[str, str], validate_path: str, timeout: float
) -> int:
    request = urllib.request.Request(base_url.rstrip("/") + validate_path, method="GET")
    request.add_header("cookie", cookie_header(cookies))
    try:
        with urllib.request.urlopen(request, timeout=timeout) as response:  # noqa: S310
            response.read()
            return response.status
    except urllib.error.HTTPError as error:
        error.read()
        return error.code
    except urllib.error.URLError:
        return 0


def ensure_cookies(
    base_url: str,
    user: str,
    password: str,
    cookie_cache: os.PathLike[str] | str | None = None,
    *,
    validate_path: str = "/api/status",
    timeout: float = DEFAULT_TIMEOUT,
    max_attempts: int = MAX_ATTEMPTS,
    sleep: Callable[[float], None] = time.sleep,
) -> dict[str, str]:
    """Reuse cached cookies when still accepted; otherwise log in once.

    A 401/403 on the validation probe (or a missing cache entry) triggers a fresh
    login, which goes through the same 429 backoff. The cookie cache is never treated
    as proof of identity beyond the probe.
    """
    base = base_url.rstrip("/")
    cached = load_cookies(cookie_cache, base)
    if cached:
        status = _validate_cookies(base, cached, validate_path, timeout)
        if status == 200:
            return cached
        invalidate_cookies(cookie_cache)
    return login(
        base,
        user,
        password,
        cookie_cache,
        timeout=timeout,
        max_attempts=max_attempts,
        sleep=sleep,
    )
