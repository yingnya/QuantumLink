#!/usr/bin/env bash
set -euo pipefail

if [[ $# -ne 1 ]]; then
    printf 'Usage: %s /path/to/org.json.jar\n' "$0" >&2
    exit 2
fi
json_jar=$(realpath "$1")
cd -- "$(dirname -- "$0")/.."
work=$(mktemp -d)
trap 'rm -rf "$work"' EXIT
export QL_TEST_DIR="$work"

node <<'JS'
const fs = require('node:fs');
const vm = require('node:vm');
const catalog = fs.readFileSync('watch/entry/src/main/js/default/common/Protocols.js', 'utf8');
for (const protocol of vm.runInNewContext(catalog.replace('export default', 'result ='), {})) {
    const index = protocol.schema.type === 'memo.create' ? 0 : protocol.schema.type === 'todo.create' ? 1 : protocol.schema.type;
    protocol.frames.forEach((frame, part) => {
        fs.writeFileSync(process.env.QL_TEST_DIR + '/' + index + '-' + part + '.code', frame);
    });
}
JS

for code in "$work"/*.code; do
    qrencode -8 -l M -s 5 -m 4 -o "$code.png" < "$code"
    zbarimg --quiet --raw "$code.png" > "$code.scan" 2> "$work/zbar.log"
done

src=android/app/src/main/java/com/quantstrato/quantumlink
javac -encoding UTF-8 -cp "$json_jar" -d "$work/classes" \
    "$src"/{FormLibrary,Schema,MemoQuery,QrParts,MessageParts,SessionCheck,Incoming}.java tests/{SchemaSmoke,SessionSmoke,IncomingSmoke,DescriptorSmoke}.java
classpath="$work/classes:$json_jar"
java -cp "$classpath" com.quantstrato.quantumlink.SchemaSmoke \
    "$work"/0-*.code.scan -- "$work"/1-*.code.scan > "$work/parts.jsonl"
node tests/watch-receive.cjs "$work/parts.jsonl"
java -cp "$classpath" com.quantstrato.quantumlink.DescriptorSmoke "$work"/file.note-*.code.scan
java -cp "$classpath" com.quantstrato.quantumlink.SessionSmoke
node tests/watch-transport.cjs

java -cp "$classpath" com.quantstrato.quantumlink.IncomingSmoke
node tests/watch-send.cjs
node tests/watch-file.cjs
node tests/watch-speed.cjs
javac -encoding UTF-8 -cp "$json_jar" -d "$work/file-classes" \
    tests/android-stubs/android/os/{Handler,Looper,SystemClock}.java \
    tests/android-stubs/android/util/Base64.java "$src/FileTransfer.java" "$src/SpeedCheck.java" tests/FileTransferSmoke.java tests/SpeedCheckSmoke.java
java -cp "$work/file-classes:$json_jar" com.quantstrato.quantumlink.FileTransferSmoke

node tests/watch-choice.cjs

java -cp "$work/file-classes:$json_jar" com.quantstrato.quantumlink.SpeedCheckSmoke
