#!/bin/bash
# Testes da tradução no aparelho do Mac (lógica comum, fontes da inglesa, consenso, validação, cache, estado do tradutor da Apple). Precisa de swiftc; corre no macOS do CI.
set -euo pipefail
cd "$(dirname "$0")/../.."
OUT="${TMPDIR:-/tmp}/subtranslate-test"
swiftc -framework SwiftUI -Xfrontend -disable-autolink-framework -Xfrontend Translation -Xlinker -weak_framework -Xlinker Translation \
  Sources/SubTranslate.swift Sources/TradutorRegras.swift Sources/TrackMemory.swift Sources/EpisodeFlow.swift Sources/DeadLinkProbe.swift Sources/SubText.swift Sources/SubAlign.swift Sources/AppleTranslator.swift tests/subtranslate/main.swift -o "$OUT"
"$OUT"
