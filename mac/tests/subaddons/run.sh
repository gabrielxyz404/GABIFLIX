#!/bin/bash
# Vários addons de legendas (flag desligada): junção, dedup, máximo de 5 PT, PT-PT primeiro, origem por nome, IA à parte, scrub das chaves da conta. Lógica pura; precisa de swiftc (corre no macOS do CI).
set -euo pipefail
cd "$(dirname "$0")/../.."
OUT="${TMPDIR:-/tmp}/subaddons-test"
swiftc Sources/SubtitleAddons.swift Sources/SubSync.swift Sources/EpisodeFlow.swift Sources/SubAlign.swift Sources/SubtitlePre.swift Sources/SourceVersion.swift Sources/SubText.swift tests/stubs/AudioPtVariantStub.swift tests/subaddons/main.swift -o "$OUT"
"$OUT"
