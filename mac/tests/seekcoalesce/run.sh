#!/bin/bash
# Compila e corre os testes do SeekCoalescer (lógica pura; precisa de swiftc, corre no macOS do CI)
set -euo pipefail
cd "$(dirname "$0")/../.."
OUT="${TMPDIR:-/tmp}/seekcoalesce-test"
swiftc Sources/SeekCoalescer.swift tests/seekcoalesce/main.swift -o "$OUT"
"$OUT"
