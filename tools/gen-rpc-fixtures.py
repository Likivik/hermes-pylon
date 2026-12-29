#!/usr/bin/env python3
"""Gateway contract tooling: WS snapshot generation, WS audit, HTTP schema probe.

Subcommands:
  gen        (default) regenerate GeneratedGatewayContractFields.kt from an installed Hermes Agent
             env's canonical params models.
  audit      list every WS method pylon sends with its registry status (canonical / legacy /
             neither), the gateway's param keys, and whether pylon types it. Informational;
             exits 1 only with --strict when a WsMethods constant names a method this gateway
             does not register.
  http-probe fetch <base-url>/openapi.json from a live gateway and report the schema shape.
             Writes nothing unless --out is given.
  http-fixtures regenerate/check GeneratedHttpFixtures.kt from the committed fixture JSON files.
  route-manifest regenerate/check tools/route_manifest.json (typed HttpRoute descriptors) and
             tools/ws_manifest.json (WsContracts.all wire methods) for check_openapi_routes.py.
             The Kotlin declarations are parsed here, in the generator; the checker only reads
             the generated JSON.
  record     log in to a live gateway, replay every committed HTTP fixture, normalize the
             responses (tools/fixture_normalize.py) and write staged envelopes to --out.
             Refuses to write into the committed fixture directory.

Usage:
  tools/gen-rpc-fixtures.py [gen] [--site /path/to/site-packages]
  tools/gen-rpc-fixtures.py audit [--site ...] [--strict]
  tools/gen-rpc-fixtures.py http-probe --base-url http://127.0.0.1:9119 [--out file.json]
  tools/gen-rpc-fixtures.py record --base-url http://127.0.0.1:19119 \
      --user seed --password PW --out /tmp/r0-staging [--image-digest sha256:...] [--cookie-cache PATH] [--dry-run]
"""

from __future__ import annotations

import argparse
import base64
import os
import difflib
import glob
import http.cookiejar
import importlib.metadata
import json
import pathlib
import re
import sys
import urllib.error
import urllib.parse
import urllib.request
from typing import NoReturn

ROOT = pathlib.Path(__file__).resolve().parent.parent
sys.path.insert(0, str(pathlib.Path(__file__).resolve().parent))
import fixture_normalize  # noqa: E402
import recorder_auth  # noqa: E402
OUT = (
    ROOT
    / "shared/src/commonTest/kotlin/com/m57/hermescontrol/data/ws/rpc/GeneratedGatewayContractFields.kt"
)
HTTP_FIXTURE_DIR = ROOT / "shared/src/commonTest/fixtures/http"
HTTP_FIXTURE_OUT = (
    ROOT
    / "shared/src/commonTest/kotlin/com/m57/hermescontrol/data/remote/GeneratedHttpFixtures.kt"
)
SUPPORTED_SERVERS_OUT = (
    ROOT
    / "shared/src/commonMain/kotlin/com/m57/hermescontrol/data/remote/SupportedServers.kt"
)
WS_FIXTURE_DIR = ROOT / "shared/src/commonTest/fixtures/ws"
WS_FIXTURE_OUT = (
    ROOT
    / "shared/src/commonTest/kotlin/com/m57/hermescontrol/data/ws/rpc/GeneratedWsFixtures.kt"
)
ROUTE_MANIFEST_OUT = ROOT / "tools/route_manifest.json"
WS_MANIFEST_OUT = ROOT / "tools/ws_manifest.json"
HTTP_ROUTE_SOURCES = ROOT / "shared/src/commonMain/kotlin/com/m57/hermescontrol/data/remote"
RPC_CONTRACTS_SRC = (
    ROOT / "shared/src/commonMain/kotlin/com/m57/hermescontrol/data/ws/rpc/RpcContracts.kt"
)
GENERATED_RPC_CONTRACTS_SRC = (
    ROOT
    / "shared/src/commonMain/kotlin/com/m57/hermescontrol/data/ws/rpc/generated/GeneratedWsContracts.kt"
)
WS_METHODS_SRC = ROOT / "shared/src/commonMain/kotlin/com/m57/hermescontrol/data/ws/WsMethods.kt"
HTTP_METHODS = {"GET", "POST", "PUT", "PATCH", "DELETE"}
HTTP_SHAPES = {"object", "list", "map", "any"}
HTTP_SOURCES = {"recorded", "mockwebserver", "inline-test"}
HTTP_REQUIRED_KEYS = {
    "id",
    "method",
    "path_template",
    "request",
    "status",
    "gateway_version",
    "source",
    "shape",
    "body",
}
HTTP_PROVENANCE_KEYS = {"version", "commit", "imageDigest"}
HTTP_OPTIONAL_KEYS = {"recorded", "recordedFrom"}
METHODS = (
    "prompt.submit",
    "session.interrupt",
    "session.redirect",
    "session.steer",
    "clarify.respond",
    "approval.respond",
    "session.resume",
    "session.create",
    "session.events.since",
    "session.list",
    "config.set",
    "session.delete",
    "session.branch",
    "session.title",
    "session.close",
    "session.active_list",
    "projects.tree",
    "projects.project_sessions",
    "subscription.state",
    "subscription.preview",
    "subscription.change",
    "subscription.resume",
    "subscription.upgrade",
    "usage.bars",
    "process.list",
    "process.kill",
    "commands.catalog",
    "command.dispatch",
    "slash.exec",
    "image.attach_bytes",
    "file.attach",
    "complete.slash",
    "subagent.list",
    "subagent.steer",
    "subagent.interrupt",
    "connectors.accounts",
    "connectors.accounts.remove",
    "connectors.accounts.rename",
    "connectors.catalog",
    "connectors.connect",
    "connectors.list",
    "connectors.operation.status",
)


def find_site() -> pathlib.Path | None:
    hits = [
        pathlib.Path(p)
        for p in glob.glob("/nix/store/*-hermes-agent-env/lib/python*/site-packages")
        if (pathlib.Path(p) / "tui_gateway/contracts/registry.py").exists()
    ]
    if len(hits) == 1:
        return hits[0]
    print(
        "gateway env not found"
        + (f" (candidates: {', '.join(str(h) for h in hits)})" if hits else ""),
        file=sys.stderr,
    )
    return None


def load_registry(site: pathlib.Path):
    sys.path.insert(0, str(site))
    from tui_gateway.contracts.registry import CANONICAL_METHODS  # noqa: PLC0415
    from tui_gateway.contracts.registry import METHODS as LEGACY  # noqa: PLC0415

    return CANONICAL_METHODS, LEGACY


def cmd_gen(args: argparse.Namespace) -> int:
    site = args.site or find_site()
    if site is None:
        raise SystemExit("pass --site")
    canonical, legacy = load_registry(site)
    try:
        version = importlib.metadata.version("hermes-agent")
    except importlib.metadata.PackageNotFoundError:
        version = "unknown"

    lines = [
        "// Generated by tools/gen-rpc-fixtures.py. Do not edit; rerun it after `hermes update`.",
        "package com.m57.hermescontrol.data.ws.rpc",
        "",
        "internal object GeneratedGatewayContractFields {",
        f'    const val GATEWAY_VERSION = "{version}"',
        "",
        "    val methods: Map<String, Set<String>> =",
        "        mapOf(",
    ]
    for name in METHODS:
        # Target registry is wherever the installed gateway registers the verb: canonical first,
        # then the legacy registry (e.g. session.delete/branch/title/close/active_list).
        contract = canonical.get(name) or legacy.get(name)
        if contract is None:
            raise SystemExit(f"{name} is not registered in the installed gateway")
        params = contract.params
        keys = sorted(params.model_fields)
        # Wrapped exactly as ktlint formats it, so a regeneration is a no-op on disk.
        lines.append(f'            "{name}" to')
        lines.append("                setOf(")
        lines += [f'                    "{k}",' for k in keys]
        lines.append("                ),")
    lines += ["        )", "}", ""]
    OUT.write_text("\n".join(lines))
    print(f"wrote {OUT} (hermes-agent {version}, {len(METHODS)} methods)")
    return 0


def _pylon_methods() -> tuple[dict[str, set[str]], set[str]]:
    """Dotted strings pylon mentions in non-test sources; WsMethods constants typed in RpcContracts."""
    found: dict[str, set[str]] = {}
    for sub in ("shared/src/commonMain", "shared/src/commonTest", "ui/src", "app/src"):
        for path in (ROOT / sub).rglob("*.kt"):
            if "Test" in path.name:
                continue
            for value in re.findall(r'"([a-z][a-z0-9_]+(?:\.[a-z_][a-z0-9_]*)+)"', path.read_text(errors="ignore")):
                found.setdefault(value, set()).add(path.name)
    typed_constants: set[str] = set()
    contracts = ROOT / "shared/src/commonMain/kotlin/com/m57/hermescontrol/data/ws/rpc/RpcContracts.kt"
    if contracts.exists():
        typed_constants = set(re.findall(r"method = WsMethods\.(\w+)", contracts.read_text()))
    return found, typed_constants


def cmd_audit(args: argparse.Namespace) -> int:
    site = args.site or find_site()
    if site is None:
        print("audit: no gateway env, skipped (informational)")
        return 0
    canonical, legacy = load_registry(site)
    found, typed_constants = _pylon_methods()
    wm = ROOT / "shared/src/commonMain/kotlin/com/m57/hermescontrol/data/ws/WsMethods.kt"
    constants = dict(re.findall(r'const val (\w+) = "([^"]+)"', wm.read_text()))
    constant_values = set(constants.values())

    rows = []
    unknown = []
    for value in sorted(found):
        if value not in canonical and value not in legacy:
            if value in constant_values:
                unknown.append(value)
            continue
        contract = canonical.get(value) or legacy[value]
        keys = sorted(contract.params.model_fields)
        reg = (
            "both"
            if value in canonical and value in legacy
            else ("canonical" if value in canonical else "legacy")
        )
        typed = any(m == value and k in typed_constants for k, m in constants.items())
        rows.append((value, reg, typed, keys, sorted(found[value])))

    print(f"{'method':34} {'registry':9} {'typed':5} params / callers")
    for value, reg, typed, keys, callers in rows:
        params = ", ".join(keys) if reg != "legacy" else f"({len(keys)} keys)"
        print(f"{value:34} {reg:9} {'yes' if typed else 'no':5} {params}  [{', '.join(callers)}]")
    print(f"\n{len(rows)} methods pylon mentions; {sum(1 for r in rows if r[2])} typed.")
    if unknown:
        print("WsMethods constants unknown to this gateway: " + ", ".join(unknown))
        return 1 if args.strict else 0
    return 0


def cmd_http_probe(args: argparse.Namespace) -> int:
    url = args.base_url.rstrip("/") + "/openapi.json"
    try:
        with urllib.request.urlopen(url, timeout=args.timeout) as response:  # noqa: S310
            status = response.status
            body = response.read()
    except Exception as exc:  # noqa: BLE001
        print(f"http-probe: {url} unavailable ({exc})")
        return 1
    print(f"http-probe: {url} -> HTTP {status}, {len(body)} bytes")
    try:
        schema = json.loads(body)
    except json.JSONDecodeError:
        print("http-probe: response is not JSON (no OpenAPI schema served)")
        return 1
    paths = schema.get("paths") or {}
    operations = sum(
        1
        for ops in paths.values()
        for method in ops
        if method in {"get", "post", "put", "patch", "delete"}
    )
    print(f"http-probe: {len(paths)} paths, {operations} operations, version {schema.get('openapi')}")
    if args.out:
        pathlib.Path(args.out).write_text(json.dumps(schema, indent=2, sort_keys=True) + "\n")
        print(f"http-probe: wrote {args.out}")
    return 0


def _validate_http_fixture(path: pathlib.Path, data: object) -> None:
    def fail(message: str) -> NoReturn:
        raise SystemExit(f"http-fixtures: {path.name}: {message}")

    if not isinstance(data, dict):
        fail("envelope must be a JSON object")
    missing = HTTP_REQUIRED_KEYS - set(data)
    if missing:
        fail("missing keys: " + ", ".join(sorted(missing)))
    extra = set(data) - HTTP_REQUIRED_KEYS - HTTP_OPTIONAL_KEYS
    if extra:
        fail("unknown keys: " + ", ".join(sorted(extra)))

    fixture_id = data["id"]
    if not isinstance(fixture_id, str) or not fixture_id:
        fail("id must be a non-empty string")
    if fixture_id != path.stem:
        fail(f"id {fixture_id!r} does not match filename stem {path.stem!r}")
    if fixture_id != data["id"].strip() or any(c.isspace() for c in fixture_id):
        fail("id must not contain whitespace")

    if data["method"] not in HTTP_METHODS:
        fail(f"method {data['method']!r} not in {sorted(HTTP_METHODS)}")
    if not isinstance(data["path_template"], str) or not data["path_template"].startswith("/"):
        fail("path_template must start with '/'")
    request = data["request"]
    if not isinstance(request, str) or not request.startswith(data["method"] + " "):
        fail("request must start with '<method> '")
    status = data["status"]
    if isinstance(status, bool) or not isinstance(status, int) or not 100 <= status <= 599:
        fail("status must be an integer HTTP status code")
    if not isinstance(data["gateway_version"], str) or not data["gateway_version"]:
        fail("gateway_version must be a non-empty string")
    if data["source"] not in HTTP_SOURCES:
        fail(f"source {data['source']!r} not in {sorted(HTTP_SOURCES)}")
    if data["shape"] not in HTTP_SHAPES:
        fail(f"shape {data['shape']!r} not in {sorted(HTTP_SHAPES)}")

    recorded = data.get("recorded")
    recorded_from = data.get("recordedFrom")
    if "recorded" in data and not isinstance(recorded, bool):
        fail("recorded must be a boolean")
    if recorded_from is not None:
        if not isinstance(recorded_from, dict):
            fail("recordedFrom must be a JSON object")
        missing_provenance = {"version", "commit"} - set(recorded_from)
        if missing_provenance:
            fail("recordedFrom missing keys: " + ", ".join(sorted(missing_provenance)))
        extra_provenance = set(recorded_from) - HTTP_PROVENANCE_KEYS
        if extra_provenance:
            fail("recordedFrom unknown keys: " + ", ".join(sorted(extra_provenance)))
        for key in sorted(HTTP_PROVENANCE_KEYS & set(recorded_from)):
            value = recorded_from[key]
            if not isinstance(value, str) or not value.strip():
                fail(f"recordedFrom.{key} must be a non-empty string")
    if recorded is True:
        if recorded_from is None:
            fail("recorded fixture requires recordedFrom provenance")
        if data["source"] != "recorded":
            fail("recorded fixture must have source 'recorded'")
    elif recorded_from is not None:
        fail("recordedFrom is only allowed when recorded is true")

    body = data["body"]
    shape = data["shape"]
    if isinstance(body, str):
        if shape != "any" or body != "":
            fail("a string body is only allowed as the empty-body marker for shape 'any'")
        if not 200 <= status <= 299:
            fail("an empty body is only allowed for a 2xx response")
    elif shape == "object" and not isinstance(body, dict):
        fail("shape 'object' requires a JSON object body")
    elif shape == "list" and not isinstance(body, list):
        fail("shape 'list' requires a JSON array body")
    elif shape == "map" and not isinstance(body, dict):
        fail("shape 'map' requires a JSON object body")
    elif shape == "any" and not isinstance(body, (dict, list, str, int, float, bool)):
        fail("shape 'any' body must be a JSON value")


def _load_http_fixtures() -> list[dict]:
    if not HTTP_FIXTURE_DIR.is_dir():
        raise SystemExit(f"http-fixtures: missing directory {HTTP_FIXTURE_DIR}")
    entries: list[dict] = []
    seen: set[str] = set()
    for path in sorted(HTTP_FIXTURE_DIR.glob("*.json")):
        try:
            data = json.loads(path.read_text())
        except json.JSONDecodeError as exc:
            raise SystemExit(f"http-fixtures: {path.name}: invalid JSON ({exc})") from exc
        _validate_http_fixture(path, data)
        if data["id"] in seen:
            raise SystemExit(f"http-fixtures: duplicate id {data['id']!r}")
        seen.add(data["id"])
        entries.append(data)
    if not entries:
        raise SystemExit(f"http-fixtures: no fixture JSON files in {HTTP_FIXTURE_DIR}")
    return entries


def _http_body_text(entry: dict) -> str:
    body = entry["body"]
    if isinstance(body, str):
        return ""
    return json.dumps(body, indent=2, ensure_ascii=False)


def _chunk_string(value: str, limit: int = 80) -> list[str]:
    pieces: list[str] = []
    while len(value) > limit:
        cut = value.rfind("&", 0, limit)
        if cut > 0:
            cut += 1
        else:
            cut = value.rfind("/", 0, limit)
            if cut <= 0:
                cut = limit
        pieces.append(value[:cut])
        value = value[cut:]
    pieces.append(value)
    return pieces


def _kotlin_string_lines(indent: int, name: str, value: str, comma: bool = True) -> list[str]:
    suffix = "," if comma else ""
    single = f"{' ' * indent}{name} = \"{value}\"{suffix}"
    if len(single) <= 120:
        return [single]
    chunks = _chunk_string(value)
    lines = [f"{' ' * indent}{name} ="]
    for index, chunk in enumerate(chunks):
        pad = " " * (indent + 4 + (4 if index else 0))
        tail = suffix if index == len(chunks) - 1 else " +"
        lines.append(f'{pad}"{chunk}"{tail}')
    return lines


def _render_http_fixtures(entries: list[dict]) -> str:
    versions = {entry["gateway_version"] for entry in entries}
    gateway_version = versions.pop() if len(versions) == 1 else "mixed"
    lines = [
        "// Generated by tools/gen-rpc-fixtures.py. Do not edit; rerun it after recording or `hermes update`.",
        "package com.m57.hermescontrol.data.remote",
        "",
        "internal object GeneratedHttpFixtures {",
        f'    const val GATEWAY_VERSION = "{gateway_version}"',
        "",
        "    class Entry(",
        "        val id: String,",
        "        val method: String,",
        "        val pathTemplate: String,",
        "        val request: String,",
        "        val status: Int,",
        "        val gatewayVersion: String,",
        "        val source: String,",
        "        val shape: String,",
        "        val body: String,",
        "        val recorded: Boolean = false,",
        "        val recordedFromVersion: String? = null,",
        "        val recordedFromCommit: String? = null,",
        "        val recordedFromImageDigest: String? = null,",
        "    )",
        "",
        "    val entries: List<Entry> =",
        "        listOf(",
    ]
    for entry in sorted(entries, key=lambda item: item["id"]):
        body_text = _http_body_text(entry)
        lines += ["            Entry(", f'                id = "{entry["id"]}",']
        lines += _kotlin_string_lines(16, "method", entry["method"])
        lines += _kotlin_string_lines(16, "pathTemplate", entry["path_template"])
        lines += _kotlin_string_lines(16, "request", entry["request"])
        lines += [f'                status = {entry["status"]},']
        lines += _kotlin_string_lines(16, "gatewayVersion", entry["gateway_version"])
        lines += _kotlin_string_lines(16, "source", entry["source"])
        lines += _kotlin_string_lines(16, "shape", entry["shape"])
        if not body_text:
            lines.append('                body = "",')
        else:
            if '"""' in body_text:
                raise SystemExit(f"http-fixtures: {entry['id']}: body contains \"\"\"")
            escaped = body_text.replace("$", "${'$'}")
            lines.append("                body =")
            lines.append('                    """')
            lines += [f"                    {line}" if line else "" for line in escaped.splitlines()]
            lines.append('                    """.trimIndent(),')
        recorded = entry.get("recorded") is True
        lines.append(f"                recorded = {'true' if recorded else 'false'},")
        if recorded:
            provenance = entry.get("recordedFrom") or {}
            lines += _kotlin_string_lines(16, "recordedFromVersion", str(provenance["version"]))
            lines += _kotlin_string_lines(16, "recordedFromCommit", str(provenance["commit"]))
            if provenance.get("imageDigest"):
                lines += _kotlin_string_lines(
                    16, "recordedFromImageDigest", str(provenance["imageDigest"])
                )
        lines.append("            ),")
    lines += ["        )", "}", ""]
    return "\n".join(lines)


def _load_ws_fixtures() -> list[dict]:
    if not WS_FIXTURE_DIR.is_dir():
        raise SystemExit(f"ws-fixtures: missing directory {WS_FIXTURE_DIR}")
    entries: list[dict] = []
    seen: set[str] = set()
    for path in sorted(WS_FIXTURE_DIR.glob("*.json")):
        try:
            data = json.loads(path.read_text(encoding="utf-8"))
        except json.JSONDecodeError as exc:
            raise SystemExit(f"ws-fixtures: {path.name}: invalid JSON ({exc})") from exc
        if not isinstance(data, dict):
            raise SystemExit(f"ws-fixtures: {path.name}: fixture must be a JSON object")
        if "frame" in data:
            missing = {"id", "scenario", "source", "recorded", "recordedFrom", "frame"} - set(data)
            if missing:
                raise SystemExit(
                    f"ws-fixtures: {path.name}: missing keys: " + ", ".join(sorted(missing))
                )
            if "frame_kind" in data:
                if not isinstance(data["frame_kind"], str) or not data["frame_kind"].strip():
                    raise SystemExit(
                        f"ws-fixtures: {path.name}: frame_kind must be a non-empty string"
                    )
            if data["id"] != path.stem:
                raise SystemExit(
                    f"ws-fixtures: {path.name}: id {data['id']!r} does not match filename stem {path.stem!r}"
                )
            if data["source"] != "recorded" or data["recorded"] is not True:
                raise SystemExit(f"ws-fixtures: {path.name}: envelope must be source=recorded recorded=true")
            provenance = data["recordedFrom"]
            if not isinstance(provenance, dict):
                raise SystemExit(f"ws-fixtures: {path.name}: recordedFrom must be a JSON object")
            for key in ("version", "commit"):
                value = provenance.get(key)
                if not isinstance(value, str) or not value.strip():
                    raise SystemExit(f"ws-fixtures: {path.name}: recordedFrom.{key} must be a non-empty string")
            extra = set(provenance) - {"version", "commit", "imageDigest"}
            if extra:
                raise SystemExit(f"ws-fixtures: {path.name}: recordedFrom unknown keys: {sorted(extra)}")
            frame = data["frame"]
            if not isinstance(frame, dict):
                raise SystemExit(f"ws-fixtures: {path.name}: frame must be a JSON object")
            entry = {
                "id": data["id"],
                "scenario": str(data["scenario"]),
                "frame_kind": data.get("frame_kind"),
                "source": "recorded",
                "recorded": True,
                "recordedFrom": provenance,
                "frame": frame,
            }
        else:
            if data.get("method") is None and data.get("result") is None:
                raise SystemExit(f"ws-fixtures: {path.name}: legacy fixture has no method/result")
            entry = {
                "id": path.stem,
                "scenario": "legacy",
                "source": "legacy",
                "recorded": False,
                "recordedFrom": None,
                "frame": data,
            }
        if entry["id"] in seen:
            raise SystemExit(f"ws-fixtures: duplicate id {entry['id']!r}")
        seen.add(entry["id"])
        entries.append(entry)
    if not entries:
        raise SystemExit(f"ws-fixtures: no fixture JSON files in {WS_FIXTURE_DIR}")
    return entries


def _render_ws_fixtures(entries: list[dict]) -> str:
    lines = [
        "// Generated by tools/gen-rpc-fixtures.py. Do not edit; rerun it after recording.",
        "package com.m57.hermescontrol.data.ws.rpc",
        "",
        "internal object GeneratedWsFixtures {",
        "    class Entry(",
        "        val id: String,",
        "        val scenario: String,",
        "        val source: String,",
        "        val recorded: Boolean = false,",
        "        val recordedFromVersion: String? = null,",
        "        val recordedFromCommit: String? = null,",
        "        val recordedFromImageDigest: String? = null,",
        "        val frame: String,",
        "    )",
        "",
        "    val entries: List<Entry> =",
        "        listOf(",
    ]
    for entry in sorted(entries, key=lambda item: item["id"]):
        frame_text = json.dumps(entry["frame"], indent=2, ensure_ascii=False)
        if '"""' in frame_text:
            raise SystemExit(f"ws-fixtures: {entry['id']}: frame contains \"\"\"")
        escaped = frame_text.replace("$", "${'$'}")
        lines += ["            Entry(", f'                id = "{entry["id"]}",']
        lines += _kotlin_string_lines(16, "scenario", entry["scenario"])
        lines += _kotlin_string_lines(16, "source", entry["source"])
        lines.append(f"                recorded = {'true' if entry['recorded'] else 'false'},")
        if entry["recorded"]:
            provenance = entry["recordedFrom"]
            lines += _kotlin_string_lines(16, "recordedFromVersion", str(provenance["version"]))
            lines += _kotlin_string_lines(16, "recordedFromCommit", str(provenance["commit"]))
            if provenance.get("imageDigest"):
                lines += _kotlin_string_lines(
                    16, "recordedFromImageDigest", str(provenance["imageDigest"])
                )
        lines.append("                frame =")
        lines.append('                    """')
        lines += [f"                    {line}" if line else "" for line in escaped.splitlines()]
        lines.append('                    """.trimIndent(),')
        lines.append("            ),")
    lines += ["        )", "}", ""]
    return "\n".join(lines)


def cmd_ws_fixtures(args: argparse.Namespace) -> int:
    rendered = _render_ws_fixtures(_load_ws_fixtures())
    if args.check:
        existing = WS_FIXTURE_OUT.read_text(encoding="utf-8") if WS_FIXTURE_OUT.exists() else ""
        if existing != rendered:
            raise SystemExit(
                f"ws-fixtures: {WS_FIXTURE_OUT} is out of date; run tools/gen-rpc-fixtures.py ws-fixtures"
            )
        print(f"ws-fixtures: {WS_FIXTURE_OUT.name} is up to date")
        return 0
    WS_FIXTURE_OUT.parent.mkdir(parents=True, exist_ok=True)
    WS_FIXTURE_OUT.write_text(rendered, encoding="utf-8")
    print(f"wrote {WS_FIXTURE_OUT}")
    return 0


def _version_tuple(raw: str, *, what: str) -> tuple[int, int, int]:
    """Parse major[.minor[.patch]] for provenance; fail loudly on anything else."""
    parts = raw.strip().split(".")
    if len(parts) not in (2, 3) or any(not part.isdigit() for part in parts):
        raise SystemExit(f"http-fixtures: {what} version {raw!r} is not major[.minor[.patch]]")
    numbers = [int(part) for part in parts]
    numbers += [0] * (3 - len(numbers))
    if numbers == [0, 0, 0]:
        raise SystemExit(f"http-fixtures: {what} version {raw!r} is the placeholder 0.0.0")
    return (numbers[0], numbers[1], numbers[2])


def _supported_range(entries: list[dict]) -> dict[str, str]:
    """Derive the supported range from the recorded fixtures' `recordedFrom` provenance."""
    recorded = [entry for entry in entries if entry.get("recorded") is True]
    if not recorded:
        raise SystemExit("http-fixtures: no recorded fixtures carry provenance for SupportedServers")

    versions: dict[str, tuple[int, int, int]] = {}
    for entry in recorded:
        raw = str((entry.get("recordedFrom") or {})["version"])
        versions[raw] = _version_tuple(raw, what=f"fixture {entry['id']}")
    ordered = sorted(versions, key=lambda value: versions[value])
    floor_raw, tested_raw = ordered[0], ordered[-1]

    tested = [entry for entry in recorded if entry["recordedFrom"]["version"] == tested_raw]
    commits = {str(entry["recordedFrom"]["commit"]) for entry in tested}
    if len(commits) != 1:
        raise SystemExit(
            f"http-fixtures: recordedThrough version {tested_raw} has ambiguous commits {sorted(commits)}"
        )
    digests = {
        str(entry["recordedFrom"]["imageDigest"])
        for entry in tested
        if entry["recordedFrom"].get("imageDigest")
    }
    if len(digests) > 1:
        raise SystemExit(
            f"http-fixtures: recordedThrough version {tested_raw} has ambiguous image digests {sorted(digests)}"
        )
    return {
        "min": floor_raw,
        "tested_through": tested_raw,
        "commit": commits.pop(),
        "image_digest": digests.pop() if digests else "",
    }


def _render_supported_servers(entries: list[dict]) -> str:
    supported = _supported_range(entries)
    lines = [
        "// Generated by tools/gen-rpc-fixtures.py. Do not edit; rerun it after recording or `hermes update`.",
        "//",
        "// Server support range derived from the recordedFrom provenance of every recorded fixture",
        "// in shared/src/commonTest/fixtures/http. MIN_SERVER_VERSION and TESTED_THROUGH_VERSION are",
        "// the lowest and highest recorded gateway versions; TESTED_COMMIT and TESTED_IMAGE_DIGEST",
        "// identify the tested-through recording.",
        "//",
        "// The nix-env deployment target reports gateway 1.0.6 (commit",
        "// bfc3c81caa2837c53baa6930c3c9a458b1c0acc0). That is known-untested-below: the floor",
        "// 1.0.8 is the recorded/tested floor, not a claim that 1.0.6 is supported. Versions",
        "// below MIN_SERVER_VERSION are not refused by default: ServerSupportPolicy warns once",
        "// (untested, continuing) and only refuses below the evidence-backed HARD_MIN.",
        "package com.m57.hermescontrol.data.remote",
        "",
        "object SupportedServers {",
        f'    const val MIN_SERVER_VERSION = "{supported["min"]}"',
        "",
        f'    const val TESTED_THROUGH_VERSION = "{supported["tested_through"]}"',
        "",
        f'    const val TESTED_COMMIT = "{supported["commit"]}"',
        "",
        '    const val TESTED_IMAGE_DIGEST =',
        f'        "{supported["image_digest"].split("@")[0]}@" +',
        f'            "{supported["image_digest"].split("@")[1] if "@" in supported["image_digest"] else ""}"',
        "",
        "    /**",
        "     * Evidence-backed hard floor below which the connect policy refuses.",
        "     * `0.0.0` means no hard refusal: no deployed gateway version has been shown broken.",
        "     * Keep this at `0.0.0` unless a specific lower bound is evidenced; versions between",
        "     * HARD_MIN and MIN_SERVER_VERSION warn once and connect best-effort.",
        "     */",
        '    const val HARD_MIN = "0.0.0"',
        "}",
        "",
    ]
    return "\n".join(lines)


def _write_or_check(path: pathlib.Path, generated: str, *, label: str) -> bool:
    if not path.exists():
        print(f"{label}: {path} is missing; run `python3 tools/gen-rpc-fixtures.py http-fixtures`")
        return False
    current = path.read_text()
    if current != generated:
        print(f"{label}: {path} is stale; run `python3 tools/gen-rpc-fixtures.py http-fixtures`")
        diff = difflib.unified_diff(
            current.splitlines(keepends=True),
            generated.splitlines(keepends=True),
            fromfile=str(path),
            tofile="regenerated",
            n=2,
        )
        sys.stdout.writelines(list(diff)[:160])
        return False
    return True


def cmd_http_fixtures(args: argparse.Namespace) -> int:
    entries = _load_http_fixtures()
    generated = _render_http_fixtures(entries)
    supported = _render_supported_servers(entries)
    if args.check:
        fixtures_ok = _write_or_check(HTTP_FIXTURE_OUT, generated, label="http-fixtures")
        supported_ok = _write_or_check(SUPPORTED_SERVERS_OUT, supported, label="http-fixtures")
        if not (fixtures_ok and supported_ok):
            return 1
        print(f"http-fixtures: up to date ({len(entries)} fixtures, SupportedServers derived)")
        return 0
    HTTP_FIXTURE_OUT.write_text(generated)
    print(f"wrote {HTTP_FIXTURE_OUT} ({len(entries)} fixtures)")
    SUPPORTED_SERVERS_OUT.write_text(supported)
    print(f"wrote {SUPPORTED_SERVERS_OUT}")
    return 0


HTTP_ROUTE_DECL_RE = re.compile(
    r"HttpRoute<(?:[^<>]|<[^<>]*>)*>\(\s*(?P<body>.*?)\n\s*\)", re.S
)
HTTP_VERB_RE = re.compile(r"verb\s*=\s*HttpVerb\.([A-Z]+)")
HTTP_TEMPLATE_RE = re.compile(r'pathTemplate\s*=\s*"([^"]+)"')
WS_ENDPOINT_RE = re.compile(
    r"val\s+(?P<prop>\w+)\s*=\s*RpcEndpoint\(\s*method\s*=\s*WsMethods\.(?P<const>\w+)",
    re.S,
)
WS_GENERATED_ENDPOINT_RE = re.compile(
    r"val\s+(?P<prop>\w+)\s*=\s*RpcEndpoint\(\s*method\s*=\s*\"(?P<method>[^\"]+)\"",
    re.S,
)
WS_CONST_RE = re.compile(r'const\s+val\s+(\w+)\s*=\s*"([^"]+)"')


def _parse_http_routes() -> list[dict]:
    routes: list[dict] = []
    for path in sorted(HTTP_ROUTE_SOURCES.rglob("*.kt")):
        if path.name == "HttpRoute.kt":  # the descriptor class itself, not a route declaration
            continue
        text = path.read_text()
        for match in HTTP_ROUTE_DECL_RE.finditer(text):
            body = match.group("body")
            verb_match = HTTP_VERB_RE.search(body)
            template_match = HTTP_TEMPLATE_RE.search(body)
            if not verb_match or not template_match:
                raise SystemExit(
                    f"route-manifest: {path.name}: HttpRoute declaration missing verb/pathTemplate"
                )
            routes.append({"verb": verb_match.group(1), "path": template_match.group(1)})
    if not routes:
        raise SystemExit("route-manifest: no HttpRoute declarations found")
    return sorted(routes, key=lambda r: (r["path"], r["verb"]))


def _parse_ws_contracts() -> list[dict]:
    contracts_text = RPC_CONTRACTS_SRC.read_text()
    methods_text = WS_METHODS_SRC.read_text()
    constants = dict(WS_CONST_RE.findall(methods_text))
    methods: list[dict] = []
    for match in WS_ENDPOINT_RE.finditer(contracts_text):
        const = match.group("const")
        if const not in constants:
            raise SystemExit(f"route-manifest: WsMethods.{const} has no string constant")
        methods.append({"property": match.group("prop"), "method": constants[const]})
    if GENERATED_RPC_CONTRACTS_SRC.exists():
        gen_text = GENERATED_RPC_CONTRACTS_SRC.read_text()
        for match in WS_GENERATED_ENDPOINT_RE.finditer(gen_text):
            methods.append({"property": match.group("prop"), "method": match.group("method")})
    if not methods:
        raise SystemExit("route-manifest: no WsContracts endpoints found")
    return sorted(methods, key=lambda m: m["method"])


def _parse_ws_all_methods(typed: list[dict]) -> list[dict]:
    constants = dict(WS_CONST_RE.findall(WS_METHODS_SRC.read_text()))
    typed_methods = {entry["method"] for entry in typed}
    by_method = {
        method: {"constant": const, "method": method, "typed": method in typed_methods}
        for const, method in constants.items()
    }
    for method in typed_methods:
        if method not in by_method:
            by_method[method] = {"constant": "", "method": method, "typed": True}
    return sorted(by_method.values(), key=lambda m: m["method"])


def _manifest_document(kind: str, entries: list[dict]) -> str:
    payload = {
        "generatedBy": "tools/gen-rpc-fixtures.py route-manifest",
        kind: entries,
    }
    return json.dumps(payload, indent=2, sort_keys=True) + "\n"


def _ws_manifest_document(typed: list[dict]) -> str:
    payload = {
        "generatedBy": "tools/gen-rpc-fixtures.py route-manifest",
        "ws": typed,
        "wsAll": _parse_ws_all_methods(typed),
    }
    return json.dumps(payload, indent=2, sort_keys=True) + "\n"


def cmd_route_manifest(args: argparse.Namespace) -> int:
    typed_ws = _parse_ws_contracts()
    outputs = [
        (ROUTE_MANIFEST_OUT, _manifest_document("http", _parse_http_routes())),
        (WS_MANIFEST_OUT, _ws_manifest_document(typed_ws)),
    ]
    stale: list[pathlib.Path] = []
    for path, text in outputs:
        if args.check:
            if not path.exists() or path.read_text() != text:
                stale.append(path)
        else:
            path.write_text(text)
            print(f"route-manifest: wrote {path.relative_to(ROOT)}")
    if stale:
        for path in stale:
            print(f"route-manifest: {path.relative_to(ROOT)} is out of date")
        return 1
    if args.check:
        print("route-manifest: up to date")
    return 0


MULTIPART_BOUNDARY = "----pylon-fixture-boundary"
# The gateway locks the managed files root to /opt/data; fixture paths must live under it.
# deploy/test/seed.py creates /opt/data/seed with notes.md and diagram.png.
SEED_ROOT = "/opt/data/seed"
SEED_NOTES_PATH = f"{SEED_ROOT}/notes.md"
SEED_DIAGRAM_PATH = f"{SEED_ROOT}/diagram.png"
FILE_UPLOAD_PATH = f"{SEED_ROOT}/r1-upload.txt"
FILE_MKDIR_PATH = f"{SEED_ROOT}/r1-dir"
FILE_DELETE_PATH = f"{SEED_ROOT}/r1-delete.txt"
FILE_STREAM_PATH = "seed/stream.txt"
FIXTURE_REQUEST_BODIES: dict[str, dict] = {
    "cron.jobs.create": {
        "name": "backup",
        "schedule": "0 3 * * *",
        # The gateway rejects agent cron jobs without a prompt, skill, or script.
        "prompt": "Summarise yesterday.",
    },
    "cron.jobs.update": {"updates": {"enabled": False}},
    "files.upload": {
        "path": FILE_UPLOAD_PATH,
        "data_url": "data:text/plain;base64,aGk=",
        "overwrite": True,
    },
    "files.mkdir": {"path": FILE_MKDIR_PATH},
    "files.delete": {"path": FILE_DELETE_PATH},
}
TINY_UPLOAD_BYTES = b"hello-upload"


def _json_bytes(payload: dict) -> bytes:
    return json.dumps(payload).encode("utf-8")


def _multipart_upload_stream() -> bytes:
    parts: list[bytes] = []

    def field(name: str, value: str) -> None:
        parts.append(
            f"--{MULTIPART_BOUNDARY}\r\n"
            f'Content-Disposition: form-data; name="{name}"\r\n\r\n'
            f"{value}\r\n".encode("utf-8")
        )

    field("path", FILE_STREAM_PATH)
    field("overwrite", "true")
    parts.append(
        f"--{MULTIPART_BOUNDARY}\r\n"
        'Content-Disposition: form-data; name="file"; filename="a.txt"\r\n'
        "Content-Type: text/plain\r\n\r\n".encode("utf-8")
        + TINY_UPLOAD_BYTES
        + b"\r\n"
    )
    parts.append(f"--{MULTIPART_BOUNDARY}--\r\n".encode("utf-8"))
    return b"".join(parts)


class _Gateway:
    """HTTP client sharing one cached session login across recorder invocations."""

    def __init__(
        self,
        base_url: str,
        timeout: float,
        cookie_cache: str | pathlib.Path | None = None,
    ) -> None:
        self.base_url = base_url.rstrip("/")
        self.timeout = timeout
        self.cookie_cache = cookie_cache
        self.cookies: dict[str, str] = {}

    def login(self, user: str, password: str, *, force: bool = False) -> None:
        self._user = user
        self._password = password
        try:
            if force:
                self.cookies = recorder_auth.login(
                    self.base_url, user, password, self.cookie_cache, timeout=self.timeout
                )
            else:
                self.cookies = recorder_auth.ensure_cookies(
                    self.base_url,
                    user,
                    password,
                    self.cookie_cache,
                    timeout=self.timeout,
                )
        except recorder_auth.AuthError as exc:
            raise SystemExit(f"record: login failed: {exc}") from exc

    def send(
        self,
        method: str,
        path_with_query: str,
        *,
        body: bytes | None = None,
        content_type: str | None = None,
        authed: bool = True,
        headers: dict[str, str] | None = None,
    ) -> tuple[int, bytes, str | None]:
        url = self.base_url + path_with_query
        for attempt in range(2):
            request = urllib.request.Request(url, data=body, method=method)
            if content_type:
                request.add_header("content-type", content_type)
            for name, value in (headers or {}).items():
                request.add_header(name, value)
            if authed and self.cookies:
                request.add_header("cookie", recorder_auth.cookie_header(self.cookies))
            try:
                with urllib.request.urlopen(request, timeout=self.timeout) as response:  # noqa: S310
                    return (
                        response.status,
                        response.read(),
                        response.headers.get("content-type"),
                    )
            except urllib.error.HTTPError as error:
                raw = error.read()
                if error.code == 401 and authed and attempt == 0 and self.cookies:
                    recorder_auth.invalidate_cookies(self.cookie_cache)
                    self.login(
                        self._user,
                        self._password,
                        force=True,
                    )
                    continue
                return error.code, raw, error.headers.get("content-type")
            except urllib.error.URLError as error:
                raise SystemExit(f"record: request failed: {error.reason}") from error
        return 500, b"", None

    def get_json(self, path: str, *, authed: bool = True) -> tuple[int, object]:
        status, raw, _ = self.send("GET", path, authed=authed)
        try:
            return status, json.loads(raw) if raw else None
        except json.JSONDecodeError:
            return status, raw.decode(errors="replace")


SEED_SESSION_TITLE = "Refactor the chat paging"
SEED_CRON_JOB = "daily-digest"
SEED_CRON_DELETE_JOB = "weekly-report"


def select_session(rows: list[dict], title: str = SEED_SESSION_TITLE) -> str:
    """Pick the fixed seeded session by its fixed title; fail loudly when absent.

    Row order is never trusted (the listing order can change with activity), and a
    duplicate title means the pod was not started clean.
    """
    matches = [
        row for row in rows if isinstance(row, dict) and row.get("title") == title and row.get("id")
    ]
    if not matches:
        raise SystemExit(f"sessions: fixed seeded session {title!r} is missing (run seed.py sessions)")
    if len(matches) > 1:
        raise SystemExit(
            f"sessions: fixed seeded session title {title!r} is ambiguous "
            f"({len(matches)} rows; start from a clean pod volume)"
        )
    return str(matches[0]["id"])


def select_cron_jobs(rows: list[object]) -> tuple[str, str]:
    """Return (read/update job id, delete job id) for the two fixed seeded jobs."""
    by_name = {
        row.get("name"): str(row.get("id"))
        for row in rows
        if isinstance(row, dict) and row.get("name") and row.get("id")
    }
    missing = [name for name in (SEED_CRON_JOB, SEED_CRON_DELETE_JOB) if name not in by_name]
    if missing:
        raise SystemExit(
            "cron: fixed seeded jobs missing: " + ", ".join(missing) + " (run seed.py cron)"
        )
    return by_name[SEED_CRON_JOB], by_name[SEED_CRON_DELETE_JOB]


class _ReplayState:
    """Seeded state aliases for fixture request paths.

    Fixtures carry synthetic ids (`session-abc`, `job_1`, `/x`). Before replay we read
    the seeded pod through the gateway itself and resolve each alias to a real object:
    sessions from `GET /api/sessions`, cron jobs from `GET /api/cron/jobs`, files from
    the `/opt/data/seed` directory created by `deploy/test/seed.py`. A temporary `/x`
    file is uploaded so `files.delete` has something to delete, and a throwaway cron
    job is created if no `weekly-report` seed job survives.
    """

    def __init__(self, gateway: _Gateway) -> None:
        self.gateway = gateway
        self.session_id = ""
        self.session_revision = 1
        self.session_generation = 1
        self.cron_job_id = ""
        self.cron_delete_job_id = ""
        self.file_read_path = SEED_NOTES_PATH
        self.file_download_path = SEED_DIAGRAM_PATH
        self.notes: list[str] = []

    def prepare(self) -> "_ReplayState":
        self._prepare_sessions()
        self._prepare_cron()
        self._prepare_files()
        return self

    def _prepare_sessions(self) -> None:
        status, body = self.gateway.get_json("/api/sessions?limit=100&offset=0&order=recent")
        rows = body.get("sessions", []) if status == 200 and isinstance(body, dict) else []
        if not rows:
            raise SystemExit("sessions: no seeded sessions (run seed.py sessions)")
        self.session_id = select_session(rows)
        snapshot_path = (
            f"/api/sessions/{urllib.parse.quote(self.session_id, safe='/')}"
            "/mutation-snapshot?profile=default"
        )
        snap_status, snap = self.gateway.get_json(snapshot_path)
        if snap_status == 200 and isinstance(snap, dict):
            self.session_revision = int(snap.get("runtime_revision") or 1)
            self.session_generation = int(snap.get("runtime_generation") or 1)
        self.notes.append(
            f"sessions: using {self.session_id} "
            f"(revision {self.session_revision}, generation {self.session_generation})"
        )

    def _prepare_cron(self) -> None:
        status, body = self.gateway.get_json("/api/cron/jobs")
        rows = body if status == 200 and isinstance(body, list) else []
        self.cron_job_id, self.cron_delete_job_id = select_cron_jobs(rows)
        self.notes.append(
            f"cron: using {self.cron_job_id} ({SEED_CRON_JOB}) for read/update; "
            f"delete target {self.cron_delete_job_id} ({SEED_CRON_DELETE_JOB})"
        )

    def _prepare_files(self) -> None:
        status, body = self.gateway.get_json("/api/files?path=/opt/data/seed")
        if status == 200 and isinstance(body, dict):
            files = {
                entry.get("name"): entry.get("path")
                for entry in body.get("entries", [])
                if isinstance(entry, dict) and not entry.get("is_directory") and entry.get("path")
            }
            if files.get("notes.md"):
                self.file_read_path = str(files["notes.md"])
            else:
                self.file_read_path = str(next(iter(files.values()), self.file_read_path))
            if files.get("diagram.png"):
                self.file_download_path = str(files["diagram.png"])
            else:
                self.file_download_path = str(next(iter(files.values()), self.file_download_path))
        self.notes.append(
            f"files: read={self.file_read_path}, download={self.file_download_path}"
        )
        # `files.delete` sorts before `files.upload`; give it a real seeded target to remove.
        # Everything lives under the locked managed root, so the upload is accepted (200).
        upload = {
            "path": FILE_DELETE_PATH,
            "data_url": "data:text/plain;base64,aGk=",
            "overwrite": True,
        }
        upload_status, _, _ = self.gateway.send(
            "POST", "/api/files/upload", body=_json_bytes(upload), content_type="application/json"
        )
        self.notes.append(
            f"files: pre-created {FILE_DELETE_PATH} for delete fixture (HTTP {upload_status})"
        )
        # Make `files.mkdir` idempotent across repeated recordings on the same volume.
        self.gateway.send(
            "DELETE",
            "/api/files",
            body=_json_bytes({"path": FILE_MKDIR_PATH, "recursive": True}),
            content_type="application/json",
        )
        self.notes.append(f"files: cleared {FILE_MKDIR_PATH} before mkdir fixture")


def _session_path(state: _ReplayState, suffix: str = "") -> str:
    session_id = state.session_id or "session-abc"
    return f"/api/sessions/{urllib.parse.quote(session_id, safe='/')}{suffix}"


def _build_replay_request(
    fixture: dict,
    state: _ReplayState,
    user: str,
    password: str,
) -> dict:
    fid = fixture["id"]
    request = {
        "method": fixture["method"],
        "path": fixture["request"].split(" ", 1)[1],
        "body": None,
        "content_type": None,
        "authed": True,
    }
    if not request["path"].startswith("/"):
        request["path"] = "/" + request["path"]

    if fid == "health":
        request.update(method="GET", path="/api/health", authed=False)
        return request
    if fid == "auth.password-login.ok":
        request.update(
            method="POST",
            path="/auth/password-login",
            body=_json_bytes({"provider": "basic", "username": user, "password": password}),
            content_type="application/json",
            authed=False,
        )
        return request
    if fid == "auth.password-login.invalid":
        request.update(
            method="POST",
            path="/auth/password-login",
            body=_json_bytes({"provider": "basic", "username": user, "password": password + "-wrong"}),
            content_type="application/json",
            authed=False,
        )
        return request
    if fid == "sessions.messages.unauthorized":
        request.update(
            method="GET",
            path=_session_path(state, "/messages?offset=0"),
            authed=False,
        )
        return request
    if fid == "sessions.get":
        request.update(method="GET", path=_session_path(state))
        return request
    if fid == "sessions.messages":
        request.update(method="GET", path=_session_path(state, "/messages?limit=50&offset=0"))
        return request
    if fid == "sessions.messages.tool-content":
        request.update(method="GET", path=_session_path(state, "/messages?limit=50&offset=0"))
        return request
    if fid == "sessions.messages.compacted":
        request.update(
            method="GET",
            path=_session_path(state, "/messages?limit=50&offset=0&include_compacted=true&order=latest"),
        )
        return request
    if fid == "sessions.mutation-snapshot":
        request.update(method="GET", path=_session_path(state, "/mutation-snapshot?profile=default"))
        return request
    if fid == "sessions.latest-descendant":
        request.update(method="GET", path=_session_path(state, "/latest-descendant"))
        return request
    if fid == "sessions.deleted-conflict":
        # A deliberately stale fence guarantees the 409 without deleting the seed session.
        request.update(
            method="DELETE",
            path=_session_path(
                state,
                f"?profile=default&request_id=req-9"
                f"&expected_revision={state.session_revision + 1}"
                f"&expected_generation={state.session_generation}",
            ),
        )
        return request
    if fid in ("cron.jobs.get", "cron.jobs.update", "cron.jobs.pause", "cron.jobs.resume", "cron.jobs.trigger"):
        job_id = state.cron_job_id or "job_1"
        suffix = {
            "cron.jobs.get": "",
            "cron.jobs.update": "",
            "cron.jobs.pause": "/pause",
            "cron.jobs.resume": "/resume",
            "cron.jobs.trigger": "/trigger",
        }[fid]
        request["path"] = f"/api/cron/jobs/{job_id}{suffix}"
        if fid == "cron.jobs.update":
            request.update(
                method="PUT",
                body=_json_bytes(FIXTURE_REQUEST_BODIES[fid]),
                content_type="application/json",
            )
        return request
    if fid == "cron.jobs.delete":
        job_id = state.cron_delete_job_id or "job_1"
        request.update(method="DELETE", path=f"/api/cron/jobs/{job_id}")
        return request
    if fid == "cron.jobs.create":
        request.update(
            method="POST",
            body=_json_bytes(FIXTURE_REQUEST_BODIES[fid]),
            content_type="application/json",
        )
        return request
    if fid == "files.read":
        request["path"] = "/api/files/read?" + urllib.parse.urlencode({"path": state.file_read_path})
        return request
    if fid == "files.download":
        request["path"] = "/api/files/download?" + urllib.parse.urlencode(
            {"path": state.file_download_path}
        )
        return request
    if fid == "files.list":
        # Whole-root listings on a live pod pick up runtime logs/sockets/databases;
        # record the fixed seeded directory instead so only seeded entries appear.
        request["path"] = "/api/files?" + urllib.parse.urlencode({"path": SEED_ROOT})
        return request
    if fid == "files.upload-stream":
        request.update(
            method="POST",
            body=_multipart_upload_stream(),
            content_type=f"multipart/form-data; boundary={MULTIPART_BOUNDARY}",
        )
        return request
    if fid in FIXTURE_REQUEST_BODIES:
        request.update(
            body=_json_bytes(FIXTURE_REQUEST_BODIES[fid]),
            content_type="application/json",
        )
        return request
    return request


def cmd_record(args: argparse.Namespace) -> int:
    entries = _load_http_fixtures()
    out = args.out.resolve() if args.out else None
    if not args.dry_run:
        if out is None:
            raise SystemExit("record: --out is required unless --dry-run")
        fixture_dir = HTTP_FIXTURE_DIR.resolve()
        if out == fixture_dir or fixture_dir in out.parents:
            raise SystemExit(
                "record: --out must not be the committed fixture directory "
                f"({HTTP_FIXTURE_DIR}); stage recordings elsewhere"
            )
        out.mkdir(parents=True, exist_ok=True)

    if args.dry_run:
        state = _ReplayState(_Gateway(args.base_url, args.timeout))
        state.session_id = "<seeded-session>"
        state.cron_job_id = "<seeded-cron-job>"
        state.cron_delete_job_id = "<seeded-cron-job-2>"
        print("record: dry run (no network, no files written)")
    else:
        cookie_cache = args.cookie_cache or (
            str(pathlib.Path(os.environ["STAGE"]) / ".auth-cookies.json")
            if os.environ.get("STAGE")
            else None
        )
        gateway = _Gateway(args.base_url, args.timeout, cookie_cache)
        health_status, health = gateway.get_json("/api/health", authed=False)
        if health_status != 200 or not isinstance(health, dict):
            raise SystemExit(f"record: GET /api/health -> {health_status}")
        recorded_from = {
            "version": health.get("version"),
            "commit": health.get("commit"),
            "imageDigest": args.image_digest,
        }
        gateway.login(args.user, args.password)
        state = _ReplayState(gateway).prepare()
        for note in state.notes:
            print(f"record: state {note}")

    results: list[tuple[str, bool, str]] = []
    for fixture in entries:
        fid = fixture["id"]
        spec = _build_replay_request(fixture, state, args.user, args.password)
        if args.dry_run:
            body_note = f" ({len(spec['body'])}B body)" if spec["body"] else ""
            auth_note = "" if spec["authed"] else " [anonymous]"
            print(f"record: plan {fid}: {spec['method']} {spec['path']}{body_note}{auth_note}")
            results.append((fid, True, "planned"))
            continue
        try:
            status, raw, content_type = gateway.send(
                spec["method"],
                spec["path"],
                body=spec["body"],
                content_type=spec["content_type"],
                authed=spec["authed"],
            )
        except Exception as exc:  # noqa: BLE001 — one broken route must not hide the rest
            results.append((fid, False, f"request failed: {type(exc).__name__}: {exc}"))
            continue
        body = fixture_normalize.decode_response(raw, content_type, status)
        envelope = fixture_normalize.build_envelope(
            fixture,
            status=status,
            body=body,
            recorded_from=recorded_from,
        )
        (out / f"{fid}.json").write_text(fixture_normalize.envelope_json(envelope))
        expected = fixture["status"]
        clean = status == expected
        reason = "ok" if clean else f"expected HTTP {expected}, got {status}"
        results.append((fid, clean, reason))

    clean_count = sum(1 for _, ok, _ in results if ok)
    failed = [(fid, reason) for fid, ok, reason in results if not ok]
    if not args.dry_run:
        print(f"record: staged {len(results)} envelopes in {out}")
    print(f"record: {clean_count}/{len(results)} clean, {len(failed)} failed")
    for fid, reason in failed:
        print(f"record: FAIL {fid}: {reason}")
    return 0 if not failed else 1


def main() -> int:
    ap = argparse.ArgumentParser()
    sub = ap.add_subparsers(dest="command")
    gen = sub.add_parser("gen")
    gen.add_argument("--site", type=pathlib.Path)
    audit = sub.add_parser("audit")
    audit.add_argument("--site", type=pathlib.Path)
    audit.add_argument("--strict", action="store_true")
    probe = sub.add_parser("http-probe")
    probe.add_argument("--base-url", default="http://127.0.0.1:9119")
    probe.add_argument("--timeout", type=float, default=5.0)
    probe.add_argument("--out", type=pathlib.Path)
    http_fixtures = sub.add_parser("http-fixtures")
    http_fixtures.add_argument("--check", action="store_true")
    ws_fixtures = sub.add_parser("ws-fixtures")
    ws_fixtures.add_argument("--check", action="store_true")
    route_manifest = sub.add_parser("route-manifest")
    route_manifest.add_argument("--check", action="store_true")
    record = sub.add_parser("record")
    record.add_argument("--base-url", required=True)
    record.add_argument("--user", default="seed")
    record.add_argument("--password", required=True)
    record.add_argument("--out", type=pathlib.Path)
    record.add_argument("--image-digest", default=None)
    record.add_argument("--timeout", type=float, default=15.0)
    record.add_argument(
        "--cookie-cache",
        default=None,
        help="shared auth cookie cache (default: $STAGE/.auth-cookies.json when STAGE is set)",
    )
    record.add_argument("--dry-run", action="store_true")

    args = ap.parse_args()
    if args.command in (None, "gen"):
        if not hasattr(args, "site"):
            args.site = None
        return cmd_gen(args)
    if args.command == "audit":
        return cmd_audit(args)
    if args.command == "http-probe":
        return cmd_http_probe(args)
    if args.command == "http-fixtures":
        return cmd_http_fixtures(args)
    if args.command == "ws-fixtures":
        return cmd_ws_fixtures(args)
    if args.command == "route-manifest":
        return cmd_route_manifest(args)
    if args.command == "record":
        return cmd_record(args)
    ap.print_help()
    return 2


if __name__ == "__main__":
    raise SystemExit(main())
