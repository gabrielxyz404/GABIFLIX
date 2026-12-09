#!/bin/bash
# Paridade Java <-> Swift da regra "fonte de outra versão" e da leitura do cabeçalho (lógica pura; precisa de swiftc, corre no macOS do CI)
set -euo pipefail
cd "$(dirname "$0")/../.."
OUT="${TMPDIR:-/tmp}/versao-test"
swiftc Sources/SourceVersion.swift Sources/SourceVersionSwap.swift Sources/HeaderDuration.swift Sources/EpisodeFlow.swift Sources/DeadLinkProbe.swift tests/versao/main.swift -o "$OUT"
"$OUT" ../tools/versao-fonte/vectors.txt
