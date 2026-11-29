#!/bin/bash
# Prova no app real (macOS, VLCKit): (1) quedas de ligação a meio do filme e recuperação automática; (2) o ecrã não adormece enquanto toca.
# Uso: prova-queda.sh <FramePlay.app> <pasta de saída> <antes|depois>
# Os vídeos estão em /tmp/qv (ok/pendura/corta/queda.mp4, mesmo conteúdo), servidos por tools/player/queda.py em 127.0.0.1:11490.
set -u
APP="$1"; OUT="$2"; VER="${3:-depois}"
mkdir -p "$OUT"
BIN="$APP/Contents/MacOS/FramePlay"
LOG=/tmp/frameplay-player.log
SLOG=/tmp/queda.log
BASE=http://127.0.0.1:11490
HERE="$(cd "$(dirname "$0")" && pwd)"
FAIL=0
PID=""
note() { echo "$(date +%s) $*" | tee -a "$OUT/passos.txt"; }
shot() { screencapture -x "$OUT/$VER-$1.png" || true; note "foto $1"; }
cmd() { echo "$1" > /tmp/gf-cmd; sleep "${2:-1.5}"; }
allow() { for k in 1 2 3 4; do osascript -e 'tell application "System Events" to tell process "UserNotificationCenter" to click button "Allow" of window 1' >> "$OUT/allow.log" 2>&1 && break; sleep 2; done; }
waitlog() { local n=$(( $2 * 2 )); for i in $(seq 1 $n); do grep -q -E "$1" "$LOG" 2>/dev/null && return 0; sleep 0.5; done; note "TEMPO ESGOTADO esperando: $1"; return 1; }
tempo() { grep -E " estado=[0-9]+ tempo=" "$LOG" 2>/dev/null | tail -1 | sed -E 's/.* tempo=(-?[0-9]+) .*/\1/'; }
launch() {  # $1 = arquivo, resto = argumentos extra
  local f=$1; shift
  pkill -x FramePlay 2>/dev/null; sleep 2
  rm -f "$LOG" /tmp/gf-cmd "$SLOG"; : > "$SLOG"
  defaults delete io.github.gabrielxyz404.gabiflix 2>/dev/null; defaults delete FramePlay 2>/dev/null
  note "=== $f $*"
  "$BIN" --gf-test-play "$BASE/$f" - "$@" > "$OUT/app-$f.log" 2>&1 &
  PID=$!
  allow &
  waitlog " estado=5 tempo=[1-9]" 90 || true       # estado 5 = a tocar (VLCMediaPlayerState.playing)
}
afirm() { if [ "$2" = "1" ]; then note "OK: $1"; else note "FALHA: $1"; FAIL=1; fi; }
assertions() { pmset -g assertions > "$OUT/$VER-pmset-$1.txt" 2>&1; grep -c -i -E "named: \"FramePlay" "$OUT/$VER-pmset-$1.txt" || true; }

# ---------------- (1) quedas ----------------
queda() {  # $1 = arquivo, $2 = nome do cenário, $3 = segundos de espera máxima
  launch "$1" --gf-test-sub "$BASE/legenda.srt"
  waitlog "legenda PT embutida|escolhida:" 60 || true
  cmd "delay 700" 2; cmd "state" 1
  grep "estado: faixa" "$LOG" | tail -1 > "$OUT/$VER-$2-faixa-antes.txt"
  cmd "show" 0.5; shot "$2-1-tocando"
  for i in $(seq 1 300); do grep -q FALHA "$SLOG" 2>/dev/null && break; sleep 0.5; done
  grep -q FALHA "$SLOG" && note "servidor: $(grep FALHA "$SLOG" | head -1 | cut -c1-120)" || note "o servidor não chegou a falhar"
  sleep 10; cmd "show" 0.5; shot "$2-2-depois-da-falha"
  local fim=$(( $(date +%s) + $3 ))
  while [ "$(date +%s)" -lt "$fim" ]; do
    sleep 5
    # recuperou? (o tempo anda 12 s depois do ponto em que parou)
    python3 "$HERE/confere_queda.py" "$LOG" "$SLOG" "$2" > /tmp/conf.txt 2>&1 && break
  done
  cmd "show" 0.5; shot "$2-3-depois-da-recuperacao"
  sleep 12; cmd "state" 1; cmd "watch" 1; cmd "power" 1
  grep "estado: faixa" "$LOG" | tail -1 > "$OUT/$VER-$2-faixa-depois.txt"
  cp "$LOG" "$OUT/$VER-$2-player.log"; cp "$SLOG" "$OUT/$VER-$2-servidor.log"
  python3 "$HERE/confere_queda.py" "$LOG" "$SLOG" "$2" | tee "$OUT/$VER-$2-resultado.txt"
  local r=${PIPESTATUS[0]}
  afirm "$2: recuperou sozinho" $([ "$r" = 0 ] && echo 1 || echo 0)
  if [ "$VER" = depois ]; then
    echo "faixa/atraso antes : $(cat "$OUT/$VER-$2-faixa-antes.txt")" | tee -a "$OUT/$VER-$2-resultado.txt"
    echo "faixa/atraso depois: $(cat "$OUT/$VER-$2-faixa-depois.txt")" | tee -a "$OUT/$VER-$2-resultado.txt"
  fi
  pkill -x FramePlay 2>/dev/null; sleep 2
}
queda pendura.mp4 pendura 150
queda corta.mp4 corta 150
queda queda.mp4 queda 200

# ---------------- (2) ecrã acordado ----------------
launch ok.mp4
sleep 5
echo "--- a tocar" | tee -a "$OUT/$VER-sono.txt"
N=$(assertions tocando); echo "asserções do FramePlay a tocar: $N" | tee -a "$OUT/$VER-sono.txt"
afirm "a tocar: asserção de ecrã acordado ligada" $([ "${N:-0}" -ge 1 ] && echo 1 || echo 0)
cmd "key 49" 3; cmd "power" 1
N=$(assertions pausado); echo "asserções do FramePlay em pausa: $N" | tee -a "$OUT/$VER-sono.txt"
afirm "em pausa: asserção solta" $([ "${N:-0}" -eq 0 ] && echo 1 || echo 0)
cmd "key 49" 3; cmd "power" 1
N=$(assertions retomado); echo "asserções do FramePlay ao retomar: $N" | tee -a "$OUT/$VER-sono.txt"
afirm "ao retomar: asserção ligada outra vez" $([ "${N:-0}" -ge 1 ] && echo 1 || echo 0)
cmd "closeplayer" 4
N=$(assertions fechado); echo "asserções do FramePlay depois de fechar o player: $N" | tee -a "$OUT/$VER-sono.txt"
afirm "fechado: asserção solta" $([ "${N:-0}" -eq 0 ] && echo 1 || echo 0)
cp "$LOG" "$OUT/$VER-sono-player.log" 2>/dev/null
# sair do app com o filme a tocar (applicationWillTerminate)
launch ok.mp4
sleep 4
N=$(assertions antes-de-sair); echo "asserções antes de sair: $N" | tee -a "$OUT/$VER-sono.txt"
osascript -e 'tell application "FramePlay" to quit' >> "$OUT/quit.log" 2>&1 || kill -TERM "$PID"
sleep 5
N=$(assertions depois-de-sair); echo "asserções depois de sair com o app: $N (app vivo? $(pgrep -x FramePlay | wc -l))" | tee -a "$OUT/$VER-sono.txt"
afirm "sair do app: asserção solta" $([ "${N:-0}" -eq 0 ] && echo 1 || echo 0)
pkill -x FramePlay 2>/dev/null
note "FAIL=$FAIL"
[ "$VER" = antes ] && exit 0     # a versão de antes serve só de comparação: falhar é o esperado
exit $FAIL
