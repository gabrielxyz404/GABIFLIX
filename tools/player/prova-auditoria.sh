#!/bin/bash
# Prova no app real (macOS, VLCKit) da auditoria do player: (1) continuar de onde parou, mesmo se o VLC perder o 1.º seek; (2) o app lembra a legenda
# (inclusive "Desativado") e a faixa de áudio por título; (3) teclas (volume, mudo, velocidade, tamanho da legenda); (4) CPU a tocar e o custo do tick.
# Uso: prova-auditoria.sh <FramePlay.app> <pasta de saída> <antes|depois>   (vídeos em /tmp/qv servidos por tools/player/queda.py na porta 11490)
set -u
APP="$1"; OUT="$2"; VER="${3:-depois}"
mkdir -p "$OUT"
BIN="$APP/Contents/MacOS/FramePlay"
LOG=/tmp/frameplay-player.log
BASE=http://127.0.0.1:11490
FAIL=0
PID=""
note() { echo "$(date +%s) $*" | tee -a "$OUT/passos.txt"; }
shot() { screencapture -x "$OUT/$VER-$1.png" || true; note "foto $1"; }
cmd() { echo "$1" > /tmp/gf-cmd; sleep "${2:-1.5}"; }
allow() { for k in 1 2 3 4; do osascript -e 'tell application "System Events" to tell process "UserNotificationCenter" to click button "Allow" of window 1' >> "$OUT/allow.log" 2>&1 && break; sleep 2; done; }
waitlog() { local n=$(( $2 * 2 )); for i in $(seq 1 $n); do grep -q -E "$1" "$LOG" 2>/dev/null && return 0; sleep 0.5; done; note "TEMPO ESGOTADO esperando: $1"; return 1; }
lasttempo() { grep -E " estado=[0-9]+ tempo=" "$LOG" 2>/dev/null | tail -1 | sed -E 's/.* tempo=(-?[0-9]+) .*/\1/'; }
firstep() { grep -E "$1" "$LOG" 2>/dev/null | head -1 | cut -d' ' -f1; }
afirm() { if [ "$2" = "1" ]; then note "OK: $1"; else note "FALHA: $1"; FAIL=1; fi; }
medida() { echo "$*" | tee -a "$OUT/medidas.txt"; }
# $1 = arquivo, $2 = "novo" (apaga as preferências) ou "igual"; resto = VAR=valor para o ambiente do app / argumentos depois de --
launch() {
  local f=$1 mode=$2; shift 2
  pkill -x FramePlay 2>/dev/null; sleep 2
  rm -f "$LOG" /tmp/gf-cmd
  if [ "$mode" = novo ]; then defaults delete io.github.gabrielxyz404.gabiflix 2>/dev/null; defaults delete FramePlay 2>/dev/null; fi
  note "=== $f ($mode) $*"
  env "$@" "$BIN" --gf-test-play "$BASE/$f" - --gf-test-sub "$BASE/legenda.srt" > "$OUT/app-$VER-$f.log" 2>&1 &
  PID=$!
  allow &
  waitlog " estado=5 tempo=[1-9]" 90 || true
}
closeapp() { cmd "closeplayer" 1; for i in $(seq 1 20); do kill -0 "$PID" 2>/dev/null || break; sleep 0.5; done; pkill -x FramePlay 2>/dev/null; sleep 1; }

# ---------------- (1) continuar de onde parou ----------------
note "##### (1) continuar de onde parou"
launch ok.mp4 novo FP_TEST_NADA=1
cmd "seek 120000" 1
sleep 14                       # passa pelo menos um ciclo de gravação de progresso (5 s)
medida "$VER resume-1: a ver até $(lasttempo) ms, a fechar"
cp "$LOG" "$OUT/$VER-resume-1.log"
closeapp
# o 1.º seek da retoma perde-se (o VLC ainda não aceitava): a versão de antes esquece e sobrescreve o progresso
launch ok.mp4 igual FP_TEST_DROP_SEEKS=2
sleep 16
T2=$(lasttempo)
medida "$VER resume-2 (seek perdido): tempo 16 s depois de abrir = $T2 ms"
grep -E "retomar" "$LOG" | head -8 | tee -a "$OUT/$VER-resume-2.txt"
cp "$LOG" "$OUT/$VER-resume-2.log"
closeapp
launch ok.mp4 igual FP_TEST_NADA=1
sleep 6
T3=$(lasttempo)
medida "$VER resume-3 (reabrir depois do cenário de seek perdido): tempo 6 s depois de abrir = $T3 ms (esperado: perto de 120000+)"
cp "$LOG" "$OUT/$VER-resume-3.log"
afirm "reabrir depois de um seek perdido continua do ponto guardado (>= 100000 ms)" $([ "${T3:-0}" -ge 100000 ] && echo 1 || echo 0)
# velocidade normal da retoma (sem falha): segundos desde o 1.º "a tocar" até o tempo chegar perto do guardado
closeapp
launch ok.mp4 igual FP_TEST_NADA=1
sleep 8
A=$(firstep " estado=5 tempo=[1-9]"); B=$(grep -E " estado=[0-9]+ tempo=(1[0-9]{5}|[2-9][0-9]{5})" "$LOG" | head -1 | cut -d' ' -f1)
[ -n "$B" ] && medida "$VER resume-4: segundos do 1.º 'a tocar' até chegar ao ponto guardado: $(awk -v a="$A" -v b="$B" 'BEGIN{printf "%.1f", b-a}')" || medida "$VER resume-4: não chegou ao ponto guardado em 8 s"
closeapp

# ---------------- (2) o app lembra legenda e áudio por título ----------------
note "##### (2) memória de legenda e áudio"
launch dual.mp4 novo FP_TEST_NADA=1
waitlog "escolhida:|legenda PT embutida" 60 || true
sleep 4
cmd "avstate" 1
grep "avstate:" "$LOG" | tail -1 | tee "$OUT/$VER-mem-antes.txt"
cmd "menuclick Desativado" 2
if [ "$VER" = depois ]; then
  # a 2.ª faixa de áudio (a que não é a do VLC por defeito)
  AID=$(grep "avstate:" "$LOG" | tail -1 | sed -E 's/.*faixasAudio=//' | grep -o '"[0-9]*:' | tr -d '":' | sed -n 2p)
  note "faixa de áudio escolhida para lembrar: ${AID:-?}"
  [ -n "${AID:-}" ] && cmd "audio $AID" 3
  cmd "avstate" 1
  grep "avstate:" "$LOG" | tail -1 | tee -a "$OUT/$VER-mem-antes.txt"
fi
closeapp
launch dual.mp4 igual FP_TEST_NADA=1
waitlog "escolhida:|legenda PT embutida" 60 || true
sleep 8
if [ "$VER" = depois ]; then cmd "avstate" 1; else cmd "state" 1; fi
grep -E "avstate:|estado: faixa" "$LOG" | tail -1 | tee "$OUT/$VER-mem-depois.txt"
grep -E "lembrad" "$LOG" | head -5 | tee -a "$OUT/$VER-mem-depois.txt"
SUBNOW=$(grep -E "avstate:|estado: faixa" "$LOG" | tail -1 | grep -o -E "(legenda|faixa)=-?[0-9]+" | head -1 | cut -d= -f2)
medida "$VER memoria: legenda ativa ao reabrir = $SUBNOW (-1 = Desativado, a que a pessoa escolheu)"
afirm "reabrir o título: a legenda continua Desativada (antes: voltava a ligar sozinha)" $([ "${SUBNOW:-x}" = "-1" ] && echo 1 || echo 0)
if [ "$VER" = depois ]; then
  A2=$(grep "avstate:" "$LOG" | tail -1 | sed -E 's/.* audio=(-?[0-9]+) .*/\1/')
  A1=$(grep "avstate:" "$OUT/$VER-mem-antes.txt" | tail -1 | sed -E 's/.* audio=(-?[0-9]+) .*/\1/')
  medida "depois memoria: áudio escolhido=$A1 áudio ao reabrir=$A2"
  afirm "reabrir o título: a faixa de áudio escolhida volta" $([ -n "${A1:-}" ] && [ "$A1" = "$A2" ] && echo 1 || echo 0)
fi
cp "$LOG" "$OUT/$VER-mem.log"
closeapp

# ---------------- (3) teclas ----------------
if [ "$VER" = depois ]; then
  note "##### (3) teclas"
  launch ok.mp4 novo FP_TEST_NADA=1
  sleep 3
  cmd "avstate" 1
  cmd "key 125" 0.6; cmd "key 125" 0.6; cmd "key 125" 1          # ↓ ↓ ↓
  cmd "avstate" 1
  cmd "key 46" 1; cmd "avstate" 1                                 # M
  cmd "key 46" 1; cmd "avstate" 1
  cmd "key 30" 0.6; cmd "key 30" 1; cmd "avstate" 1             # ] ]
  cmd "key 42" 1; cmd "avstate" 1                               # \
  cmd "key 24" 1; cmd "key 24" 1; cmd "avstate" 1               # + +
  cmd "seek 60000" 2
  cmd "$(printf 'key 124\nkey 124\nkey 124')" 3                  # → → → no mesmo instante (3 saltos seguidos: +30 s, não +10 s)
  T=$(lasttempo)
  medida "depois teclas: 3 × → a partir de 60 s deu tempo=$T ms (esperado perto de 90000)"
  afirm "3 setas seguidas somam 30 s" $([ "${T:-0}" -ge 88000 ] && [ "${T:-0}" -le 95000 ] && echo 1 || echo 0)
  grep -E "volume:|mudo:|velocidade:|tamanho da legenda:|avstate:" "$LOG" | cut -d' ' -f2- | tee "$OUT/$VER-teclas.txt"
  VOL=$(grep "avstate:" "$LOG" | sed -n 2p | sed -E 's/.*volume=(-?[0-9]+) .*/\1/')
  afirm "↓ 3 vezes: volume = 85 (lido pouco depois)" $([ "$VOL" = 85 ] && echo 1 || echo 0)
  grep -q "velocidade: 1.5" "$LOG" && afirm "] ]: velocidade 1,5" 1 || afirm "] ]: velocidade 1,5" 0
  grep -q "tamanho da legenda: 2 " "$LOG" && afirm "+ +: tamanho Grande/Muito grande" 1 || afirm "+ +: tamanho da legenda sobe" 0
  cp "$LOG" "$OUT/$VER-teclas.log"
  closeapp
fi

# ---------------- (4) CPU a tocar e custo do tick ----------------
note "##### (4) CPU"
launch ok.mp4 novo FP_TEST_NADA=1
waitlog "escolhida:|legenda PT embutida" 60 || true
sleep 15
sec() { echo "$1" | awk -F: '{ s=0; for (i=1;i<=NF;i++) s=s*60+$i; printf "%.2f", s }'; }
for rep in 1 2 3; do
  c0=$(ps -o time= -p "$PID" | tr -d ' '); t0=$(date +%s)
  sleep 40
  c1=$(ps -o time= -p "$PID" | tr -d ' '); t1=$(date +%s)
  CPU=$(awk -v a="$(sec "$c0")" -v b="$(sec "$c1")" -v d=$((t1-t0)) 'BEGIN{printf "%.1f", (b-a)*100/d}')
  medida "$VER cpu amostra $rep: ${CPU}% de um núcleo durante $((t1-t0)) s a tocar 640x360 com legenda (cputime $c0 -> $c1)"
done
if [ "$VER" = depois ]; then cmd "bench" 6; grep "bench:" "$LOG" | tee -a "$OUT/medidas.txt"; fi
shot "tocando"
closeapp
note "FAIL=$FAIL"
[ "$VER" = antes ] && exit 0
exit $FAIL
