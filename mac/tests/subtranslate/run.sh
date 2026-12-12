#!/bin/bash
# Compila e corre os testes da tradução de legendas (lógica comum + sonda de idiomas da Apple). Precisa de swiftc; corre no macOS do CI.
set -euo pipefail
cd "$(dirname "$0")/../.."
OUT="${TMPDIR:-/tmp}/subtranslate-test"
swiftc Sources/SubTranslate.swift prototipos/AppleTranslate.swift tests/subtranslate/main.swift -o "$OUT"
"$OUT"
