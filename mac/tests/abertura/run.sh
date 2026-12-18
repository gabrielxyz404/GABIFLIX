#!/bin/bash
# Compila e corre os testes do IntroFinder («Saltar abertura»; lógica pura; corre no macOS do CI)
set -euo pipefail
cd "$(dirname "$0")/../.."
OUT="${TMPDIR:-/tmp}/abertura-test"
swiftc -O Sources/IntroFinder.swift Sources/AudioSync/AudioFft.swift tests/abertura/main.swift -o "$OUT"
"$OUT"
