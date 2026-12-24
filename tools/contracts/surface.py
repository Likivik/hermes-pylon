#!/usr/bin/env python3
"""Normalize vendored Hermes contracts and report Pylon's coverage.

Usage:
    python3 tools/contracts/surface.py build
    python3 tools/contracts/surface.py coverage

Inputs:
  tools/contracts/vendor/openrpc.json  (vendored release OpenRPC)
  tools/contracts/vendor/openapi.json  (pinned runtime OpenAPI capture)
  tools/route_manifest.json            (Pylon's typed HTTP routes, generated)
  tools/ws_manifest.json               (Pylon's WS verbs, generated)

Outputs:
  tools/contracts/surface.ws.json
  tools/contracts/surface.http.json
  docs/contract-coverage.md
"""

from __future__ import annotations

import argparse
import json
import pathlib

ROOT = pathlib.Path(__file__).resolve().parent.parent.parent
CONTRACTS = ROOT / "tools" / "contracts"
VENDOR = CONTRACTS / "vendor"
PIN = CONTRACTS / "pin.json"
SURFACE_WS = CONTRACTS / "surface.ws.json"
SURFACE_HTTP = CONTRACTS / "surface.http.json"
ROUTE_MANIFEST = ROOT / "tools" / "route_manifest.json"
WS_MANIFEST = ROOT / "tools" / "ws_manifest.json"
COVERAGE_DOC = ROOT / "docs" / "contract-coverage.md"
HTTP_VERBS = ("get", "post", "put", "patch", "delete")


def _load(path: pathlib.Path) -> dict:
    return json.loads(path.read_text(encoding="utf-8"))


def _pin() -> dict:
    return _load(PIN)


def _recorded_from(pin: dict) -> dict:
    return {
        "tag": pin["tag"],
        "version": pin["version"],
        "commit": pin["commit"],
        "imageDigest": pin["imageDigest"],
    }


def _write(path: pathlib.Path, payload: dict) -> None:
    path.parent.mkdir(parents=True, exist_ok=True)
    path.write_text(json.dumps(payload, indent=2, sort_keys=True) + "\n", encoding="utf-8")


def build_ws(openrpc: dict, pin: dict) -> dict:
    methods = []
    for method in openrpc.get("methods", []):
        methods.append(
            {
                "name": method["name"],
                "params": method.get("params", []),
                "result": method.get("result"),
            }
        )
    return {
        "recordedFrom": _recorded_from(pin),
        "openrpc": openrpc.get("openrpc"),
        "methodCount": len(methods),
        "methods": sorted(methods, key=lambda item: item["name"]),
        "serverRequests": openrpc.get("x-server-requests", []),
        "notifications": openrpc.get("x-notifications", []),
    }


def build_http(openapi: dict, pin: dict) -> dict:
    operations = []
    for path, path_item in (openapi.get("paths") or {}).items():
        if not isinstance(path_item, dict):
            continue
        path_parameters = path_item.get("parameters", [])
        for verb in HTTP_VERBS:
            operation = path_item.get(verb)
            if not isinstance(operation, dict):
                continue
            parameters = list(path_parameters)
            seen = {
                (parameter.get("name"), parameter.get("in"))
                for parameter in parameters
                if isinstance(parameter, dict)
            }
            for parameter in operation.get("parameters", []):
                if not isinstance(parameter, dict):
                    continue
                key = (parameter.get("name"), parameter.get("in"))
                if key not in seen:
                    parameters.append(parameter)
                    seen.add(key)
            operations.append(
                {
                    "routeId": f"{verb.upper()} {path}",
                    "verb": verb.upper(),
                    "path": path,
                    "operationId": operation.get("operationId"),
                    "parameters": parameters,
                    "requestBody": operation.get("requestBody"),
                    "responses": operation.get("responses", {}),
                }
            )
    operations.sort(key=lambda item: (item["path"], item["verb"]))
    return {
        "recordedFrom": _recorded_from(pin),
        "openapi": openapi.get("openapi"),
        "pathCount": len(openapi.get("paths") or {}),
        "operationCount": len(operations),
        "operations": operations,
    }


def _pylon_http_routes() -> set[tuple[str, str]]:
    manifest = _load(ROUTE_MANIFEST)
    return {
        (str(entry["verb"]).upper(), str(entry["path"]))
        for entry in manifest.get("http", [])
    }


def _pylon_ws_methods() -> dict[str, bool]:
    manifest = _load(WS_MANIFEST)
    if "wsAll" in manifest:
        return {
            entry["method"]: bool(entry.get("typed"))
            for entry in manifest["wsAll"]
            if isinstance(entry, dict) and isinstance(entry.get("method"), str)
        }
    return {entry["method"]: True for entry in manifest.get("ws", [])}


def _render_list(title: str, items: list[str]) -> list[str]:
    lines = [f"### {title} ({len(items)})", ""]
    if not items:
        lines.append("_none_")
    else:
        lines.extend(f"- `{item}`" for item in items)
    lines.append("")
    return lines


def render_coverage(http_surface: dict, ws_surface: dict) -> str:
    http_live = {
        (operation["verb"], operation["path"])
        for operation in http_surface["operations"]
    }
    http_pylon = _pylon_http_routes()
    http_covered = sorted(http_live & http_pylon, key=lambda item: (item[1], item[0]))
    http_missing = sorted(http_live - http_pylon, key=lambda item: (item[1], item[0]))
    http_extra = sorted(http_pylon - http_live, key=lambda item: (item[1], item[0]))

    ws_live = {method["name"] for method in ws_surface["methods"]}
    ws_pylon = _pylon_ws_methods()
    ws_covered = sorted(ws_live & set(ws_pylon))
    ws_missing = sorted(ws_live - set(ws_pylon))
    ws_extra = sorted(set(ws_pylon) - ws_live)

    pin = _pin()
    lines = [
        "# Hermes contract coverage",
        "",
        f"Pin: **Hermes {pin['version']}** (`{pin['tag']}`, `{pin['commit']}`)",
        "",
        "Generated by `tools/contracts/surface.py coverage`.",
        "",
        "## HTTP",
        "",
        f"- Hermes operations: **{len(http_live)}** across {http_surface['pathCount']} paths",
        f"- Pylon declared routes: **{len(http_pylon)}**",
        f"- Covered: **{len(http_covered)}**",
        f"- Missing from Pylon: **{len(http_missing)}**",
        f"- Extra in Pylon: **{len(http_extra)}**",
        "",
    ]
    lines += _render_list(
        "HTTP covered",
        [f"{verb} {path}" for verb, path in http_covered],
    )
    lines += _render_list(
        "HTTP missing from Pylon",
        [f"{verb} {path}" for verb, path in http_missing],
    )
    lines += _render_list(
        "HTTP extra in Pylon",
        [f"{verb} {path}" for verb, path in http_extra],
    )
    lines += [
        "## WS",
        "",
        f"- Hermes methods: **{len(ws_live)}**",
        f"- Pylon declared methods: **{len(ws_pylon)}** ({sum(ws_pylon.values())} typed)",
        f"- Covered: **{len(ws_covered)}**",
        f"- Missing from Pylon: **{len(ws_missing)}**",
        f"- Extra in Pylon: **{len(ws_extra)}**",
        "",
    ]
    lines += _render_list("WS covered", ws_covered)
    lines += _render_list("WS missing from Pylon", ws_missing)
    lines += _render_list("WS extra in Pylon", ws_extra)
    return "\n".join(lines).rstrip() + "\n"


def cmd_build(_: argparse.Namespace) -> int:
    pin = _pin()
    ws = build_ws(_load(VENDOR / "openrpc.json"), pin)
    http = build_http(_load(VENDOR / "openapi.json"), pin)
    _write(SURFACE_WS, ws)
    _write(SURFACE_HTTP, http)
    print(f"surface: wrote {SURFACE_WS.relative_to(ROOT)} ({ws['methodCount']} methods)")
    print(
        f"surface: wrote {SURFACE_HTTP.relative_to(ROOT)} "
        f"({http['pathCount']} paths, {http['operationCount']} operations)"
    )
    return 0


def cmd_coverage(_: argparse.Namespace) -> int:
    text = render_coverage(_load(SURFACE_HTTP), _load(SURFACE_WS))
    COVERAGE_DOC.parent.mkdir(parents=True, exist_ok=True)
    COVERAGE_DOC.write_text(text, encoding="utf-8")
    print(f"coverage: wrote {COVERAGE_DOC.relative_to(ROOT)}")
    return 0


def main() -> int:
    ap = argparse.ArgumentParser(description=__doc__.splitlines()[0])
    sub = ap.add_subparsers(dest="command", required=True)
    build = sub.add_parser("build", help="build normalized surface manifests")
    build.set_defaults(func=cmd_build)
    coverage = sub.add_parser("coverage", help="write docs/contract-coverage.md")
    coverage.set_defaults(func=cmd_coverage)
    args = ap.parse_args()
    return args.func(args)


if __name__ == "__main__":
    raise SystemExit(main())
