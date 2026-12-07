#!/bin/bash
# Prova «avançar rápido» no Mac: abre o player (FramePlay --gf-test-play) com o filme HEVC 10 bit servido por HTTP com Range e latência simulada,
# faz N repetições de 1 toque e de 3 toques rápidos (avançar e recuar), e deixa os tempos em "MEDIDA fim ..." no registo do player.
# SUBS=1 liga a legenda (e com ela o motor de sincronização pelo áudio)
# $1 = executável do FramePlay  $2 = rótulo (antes|depois)  $3 = pasta dos resultados   (env: REP = repetições, FAST = valor de FP_VLC_OPTS extra)
set -u
APP=$1; L=$2; OUT=$3; REP=${REP:-5}
mkdir -p "$OUT"; SRV=/tmp/avancar-servidor-$L.log
pkill -f tools/avancar-rapido/servidor.py 2>/dev/null; pkill -x FramePlay 2>/dev/null; sleep 1
LATENCY_MS=${LATENCY_MS:-80} RATE_MBPS=${RATE_MBPS:-0} LOG=$SRV nohup python3 tools/avancar-rapido/servidor.py /tmp/media 8765 > /tmp/avancar-servidor.out 2>&1 &
sleep 2; curl -sI http://127.0.0.1:8765/filme-hevc10.mkv | head -1
rm -f /tmp/frameplay-player.log /tmp/gf-cmd
SUBARG=""; [ "${SUBS:-0}" = 1 ] && SUBARG="--gf-test-sub http://127.0.0.1:8765/film.srt"
"$APP" --gf-test-play http://127.0.0.1:8765/filme-hevc10.mkv - $SUBARG > "$OUT/app-$L.out" 2>&1 &
PLog=/tmp/frameplay-player.log
for i in $(seq 1 120); do grep -q "primeiro quadro" $PLog 2>/dev/null && break; sleep 1; done
grep "primeiro quadro" $PLog | head -1 | sed 's/^/primeiro quadro: /'
sleep 8
cmd() { echo "$1" > /tmp/gf-cmd; }
medidas() { grep -c "MEDIDA fim" $PLog 2>/dev/null || echo 0; }
caso() {   # $1 = "delta,toques,intervalo"   $2 = nome   $3 = (opcional) captura sim|nao
  local before=$(medidas) nreq0=$(wc -l < $SRV) t0=$(date +%s.%N)
  cmd "taps $1"
  if [ "${3:-nao}" = sim ]; then sleep 0.9; screencapture -x "$OUT/$L-$2-a.png" 2>/dev/null; sleep 0.8; screencapture -x "$OUT/$L-$2-b.png" 2>/dev/null; fi
  for i in $(seq 1 120); do [ "$(medidas)" -gt "$before" ] && break; sleep 0.5; done
  local nreq=$(( $(wc -l < $SRV) - nreq0 ))
  local zero=$(tail -n +$((nreq0+1)) $SRV | awk '$2=="GET" && $3==0' | wc -l)
  echo "SERVIDOR caso=$2 pedidos=$nreq desde_o_inicio=$zero" | tee -a "$OUT/servidor-$L.txt"
  sleep 7
}
cmd "seek 120000"; sleep 10
for r in $(seq 1 $REP); do
  cap=nao; [ $r = 1 ] && cap=sim
  caso "10000,1,100" "avancar-1-r$r" $cap
  caso "-10000,1,100" "recuar-1-r$r"
  caso "10000,3,100" "avancar-3-r$r" $cap
  caso "-10000,3,100" "recuar-3-r$r"
done
cmd "stats"; sleep 2
cp $PLog "$OUT/play-$L.log"
cp $SRV "$OUT/servidor-pedidos-$L.log"
python3 tools/avancar-rapido/analisa.py "mac-$L=$OUT/play-$L.log,$OUT/servidor-$L.txt" | tee "$OUT/tabela-$L.md"
pkill -x FramePlay; pkill -f tools/avancar-rapido/servidor.py
