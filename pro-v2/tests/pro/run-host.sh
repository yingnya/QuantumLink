#!/usr/bin/env bash
set -euo pipefail
if [[ $# != 2 ]]; then echo "Usage: $0 /path/org.json.jar /path/zxing-core-3.5.3.jar" >&2; exit 2; fi
J=$(realpath "$1"); Z=$(realpath "$2")
cd "$(dirname "$0")/../.."
WORK=$(mktemp -d)
trap 'rm -rf "$WORK"' EXIT
S=android/app/src/main/java/com/quantstrato/quantumlink
javac -encoding UTF-8 -cp "$J:$Z" -d "$WORK" "$S"/{DlcRecords,DlcLayout,DlcPackage,DlcDeclaration,FormLibrary,Schema,MemoQuery,QrParts,MessageParts,SessionCheck,Incoming,Transfer,AppState}.java tests/android-stubs/android/os/{Handler,Looper}.java tests/medical/MedicalCardSmoke.java tests/pro/{ElasticFormSmoke,AppStateSmoke,CardStateSmoke}.java
CP="$WORK:$J:$Z"
java -cp "$CP" com.quantstrato.quantumlink.MedicalCardSmoke tests/medical/medical-card-catalog.json "$WORK/synthetic-frames.json"
java -cp "$CP" com.quantstrato.quantumlink.ElasticFormSmoke
java -cp "$CP" com.quantstrato.quantumlink.AppStateSmoke

java -cp "$CP" com.quantstrato.quantumlink.CardStateSmoke tests/medical/medical-card-14-catalog.json
