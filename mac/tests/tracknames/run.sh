#!/bin/bash
# Compila e corre os testes dos nomes simples das faixas (lógica pura; precisa de swiftc, corre no macOS do CI)
set -euo pipefail
cd "$(dirname "$0")/../.."
OUT="${TMPDIR:-/tmp}/tracknames-test"
swiftc Sources/TrackNames.swift tests/tracknames/main.swift -o "$OUT"
"$OUT"
