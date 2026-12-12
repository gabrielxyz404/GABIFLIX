#!/bin/bash
# Língua da app (Mac): paridade com Java/JS da língua de legendas preferida e catálogos .lproj completos. Precisa de swiftc (macOS do CI).
set -euo pipefail
cd "$(dirname "$0")/../.."
OUT="${TMPDIR:-/tmp}/idioma-test"
swiftc Sources/Idioma.swift tests/idioma/main.swift -o "$OUT"
"$OUT" ../tools/idiomas/legendas-fixtures.json Resources
