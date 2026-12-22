#!/bin/bash
# A captura do acerto pelo áudio lida a 48 kHz e passada a 16 kHz (AudioWavPcm.swift) não pode encolher nem atrasar o tempo
set -euo pipefail
cd "$(dirname "$0")/../.."
OUT="${TMPDIR:-/tmp}/wavpcm-test"
swiftc -O Sources/AudioSync/AudioWavPcm.swift tests/wavpcm/main.swift -o "$OUT"
"$OUT"
