#!/bin/bash
# Legendas de addons de traducao por IA (download paciente: redirect, 202, legenda-aviso, 404, prazo). Precisa de swiftc e python3 (corre no macOS do CI). Servidor falso, sem chaves reais.
set -euo pipefail
cd "$(dirname "$0")/../.."
OUT="${TMPDIR:-/tmp}/aisubs-test"
swiftc Sources/HttpGet.swift Sources/AiSubs.swift Sources/SubtitleAddons.swift Sources/SubSync.swift Sources/EpisodeFlow.swift Sources/SubAlign.swift Sources/SubtitlePre.swift Sources/SourceVersion.swift Sources/SubText.swift tests/stubs/AudioPtVariantStub.swift tests/aisubs/main.swift -o "$OUT"
python3 ../tools/player/aisim.py 11556 &
SP=$!
trap 'kill $SP 2>/dev/null || true' EXIT
for i in 1 2 3 4 5 6 7 8 9 10; do curl -s -o /dev/null http://127.0.0.1:11556/nada/x && break; sleep 0.5; done
"$OUT" http://127.0.0.1:11556
