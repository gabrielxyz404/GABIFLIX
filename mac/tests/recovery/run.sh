#!/bin/bash
# Compila e corre os testes do vigia de quedas do player (lógica pura; precisa de swiftc, corre no macOS do CI)
set -euo pipefail
cd "$(dirname "$0")/../.."
OUT="${TMPDIR:-/tmp}/recovery-test"
swiftc Sources/PlayerRecovery.swift tests/recovery/main.swift -o "$OUT"
"$OUT"
