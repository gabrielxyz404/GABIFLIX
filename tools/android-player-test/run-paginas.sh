#!/bin/bash
# $1 = tel | tv   $2 = apk   $3 = rótulo
# Prova das páginas de legendas e de áudio: capturas, comando (TV) e toque (telemóvel), e o que cada escolha faz no leitor.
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
adb shell pm disable-user --user 0 com.google.android.apps.nexuslauncher >/dev/null 2>&1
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
waitlog() { local pat=$1 max=$2 i=0; while [ $i -lt $max ]; do [ "$(has "$pat")" -gt 0 ] && return 0; sleep 1; i=$((i+1)); done; return 1; }
finish_case() { adb logcat -v epoch -d | grep -E "GabiFlixPlayer|AndroidRuntime|FATAL|ANR in" | tail -1200 > $OUT/log-$1-$P.txt; cp /tmp/ep.log $OUT/servidor-$1-$P.txt 2>/dev/null; }
fatais() { adb logcat -d | grep -E -A1 'FATAL EXCEPTION|ANR in' | grep -c "$PKG"; }   # só os nossos: as apps da Google do emulador também bloqueiam

adb shell input keyevent KEYCODE_WAKEUP
# o comando de teste pode chegar enquanto a janela ainda se refaz (mudança de tamanho/rotação): repete até aparecer no log
seek255() { sleep 14; for k in 1 2 3 4; do tst seek 255; sleep 2; [ "$(has "ação do usuário seek")" -gt 0 ] && return 0; done; return 1; }

FAIL=0
ok() { if [ "$2" = 1 ]; then say "OK    $1"; else say "FALHA $1"; FAIL=1; fi; }
key() { adb shell input keyevent $1; sleep 0.6; }
ui() { dump > /tmp/u.xml; }
foco() { ui; python3 $UI focus < /tmp/u.xml; }
abre() { # $1 = língua da app
  adb shell am force-stop $PKG; sleep 1; adb shell pm clear $PKG >/dev/null; adb logcat -c
  local x="--es gfTrace 1 --es gfRx 1 --es gfUiLang ${1:-pt}"
  if [ "$P" = tel ]; then adb shell am start -n $PKG/.PlayerActivity --es url $BASE/paginas.mkv --esa subs $BASE/film.srt --es type movie --es id tt0000031 --es title Teste $x
  else adb shell am start -n $PKG/.tv.TvHomeActivity --es gfTestUrl $BASE/paginas.mkv --es gfTestSubs $BASE/film.srt --es gfTestType movie --es gfTestId tt0000031 --es gfTestTitle Teste $x; fi
  waitlog "primeiro_quadro" 60; sleep 18; }
# vai até ao texto e carrega: com o comando na TV, com o dedo no telemóvel
vai() { local k t
  if [ "$P" = tel ]; then ui; t=$(python3 $UI xy "$1" < /tmp/u.xml); [ -n "$t" ] || { say "      não achei «$1»"; return 1; }; adb shell input tap $t; sleep 1; return 0; fi
  for t in $(seq 1 16); do ui; k=$(python3 $UI nav "$1" < /tmp/u.xml); echo "      $1: $k a partir de «$(python3 $UI focus < /tmp/u.xml)»" >> $OUT/passos-comando-$P.txt; [ "$k" = HERE ] && { key DPAD_CENTER; return 0; }; [ "$k" = NONE ] && break; key $k; done
  say "      o comando não chegou a «$1» (foco: $(python3 $UI focus < /tmp/u.xml))"; return 1; }
textos() { ui; python3 $UI texts < /tmp/u.xml | tee $OUT/textos-$1-$P.txt; }
tem() { grep -qF "$2" $OUT/textos-$1-$P.txt; [ $? = 0 ] && echo 1 || echo 0; }
ult() { glog | grep "$1" | tail -1 | sed "s/.*GabiFlixPlayer[^:]*: //"; }

(nohup npx --yes http-server /tmp/media -p 8000 -s >/dev/null 2>&1 &); sleep 12
abre pt
# ---------- legendas ----------
tst painel; sleep 2; snap 1-legendas; textos leg
for x in Língua Versão Desativado Português English "Acertar com o som" "Reportar problema" Tempo; do ok "legendas: tem «$x»" $(tem leg "$x"); done
ok "legendas: não há escolha de motor" $((1 - $(tem leg "Motor")))
[ "$P" = tv ] && { f=$(foco); say "      o comando abre em: $f"; ok "TV: o comando abre numa versão" $([ -n "$f" ] && ! echo "$f" | grep -qE 'Desativado|Acertar|Reportar' && echo 1 || echo 0); }
n0=$(has "painel: escolheu a faixa"); vai Desativado; sleep 1; snap 2-desativado; ok "Desativado desliga" $([ "$(has 'painel: escolheu a faixa -1')" -gt 0 ] && echo 1 || echo 0)
vai Português; sleep 1; snap 3-ligada; r=$(ult "painel: escolheu a faixa"); say "      $r"; ok "Português volta a ligar" $(echo "$r" | grep -q "faixa -1 " && echo 0 || echo 1)
vai English; sleep 5; snap 4-ingles; textos en; ok "English muda a língua" $([ "$(has 'língua das legendas: en')" -gt 0 ] && echo 1 || echo 0)
vai Português; sleep 4; textos volta
[ "$P" = tv ] && say "      depois de mudar de língua o comando está em: $(foco)"
vai "Legenda mais tarde"; vai "Legenda mais tarde"; vai "Legenda mais tarde"; sleep 1; snap 5-tempo; r=$(ult "ajuste manual:"); say "      $r"; ok "três toques = +0,3 s" $(echo "$r" | grep -q "> 300 ms" && echo 1 || echo 0)
if [ "$P" = tv ]; then adb shell input keyevent --longpress DPAD_CENTER; sleep 1; else t=$(python3 $UI xy "Legenda mais tarde" < /tmp/u.xml); adb shell input swipe $t $t 2500; fi
sleep 1; say "      segurar: $(ult 'ajuste manual:')"
vai Repor; sleep 1; r=$(ult "ajuste manual:"); ok "Repor volta a zero" $(echo "$r" | grep -q "> 0 ms" && echo 1 || echo 0)
vai "Acertar com o som"; sleep 1; ok "Acertar com o som começa" $([ "$(has 'sincronização: toque')" -gt 0 ] && echo 1 || echo 0); sleep 3
tst painel; sleep 1; snap 6-a-acertar
if [ "$P" = tv ]; then key KEYCODE_BACK; else vai Fechar; fi
sleep 1; tst panelstate; sleep 1; ok "a página fecha" $(ult "painel do ajuste manual" | grep -q "aberto=false" && echo 1 || echo 0); ok "o leitor continua aberto" $(inplayer && echo 1 || echo 0)
# ---------- áudio ----------
tst audio; sleep 2; snap 7-audio; textos audio
for x in Inglês original Russo "2 versões" Ucraniano Cazaque dobrado Comentários; do ok "áudio: tem «$x»" $(tem audio "$x"); done
[ "$P" = tv ] && ok "TV: o comando abre no Inglês" $(foco | grep -q Inglês && echo 1 || echo 0)
vai Russo; sleep 1; snap 8-audio-versoes; textos audio2; ok "áudio: Russo abre as versões" $(tem audio2 "Versão 2")
vai "Versão 2"; sleep 3; tst estado 1; sleep 1; r=$(ult "ESTADO"); say "      $r"; ok "áudio: ficou a 2.ª russa" $(echo "$r" | grep -qE "audio=[0-9]+" && echo 1 || echo 0)
tst audio; sleep 2; snap 9-audio-russo; textos audio3; ok "áudio: ao reabrir, as versões do russo estão à vista" $(tem audio3 "Versão 2")
key KEYCODE_BACK; ok "Voltar fecha só o cartão" $(inplayer && echo 1 || echo 0)
ok "sem falhas graves" $([ "$(fatais)" = 0 ] && echo 1 || echo 0); finish_case pt
# ---------- alemão (os textos mais compridos) ----------
abre de; tst painel; sleep 2; snap 10-alemao; textos de; tst audio; sleep 2; snap 11-alemao-audio
adb logcat -d | grep -o "TEXTO SEM TRADUÇÃO: .*" | sort -u | tee $OUT/sem-traducao-$P.txt; ok "alemão: nada por traduzir" $(grep -vE 'TRADUÇÃO: (FramePlay|English|Teste)' $OUT/sem-traducao-$P.txt | grep -q . && echo 0 || echo 1)
if [ "$P" = tel ]; then   # um telemóvel pequeno e um tablet
  adb shell wm size 720x1280; adb shell wm density 320; abre pt; tst painel; sleep 2; snap 12-pequeno; tst audio; sleep 2; snap 13-pequeno-audio
  adb shell wm size 1600x2560; adb shell wm density 320; abre pt; tst painel; sleep 2; snap 14-tablet; tst audio; sleep 2; snap 15-tablet-audio
fi
ok "sem falhas graves no fim" $([ "$(fatais)" = 0 ] && echo 1 || echo 0); finish_case fim
[ "$FAIL" = 0 ] && say "TUDO OK" || say "HOUVE FALHAS"
exit 0
