#!/usr/bin/env python3
"""Prepare form payloads for the native Lite Wearable QR component."""
import hashlib
import json
import re
from pathlib import Path

root = Path(__file__).resolve().parents[1]
page = root / "watch/entry/src/main/js/default"

def split(text, limit):
    pieces, part, size = [], "", 0
    for char in text:
        width = len(char.encode("utf-8"))
        if size + width > limit:
            pieces.append(part)
            part, size = "", 0
        part += char
        size += width
    if part:
        pieces.append(part)
    return pieces

def utf16_length(value):
    return len(value.encode("utf-16-le")) // 2


def validate(schema, path):
    def text(value, limit):
        return isinstance(value, str) and bool(value.strip()) and utf16_length(value) <= limit

    if set(schema) != {"v", "app", "appName", "name", "direction", "type", "fields"}:
        raise SystemExit(f"Invalid descriptor fields: {path.name}")
    if type(schema["v"]) is not int or schema["v"] != 2:
        raise SystemExit(f"Expected version 2: {path.name}")
    if not text(schema["app"], 100) or not re.fullmatch(r"[A-Za-z][A-Za-z0-9_]*(\.[A-Za-z][A-Za-z0-9_]*)+", schema["app"]):
        raise SystemExit(f"Invalid bundle name: {path.name}")
    if not text(schema["appName"], 30) or not text(schema["name"], 30):
        raise SystemExit(f"Invalid display name: {path.name}")
    if not text(schema["type"], 40) or not re.fullmatch(r"[a-z][a-z0-9]*(\.[a-z][a-z0-9_]*)+", schema["type"]):
        raise SystemExit(f"Invalid message type: {path.name}")
    fields = schema["fields"]
    if not isinstance(fields, list) or not 1 <= len(fields) <= 8:
        raise SystemExit(f"Expected 1–8 fields: {path.name}")
    seen = set()
    for field in fields:
        if not isinstance(field, list) or len(field) not in (3, 4):
            raise SystemExit(f"Invalid field: {path.name}")
        key, label, kind = field[:3]
        if not text(key, 24) or not re.fullmatch(r"[a-z][a-z0-9_]*", key) or key in seen:
            raise SystemExit(f"Invalid or duplicate field key: {path.name}")
        seen.add(key)
        if not text(label, 24) or kind not in ("s", "i", "b"):
            raise SystemExit(f"Invalid field label or kind: {path.name}")
        if kind == "b":
            if len(field) != 3:
                raise SystemExit(f"Boolean field has no limit: {path.name}")
        elif len(field) != 4 or type(field[3]) is not int or not (
                1 <= field[3] <= 120 if kind == "s" else 0 <= field[3] <= 1000000):
            raise SystemExit(f"Invalid field limit: {path.name}")


protocols = []
paths = sorted((root / "protocols").glob("*.json"))
if not 1 <= len(paths) <= 5:
    raise SystemExit("Use 1–5 protocol descriptors")
app = json.loads((page.parents[1] / "config.json").read_text(encoding="utf-8"))["app"]["bundleName"]
types = set()
for path in paths:
    if not path.stem.isascii() or not path.stem.isalnum():
        raise SystemExit(f"Use an ASCII alphanumeric protocol filename: {path.name}")
    schema = json.loads(path.read_text(encoding="utf-8"))
    validate(schema, path)
    if schema.get("app") != app:
        raise SystemExit(f"Descriptor app must match {app}: {path.name}")
    if schema.get("direction") not in ("receive", "send"):
        raise SystemExit(f"Missing protocol direction: {path.name}")
    if not schema.get("appName"):
        raise SystemExit(f"Missing app name: {path.name}")
    key = (schema["type"], schema["direction"])
    if key in types:
        raise SystemExit(f"Duplicate message type: {key}")
    types.add(key)
    code = "QL1:" + json.dumps(schema, ensure_ascii=False, separators=(",", ":"))
    pieces = split(code, 125)
    if len(pieces) > 5:
        raise SystemExit(f"Descriptor needs more than five watch QR tiles: {path.name}")
    group = hashlib.sha256(code.encode("utf-8")).hexdigest()[:16]
    frames = [code] if len(pieces) == 1 else [
        f"QLP1:{group}:{index}:{len(pieces)}:{piece}"
        for index, piece in enumerate(pieces, 1)
    ]
    protocols.append({"frames": frames, "schema": schema})

(page / "common/Protocols.js").write_text(
    "/* Generated from protocols/*.json */\nexport default "
    + json.dumps(protocols, ensure_ascii=False, separators=(",", ":")) + ";\n",
    encoding="utf-8",
)
