#!/bin/bash
# Compila e corre os testes de «Esta fonte está lenta» (deteção, fonte mais leve, linha rede:, portão do registo); lógica pura, corre no macOS do CI
set -euo pipefail
cd "$(dirname "$0")/../.."
OUT="${TMPDIR:-/tmp}/lenta-test"
swiftc Sources/SourceVersion.swift Sources/SourceVersionSwap.swift Sources/HeaderDuration.swift Sources/EpisodeFlow.swift Sources/DeadLinkProbe.swift Sources/SlowSource.swift tests/lenta/main.swift -o "$OUT"
"$OUT"
