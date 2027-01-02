#!/usr/bin/env bash
set -euo pipefail
json=$(realpath "$1")
cd "$(dirname "$0")/../.."
tmp=$(mktemp -d)
trap 'find "$tmp" -depth -mindepth 1 -delete; rmdir "$tmp"' EXIT
src=android/app/src/main/java/com/quantstrato/quantumlink
javac -encoding UTF-8 -cp "$json" -d "$tmp" "$src"/{AppState,DlcRecords,DlcLayout,DlcPackage,DlcCatalog,DlcDeclaration,DlcStore,DlcFeed,DlcSync,DlcPull,GithubUpdate,BrowserLinks,AutoConnectPolicy,DlcTargetPolicy,Schema,MemoQuery,FormLibrary,QrParts,MessageParts,Incoming}.java \
  tests/android-stubs/android/util/{Base64,AtomicFile}.java tests/android-stubs/android/os/{Handler,Looper}.java tests/dlc/{PackageSmoke,IntegrationSmoke,SyncSmoke,RecordsSmoke,ProfileSmoke,LayoutSmoke,VersionSmoke,AutoConnectSmoke,OfficialDlcSmoke,BrowserLinkSmoke}.java
java -cp "$tmp:$json" com.quantstrato.quantumlink.PackageSmoke
java -cp "$tmp:$json" com.quantstrato.quantumlink.IntegrationSmoke "$tmp/store"


java -cp "$tmp:$json" com.quantstrato.quantumlink.SyncSmoke

java -cp "$tmp:$json" com.quantstrato.quantumlink.RecordsSmoke
node tests/dlc/memo-watch.cjs

java -cp "$tmp:$json" com.quantstrato.quantumlink.ProfileSmoke
java -cp "$tmp:$json" com.quantstrato.quantumlink.LayoutSmoke
python3 tests/dlc/navigation_smoke.py

python3 tests/dlc/transfer_ui_smoke.py

python3 tests/dlc/empty_state_smoke.py

java -cp "$tmp:$json" com.quantstrato.quantumlink.VersionSmoke

java -cp "$tmp:$json" com.quantstrato.quantumlink.AutoConnectSmoke

python3 tests/dlc/autoconnect_ui_smoke.py

java -cp "$tmp:$json" com.quantstrato.quantumlink.OfficialDlcSmoke "$tmp/official-store"

java -cp "$tmp:$json" com.quantstrato.quantumlink.BrowserLinkSmoke
python3 tests/dlc/browser_entry_smoke.py "$json"
