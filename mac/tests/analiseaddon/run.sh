#!/bin/bash
# Relatório ANALISE com o addon de origem, pt_disponiveis e a nota por addon (só nomes; nunca endereços nem chaves). Lógica pura; precisa de swiftc (corre no macOS do CI).
set -euo pipefail
cd "$(dirname "$0")/../.."
OUT="${TMPDIR:-/tmp}/analiseaddon-test"
swiftc Sources/AnalysisAddons.swift Sources/AnalysisReport.swift Sources/ReportSanitizer.swift Sources/SubtitleAddons.swift Sources/SubSync.swift Sources/EpisodeFlow.swift Sources/SubAlign.swift Sources/SubtitlePre.swift Sources/SourceVersion.swift Sources/SubText.swift tests/stubs/AudioPtVariantStub.swift tests/analiseaddon/main.swift -o "$OUT"
"$OUT"
