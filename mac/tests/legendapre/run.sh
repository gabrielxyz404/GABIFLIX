#!/bin/bash
# Paridade Java <-> Swift do pré-arranque das legendas (lógica pura; precisa de swiftc, corre no macOS do CI)
set -euo pipefail
cd "$(dirname "$0")/../.."
OUT="${TMPDIR:-/tmp}/legendapre-test"
swiftc Sources/SubtitlePre.swift Sources/SourceVersion.swift Sources/HeaderInfo.swift Sources/HeaderDuration.swift tests/legendapre/main.swift -o "$OUT"
"$OUT" ../tools/legenda-pre/vectors.txt
