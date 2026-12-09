#!/bin/bash
# Compila e corre os testes da lógica do trailer dentro da app (pura; precisa de swiftc, corre no macOS do CI)
set -euo pipefail
cd "$(dirname "$0")/../.."
OUT="${TMPDIR:-/tmp}/trailer-test"
swiftc Sources/TrailerLogic.swift tests/trailer/main.swift -o "$OUT"
"$OUT"
