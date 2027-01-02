#!/usr/bin/env python3
"""Pack DLC resources and sign the exact ZIP bytes with a supplied release key."""
import argparse
import hashlib
import base64
import json
from pathlib import Path
import subprocess
import zipfile
from inspect_qldlc import inspect

parser = argparse.ArgumentParser(description=__doc__)
parser.add_argument("source", type=Path)
parser.add_argument("output", type=Path)
parser.add_argument("--key", type=Path, required=True)
parser.add_argument("--bundled", action="store_true")
args = parser.parse_args()
manifest = json.loads((args.source / "manifest.json").read_text(encoding="utf-8"))
expected = f"{manifest['id']}-{manifest['version']}.qldlc"
if args.output.name != expected:
    parser.error(f"Expected output name {expected}")
with zipfile.ZipFile(args.output, "w") as archive:
    for path in sorted(args.source.rglob("*")):
        if path.is_symlink():
            parser.error("Symlink in source")
        if path.is_file():
            info = zipfile.ZipInfo(path.relative_to(args.source).as_posix())
            archive.writestr(info, path.read_bytes(), zipfile.ZIP_DEFLATED)
inspect(args.output)
signature = subprocess.check_output(["openssl", "dgst", "-sha256", "-sign", args.key, args.output])
entry = {k: manifest[k] for k in ("id", "name", "version", "minHost", "engine")}
entry.update(size=args.output.stat().st_size, sha256=hashlib.sha256(args.output.read_bytes()).hexdigest(),
             signature=base64.b64encode(signature).decode(), emoji=manifest.get("emoji", "▦"))
if not args.bundled:
    entry["tag"] = f"dlc-{manifest['id']}-v{manifest['version']}"
print(json.dumps({"format": 1, "packages": [entry]}, ensure_ascii=False, indent=2))
