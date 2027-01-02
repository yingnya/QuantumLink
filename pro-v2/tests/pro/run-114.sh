#!/usr/bin/env bash
set -euo pipefail
if [[ $# != 1 ]]; then echo "Usage: $0 org.json.jar" >&2; exit 2;fi
J=$(realpath "$1")
cd "$(dirname "$0")/../.."
WORK=$(mktemp -d)
trap 'rm -rf "$WORK"' EXIT
S=android/app/src/main/java/com/quantstrato/quantumlink
javac -encoding UTF-8 -cp "$J" -d "$WORK" "$S"/{DlcRecords,DlcLayout,DlcPackage,DlcDeclaration,Schema,MemoQuery,AppPresentation,AppState,QrParts,FormLibrary}.java tests/pro/AppPresentationSmoke.java
java -cp "$WORK:$J" com.quantstrato.quantumlink.AppPresentationSmoke
