#!/bin/bash
# Prova no app real (macOS, VLCKit) do PRÓXIMO EPISÓDIO automático e da FONTE DE RESERVA, com tools/player/episodios.py (faz de addons de fontes e de fichas).
# Uso: prova-episodios.sh <FramePlay.app> <pasta de saída>     (o vídeo ok.mp4 está em /tmp/qv; servidor em 127.0.0.1:11490)
set -u
APP="$1"; OUT="$2"
mkdir -p "$OUT"
BIN="$APP/Contents/MacOS/FramePlay"
LOG=/tmp/frameplay-player.log
SLOG=/tmp/ep.log
BASE=http://127.0.0.1:11490
FAIL=0
note() { echo "$(date +%s) $*" | tee -a "$OUT/passos.txt"; }
shot() { screencapture -x "$OUT/$1.png" || true; note "foto $1"; }
cmd() { echo "$1" > /tmp/gf-cmd; sleep "${2:-1.5}"; }
allow() { for k in 1 2 3 4; do osascript -e 'tell application "System Events" to tell process "UserNotificationCenter" to click button "Allow" of window 1' >> "$OUT/allow.log" 2>&1 && break; sleep 2; done; }
waitlog() { local n=$(( $2 * 2 )); for i in $(seq 1 $n); do grep -q -E "$1" "$LOG" 2>/dev/null && return 0; sleep 0.5; done; note "TEMPO ESGOTADO esperando: $1"; return 1; }
afirm() { if [ "$2" = "1" ]; then note "OK: $1"; else note "FALHA: $1"; FAIL=1; fi; }
server() {  # $1 = FAIL_AT
  pkill -f tools/player/episodios.py 2>/dev/null; sleep 1; rm -f $SLOG
  BASE=$BASE RATE_KBPS=${RATE:-500} FAIL_AT=$1 LOG=$SLOG nohup python3 tools/player/episodios.py /tmp/qv 11490 > /tmp/ep.out 2>&1 &
  sleep 2
}
# launch ARQUIVO IDVIDEO N   (N = número do episódio que toca, para o nome da fonte atual)
launch() {
  local f=$1 vid=$2 n=$3
  pkill -x FramePlay 2>/dev/null; sleep 2
  rm -f "$LOG" /tmp/gf-cmd
  defaults delete io.github.gabrielxyz404.gabiflix 2>/dev/null; defaults delete FramePlay 2>/dev/null
  note "=== $f $vid"
  "$BIN" --gf-test-play "$BASE/$f" - --gf-test-ep "$vid" "Teste|$BASE/a1,Outro|$BASE/a2" "$BASE/a1" "Show.S01E0$n.1080p.WEB-DL.DDP5.1.x265-NTb.mkv" 60000 --gf-test-sub "$BASE/film.srt" > "$OUT/app-$f.log" 2>&1 &
  allow &
  waitlog "${ESPERA:- estado=5 tempo=[1-9]}" 90 || true
}
state() { cmd flowstate 1; grep "próximo episódio: estado" "$LOG" | tail -1 | sed 's/.*próximo episódio: estado/estado/'; }

# ---------- S) o filme que não chega a abrir: aviso aos 15 s, troca sozinha aos 25 s ----------
if [ "${SO:-}" = arranque ]; then
  abre() { server 99000000; ESPERA="$2" launch "$1" ttep01:1:1 1; }
  abre 'lento.mp4?s=90' "trocou=nao .aviso"; waitlog "não abriu ao fim de 15 s trocou=nao" 5 && afirm "S1: aviso aos 15 s" 1 || afirm "S1: aviso aos 15 s" 0
  sleep 1; shot S1-aviso
  waitlog "trocou=sim .sozinha, mesma resolucao 1080p" 20 && afirm "S1: trocou sozinha" 1 || afirm "S1: trocou sozinha" 0
  waitlog "primeiro quadro" 30 && afirm "S1: a fonte nova toca" 1 || afirm "S1: a fonte nova toca" 0
  sleep 3; shot S1-depois
  abre 'lento.mp4?s=90' "trocou=nao .aviso"; cmd slowkeep 25; afirm "S2: «Continuar» não troca" $(grep -q "trocou=sim" "$LOG" && echo 0 || echo 1)
  abre 'lento.mp4?s=17' "trocou=nao .aviso"; waitlog "FONTE_LENTA abriu ao fim de" 20 && afirm "S3: abriu e o aviso saiu" 1 || afirm "S3: abriu e o aviso saiu" 0
  sleep 12; shot S3-aberto; afirm "S3: não trocou" $(grep -q "trocou=sim" "$LOG" && echo 0 || echo 1)
  abre ep1.mp4 " estado=5 tempo=[1-9]"; sleep 25; afirm "S4: abertura normal, sem aviso" $(grep -q "FONTE_LENTA" "$LOG" && echo 0 || echo 1)
  cp "$LOG" "$OUT/player.log"; pkill -x FramePlay
  [ $FAIL = 0 ] && note "TUDO OK" || note "HOUVE FALHAS"
  exit 0
fi

# ---------- 0) «Saltar abertura» (capítulo do ficheiro) ----------
server 99000000; launch ep1.mp4 ttep01:1:1 1
waitlog "Saltar abertura» à vista" 40 && afirm "0: botão «Saltar abertura» à vista" 1 || afirm "0: botão «Saltar abertura»" 0
sleep 12; shot 0-abertura
cmd skipnow 3; note "0: $(grep 'saltar abertura/resumo' "$LOG" | tail -1 | sed 's/.*saltar/saltar/')"
pkill -x FramePlay 2>/dev/null; sleep 2

# ---------- A) o episódio 1 chega aos créditos: cartão e passa sozinho para o 2 ----------
server 99000000; launch ep1.mp4 ttep01:1:1 1
cmd "seek 255000" 1
waitlog "cartão à vista" 40 && afirm "A: cartão 'Próximo episódio em 10 s' à vista" 1 || afirm "A: cartão à vista" 0
sleep 2; shot A-cartao
note "A: $(grep 'créditos: começam' "$LOG" | tail -1 | sed 's/.*créditos/créditos/')"
waitlog "próximo episódio: tocando ttep01:1:2" 20 && afirm "A: passou sozinho para o episódio 2 com a fonte igual" 1 || afirm "A: passou para o episódio 2" 0
sleep 12; shot A-episodio2
note "A: $(grep 'próximo episódio: tocando' "$LOG" | tail -1 | sed 's/.*próximo/próximo/')"
note "A: servidor: $(grep -E 'ep2' $SLOG | head -2 | tr '\n' '|')"
note "A: $(state)"
pkill -x FramePlay 2>/dev/null; sleep 2

# ---------- B) Cancelar ----------
server 99000000; launch ep1.mp4 ttep01:1:1 1
cmd "seek 255000" 1
waitlog "cartão à vista" 40 || true
sleep 2; cmd flowcancel 2; shot B-cancelado
sleep 14
c=$(grep -c 'próximo episódio: tocando' "$LOG"); r=$(grep 'ep2.mp4 pedido' $SLOG | grep -cv 'range=0-\(0\|131071\|65535\)$')
afirm "B: cancelado: não passou para o 2 (passou $c vez(es); pedidos do 2: $r)" $([ "$c" = 0 ] && echo 1 || echo 0)
afirm "B: o cartão não voltou ($(grep -c 'cartão à vista' "$LOG") vez no total)" $([ "$(grep -c 'cartão à vista' "$LOG")" = 1 ] && echo 1 || echo 0)
pkill -x FramePlay 2>/dev/null; sleep 2

# ---------- C) Ver agora (Return / botão) ----------
server 99000000; launch ep1.mp4 ttep01:1:1 1
cmd "seek 255000" 1
waitlog "cartão à vista" 40 || true
sleep 1; cmd flownow 1
waitlog "próximo episódio: tocando ttep01:1:2" 10 && afirm "C: Ver agora passa já para o episódio 2" 1 || afirm "C: Ver agora" 0
pkill -x FramePlay 2>/dev/null; sleep 2

# ---------- D) sem fonte igual: janela de fontes ----------
server 99000000; launch ep2.mp4 ttep01:1:2 2
cmd "seek 255000" 1
waitlog "cartão à vista" 40 || true
waitlog "sem fonte igual" 20 && afirm "D: sem fonte igual: abre a janela de fontes do episódio 3" 1 || afirm "D: sem fonte igual" 0
pkill -x FramePlay 2>/dev/null; sleep 2

# ---------- E) fonte morta de vez: reserva na mesma posição ----------
server 6000000; launch morre.mp4 ttep01:1:1 1
waitlog "fonte de reserva: trocando" 120 && afirm "E: a fonte morreu e trocou para a de reserva" 1 || afirm "E: troca de fonte" 0
sleep 25; shot E-depois
note "E: $(grep 'fonte de reserva' "$LOG" | tail -3 | sed 's/.*fonte/fonte/' | tr '\n' '|')"
note "E: servidor: $(grep -E 'FALHA|ep1-b' $SLOG | head -4 | tr '\n' '|')"
r=$(python3 tools/player/ttr.py "$LOG" 'fonte de reserva: trocando para'); note "E: tempo da fonte morta até voltar a tocar (alvo <= 45 s): $r"
afirm "E: voltou a tocar em <= 45 s depois de parar" $(echo "$r" | awk '{for(i=1;i<=NF;i++) if($i ~ /^a_tocar_apos=/){split($i,a,"=");v=a[2]+0; print (v>0 && v<=45)?1:0; exit}}')
note "E: tempo depois: $(grep -E ' estado=[0-9]+ tempo=' "$LOG" | tail -1 | sed -E 's/.* tempo=(-?[0-9]+) .*/\1/') ms"
pkill -x FramePlay 2>/dev/null; sleep 2

# ---------- F) link expirado: o addon dá o link novo ----------
server 6000000; launch "expira.mp4?t=1" ttep01:1:1 1
waitlog "o addon deu um link novo" 120 && afirm "F: link renovado pelo addon (sem trocar de fonte)" 1 || afirm "F: link renovado" 0
sleep 20; shot F-depois
lt=$(grep -E ' estado=5 tempo=' "$LOG" | tail -1 | sed -E 's/.* tempo=(-?[0-9]+) .*/\1/'); afirm "F: depois do link novo continua a tocar na mesma posição (${lt:-0} ms, esperado >50000)" $([ "${lt:-0}" -gt 50000 ] && echo 1 || echo 0)
r=$(python3 tools/player/ttr.py "$LOG" 'o addon deu um link novo'); note "F: tempo do link expirado até voltar a tocar (alvo <= 45 s): $r"
afirm "F: voltou a tocar em <= 45 s depois de parar" $(echo "$r" | awk '{for(i=1;i<=NF;i++) if($i ~ /^a_tocar_apos=/){split($i,a,"=");v=a[2]+0; print (v>0 && v<=45)?1:0; exit}}')
note "F: trocou de fonte: $(grep -c 'fonte de reserva: trocando' "$LOG") (0 = correto); tempo: $(grep -E ' estado=[0-9]+ tempo=' "$LOG" | tail -1 | sed -E 's/.* tempo=(-?[0-9]+) .*/\1/') ms"
pkill -x FramePlay 2>/dev/null; sleep 1
cp "$LOG" "$OUT/player.log" 2>/dev/null; cp "$SLOG" "$OUT/servidor.log" 2>/dev/null
pkill -f tools/player/episodios.py 2>/dev/null
[ "$FAIL" = 0 ] && note "TUDO OK" || note "HOUVE FALHAS"
exit 0
