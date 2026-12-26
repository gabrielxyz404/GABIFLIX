#!/bin/bash
# $1 = tel  $2 = apk  $3 = rótulo (pip30, pip34, tablet34)
# Prova no emulador da JANELA PEQUENA (picture-in-picture): Início com o filme a andar, botão do canto, legendas, os três botões da janela, ecrã apagado,
# voltar ao ecrã inteiro, fechar (o leitor acaba e o ponto fica guardado), episódio seguinte dentro da janela, e em pausa não abre janela nenhuma.
set -x
PKG=io.github.gabrielxyz404.gabiflix
P=${1:-tel}; APK=${2}; L=${3:-depois}
OUT=shots; mkdir -p $OUT
RES=$OUT/resultado-$P-$L.txt; : > $RES
UI=tools/android-subs-test/ui.py
BASE=http://10.0.2.2:8000
BASES="Teste=$BASE/a1,Outro=$BASE/a2"   # sem "|": a linha de comandos do adb o trataria como pipe
adb install -r "$APK" || exit 1
adb root >/dev/null 2>&1; sleep 3
if [ "$P" = tel ]; then adb shell wm size 1080x2400; adb shell wm density 420; fi
adb shell settings put global hide_error_dialogs 1
adb shell settings put secure immersive_mode_confirmations confirmed
adb logcat -G 16M
say() { echo "$*" | tee -a $RES; }
snap() { adb exec-out screencap -p > "$OUT/$L-$P-$1.png"; }
dump() { adb shell uiautomator dump /sdcard/u.xml >/dev/null 2>&1; adb shell cat /sdcard/u.xml 2>/dev/null; }
resumed() { adb shell dumpsys activity activities | grep -m1 -E "mResumedActivity|ResumedActivity" | tr -d '\r'; }
inplayer() { resumed | grep -q PlayerActivity; }
tst() { adb shell am broadcast -a io.github.gabrielxyz404.gabiflix.TEST -p $PKG --es cmd "$1" --es val "${2:-0}" >/dev/null 2>&1; }
glog() { adb logcat -d | grep -E "GabiFlixPlayer"; }
has() { glog | grep -c "$1"; }
prefs() { adb shell cat /data/data/$PKG/shared_prefs/$1.xml 2>/dev/null | tr -d '\r' | tr '\n' ' ' | cut -c1-700; }
start_server() {
  pkill -f tools/player/episodios.py; sleep 1; rm -f /tmp/ep.log
  RATE_KBPS=${RATE:-250} FAIL_AT=${FAILAT:-6000000} LOG=/tmp/ep.log nohup python3 tools/player/episodios.py /tmp/media 8000 >/tmp/ep.out 2>&1 &
  sleep 2; curl -s http://127.0.0.1:8000/a1/stream/series/ttep01:1:1.json | head -c 120; echo
}
# open_ep ARQUIVO TIPO IDVIDEO N [extras...]   (N = número do episódio, para o nome da fonte atual)
open_ep() {
  local f=$1 t=$2 vid=$3 n=$4; shift 4
  adb shell am force-stop $PKG; sleep 1; adb shell pm clear $PKG >/dev/null; adb logcat -c
  local ex="--es gfBases $BASES --es gfMetaBase $BASE/a1 --es gfSrcAddon Teste --es gfSrcName [RD+]_Teste_1080p --es gfSrcFile Show.S01E0$n.1080p.WEB-DL.DDP5.1.x265-NTb.mkv --es gfSrcTitle 1.0GB --es gfFlowMinLenMs 60000 --es gfTrace 1 --es gfRx 1"
  if [ "$P" = tel ]; then adb shell am start -n $PKG/.PlayerActivity --es url "$BASE/$f" --esa subs "$BASE/film.srt" --es type $t --es id $vid --es title "Teste_T1_E$n" $ex "$@"
  else adb shell am start -n $PKG/.tv.TvHomeActivity --es gfTestUrl "$BASE/$f" --es gfTestSubs "$BASE/film.srt" --es gfTestType $t --es gfTestId $vid --es gfTestTitle "Teste_T1_E$n" $ex "$@"; fi
}
waitlog() { local pat=$1 max=$2 i=0; while [ $i -lt $max ]; do [ "$(has "$pat")" -gt 0 ] && return 0; sleep 1; i=$((i+1)); done; return 1; }
finish_case() { adb logcat -v epoch -d | grep -E "GabiFlixPlayer|AndroidRuntime|FATAL|ANR in" | tail -1200 > $OUT/log-$1-$P.txt; cp /tmp/ep.log $OUT/servidor-$1-$P.txt 2>/dev/null; }
fatais() { adb logcat -d | grep -cE 'FATAL EXCEPTION|ANR in'; }

adb shell input keyevent KEYCODE_WAKEUP
# o comando de teste pode chegar enquanto a janela ainda se refaz (mudança de tamanho/rotação): repete até aparecer no log
seek255() { sleep 14; for k in 1 2 3 4; do tst seek 255; sleep 2; [ "$(has "ação do usuário seek")" -gt 0 ] && return 0; done; return 1; }


adb shell settings put system screen_off_timeout 1800000
if [ "$L" = tablet34 ]; then adb shell wm size 1600x2560; adb shell wm density 320; fi
FAIL=0
ok() { if [ "$2" = 1 ]; then say "OK    $1"; else say "FALHA $1"; FAIL=1; fi; }
pinned() { adb shell dumpsys activity activities | tr -d '\r' | grep -c 'mode=pinned.*\|windowingMode=pinned'; }
ispip() { [ "$(pinned)" -gt 0 ] && echo 1 || echo 0; }
pos() { glog | grep -oE 'pos [0-9]+ spu' | tail -1 | grep -oE '[0-9]+' | head -1; }
anda() { local a b; a=$(pos); sleep 5; b=$(pos); say "      posição ${a:-?} -> ${b:-?}"; [ "${b:-0}" -gt $(( ${a:-0} + 1500 )) ] && echo 1 > /tmp/anda || echo 0 > /tmp/anda; }
centro() { adb shell dumpsys activity activities | tr -d '\r' | grep -m1 -oE 'mode=pinned|mBounds=Rect\([0-9]+, [0-9]+ - [0-9]+, [0-9]+\)[^\n]*pinned|mWindowingMode=pinned' >/dev/null
  adb shell dumpsys window windows 2>/dev/null | tr -d '\r' | awk '/Window #.*PlayerActivity/{p=1} p&&/mFrame=|frame=/{print; exit}' | grep -oE 'frame=\[[0-9]+,[0-9]+\]\[[0-9]+,[0-9]+\]|mFrame=\[[0-9]+,[0-9]+\]\[[0-9]+,[0-9]+\]' | head -1 | grep -oE '[0-9]+' | tr '\n' ' ' | awk '{print int(($1+$3)/2), int(($2+$4)/2)}'; }
abre() { start_server; adb shell am force-stop $PKG; sleep 1; adb logcat -c; adb shell am start -n $PKG/.MainActivity >/dev/null; sleep 8
  local f=$1 t=$2 vid=$3
  adb shell am start -n $PKG/.PlayerActivity --es url "$BASE/$f" --esa subs "$BASE/film.srt" --es type $t --es id $vid --es title "Teste" --es gfBases $BASES --es gfMetaBase $BASE/a1 --es gfSrcAddon Teste --es gfSrcName Teste_1080p --es gfSrcFile Show.S01E01.1080p.WEB-DL.DDP5.1.x265-NTb.mkv --es gfFlowMinLenMs 60000 --es gfTrace 1 --es gfRx 1 >/dev/null
  waitlog "primeiro_quadro" 40; sleep 8; }
adb shell pm clear $PKG >/dev/null

if [ -n "$SO7" ]; then   # ramo pip-run-so7*: só o botão com a app por trás, muitas vezes, com o estado das tarefas
  for n in 1 2 3 4 5 6 7 8; do
    [ $((n % 2)) = 0 ] && { adb shell input keyevent HOME; sleep 2; }
    abre ep1.mp4 movie tt0000009; say "--- $n antes: $(adb shell dumpsys activity activities | tr -d '\r' | grep -E '^ *\* Hist|topResumed' | sed 's/  */ /g' | cut -c1-120 | tr '\n' '|')"
    tst pip; sleep 4; say "$n depois: $(adb shell dumpsys activity activities | tr -d '\r' | grep -E '^ *\* Hist|topResumed' | sed 's/  */ /g' | cut -c1-120 | tr '\n' '|')"
    ok "$n botão: janela pequena por cima da app" $(( $(ispip) * $(adb shell dumpsys activity activities | grep -i "resumedactivity" | grep -c -m1 MainActivity) ))
  done
  adb logcat -d | grep -iE 'ActivityTaskManager|lowmemory|am_|has died' | tail -200 > $OUT/sistema.txt
  exit 0
fi
if [ -n "$FECHA" ]; then   # ramo pip-run-fecha*: fechar a janela muitas vezes; quanto tempo passa entre ela sair do ecrã e o leitor acabar
  W=$(adb shell wm size | tail -1 | grep -oE '[0-9]+x[0-9]+'); X=${W%x*}; Y=${W#*x}
  for n in 1 2 3 4 5 6 7 8; do
    abre ep1.mp4 movie tt0000009; adb shell input keyevent HOME; sleep 4
    adb shell "input swipe $(centro) $((X/2)) $((Y-160)) 1500; echo GFSWIPE | log -t GabiFlixPlayer"
    for k in $(seq 1 30); do e="$(ispip)$(adb shell dumpsys activity activities | grep -c 'Hist.*PlayerActivity')"; say "$n: t=$(adb shell date +%s.%N | cut -c7-14) janela/leitor=$e"; [ "$e" = 00 ] && break; sleep 0.3; done
    glog | grep 'GFSWIPE\|janela pequena\|ciclo: on\|pos ' | tail -8 | cut -c1-150 | tee -a "$RES"
    ok "$n fechar a janela fecha o leitor" $([ "$e" = 00 ] && echo 1 || echo 0)
  done
  exit 0
fi
# 1) o botão no canto
abre ep1.mp4 movie tt0000009
adb shell input tap 700 500; sleep 1; snap 1-botao
# 2) Início com o filme a andar
adb shell input keyevent HOME; sleep 4; snap 2-inicio
ok "Início: abre a janela pequena" $(ispip); anda; ok "o filme continua a andar na janela" $(cat /tmp/anda)
tst seek 100; sleep 5; snap 3-legenda
# 3) os botões da janela
cmdpip() { adb shell am broadcast -a $PKG.PIP -p $PKG --ei k $1 >/dev/null; sleep 2; }
cmdpip 0; anda; ok "o botão de pausa pára o filme" $((1 - $(cat /tmp/anda)))
cmdpip 0; anda; ok "o botão de tocar continua" $(cat /tmp/anda)
a=$(pos); cmdpip 1; sleep 1; b=$(pos); say "      avançar 10 s: $a -> $b"; ok "avançar 10 s" $([ "${b:-0}" -gt $(( ${a:-0} + 9000 )) ] && echo 1 || echo 0)
# 4) ecrã apagado e aceso
adb shell input keyevent KEYCODE_SLEEP; sleep 3; anda; ok "com o ecrã apagado fica em pausa" $((1 - $(cat /tmp/anda)))
adb shell input keyevent KEYCODE_WAKEUP; sleep 1; adb shell wm dismiss-keyguard; sleep 5; anda; ok "ao acender continua, na janela" $(( $(cat /tmp/anda) * $(ispip) ))
# 5) voltar ao ecrã inteiro (tocar na janela e no meio)
c=$(centro); say "      centro da janela: $c"; adb shell input tap $c; sleep 1; adb shell input tap $(centro); sleep 5; snap 5-inteiro
ok "voltou ao ecrã inteiro" $(( (1 - $(ispip)) * $(inplayer && echo 1 || echo 0) )); anda; ok "continua a andar no ecrã inteiro" $(cat /tmp/anda)
# 6) fechar a janela: arrastar para baixo
adb shell input keyevent HOME; sleep 4; c=$(centro); W=$(adb shell wm size | tail -1 | grep -oE '[0-9]+x[0-9]+'); X=${W%x*}; Y=${W#*x}
for alvo in 60 160 260; do [ "$(ispip)" = 0 ] && break; adb shell input swipe $(centro) $((X/2)) $((Y-alvo)) 1500; sleep 4; done; snap 6-fechada
ok "fechar a janela fecha o leitor" $([ "$(adb shell dumpsys activity activities | grep -c 'Hist.*PlayerActivity')" = 0 ] && echo 1 || echo 0)
say "      ponto guardado: $(prefs gf-last-session | grep -oE 'name="time" value="[0-9]+"')"
ok "o ponto ficou guardado" $([ "$(prefs gf-last-session | grep -oE 'name="time" value="[0-9]+"' | grep -oE '[0-9]+')" -gt 90000 ] && echo 1 || echo 0)
finish_case 1
# 7) o botão: a app fica por trás e dá para continuar a escolher
abre ep1.mp4 movie tt0000009; tst pip; sleep 4; snap 7-app
ok "botão: janela pequena por cima da app" $(( $(ispip) * $(adb shell dumpsys activity activities | grep -i "resumedactivity" | grep -c -m1 MainActivity) )); anda; ok "continua a andar por cima da app" $(cat /tmp/anda)
# 8) em pausa, o Início não abre janela
abre ep1.mp4 movie tt0000009; adb shell input keyevent KEYCODE_MEDIA_PAUSE; sleep 2; adb shell input keyevent HOME; sleep 4
ok "em pausa, o Início não abre a janela" $((1 - $(ispip)))
finish_case 2
# 9) o episódio seguinte abre dentro da janela
abre ep1.mp4 series ttep01:1:1; tst seek 200; waitlog "igual=Teste" 30; adb shell input keyevent HOME; sleep 3; tst seek 240
waitlog "tocando ttep01:1:2" 40; sleep 15; snap 8-episodio2
ok "o episódio 2 toca na mesma janela" $(( $(ispip) * $(has 'tocando ttep01:1:2') )); anda; ok "o episódio 2 anda" $(cat /tmp/anda)
c=$(centro); adb shell input tap $c; sleep 1; adb shell input tap $(centro); sleep 5; snap 9-episodio2-inteiro
ok "o episódio 2 volta ao ecrã inteiro" $(( (1 - $(ispip)) * $(inplayer && echo 1 || echo 0) ))
finish_case 3
say "fatais=$(fatais)"; [ "$(fatais)" = 0 ] || FAIL=1
[ "$FAIL" = 0 ] && say "TUDO OK" || say "HOUVE FALHAS"
exit 0
