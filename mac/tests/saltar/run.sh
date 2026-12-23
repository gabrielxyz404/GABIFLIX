#!/bin/bash
# O que se pode saltar no início de um episódio (SkipMarks.swift): os mesmos casos do SkipMarksTest.java
set -euo pipefail
cd "$(dirname "$0")/../.."
OUT="${TMPDIR:-/tmp}/saltar-test"
swiftc -O Sources/SkipMarks.swift tests/saltar/main.swift -o "$OUT"
"$OUT"
