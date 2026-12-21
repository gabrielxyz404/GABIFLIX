#!/bin/bash
# Compila e corre o teste da decisão do buffer do Mac (BufferPlan.swift): lógica pura, corre no macOS do CI
set -euo pipefail
cd "$(dirname "$0")/../.."
OUT="${TMPDIR:-/tmp}/buffer-test"
swiftc Sources/BufferPlan.swift tests/buffer/main.swift -o "$OUT"
"$OUT"
