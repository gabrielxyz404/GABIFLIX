#!/bin/bash
# Corre o ArTest em todos os ficheiros da matriz (mk-matrix.sh) e resume. Uso: run-matrix.sh PASTA_MEDIA CLASSES
M=${1:?}; C=${2:?}
FAIL=0
run() { # ficheiro t0s dur extras...
  local f=$1 t=$2 d=$3; shift 3
  out=$(java -cp "$C" ArTest "$M/$f" "$t" "$d" --label "$f" "$@" 2>&1 | grep -E "^(INFO|RESULT|TOTAL)")
  echo "$out"
  echo "$out" | grep -q "status=FALHA" && FAIL=$((FAIL+1))
  echo "$out" | grep -q "status=UNSUPPORTED" && [ -z "$ALLOW_UNSUP" ] && FAIL=$((FAIL+1))
  return 0
}
for f in multi.mkv c-aac.mkv c-ac3.mkv c-eac3.mkv c-flac.mkv c-opus.mkv c-vorbis.mkv c-mp3.mkv c-dts.mkv c-truehd.mkv cuesfront.mkv smallcl.mkv wm.webm audioonly.mkv \
         mp4-end.mp4 mp4-fs.mp4 mp4-ac3.mp4 mp4-flac.mp4 mp4-opus.mp4; do
  [ -f "$M/$f" ] && run $f 8,26 20
done
# várias faixas: a escolhida tem de ser a AAC estéreo inglesa (a mais leve na língua original), nunca o comentário nem a dobragem
java -cp "$C" ArTest "$M/multi.mkv" 12 10 --label multi-escolha 2>&1 | grep "^INFO" | grep -q "escolhida: #3 aac 2ch eng" && echo "ESCOLHA multi.mkv OK" || { echo "ESCOLHA multi.mkv ERRADA"; FAIL=$((FAIL+1)); }
# língua pedida: portuguesa
java -cp "$C" ArTest "$M/multi.mkv" 12 10 --label multi-por --lang pt 2>&1 | grep "^INFO" | grep -q "escolhida: #4 aac 2ch por" && echo "ESCOLHA por OK" || { echo "ESCOLHA por ERRADA"; FAIL=$((FAIL+1)); }
# só AC3 5.1 e DTS/TrueHD à parte
run multi.mkv 12 15 --codecs ac3 --max-lag 2048
# sem Cues e Cluster de tamanho desconhecido: caminho da bisseção (a referência ffmpeg -ss também é menos exacta aqui, por isso só o conteúdo conta)
for f in nocues.mkv live.mkv; do
  out=$(java -cp "$C" ArTest "$M/$f" 20 15 --label $f --max-lag 2048 --search 2048 2>&1 | grep -E "^(INFO|RESULT|TOTAL)"); echo "$out"
  echo "$out" | grep -q "status=OK" || FAIL=$((FAIL+1))
done
echo "MATRIZ-FALHAS $FAIL"
exit $((FAIL>0))
