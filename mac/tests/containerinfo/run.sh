#!/bin/bash
# Paridade do HeaderInfo (Swift) com ficheiros gerados pelo ffmpeg: $1 = pasta com os ficheiros e o esperado.txt (tools/container-info/mk-media.sh). Corre no macOS do CI.
set -euo pipefail
cd "$(dirname "$0")/../.."
OUT="${TMPDIR:-/tmp}/containerinfo-test"
swiftc Sources/SourceVersion.swift Sources/HeaderDuration.swift Sources/HeaderInfo.swift tests/containerinfo/main.swift -o "$OUT"
"$OUT" "${1:-/tmp/ci-media}"
