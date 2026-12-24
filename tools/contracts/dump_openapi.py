#!/usr/bin/env python3
"""Dump the runtime OpenAPI schema from a running Hermes dashboard.

The dashboard serves FastAPI's generated schema at `/openapi.json`; later Hermes
versions may move it under `/api/` (upstream PR #50717). Both paths are tried.

Usage:
    PYLON_TEST_PASSWORD=... python3 tools/contracts/dump_openapi.py \\
        --base-url http://127.0.0.1:19119 --user seed --out /tmp/openapi.json
"""

from __future__ import annotations

import argparse
import http.cookiejar
import json
import os
import pathlib
import urllib.error
import urllib.request


def _login(opener: urllib.request.OpenerDirector, base_url: str, user: str, password: str) -> None:
    body = json.dumps({"provider": "basic", "username": user, "password": password}).encode()
    request = urllib.request.Request(f"{base_url}/auth/password-login", data=body, method="POST")
    request.add_header("content-type", "application/json")
    with opener.open(request, timeout=15) as response:
        if response.status >= 300:
            raise SystemExit(f"login failed: {response.status}")


def _get_schema(opener: urllib.request.OpenerDirector, base_url: str) -> dict:
    errors = []
    for path in ("/openapi.json", "/api/openapi.json"):
        try:
            with opener.open(f"{base_url}{path}", timeout=30) as response:
                raw = response.read()
                if response.status == 200:
                    schema = json.loads(raw)
                    if isinstance(schema, dict) and "paths" in schema:
                        return schema
                    errors.append(f"{path}: not an OpenAPI document")
                else:
                    errors.append(f"{path}: HTTP {response.status}")
        except urllib.error.HTTPError as error:
            errors.append(f"{path}: HTTP {error.code}")
        except urllib.error.URLError as error:
            errors.append(f"{path}: {error.reason}")
    raise SystemExit("could not read OpenAPI: " + "; ".join(errors))


def main() -> int:
    ap = argparse.ArgumentParser(description=__doc__.splitlines()[0])
    ap.add_argument("--base-url", default="http://127.0.0.1:19119")
    ap.add_argument("--user", default="seed")
    ap.add_argument("--password", default=os.environ.get("PYLON_TEST_PASSWORD", ""))
    ap.add_argument("--out", required=True, type=pathlib.Path)
    args = ap.parse_args()
    if not args.password:
        raise SystemExit("--password or PYLON_TEST_PASSWORD is required")
    base_url = args.base_url.rstrip("/")
    jar = http.cookiejar.CookieJar()
    opener = urllib.request.build_opener(urllib.request.HTTPCookieProcessor(jar))
    _login(opener, base_url, args.user, args.password)
    schema = _get_schema(opener, base_url)
    args.out.parent.mkdir(parents=True, exist_ok=True)
    args.out.write_text(json.dumps(schema, indent=2, sort_keys=True) + "\n", encoding="utf-8")
    print(f"dump-openapi: wrote {args.out} ({len(schema.get('paths') or {})} paths)")
    return 0


if __name__ == "__main__":
    raise SystemExit(main())
