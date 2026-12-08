#!/bin/bash
# Corre o gerador de catálogos com dados simulados numa pasta temporária (não toca em data/ do repositório) e valida o resultado.
set -e
AQUI="$(cd "$(dirname "$0")" && pwd)"
OUT="${1:-$(mktemp -d)}"
mkdir -p "$OUT" && cd "$OUT"
node --import "$AQUI/mock-jw.mjs" "$AQUI/../build-catalogs.mjs" > gerador.log 2>&1 || { tail -30 gerador.log; exit 1; }
node "$AQUI/valida-gerador.mjs" "$OUT/data"
echo "saída em $OUT"
