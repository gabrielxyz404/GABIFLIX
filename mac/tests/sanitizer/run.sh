#!/bin/bash
# Compila e corre o teste da limpeza dos relatórios (precisa de swiftc; corre no macOS do CI)
set -euo pipefail
cd "$(dirname "$0")/../.."
OUT="${TMPDIR:-/tmp}/sanitizer-test"
swiftc Sources/ReportSanitizer.swift tests/sanitizer/main.swift -o "$OUT"
"$OUT" ../tools/relatorios/sanitizar-casos.tsv
