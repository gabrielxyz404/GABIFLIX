#!/bin/bash
# Compila e corre os testes do que o app do Mac mostra de legenda (OverlayCues + escala do tamanho). Precisa de swiftc; corre no macOS do CI.
set -euo pipefail
cd "$(dirname "$0")/../.."
OUT="${TMPDIR:-/tmp}/overlay-test"
swiftc Sources/SubOverlay.swift tests/overlay/main.swift -o "$OUT"
"$OUT"
