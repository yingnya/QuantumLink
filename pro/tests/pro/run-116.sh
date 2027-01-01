#!/usr/bin/env bash
set -euo pipefail
J=$(realpath "$1"); cd "$(dirname "$0")/../.."
W=$(mktemp -d);trap 'rm -rf "$W"' EXIT
S=android/app/src/main/java/com/quantstrato/quantumlink
javac -encoding UTF-8 -cp "$J" -d "$W" "$S"/{Schema,FormLibrary,AppState}.java tests/pro/Catalog116Smoke.java
java -cp "$W:$J" com.quantstrato.quantumlink.Catalog116Smoke
