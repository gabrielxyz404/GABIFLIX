#!/bin/bash
# Compila e corre os testes de lembrar áudio e legenda (lógica pura; precisa de swiftc, corre no macOS do CI)
set -euo pipefail
cd "$(dirname "$0")/../.."
OUT="${TMPDIR:-/tmp}/trackmemory-test"
swiftc Sources/EpisodeFlow.swift Sources/DeadLinkProbe.swift Sources/TrackMemory.swift tests/trackmemory/main.swift -o "$OUT"
"$OUT"
