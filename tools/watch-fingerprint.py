#!/usr/bin/env python3
"""Print the Quantum Link P2P fingerprint for an exported public app certificate."""
import argparse
import re
import subprocess
from base64 import b64encode
from pathlib import Path

parser = argparse.ArgumentParser(description=__doc__)
parser.add_argument("bundle_name")
parser.add_argument("certificate", type=Path, help="public application signing certificate (PEM/DER)")
args = parser.parse_args()
if not re.fullmatch(r"[A-Za-z][A-Za-z0-9_]*(\.[A-Za-z][A-Za-z0-9_]*)+", args.bundle_name):
    parser.error("invalid bundle name")

certificate = args.certificate.read_bytes()
fmt = "PEM" if b"-----BEGIN CERTIFICATE-----" in certificate else "DER"
try:
    pem = subprocess.run(
        ["openssl", "x509", "-inform", fmt, "-pubkey", "-noout"],
        input=certificate, check=True, capture_output=True,
    ).stdout
    public = subprocess.run(
        ["openssl", "ec", "-pubin", "-pubout", "-conv_form", "uncompressed", "-outform", "DER"],
        input=pem, check=True, capture_output=True,
    ).stdout
except (OSError, subprocess.CalledProcessError) as error:
    parser.error(f"could not read the EC public certificate with OpenSSL ({error})")

if len(public) < 68 or public[-68:-64] != b"\x03\x42\x00\x04":
    parser.error("the certificate must provide a 65-byte uncompressed EC public point")
print(f"{args.bundle_name}_{b64encode(public[-65:]).decode('ascii')}")
