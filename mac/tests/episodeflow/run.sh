#!/bin/bash
# Compila e corre os testes do próximo episódio / fonte de reserva (lógica pura; precisa de swiftc, corre no macOS do CI)
set -euo pipefail
cd "$(dirname "$0")/../.."
OUT="${TMPDIR:-/tmp}/episodeflow-test"
swiftc Sources/EpisodeFlow.swift Sources/DeadLinkProbe.swift tests/episodeflow/main.swift -o "$OUT"
"$OUT"
