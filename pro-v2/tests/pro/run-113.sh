#!/usr/bin/env bash
set -euo pipefail
if [[ $# != 2 && $# != 4 ]]; then echo "Usage: $0 org.json.jar zxing-core.jar [signed.hap unsigned.hap]" >&2; exit 2; fi
J=$(realpath "$1"); Z=$(realpath "$2"); shift 2
args=(); for p in "$@"; do args+=("$(realpath "$p")"); done
cd "$(dirname "$0")/../.."
WORK=$(mktemp -d)
trap 'rm -rf "$WORK"' EXIT
S=android/app/src/main/java/com/quantstrato/quantumlink
javac -encoding UTF-8 -cp "$J:$Z" -d "$WORK" "$S"/{DlcRecords,DlcLayout,DlcPackage,DlcDeclaration,FormLibrary,Schema,MemoQuery,QrParts,MessageParts,SessionCheck,Incoming,Transfer,AppState,FormPull,PeerIdentity,HapIdentity,GithubUpdate}.java tests/android-stubs/android/os/{Handler,Looper}.java tests/android-stubs/android/util/Base64.java tests/pro/Pro113Smoke.java
java -cp "$WORK:$J:$Z" com.quantstrato.quantumlink.Pro113Smoke "${args[@]}"
