#!/bin/bash
# $1 = apk novo, $2 = apk da main, $3 = tel|tv. «Saltar resumo» e «Saltar abertura» pelos capítulos, e o ponto guardado perto do fim. Nunca publica nada.
PKG=io.github.gabrielxyz404.gabiflix; O=$PWD/shots; mkdir -p $O; FAILS=0; K=$3; URL=http://10.0.2.2:8000/ep.mkv; LEN=720
adb root >/dev/null; sleep 5; adb wait-for-device; adb logcat -G 16M
adb shell settings put global hide_error_dialogs 1; adb shell settings put secure immersive_mode_confirmations confirmed
log() { adb logcat -d -v time; }
ok() { if [ "$2" = 1 ]; then echo "OK    $K: $1" | tee -a $O/r-$K.txt; else echo "FALHA $K: $1" | tee -a $O/r-$K.txt; FAILS=$((FAILS+1)); fi; }
has() { log | grep -qE "$1" && echo 1 || echo 0; }
espera() { for i in $(seq 1 $2); do [ "$(has "$1")" = 1 ] && return; sleep 1; done; }
abre() {
  if [ $K = tv ]; then adb shell am force-stop $PKG; sleep 2; adb logcat -c   # a imagem de TV não tem root: entra-se pelo ecrã inicial
    adb shell "am start -n $PKG/.tv.TvHomeActivity --es gfTestUrl $URL --es gfTestSubs http://10.0.2.2:8000/nada.srt --es gfTestType series --es gfTestId tt0000009:1:1 --es gfTestTitle 'Serie de teste'"; return; fi
  adb shell am force-stop $PKG; sleep 2; adb logcat -c; adb shell "am start -n $PKG/.PlayerActivity --es url $URL --es type series --es id tt0000009:1:1 --es title 'Série de teste  ·  T1 E1' $*"; }
foto() { adb exec-out screencap -p > $O/$K-$1.png; }
salta() {
  if [ $K = tv ]; then adb shell input keyevent 23; return; fi
  python3 - "$(adb shell dumpsys window displays | grep -oE 'cur=[0-9]+x[0-9]+' | head -1)" "$(adb shell wm density | grep -oE '[0-9]+' | tail -1)" <<'PY' > /tmp/xy
import sys,re
w,h=map(int,re.findall(r'\d+',sys.argv[1])); d=int(sys.argv[2])/160
print(int(w*0.96-70*d), int(h-(84+20)*d))
PY
  adb shell input tap $(cat /tmp/xy)
}
adb install -r "$2" >/dev/null; abre; espera 'tempo a andar' 60; sleep 12; foto antes; adb shell am force-stop $PKG
adb install -r "$1" >/dev/null || exit 1
abre; espera 'Saltar resumo. à vista' 40; sleep 5; foto resumo
ok "o botão «Saltar resumo» aparece" $(has 'Saltar resumo. à vista')
salta; espera 'abertura/resumo: .* -> 40 s' 8; ok "salta para o fim do resumo" $(has 'abertura/resumo: .* -> 40 s')
espera 'Saltar abertura. à vista' 20; sleep 5; foto abertura
ok "depois aparece «Saltar abertura»" $(has 'Saltar abertura. à vista')
salta; espera 'abertura/resumo: .* -> 100 s' 8; ok "salta para o fim da abertura" $(has 'abertura/resumo: .* -> 100 s')
sleep 8; foto depois; log > $O/log-$K-1.txt
if [ $K = tel ]; then
# passou dos 92 % mas o genérico só começa aos 690 s: não fica como visto
abre "--el start 655000"; espera 'tempo a andar' 60; sleep 22; adb shell input keyevent 4; sleep 2; adb shell input keyevent 4; sleep 3
X=$(adb shell cat /data/data/$PKG/shared_prefs/gf-last-session.xml); echo "$X" | tee $O/prefs-$K.txt; log > $O/log-$K-2.txt
ok "perto do fim, antes do genérico, não conta como visto" $(echo "$X" | grep -q 'name="ended" value="false"' && echo "$X" | grep -q 'name="credits" value="690000"' && echo 1 || echo 0)
fi
if [ $K = tv ]; then adb shell input keyevent 4; sleep 2; adb shell input keyevent 4; sleep 6; log > $O/log-tv-2.txt; fi   # voltar ao ecrã inicial passa pela fila do progresso
ok "sem quedas" $(cat $O/log-$K-*.txt | grep -qE 'FATAL EXCEPTION|Fatal signal' && echo 0 || echo 1)
echo "FALHAS=$FAILS" | tee -a $O/r-$K.txt; [ $FAILS = 0 ]
