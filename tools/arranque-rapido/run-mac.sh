#!/bin/bash
# Prova «arranque e saltos rápidos» no Mac. Uso: run-mac.sh EXECUTAVEL ROTULO REDE PASTA   (REDE = rapida|limitada; env: REPA, REPB, STALL, RATE_MBPS, FP_* da variante)
# O leitor abre com --gf-test-play (registo de teste em /tmp/frameplay-player.log). Em bruto ficam: raw/mac-REDE-ROTULO-A<n>.txt, -S.txt e -B.txt.
set -u
APP=$1; L=$2; NET=$3; OUT=$4
REPA=${REPA:-5}; REPB=${REPB:-4}; STALL=${STALL:-120}
RAW=$OUT/raw; mkdir -p $RAW
PLog=/tmp/frameplay-player.log; SRV=/tmp/arranque-servidor.log
RATE=0; [ "$NET" = limitada ] && RATE=${RATE_MBPS:-8}
pkill -f tools/arranque-rapido/servidor.py 2>/dev/null; sleep 1
LATENCY_MS=${LATENCY_MS:-80} RATE_MBPS=$RATE LOG=$SRV nohup python3 tools/arranque-rapido/servidor.py /tmp/media 8765 > /tmp/arranque-servidor.out 2>&1 &
sleep 2; curl -sI http://127.0.0.1:8765/filme.mkv | head -1
URL=http://127.0.0.1:8765/filme.mkv
abre() {   # escreve a época de lançamento em $RAW/t0
  pkill -x FramePlay 2>/dev/null; sleep 1.5
  rm -f $PLog /tmp/gf-cmd; : > $SRV
  defaults delete io.github.gabrielxyz404.gabiflix 2>/dev/null; defaults delete FramePlay 2>/dev/null   # sem posição guardada: o filme abre do início
  python3 -c "import time;print(time.time())" > /tmp/t0
  "$APP" --gf-test-play $URL - --gf-test-sub http://127.0.0.1:8765/film.srt > /dev/null 2>&1 &
}
espera() { for i in $(seq 1 $(( $2 * 4 ))); do grep -q "$1" $PLog 2>/dev/null && return 0; sleep 0.25; done; return 1; }
guarda() { { echo "T0 $(cat /tmp/t0)"; cat $PLog; } > "$1"; }
cmd() { echo "$1" > /tmp/gf-cmd; }
medidas() { grep -c "MEDIDA fim" $PLog 2>/dev/null || echo 0; }
caso() { local before=$(medidas); cmd "taps $1"; for i in $(seq 1 160); do [ "$(medidas)" -gt "$before" ] && break; sleep 0.5; done; sleep 5; }
for r in $(seq 1 $REPA); do
  abre; espera "primeiro quadro" 90 || echo "A $L r$r: sem primeiro quadro"; sleep 1
  guarda $RAW/mac-$NET-$L-A$r.txt
done
abre; espera "primeiro quadro" 90 || echo "S $L: sem primeiro quadro"
S0=$(date +%s)
if [ "$NET" = limitada ]; then while [ $(( $(date +%s) - S0 )) -lt $STALL ]; do sleep 2; done; else sleep 20; fi
guarda $RAW/mac-$NET-$L-S.txt
: > /dev/null
cmd "seek 120000"; sleep 15
for r in $(seq 1 $REPB); do
  caso "10000,1,100"; caso "-10000,1,100"; caso "300000,1,100"; caso "-300000,1,100"
done
guarda $RAW/mac-$NET-$L-B.txt
pkill -x FramePlay; pkill -f tools/arranque-rapido/servidor.py
