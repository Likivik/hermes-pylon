#!/usr/bin/env python3
"""Generate typed Kotlin wire models and endpoint descriptors from vendored surfaces.

The generator is deterministic: same inputs -> same output. It reads:
  tools/contracts/vendor/openrpc.json
  tools/contracts/vendor/openapi.json
  tools/contracts/surface.http.json (for normalized operation shapes)
  tools/route_manifest.json and tools/ws_manifest.json (manual overrides)

It writes Kotlin sources under shared/src/commonMain/kotlin/.../generated/.
Run with --check to fail when checked-in generated files are stale.
"""

from __future__ import annotations

import argparse
import copy
import json
import pathlib
import re
import sys
from dataclasses import dataclass, field

ROOT = pathlib.Path(__file__).resolve().parent.parent.parent
CONTRACTS = ROOT / "tools" / "contracts"
VENDOR = CONTRACTS / "vendor"
OPENRPC = VENDOR / "openrpc.json"
OPENAPI = VENDOR / "openapi.json"
SURFACE_HTTP = CONTRACTS / "surface.http.json"
WS_SOURCE = ROOT / "shared/src/commonMain/kotlin/com/m57/hermescontrol/data/ws/rpc/generated"
HTTP_SOURCE = ROOT / "shared/src/commonMain/kotlin/com/m57/hermescontrol/data/remote/generated"
CAPTURE_DIR = ROOT / "shared/src/commonTest/fixtures/contract/http"
FIXTURE_DIR = ROOT / "shared/src/commonTest/fixtures/http"
WIRE_SCHEMA_OVERRIDES = CONTRACTS / "wire-schema-overrides.json"

WS_PACKAGE = "com.m57.hermescontrol.data.ws.rpc.generated"
HTTP_PACKAGE = "com.m57.hermescontrol.data.remote.generated"

# Live-gateway deltas for WS endpoints are generated from wsSchemas/wsMethods in
# tools/contracts/wire-schema-overrides.json, so the generated contracts cover the full surface.
MANUAL_WS_METHODS: set[str] = set()

# Existing hand-written HTTP routes. Generated routes cover the rest of the surface.
# Keep these as explicit overrides; the generated HTTP layer never shadows them.
MANUAL_HTTP_ROUTES = {
    "GET /api/cron/jobs",
    "POST /api/cron/jobs",
    "DELETE /api/cron/jobs/{job_id}",
    "GET /api/cron/jobs/{job_id}",
    "PUT /api/cron/jobs/{job_id}",
    "POST /api/cron/jobs/{job_id}/pause",
    "POST /api/cron/jobs/{job_id}/resume",
    "POST /api/cron/jobs/{job_id}/trigger",
    "DELETE /api/files",
    "GET /api/files",
    "GET /api/files/download",
    "POST /api/files/mkdir",
    "GET /api/files/read",
    "POST /api/files/upload",
    "POST /api/files/upload-stream",
    "GET /api/sessions",
    "GET /api/sessions/search",
    "GET /api/sessions/stats",
    "DELETE /api/sessions/{session_id}",
    "GET /api/sessions/{session_id}",
    "GET /api/sessions/{session_id}/latest-descendant",
    "GET /api/sessions/{session_id}/messages",
    "GET /api/sessions/{session_id}/mutation-snapshot",
}

KOTLIN_KEYWORDS = {
    "as", "break", "class", "continue", "do", "else", "false", "for", "fun", "if", "in",
    "interface", "is", "null", "object", "package", "return", "super", "this", "throw",
    "true", "try", "typealias", "typeof", "val", "var", "when", "while", "by", "catch",
    "constructor", "delegate", "dynamic", "field", "file", "finally", "get", "import",
    "init", "param", "property", "receiver", "set", "setparam", "where", "actual",
    "abstract", "annotation", "companion", "const", "crossinline", "data", "enum",
    "expect", "external", "final", "infix", "inline", "inner", "internal", "lateinit",
    "noinline", "open", "operator", "out", "override", "private", "protected", "public",
    "reified", "sealed", "suspend", "tailrec", "vararg",
}


def pascal(text: str) -> str:
    parts = re.split(r"[^A-Za-z0-9]+", text)
    out = "".join(p[:1].upper() + p[1:] for p in parts if p)
    if not out:
        out = "Value"
    if out[0].isdigit():
        out = "N" + out
    return out


def camel(text: str) -> str:
    parts = [p for p in re.split(r"[^A-Za-z0-9]+", text) if p]
    if not parts:
        return "value"
    out = parts[0][:1].lower() + parts[0][1:]
    for p in parts[1:]:
        out += p[:1].upper() + p[1:]
    if out[0].isdigit():
        out = "_" + out
    if out in KOTLIN_KEYWORDS:
        out = "_" + out
    return out


def kstring(value: str) -> str:
    # JSON-compatible escaping is accepted by Kotlin string literals.
    return json.dumps(value, ensure_ascii=False)


@dataclass
class ClassDef:
    name: str
    properties: list[tuple[str, str, str, str | None, str | None]] = field(default_factory=list)
    # (wire_name, property_name, type_expr, default_expr, comment)
    enum: list[tuple[str, str]] | None = None


class KotlinSchemaGenerator:
    """Translate a JSON-Schema components map into Kotlin @Serializable declarations."""

    def __init__(self, schemas: dict, package: str, *, preferred_names: set[str] | None = None):
        self.schemas = schemas
        self.package = package
        self.classes: list[ClassDef] = []
        self.used_names: set[str] = set(preferred_names or set())
        self.schema_type_expr: dict[str, str] = {}
        self.schema_nullable: dict[str, bool] = {}
        self._building: set[str] = set()
        self._pending_components = list(schemas.items())

    def _unique_name(self, hint: str) -> str:
        base = pascal(hint) or "Value"
        name = base
        i = 2
        while name in self.used_names:
            name = f"{base}{i}"
            i += 1
        self.used_names.add(name)
        return name

    def _ref_name(self, ref: str) -> str:
        if not ref.startswith("#/components/schemas/"):
            raise ValueError(f"unsupported $ref: {ref}")
        return ref.split("/")[-1]

    def _schema_type(self, schema: dict | bool | None, name_hint: str) -> tuple[str, bool]:
        """Return (Kotlin type, nullable)."""
        if schema is None or schema is True or schema == {}:
            return "JsonElement", False
        if schema is False:
            return "JsonElement", False
        if "$ref" in schema:
            ref = self._ref_name(schema["$ref"])
            self.ensure_component(ref)
            return self.schema_type_expr.get(ref, ref), self.schema_nullable.get(ref, False)
        if "anyOf" in schema or "oneOf" in schema:
            variants = schema.get("anyOf") or schema.get("oneOf") or []
            nullable = any(isinstance(v, dict) and v.get("type") == "null" for v in variants)
            non_null = [v for v in variants if not (isinstance(v, dict) and v.get("type") == "null")]
            if len(non_null) == 1:
                t, n = self._schema_type(non_null[0], name_hint)
                return t, n or nullable
            if non_null and all(isinstance(v, dict) and v.get("type") in {"integer", "number"} for v in non_null):
                return "Double", nullable
            # Genuine unions have no faithful single Kotlin type in this layer.
            return "JsonElement", nullable
        if "const" in schema:
            value = schema["const"]
            if isinstance(value, bool):
                return "Boolean", False
            if isinstance(value, int):
                return "Long", False
            if isinstance(value, float):
                return "Double", False
            return "String", False
        if "enum" in schema and "type" not in schema:
            return "String", False
        kind = schema.get("type")
        if isinstance(kind, dict):
            # A handful of vendor schemas have a malformed inline type object.
            if "const" in kind:
                value = kind["const"]
                if isinstance(value, bool):
                    return "Boolean", False
                if isinstance(value, int):
                    return "Long", False
                return "String", False
            return "JsonElement", False
        if kind == "json":
            return "JsonElement", False
        if kind == "string":
            return "String", False
        if kind == "integer":
            return "Long", False
        if kind == "number":
            return "Double", False
        if kind == "boolean":
            return "Boolean", False
        if kind == "array":
            item, _ = self._schema_type(schema.get("items"), f"{name_hint}Item")
            return f"List<{item}>", False
        if kind == "object" or "properties" in schema:
            props = schema.get("properties")
            if props:
                cls_name = self._unique_name(name_hint)
                self._emit_object_class(cls_name, schema)
                return cls_name, False
            ap = schema.get("additionalProperties")
            if isinstance(ap, dict):
                val_type, _ = self._schema_type(ap, f"{name_hint}Value")
                return f"Map<String, {val_type}>", False
            return "JsonElement", False
        return "JsonElement", False

    def _default_expr(self, schema: dict | bool | None, type_expr: str, nullable: bool) -> str | None:
        if not isinstance(schema, dict):
            return "null" if nullable else None
        if "anyOf" in schema or "oneOf" in schema:
            variants = schema.get("anyOf") or schema.get("oneOf") or []
            non_null = [v for v in variants if not (isinstance(v, dict) and v.get("type") == "null")]
            if len(non_null) == 1 and "default" not in schema:
                return self._default_expr(non_null[0], type_expr, nullable)
            if isinstance(schema.get("default"), type(None)):
                return "null"
        if nullable:
            return "null"
        if "default" not in schema:
            return None
        value = schema.get("default")
        if value is None:
            return "null" if nullable else None
        if type_expr == "String":
            return kstring(str(value))
        if type_expr == "Boolean":
            return "true" if value else "false"
        if type_expr in {"Int", "Long"}:
            if isinstance(value, bool):
                return None
            try:
                return str(int(value))
            except (TypeError, ValueError):
                return None
        if type_expr == "Double":
            if isinstance(value, bool):
                return None
            try:
                return repr(float(value))
            except (TypeError, ValueError):
                return None
        if type_expr.startswith("List<"):
            if isinstance(value, list) and not value:
                return "emptyList()"
        if type_expr.startswith("Map<"):
            if isinstance(value, dict) and not value:
                return "emptyMap()"
        if type_expr == "JsonElement":
            return "JsonNull"
        return None

    def _emit_object_class(self, cls_name: str, schema: dict) -> None:
        if cls_name in {c.name for c in self.classes}:
            return
        cls = ClassDef(name=cls_name)
        # Register early so recursive refs resolve to this name.
        self.classes.append(cls)
        required = set(schema.get("required") or [])
        props = schema.get("properties") or {}
        for wire_name, prop_schema in props.items():
            prop_name = camel(wire_name)
            if prop_name in {p[1] for p in cls.properties}:
                prop_name = prop_name + "2"
                i = 3
                while prop_name in {p[1] for p in cls.properties}:
                    prop_name = camel(wire_name) + str(i)
                    i += 1
            type_expr, nullable = self._schema_type(prop_schema, f"{cls_name}{pascal(wire_name)}")
            if nullable and not type_expr.endswith("?"):
                type_expr += "?"
            is_required = wire_name in required
            if not is_required and not nullable:
                # Optional non-null fields need a default to tolerate absence.
                default = self._default_expr(prop_schema, type_expr, False)
                if default is None:
                    nullable = True
                    type_expr += "?"
                    default = "null"
            else:
                default = None if is_required and not nullable else self._default_expr(prop_schema, type_expr, nullable)
                if not is_required and default is None:
                    nullable = True
                    type_expr += "?"
                    default = "null"
            cls.properties.append((wire_name, prop_name, type_expr, default, None))

    def ensure_component(self, name: str) -> None:
        if name in self.schema_type_expr or name in self._building:
            return
        if name not in self.schemas:
            self.schema_type_expr[name] = "JsonElement"
            return
        self._building.add(name)
        schema = self.schemas[name]
        if not isinstance(schema, dict):
            self.schema_type_expr[name] = "JsonElement"
            self._building.discard(name)
            return
        if "enum" in schema and schema.get("type") in (None, "string"):
            values = schema["enum"]
            if all(isinstance(v, str) for v in values):
                enum_name = self._unique_name(name)
                entries = []
                for v in values:
                    e = camel(v)
                    if e in KOTLIN_KEYWORDS or e in {"name", "ordinal", "values", "valueOf", "entries"}:
                        e = "_" + e
                    entries.append((v, e))
                self.classes.append(ClassDef(name=enum_name, enum=entries))
                self.schema_type_expr[name] = enum_name
                self.schema_nullable[name] = False
                self._building.discard(name)
                return
        if "$ref" in schema:
            t, n = self._schema_type(schema, name)
            self.schema_type_expr[name] = t
            self.schema_nullable[name] = n
            self._building.discard(name)
            return
        if "anyOf" in schema or "oneOf" in schema:
            t, n = self._schema_type(schema, name)
            self.schema_type_expr[name] = t
            self.schema_nullable[name] = n
            self._building.discard(name)
            return
        if schema.get("properties"):
            cls_name = self._unique_name(name)
            self._emit_object_class(cls_name, schema)
            self.schema_type_expr[name] = cls_name
            self.schema_nullable[name] = False
            self._building.discard(name)
            return
        t, n = self._schema_type(schema, name)
        self.schema_type_expr[name] = t
        self.schema_nullable[name] = n
        self._building.discard(name)

    def generate(self) -> tuple[list[ClassDef], dict[str, str]]:
        for name in self.schemas:
            self.ensure_component(name)
        # Ensure nested classes created while resolving component properties are appended and
        # recursively populated. Classes are emitted in creation order.
        return self.classes, self.schema_type_expr

    def render(self, title: str) -> str:
        self.generate()
        out = [f"// GENERATED by tools/contracts/generate_wire_contracts.py. DO NOT EDIT.",
               f"// Source: {title}", f"package {self.package}", "",
               "import kotlinx.serialization.SerialName", "import kotlinx.serialization.Serializable",
               "import kotlinx.serialization.json.JsonElement", "import kotlinx.serialization.json.JsonNull", ""]
        for cls in self.classes:
            if cls.enum is not None:
                out.append("@Serializable")
                out.append(f"enum class {cls.name} {{")
                for wire, ident in cls.enum:
                    out.append(f"    @SerialName({kstring(wire)}) {ident},")
                out.append("}")
                out.append("")
                continue
            out.append("@Serializable")
            out.append(f"data class {cls.name}(")
            for wire, prop, type_expr, default, _ in cls.properties:
                if default is None:
                    out.append(f"    @SerialName({kstring(wire)}) val {prop}: {type_expr},")
                else:
                    out.append(f"    @SerialName({kstring(wire)}) val {prop}: {type_expr} = {default},")
            out.append(")")
            out.append("")
        return "\n".join(out).rstrip() + "\n"


def _endpoint_property(method: str) -> str:
    return camel(method)


def serializer_expr(type_expr: str) -> str:
    t = type_expr.strip()
    if t.startswith("List<") and t.endswith(">"):
        return f"ListSerializer({serializer_expr(t[5:-1])})"
    if t.startswith("Map<") and t.endswith(">"):
        inner = t[4:-1]
        # Split top-level comma.
        depth = 0
        split = -1
        for i, ch in enumerate(inner):
            if ch == "<":
                depth += 1
            elif ch == ">":
                depth -= 1
            elif ch == "," and depth == 0:
                split = i
                break
        if split >= 0:
            return f"MapSerializer({serializer_expr(inner[:split])}, {serializer_expr(inner[split + 1:])})"
    if t.endswith("?"):
        return f"{serializer_expr(t[:-1])}.nullable"
    return f"{t}.serializer()"


def _merge_schema(a: dict, b: dict) -> dict:
    if a == b:
        return a
    if a.get("type") == "json":
        return a
    if b.get("type") == "json":
        return b
    if b.get("x-replace"):
        return {k: v for k, v in b.items() if k != "x-replace"}
    if not a:
        return b
    if not b:
        return a
    if a.get("type") == "object" and b.get("type") == "object":
        props = dict(a.get("properties") or {})
        for k, v in (b.get("properties") or {}).items():
            props[k] = _merge_schema(props[k], v) if k in props else v
        out = {"type": "object", "properties": props}
        required = set(a.get("required") or []) | set(b.get("required") or [])
        required -= set(b.get("x-optional") or [])
        if required:
            out["required"] = sorted(required)
        return out
    if a.get("type") == "array" and b.get("type") == "array":
        items = _merge_schema(a.get("items") or {}, b.get("items") or {})
        return {"type": "array", "items": items}
    ta, tb = a.get("type"), b.get("type")
    if ta == tb and ta in {"string", "integer", "number", "boolean"}:
        return {"type": ta}
    if ta == "integer" and tb == "number" or ta == "number" and tb == "integer":
        return {"type": "number"}
    variants: list[dict] = []
    for part in (a, b):
        for v in part.get("anyOf") or [part]:
            if v not in variants:
                variants.append(v)
    if len(variants) == 1:
        return variants[0]
    return {"anyOf": variants}


def infer_schema(value: object) -> dict:
    if value is None:
        return {"type": "null"}
    if isinstance(value, bool):
        return {"type": "boolean"}
    if isinstance(value, int):
        return {"type": "integer"}
    if isinstance(value, float):
        return {"type": "number"}
    if isinstance(value, str):
        return {"type": "string"}
    if isinstance(value, list):
        if not value:
            return {"type": "array", "items": {}}
        item: dict = {}
        for element in value:
            item = _merge_schema(item, infer_schema(element)) if item else infer_schema(element)
        return {"type": "array", "items": item}
    if isinstance(value, dict):
        keys = list(value)
        weird = any(not re.match(r"^[a-zA-Z_][a-zA-Z0-9_]*$", str(k)) for k in keys)
        if keys and (weird or len(keys) > 80):
            merged: dict = {}
            for v in value.values():
                part = infer_schema(v)
                merged = _merge_schema(merged, part) if merged else part
            # Dynamic maps remain a map; keep values typed only when a single shape emerges.
            if merged.get("anyOf"):
                merged = {}
            return {"type": "object", "additionalProperties": merged}
        props = {}
        for k, v in value.items():
            props[str(k)] = infer_schema(v)
        return {"type": "object", "properties": props}
    return {}


def capture_schemas() -> dict[str, dict]:
    result: dict[str, dict] = {}
    if CAPTURE_DIR.exists():
        for path in sorted(CAPTURE_DIR.glob("*.json")):
            payload = json.loads(path.read_text(encoding="utf-8"))
            route_id = payload.get("routeId")
            if isinstance(route_id, str):
                result[route_id] = infer_schema(payload.get("body"))
    if FIXTURE_DIR.exists():
        surface = json.loads(SURFACE_HTTP.read_text(encoding="utf-8"))
        by_key = {f"{op['verb']} {op['path']}": op["routeId"] for op in surface["operations"]}
        for path in sorted(FIXTURE_DIR.glob("*.json")):
            payload = json.loads(path.read_text(encoding="utf-8"))
            if payload.get("status", 0) not in range(200, 300):
                continue
            route_key = f"{payload.get('method')} {payload.get('path_template')}"
            route_id = by_key.get(route_key)
            if route_id and route_id not in result:
                result[route_id] = infer_schema(payload.get("body"))
    if WIRE_SCHEMA_OVERRIDES.exists():
        overrides = json.loads(WIRE_SCHEMA_OVERRIDES.read_text(encoding="utf-8"))
        for route_id, entry in (overrides.get("responses") or {}).items():
            schema = entry.get("schema") if isinstance(entry, dict) else None
            if isinstance(schema, dict) and route_id in result:
                result[route_id] = _merge_schema(result[route_id], schema)
    return result


def generate_ws(openrpc: dict) -> dict[pathlib.Path, str]:
    schemas = copy.deepcopy(openrpc["components"]["schemas"])
    methods = copy.deepcopy(sorted(openrpc["methods"], key=lambda m: m["name"]))
    if WIRE_SCHEMA_OVERRIDES.exists():
        overrides = json.loads(WIRE_SCHEMA_OVERRIDES.read_text(encoding="utf-8"))
        for schema_name, entry in (overrides.get("wsSchemas") or {}).items():
            extra = entry.get("schema") if isinstance(entry, dict) else None
            if isinstance(extra, dict):
                schemas[schema_name] = _merge_schema(schemas.get(schema_name) or {}, extra)
        method_overrides = overrides.get("wsMethods") or {}
        for method in methods:
            extra = method_overrides.get(method["name"])
            if not isinstance(extra, dict):
                continue
            if "params" in extra:
                method["params"][0]["schema"] = extra["params"]
            if "result" in extra:
                method["result"]["schema"] = extra["result"]
    gen = KotlinSchemaGenerator(schemas, WS_PACKAGE)
    models_text = gen.render("tools/contracts/vendor/openrpc.json")

    contract_lines = [
        "// GENERATED by tools/contracts/generate_wire_contracts.py. DO NOT EDIT.",
        f"package {WS_PACKAGE}",
        "",
        "import com.m57.hermescontrol.data.ws.rpc.RpcEndpoint",
        "import kotlinx.serialization.builtins.*",
        "import kotlinx.serialization.json.JsonElement",
        "",
        "internal object GeneratedWsContracts {",
    ]
    props: list[str] = []
    for method in methods:
        name = method["name"]
        if name in MANUAL_WS_METHODS:
            continue
        p_schema = method["params"][0]["schema"]
        r_schema = method["result"]["schema"]
        p_ref = gen._ref_name(p_schema["$ref"]) if "$ref" in p_schema else None
        r_ref = gen._ref_name(r_schema["$ref"]) if "$ref" in r_schema else None
        if p_ref is None or r_ref is None:
            continue
        p_type = gen.schema_type_expr.get(p_ref)
        r_type = gen.schema_type_expr.get(r_ref)
        if not p_type or not r_type:
            continue
        p_null = gen.schema_nullable.get(p_ref, False)
        r_null = gen.schema_nullable.get(r_ref, False)
        prop = _endpoint_property(name)
        props.append(prop)
        contract_lines.extend(
            [
                f"    val {prop} =",
                "        RpcEndpoint(",
                f"            method = {kstring(name)},",
                f"            paramsSerializer = {serializer_expr(p_type)},",
                f"            resultSerializer = {serializer_expr(r_type)},",
                "        )",
                "",
            ]
        )
    contract_lines.append("    val all: List<RpcEndpoint<*, *>> = listOf(")
    for prop in props:
        contract_lines.append(f"        {prop},")
    contract_lines.extend(["    )", "}", ""])

    # Add serializers for aliases? Typealiases are resolved inline, so contracts already refer
    # to the resolved type (e.g. JsonElement). No extra code is needed.
    return {
        WS_SOURCE / "GeneratedWsModels.kt": models_text,
        WS_SOURCE / "GeneratedWsContracts.kt": "\n".join(contract_lines),
    }


def generate_http(openapi: dict, surface: dict) -> dict[pathlib.Path, str]:
    # HTTP wire DTOs: OpenAPI component schemas + inline schemas discovered from operations.
    schemas = dict(openapi.get("components", {}).get("schemas", {}))
    # Add inline request/response schemas under stable synthetic names before generating.
    synthetic: dict[str, dict] = {}
    operations = surface["operations"]
    op_names: dict[str, str] = {}
    used_op_names: set[str] = set()
    for op in sorted(operations, key=lambda o: (o["path"], o["verb"])):
        base = pascal(op.get("operationId") or f"{op['verb']}_{op['path']}")
        name = base
        i = 2
        while name in used_op_names:
            name = f"{base}{i}"
            i += 1
        used_op_names.add(name)
        op_names[op["routeId"]] = name

    def inline_name(op: dict, suffix: str) -> str:
        return op_names[op["routeId"]] + suffix

    captures = capture_schemas()
    for op in operations:
        rb = op.get("requestBody") or {}
        content = (rb.get("content") or {}).get("application/json") or {}
        rschema = content.get("schema")
        if isinstance(rschema, dict) and rschema and "$ref" not in rschema:
            synthetic[inline_name(op, "Body")] = rschema
        resp = op.get("responses", {}).get("200") or op.get("responses", {}).get("201") or {}
        rcontent = (resp.get("content") or {}).get("application/json") or {}
        rsch = rcontent.get("schema")
        if isinstance(rsch, dict) and rsch and "$ref" not in rsch:
            synthetic[inline_name(op, "Response")] = rsch
        elif isinstance(rsch, dict) and not rsch and op["routeId"] in captures:
            synthetic[inline_name(op, "Response")] = captures[op["routeId"]]
    all_schemas = {**schemas, **synthetic}
    if WIRE_SCHEMA_OVERRIDES.exists():
        overrides = json.loads(WIRE_SCHEMA_OVERRIDES.read_text(encoding="utf-8"))
        for schema_name, entry in (overrides.get("schemas") or {}).items():
            extra = entry.get("schema") if isinstance(entry, dict) else None
            if isinstance(extra, dict) and schema_name in all_schemas:
                all_schemas[schema_name] = _merge_schema(all_schemas[schema_name], extra)
    gen = KotlinSchemaGenerator(all_schemas, HTTP_PACKAGE)
    models_text = gen.render("tools/contracts/vendor/openapi.json")
    used_model_names = set(gen.used_names)

    # Build request descriptors for every non-manual operation.
    route_lines = [
        "// GENERATED by tools/contracts/generate_wire_contracts.py. DO NOT EDIT.",
        f"package {HTTP_PACKAGE}",
        "",
        "import com.m57.hermescontrol.data.remote.HttpRoute",
        "import com.m57.hermescontrol.data.remote.HttpVerb",
        "import com.m57.hermescontrol.data.remote.HttpBody",
        "import com.m57.hermescontrol.data.remote.queryPath",
        "import kotlinx.serialization.builtins.*",
        "import kotlinx.serialization.json.JsonElement",
        "",
        "internal object GeneratedHttpRouteDescriptors {",
    ]
    route_entries: list[tuple[str, str]] = []
    untyped_route_ids: list[str] = []
    request_classes: list[ClassDef] = []
    used_route_props: set[str] = set()
    for op in sorted(operations, key=lambda o: (o["path"], o["verb"])):
        route_id = op["routeId"]
        if route_id in MANUAL_HTTP_ROUTES:
            continue
        op_name = op_names[route_id]
        prop_base = camel(op.get("operationId") or f"{op['verb']}_{op['path']}")
        prop = prop_base
        i = 2
        while prop in used_route_props:
            prop = f"{prop_base}{i}"
            i += 1
        used_route_props.add(prop)
        # Request fields from path/query params + JSON body.
        fields: list[tuple[str, str, str, str | None, str | None]] = []
        path_params = []
        query_params = []
        for param in op.get("parameters") or []:
            if not isinstance(param, dict):
                continue
            pname = param.get("name")
            if not isinstance(pname, str):
                continue
            ptype, pnull = gen._schema_type(param.get("schema"), f"{op_name}{pascal(pname)}")
            if pnull and not ptype.endswith("?"):
                ptype += "?"
            p_ident = camel(pname)
            if p_ident in {f[1] for f in fields}:
                p_ident += "2"
            if param.get("in") == "path":
                path_params.append((pname, p_ident))
                fields.append((pname, p_ident, ptype, None, None))
            elif param.get("in") == "query":
                query_params.append((pname, p_ident, ptype, pnull))
                default = gen._default_expr(param.get("schema"), ptype.rstrip("?"), pnull)
                if default is None:
                    pnull = True
                    if not ptype.endswith("?"):
                        ptype += "?"
                    default = "null"
                fields.append((pname, p_ident, ptype, default, None))
        rb = op.get("requestBody") or {}
        content = (rb.get("content") or {}).get("application/json") or {}
        bsch = content.get("schema")
        body_type = None
        if isinstance(bsch, dict) and bsch:
            if "$ref" in bsch:
                body_type = gen._ref_name(bsch["$ref"])
                body_type = gen.schema_type_expr.get(body_type, body_type)
            else:
                body_type = inline_name(op, "Body")
                body_type = gen.schema_type_expr.get(body_type, body_type)
            fields.append(("body", "body", body_type, None, None))
        req_name = op_name + "Request"
        while req_name in used_model_names:
            req_name += "2"
        used_model_names.add(req_name)
        request_classes.append(ClassDef(name=req_name, properties=fields))
        # Build path expression.
        path_expr = kstring(op["path"].lstrip("/"))
        if path_params:
            # Literal interpolation is fine for the gateway's path params.
            pieces = op["path"].lstrip("/").split("/")
            expr_parts = []
            for piece in pieces:
                m = re.fullmatch(r"\{([^}]+)\}", piece)
                if m:
                    wire = m.group(1)
                    ident = next((i for w, i in path_params if w == wire), camel(wire))
                    expr_parts.append(f'"${{request.{ident}}}"')
                else:
                    expr_parts.append(kstring(piece))
            path_expr = ' + "/" + '.join(expr_parts)
        # Query expression.
        if query_params:
            q_items = []
            for wire, ident, ptype, pnull in query_params:
                expr = f"request.{ident}?.toString()" if pnull else f"request.{ident}.toString()"
                q_items.append(f'{kstring(wire)} to {expr}')
            path_expr = f"queryPath({path_expr}, " + ", ".join(q_items) + ")"
        # Result typing: OpenAPI response schema when present, else explicit JsonElement.
        resp = op.get("responses", {}).get("200") or op.get("responses", {}).get("201") or {}
        rcontent = (resp.get("content") or {}).get("application/json") or {}
        rsch = rcontent.get("schema")
        result_type = "JsonElement"
        result_serializer = "JsonElement.serializer()"
        if isinstance(rsch, dict) and rsch:
            if "$ref" in rsch:
                rref = gen._ref_name(rsch["$ref"])
                result_type = gen.schema_type_expr.get(rref, rref)
            else:
                rname = inline_name(op, "Response")
                result_type = gen.schema_type_expr.get(rname, "JsonElement")
        elif isinstance(rsch, dict) and not rsch and route_id in captures:
            rname = inline_name(op, "Response")
            result_type = gen.schema_type_expr.get(rname, "JsonElement")
        if result_type != "JsonElement":
            result_serializer = serializer_expr(result_type)
        else:
            untyped_route_ids.append(route_id)
        body_builder = ""
        if body_type:
            body_builder = f"            bodyBuilder = {{ request -> HttpBody.Json({serializer_expr(body_type)}, request.body) }},\n"
        route_lines.extend(
            [
                f"    val {prop} =",
                f"        HttpRoute<{req_name}, {result_type}>(",
                f"            verb = HttpVerb.{op['verb']},",
                f"            pathTemplate = {kstring(op['path'])},",
                f"            pathBuilder = {{ request -> {path_expr} }},",
                f"            resultSerializer = {result_serializer},",
                body_builder.rstrip("\n") if body_builder else "",
                "        )" if not body_builder else "        )",
                "",
            ]
        )
        route_entries.append((prop, route_id))
    # Render request classes before descriptor object.
    route_lines.append("}")
    req_text = []
    for cls in request_classes:
        if not cls.properties:
            req_text.append(f"class {cls.name}")
            req_text.append("")
            continue
        req_text.append("@Serializable")
        req_text.append(f"data class {cls.name}(")
        for wire, prop_name, type_expr, default, _ in cls.properties:
            if default is None:
                req_text.append(f"    @SerialName({kstring(wire)}) val {prop_name}: {type_expr},")
            else:
                req_text.append(f"    @SerialName({kstring(wire)}) val {prop_name}: {type_expr} = {default},")
        req_text.append(")")
        req_text.append("")
    # Import generated model file classes: request classes are in same file/package.
    route_text = "\n".join(route_lines).rstrip() + "\n"
    # Merge request classes into models file for same package; place them in Models.kt.
    models_text = models_text + "\n" + "\n".join(req_text).rstrip() + "\n"
    # Add explicit untyped list and the `all` list for generated routes.
    untyped_text = "    val untypedResultRoutes: Set<String> =\n        setOf(\n" + "".join(
        f"            {kstring(route_id)},\n" for route_id in untyped_route_ids
    ) + "        )\n\n"
    route_text = route_text.replace(
        "\n}\n",
        "\n" + untyped_text
        + "    val all: List<HttpRoute<*, *>> = listOf(\n"
        + "".join(f"        {prop},\n" for prop, _ in route_entries)
        + "    )\n}\n",
    )
    return {
        HTTP_SOURCE / "GeneratedHttpModels.kt": models_text,
        HTTP_SOURCE / "GeneratedHttpRoutes.kt": route_text,
    }


def render_file(path: pathlib.Path) -> str | None:
    if path.exists():
        return path.read_text(encoding="utf-8")
    return None


def build_outputs() -> dict[pathlib.Path, str]:
    openrpc = json.loads(OPENRPC.read_text(encoding="utf-8"))
    openapi = json.loads(OPENAPI.read_text(encoding="utf-8"))
    surface = json.loads(SURFACE_HTTP.read_text(encoding="utf-8"))
    outputs: dict[pathlib.Path, str] = {}
    outputs.update(generate_ws(openrpc))
    outputs.update(generate_http(openapi, surface))
    return outputs


def main() -> int:
    ap = argparse.ArgumentParser(description=__doc__.splitlines()[0])
    ap.add_argument("--check", action="store_true")
    args = ap.parse_args()
    outputs = build_outputs()
    stale = []
    for path, text in outputs.items():
        current = render_file(path)
        if args.check:
            if current != text:
                stale.append(path)
        else:
            path.parent.mkdir(parents=True, exist_ok=True)
            path.write_text(text, encoding="utf-8")
            print(f"wrote {path.relative_to(ROOT)} ({len(text.splitlines())} lines)")
    if stale:
        for path in stale:
            print(f"stale: {path.relative_to(ROOT)}", file=sys.stderr)
        return 1
    if args.check:
        print("wire contracts: up to date")
    return 0


if __name__ == "__main__":
    raise SystemExit(main())
