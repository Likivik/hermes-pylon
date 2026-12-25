#!/usr/bin/env python3
"""Check that vendored Hermes contract artifacts and derived surfaces are in sync.

This is the local half of the drift gate. It verifies:
  * pin and vendored provenance agree;
  * the vendored files match their recorded hashes;
  * normalized surface manifests equal a fresh build from the vendored artifacts;
  * optionally, a fresh OpenAPI capture or remote OpenRPC matches the vendored one.

Usage:
    python3 tools/contracts/check_drift.py
    python3 tools/contracts/check_drift.py --openapi /tmp/openapi.json
"""

from __future__ import annotations

import argparse
import hashlib
import json
import pathlib
import sys
import urllib.error
import urllib.request

ROOT = pathlib.Path(__file__).resolve().parent.parent.parent
CONTRACTS = ROOT / "tools" / "contracts"
VENDOR = CONTRACTS / "vendor"
PIN = CONTRACTS / "pin.json"
SURFACE_WS = CONTRACTS / "surface.ws.json"
SURFACE_HTTP = CONTRACTS / "surface.http.json"
sys.path.insert(0, str(CONTRACTS))
import surface as surface_builder  # noqa: E402
import generate_wire_contracts as wire_generator  # noqa: E402


def _sha(path: pathlib.Path) -> str:
    return hashlib.sha256(path.read_bytes()).hexdigest()


def _pin_fields(pin: dict) -> dict:
    return {
        "tag": pin["tag"],
        "version": pin["version"],
        "commit": pin["commit"],
        "imageDigest": pin["imageDigest"],
    }


def _check_artifact(name: str, pin: dict) -> list[str]:
    errors: list[str] = []
    data = VENDOR / name
    meta_path = VENDOR / f"{pathlib.Path(name).stem}.meta.json"
    if not data.exists() or not meta_path.exists():
        return [f"missing vendored artifact or metadata for {name}"]
    meta = json.loads(meta_path.read_text(encoding="utf-8"))
    if _sha(data) != meta.get("sha256"):
        errors.append(f"{name}: sha256 differs from metadata")
    for key, expected in _pin_fields(pin).items():
        if meta.get(key) != expected:
            errors.append(f"{name}: metadata {key} differs from pin")
    return errors


def main() -> int:
    ap = argparse.ArgumentParser(description=__doc__.splitlines()[0])
    ap.add_argument("--openapi", type=pathlib.Path, default=None)
    ap.add_argument(
        "--online",
        action="store_true",
        help="also fetch the pinned OpenRPC URL and compare it with the vendored copy",
    )
    args = ap.parse_args()
    pin = json.loads(PIN.read_text(encoding="utf-8"))
    errors: list[str] = []
    errors += _check_artifact("openrpc.json", pin)
    errors += _check_artifact("openapi.json", pin)

    openrpc = json.loads((VENDOR / "openrpc.json").read_text(encoding="utf-8"))
    openapi = json.loads((VENDOR / "openapi.json").read_text(encoding="utf-8"))
    built_ws = surface_builder.build_ws(openrpc, pin)
    built_http = surface_builder.build_http(openapi, pin)
    if json.loads(SURFACE_WS.read_text(encoding="utf-8")) != built_ws:
        errors.append("surface.ws.json is stale; run tools/contracts/surface.py build")
    if json.loads(SURFACE_HTTP.read_text(encoding="utf-8")) != built_http:
        errors.append("surface.http.json is stale; run tools/contracts/surface.py build")
    coverage_path = ROOT / "docs" / "contract-coverage.md"
    expected_coverage = surface_builder.render_coverage(built_http, built_ws)
    if not coverage_path.exists() or coverage_path.read_text(encoding="utf-8") != expected_coverage:
        errors.append("contract-coverage.md is stale; run tools/contracts/surface.py coverage")
    for generated_path, generated_text in wire_generator.build_outputs().items():
        if not generated_path.exists() or generated_path.read_text(encoding="utf-8") != generated_text:
            errors.append(
                f"{generated_path.relative_to(ROOT)} is stale; run tools/contracts/generate_wire_contracts.py"
            )

    if args.openapi is not None:
        fresh = json.loads(args.openapi.read_text(encoding="utf-8"))
        if fresh != openapi:
            errors.append("fresh OpenAPI differs from vendored openapi.json")

    if args.online:
        try:
            with urllib.request.urlopen(pin["openrpcUrl"], timeout=30) as response:
                fresh_openrpc = json.loads(response.read())
        except (OSError, urllib.error.URLError, json.JSONDecodeError) as error:
            errors.append(f"cannot fetch {pin['openrpcUrl']}: {error}")
        else:
            if fresh_openrpc != openrpc:
                errors.append("remote OpenRPC at pin differs from vendored openrpc.json")

    if errors:
        for error in errors:
            print(f"contract-drift: {error}")
        return 1
    print("contract-drift: ok")
    return 0


if __name__ == "__main__":
    raise SystemExit(main())
