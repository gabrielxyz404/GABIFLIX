#!/bin/bash
# Modo verdade, lado offline. Compila o motor de produção (audiosync/*.java), o replay e o oráculo e corre a ferramenta.
#   tools/modo-verdade/run.sh build                 compila para /tmp/modo-verdade-classes (ou $MV_OUT)
#   tools/modo-verdade/run.sh synth saida.json [n]  gera um JSON sintético (sem dados de ninguém)
#   tools/modo-verdade/run.sh reclass resultados.json [--detalhe f.tsv]   reclassifica a verdade gravada com o oráculo atual, sem reler áudio (só agregados)
#   tools/modo-verdade/run.sh resultados.json ...   corre o motor sobre o JSON do teste (as opções vão para Verdade; ver o cabeçalho de Verdade.java)
# O JSON do utilizador é PRIVADO: esta ferramenta só o lê do disco e imprime agregados. Nunca o copies para o repositório.
set -euo pipefail
R="$(cd "$(dirname "$0")/../.." && pwd)"
SRC="$R/android/app/src/main/java/io/github/gabrielxyz404/gabiflix"
ST="$R/tools/legendas-paridade/stubs"
OUT="${MV_OUT:-/tmp/modo-verdade-classes}"
build() {
  rm -rf "$OUT"; mkdir -p "$OUT"
  javac -nowarn -encoding UTF-8 -d "$OUT" "$SRC"/audiosync/*.java "$SRC/SubTestReplay.java" "$SRC/SubTestTruth.java" \
    "$ST/org/json/JSONArray.java" "$ST/org/json/JSONObject.java" \
    "$R/tools/modo-verdade/Verdade.java" "$R/tools/modo-verdade/Synth.java" 2>&1 | grep -v "^Note:\|Picked up" || true
}
case "${1:-}" in
  build) build ;;
  synth) shift; [ -d "$OUT" ] || build; java -cp "$OUT" io.github.gabrielxyz404.gabiflix.Synth "$@" ;;
  "") echo "uso: $0 build | synth saida.json [n] | resultados.json [opções]"; exit 2 ;;
  *) [ -d "$OUT" ] || build; java -cp "$OUT" io.github.gabrielxyz404.gabiflix.Verdade "$@" ;;
esac
