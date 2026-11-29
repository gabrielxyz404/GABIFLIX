#!/bin/bash
# $1 = perfil (tel|tv)  $2 = apk  $3 = rótulo (antes|depois)
# Prova no emulador: quedas de ligação a meio do filme (pendura / corta / apagão de 40 s) com um servidor local (tools/player/queda.py), reposição de áudio e
# legenda depois de refazer, sair do filme com a ligação pendurada, ecrã acordado (pausa longa) e, na TV, o controle remoto (setas, OK, Voltar, menu de legendas).
# Mede também memória / threads / CPU do app a tocar. Nunca publica o app.
set -x
PKG=io.github.gabrielxyz404.gabiflix
P=${1:-tel}; APK=${2}; L=${3:-depois}
OUT=shots; mkdir -p $OUT
RES=$OUT/resultado-$P-$L.txt; : > $RES
UI=tools/android-subs-test/ui.py
BASE=http://10.0.2.2:8000
adb install -r "$APK" || exit 1
adb root >/dev/null 2>&1; sleep 3
if [ "$P" = tel ]; then adb shell wm size 1080x2400; adb shell wm density 420; fi
adb shell settings put global hide_error_dialogs 1
adb shell settings put secure immersive_mode_confirmations confirmed
adb shell pm disable-user --user 0 com.google.android.apps.nexuslauncher >/dev/null 2>&1
adb logcat -G 16M
{ echo "perfil=$P versao=$L"; adb shell getprop ro.build.version.sdk; adb shell wm size; adb shell grep MemTotal /proc/meminfo; adb shell getprop ro.product.cpu.abi; } | tr -d '\r' >> $RES
say() { echo "$*" | tee -a $RES; }
snap() { adb exec-out screencap -p > "$OUT/$L-$P-$1.png"; }
dump() { adb shell uiautomator dump /sdcard/u.xml >/dev/null 2>&1; adb shell cat /sdcard/u.xml 2>/dev/null; }
resumed() { adb shell dumpsys activity activities | grep -m1 -E "mResumedActivity|ResumedActivity" | tr -d '\r'; }
inplayer() { resumed | grep -q PlayerActivity; }
pidapp() { adb shell pidof $PKG | tr -d '\r' | awk '{print $1}'; }
now() { date +%s.%N; }
start_server() {
  pkill -f tools/player/queda.py; sleep 1; rm -f /tmp/queda.log
  RATE_KBPS=${RATE:-250} FAIL_AT=${FAILAT:-6000000} OUT_S=40 LOG=/tmp/queda.log nohup python3 tools/player/queda.py /tmp/media 8000 >/tmp/queda.out 2>&1 &
  sleep 2; curl -sI http://127.0.0.1:8000/ok.mp4 | head -1
}
open_player() {   # $1 = arquivo; resto = extras (--es chave valor)
  local f=$1; shift
  adb shell am force-stop $PKG; sleep 1; adb shell pm clear $PKG >/dev/null; adb logcat -c
  if [ "$P" = tel ]; then adb shell am start -n $PKG/.PlayerActivity --es url "$BASE/$f" --esa subs "$BASE/film.srt" --es gfTrace 1 --es gfRx 1 "$@"
  else adb shell am start -n $PKG/.tv.TvHomeActivity --es gfTestUrl "$BASE/$f" --es gfTestSubs "$BASE/film.srt" --es gfTrace 1 --es gfRx 1 "$@"; fi
}
tst() { adb shell am broadcast -a io.github.gabrielxyz404.gabiflix.TEST -p $PKG --es cmd "$1" --es val "${2:-0}" >/dev/null 2>&1; }
estado() { tst estado; sleep 1.2; adb logcat -d | grep "ESTADO tempo" | tail -1 | sed 's/.*ESTADO/ESTADO/'; }
lastpos() { adb logcat -d | grep -E "GabiFlixPlayer.*pos [0-9]+ spu" | tail -1 | sed 's/.* pos \([0-9]*\) spu.*/\1/'; }
alive_log() { while true; do echo "$(now) $(resumed | sed 's/.*\(io\.github[^ ]*\).*/\1/')" >> $OUT/vivo-$1.txt; sleep 2; done; }
# caso NOME ARQUIVO SEGUNDOS [extras...]
caso() {
  local name=$1 f=$2 secs=$3; shift 3
  start_server; open_player $f "$@"
  rm -f $OUT/vivo-$name.txt; alive_log $name & local lp=$!
  local t0=$(date +%s)
  [ -n "$HOOK" ] && $HOOK $t0
  while [ $(( $(date +%s) - t0 )) -lt $secs ]; do sleep 2; done
  kill $lp 2>/dev/null
  snap "$name-fim"
  adb logcat -v epoch -d > $OUT/full-$name.txt
  grep -E "GabiFlixPlayer|AudioSync|AUDIOSYNC|libvlc|AndroidRuntime|FATAL|ANR in|am_crash|Skipped [0-9]+ frames" $OUT/full-$name.txt | tail -1500 > $OUT/log-$name.txt
  cp /tmp/queda.log $OUT/servidor-$name.txt 2>/dev/null
  local still=no; inplayer && still=sim
  local subs_dep=$(awk '/recuperação: reposto/ {f=1; n=0} f && /legenda do app: tempo/ {n++} END {print n+0}' $OUT/full-$name.txt)
  say "$name: $(python3 tools/android-player-test/analisa.py $OUT/full-$name.txt) | falas_mostradas_depois_de_repor=$subs_dep | player_aberto_no_fim=$still | recuperacoes=$(grep -c 'recuperação: refazendo' $OUT/full-$name.txt) | linhas_fatais=$(grep -cE 'FATAL EXCEPTION|ANR in' $OUT/full-$name.txt)"
  rm -f $OUT/full-$name.txt
  pkill -f tools/player/queda.py
}
HOOK=

# ---------- 1) controle: sem falha; memória, threads e CPU do app a tocar ----------
perf_hook() {
  sleep 20; local pid=$(pidapp)
  local a=$(adb shell cat /proc/$pid/stat | awk '{print $14+$15}')
  sleep 15
  local b=$(adb shell cat /proc/$pid/stat | awk '{print $14+$15}')
  sleep 15
  local c=$(adb shell cat /proc/$pid/stat | awk '{print $14+$15}')
  sleep 15
  local d=$(adb shell cat /proc/$pid/stat | awk '{print $14+$15}')
  say "perf: cpu_jiffies_em_3_janelas_de_15s=$((b-a)),$((c-b)),$((d-c))"
  local pss=$(adb shell dumpsys meminfo $PKG | grep -E "TOTAL PSS|TOTAL  " | head -1 | tr -s ' ')
  local th=$(adb shell ls /proc/$pid/task | wc -l)
  say "perf: cpu_jiffies_em_20s=$((b-a)) threads=$th meminfo: $pss"
  adb shell dumpsys meminfo $PKG > $OUT/meminfo-$L-$P.txt
  snap controle-tocando
}
HOOK=perf_hook caso controle ok.mp4 85
HOOK=

# ---------- 2) a ligação PENDURA (o servidor deixa de enviar sem fechar) + reposição do áudio e da legenda ----------
restore_hook() {
  sleep 10; tst audionext; sleep 6
  say "pendura: antes da queda: $(estado)"; snap pendura-antes-da-queda
  sleep 45; snap pendura-parado
  sleep 50
  say "pendura: depois da queda: $(estado)"; snap pendura-depois
}
HOOK=restore_hook caso pendura pendura.mp4 125
HOOK=

# ---------- 3) a ligação é FECHADA a meio (o libVLC diz "terminou") ----------
corta_hook() { sleep 70; snap corta-70s; }
HOOK=corta_hook caso corta corta.mp4 110
HOOK=

# ---------- 3b) arquivo cortado (o libVLC diz "terminou" aos ~45 s de 5 min): não pode fechar o player nem marcar o filme como visto ----------
sessao() { adb shell cat /data/data/$PKG/shared_prefs/gf-last-session.xml 2>/dev/null | tr -d '\r' | tr '\n' ' ' | cut -c1-300; }
trunca_hook() { sleep 100; say "trunca: sessao guardada (ended=true seria 'visto'): $(sessao)"; snap trunca-100s; }
if [ "$P" = tel ]; then HOOK=trunca_hook caso trunca trunca.mp4 105 --es type movie --es id tt0000001
else HOOK=trunca_hook caso trunca trunca.mp4 105; fi
HOOK=

# ---------- 4) apagão de 40 s (nenhuma ligação responde) ----------
HOOK= caso queda queda.mp4 150

# ---------- 5) sair do filme com a ligação pendurada: a tela não pode travar ----------
back_hook() {
  sleep 48
  local t=$(now)
  adb shell input keyevent KEYCODE_BACK
  local out=""
  for i in $(seq 1 80); do
    if ! inplayer; then out=$(awk "BEGIN{print $(now) - $t}"); break; fi
    sleep 0.25
  done
  say "sair-pendurado: saiu do player ${out:-NAO_SAIU_EM_20s} s depois do Voltar"
  sleep 4
  adb logcat -d | grep -E "ANR in|Skipped [0-9]+ frames|libVLC solto" | tail -5 | sed 's/^/sair-pendurado: log: /' | tee -a $RES
}
HOOK=back_hook caso sair pendura.mp4 80

# ---------- 6) ecrã acordado: pausa longa solta o ecrã (teste com 12 s), tocar volta a prender ----------
hold() { adb shell dumpsys window | grep -i -m1 "mHoldScreenWindow" | tr -d '\r' | sed 's/^ *//'; }
holdlocks() { adb shell dumpsys power | grep -E "SCREEN_BRIGHT_WAKE_LOCK|SCREEN_DIM_WAKE_LOCK|FULL_WAKE_LOCK" | tr -d '\r' | head -3; }
tela_hook() {
  sleep 18; say "ecra: tocando: $(hold) | $(holdlocks | tr '\n' ' ')"
  adb shell input keyevent KEYCODE_MEDIA_PAUSE; sleep 5; say "ecra: pausado ha 5 s: $(hold)"
  sleep 20; say "ecra: pausado ha 25 s (a versao nova solta aos 12 s): $(hold) | $(holdlocks | tr '\n' ' ')"
  adb shell input keyevent KEYCODE_MEDIA_PLAY; sleep 4; say "ecra: tocando de novo: $(hold)"
  adb shell input keyevent KEYCODE_BACK; sleep 1; adb shell input keyevent KEYCODE_BACK; sleep 3
  say "ecra: depois de sair: $(hold) | $(resumed)"
}
HOOK=tela_hook caso ecra ok.mp4 70 --es gfPauseScreenSec 12
HOOK=

# ---------- 7) audio lembrado por filme: escolhe a 2a faixa, sai, abre de novo e confere ----------
audio_hook() {
  sleep 14; tst audionext; sleep 3; say "audio-memoria: 1a abertura depois de escolher: $(estado)"
  adb shell input keyevent KEYCODE_BACK; sleep 1; adb shell input keyevent KEYCODE_BACK; sleep 3
}
HOOK=audio_hook caso audio1 ok.mp4 26
# segunda abertura SEM limpar os dados do app (a memória está nas preferências)
start_server
adb shell am force-stop $PKG; sleep 1; adb logcat -c
if [ "$P" = tel ]; then adb shell am start -n $PKG/.PlayerActivity --es url "$BASE/ok.mp4" --esa subs "$BASE/film.srt" --es gfTrace 1 --es gfRx 1
else adb shell am start -n $PKG/.tv.TvHomeActivity --es gfTestUrl "$BASE/ok.mp4" --es gfTestSubs "$BASE/film.srt" --es gfTrace 1 --es gfRx 1; fi
sleep 22
say "audio-memoria: 2a abertura: $(estado) | $(adb logcat -d | grep -c 'áudio: voltou à faixa guardada') reposicao(oes)"
snap audio-2a-abertura
adb shell input keyevent KEYCODE_BACK; sleep 1; adb shell input keyevent KEYCODE_BACK; sleep 2
pkill -f tools/player/queda.py

# ---------- 8) TV: controle remoto ----------
if [ "$P" = tv ]; then
  start_server; open_player ok.mp4
  sleep 22
  p0=$(lastpos); adb shell input keyevent DPAD_RIGHT; sleep 2.5; p1=$(lastpos)
  say "dpad: direita: pos $p0 -> $p1 (esperado ~ +10000 mais o tempo que passou)"
  adb shell input keyevent DPAD_LEFT; sleep 2.5; p2=$(lastpos)
  say "dpad: esquerda: pos $p1 -> $p2 (esperado ~ -10000 mais o tempo que passou)"
  adb shell input keyevent DPAD_CENTER; sleep 2; say "dpad: OK pausa: $(estado)"; snap dpad-pausado
  adb shell input keyevent DPAD_CENTER; sleep 2; say "dpad: OK toca: $(estado)"
  # controles: baixo mostra (foco no play); baixo, baixo chega nos botoes de baixo; direita ate "Legendas"
  adb shell input keyevent DPAD_DOWN; sleep 0.8; adb shell input keyevent DPAD_DOWN; sleep 0.8; adb shell input keyevent DPAD_DOWN; sleep 0.8
  opened=NAO
  for t in $(seq 1 8); do
    f=$(dump | python3 $UI focus); echo "foco: $f" >> $OUT/dpad-foco.txt
    case "$f" in Legendas*) adb shell input keyevent DPAD_CENTER; sleep 2; opened=SIM; break;; *) adb shell input keyevent DPAD_RIGHT; sleep 0.5;; esac
  done
  say "dpad: menu de legendas aberto=$opened; textos: $(dump | python3 $UI texts | tr '\n' '|' | cut -c1-300)"; snap dpad-menu-legendas
  adb shell input keyevent DPAD_DOWN; sleep 0.5; adb shell input keyevent DPAD_DOWN; sleep 0.5
  adb shell input keyevent KEYCODE_BACK; sleep 2
  if inplayer; then say "dpad: Voltar no menu: continua no player (fechou so o menu); textos: $(dump | python3 $UI texts | tr '\n' '|' | cut -c1-120)"; else say "dpad: FALHA: Voltar no menu saiu do player"; fi
  adb shell input keyevent DPAD_DOWN; sleep 1
  adb shell input keyevent KEYCODE_BACK; sleep 1.5
  if inplayer; then say "dpad: 1o Voltar com controles esconde os controles (continua no player)"; else say "dpad: 1o Voltar saiu do player"; fi
  adb shell input keyevent KEYCODE_BACK; sleep 2.5
  if inplayer; then say "dpad: FALHA: 2o Voltar nao saiu"; else say "dpad: 2o Voltar saiu do player: $(resumed)"; fi
  adb logcat -d | grep -E "GabiFlixPlayer|AndroidRuntime" | tail -300 > $OUT/log-dpad.txt
  pkill -f tools/player/queda.py
fi
say "FIM"
exit 0
