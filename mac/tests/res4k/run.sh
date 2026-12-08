#!/bin/bash
# Compila e corre o teste do 4K de verdade (SourceRes.swift) contra os casos reais de tools/fontes-fixtures/res4k.json (os mesmos do JS e do Java; precisa de swiftc, corre no macOS do CI)
set -euo pipefail
cd "$(dirname "$0")/../.."
OUT="${TMPDIR:-/tmp}/res4k-test"
swiftc Sources/SourceRes.swift tests/res4k/main.swift -o "$OUT"
"$OUT" "$(pwd)/../tools/fontes-fixtures/res4k.json"
