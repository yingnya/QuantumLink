#!/usr/bin/env python3
"""Prepare APK assets for local DLC testing with a developer-provided key."""
import argparse
import json
from pathlib import Path
import subprocess
import sys
import tempfile

parser = argparse.ArgumentParser(description=__doc__)
parser.add_argument("--key", required=True, type=Path)
parser.add_argument("--output", required=True, type=Path)
parser.add_argument("--packages-output", type=Path,
                    help="Keep .qldlc files outside APK assets for on-device import tests")
parser.add_argument("source", nargs="+", type=Path)
args = parser.parse_args()
tool = Path(__file__).resolve().with_name("pack_qldlc.py")
with tempfile.TemporaryDirectory() as tmp:
    stage = Path(tmp)
    entries = []
    seen = set()
    for source in args.source:
        manifest = json.loads((source / "manifest.json").read_text(encoding="utf-8"))
        identifier, version = manifest["id"], manifest["version"]
        if not isinstance(identifier, str) or not isinstance(version, str) or not all(
                value and all(c in "abcdefghijklmnopqrstuvwxyz0123456789._" for c in value)
                and ".." not in value for value in (identifier, version)):
            parser.error("Invalid package ID or version")
        if (identifier, version) in seen:
            parser.error("Duplicate package ID and version")
        seen.add((identifier, version))
        package = stage / f"{identifier}-{version}.qldlc"
        raw = subprocess.check_output([sys.executable, "-B", tool, source, package, "--key", args.key, "--bundled"])
        entries.extend(json.loads(raw)["packages"])
    index = stage / "test-index.json"
    index.write_text(json.dumps({"format": 1, "packages": entries}, ensure_ascii=False) + "\n", encoding="utf-8")
    subprocess.run(["openssl", "dgst", "-sha256", "-sign", args.key,
                    "-out", stage / "test-index.json.sig", index], check=True)
    subprocess.run(["openssl", "pkey", "-in", args.key, "-pubout", "-outform", "DER",
                    "-out", stage / "test.pub"], check=True)
    args.output.mkdir(parents=True, exist_ok=True)
    packages_output = args.packages_output or args.output
    packages_output.mkdir(parents=True, exist_ok=True)
    for path in stage.iterdir():
        output = packages_output if path.suffix == ".qldlc" else args.output
        (output / path.name).write_bytes(path.read_bytes())
