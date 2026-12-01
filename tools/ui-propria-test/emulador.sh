#!/bin/bash
# $1 = apk. Abre a UI nova dentro da app Android real (emulador de celular) pelo sinal ?ui=nova, escolhe uma fonte e confere que o player nativo abre e retoma.
# Servidores locais: site da branch (8099), conta/metadados/addon de teste (8097), filme de teste (8000). Nunca publica nada.
set -x
PKG=io.github.gabrielxyz404.gabiflix
APK=$1; OUT=shots; mkdir -p $OUT
UI=tools/android-subs-test/ui.py
adb install -r "$APK"
adb shell settings put global hide_error_dialogs 1
adb shell wm size 1080x2400; adb shell wm density 420
python3 -m pip install -q pillow 2>&1 | tail -1
(cd /tmp/media && nohup python3 -m http.server 8000 >/tmp/media.log 2>&1 </dev/null &)
nohup python3 -m http.server 8099 >/tmp/site.log 2>&1 </dev/null &
(cd tools/ui-propria-test && nohup python3 mock_server.py 8097 http://10.0.2.2:8000/ok.mp4 >/tmp/mock.log 2>&1 </dev/null &)
trap 'pkill -f "http.server 80"; pkill -f mock_server.py' EXIT
sleep 2
curl -s -XPOST localhost:8097/api/getUser | head -c 80; echo
snap() { sleep "${2:-1}"; adb exec-out screencap -p > "$OUT/tel-$1.png"; }
resumed() { adb shell dumpsys activity activities | grep -m1 -E "mResumedActivity|ResumedActivity" | tr -d '\r'; }
R=$OUT/resultado.txt; : > $R
say() { echo "$*" | tee -a $R; }
adb logcat -c
URL="http://10.0.2.2:8099/index.html?ui=nova&fpt=http://10.0.2.2:8097#/detail/movie/tt0816692"
adb shell am start -n $PKG/.MainActivity --es gfTestWeb "'$URL'" --es gfTestRelease "http://10.0.2.2:8099/sem-release/"
snap 01-detalhe 20
adb shell uiautomator dump /sdcard/u.xml >/dev/null 2>&1; adb shell cat /sdcard/u.xml | python3 $UI texts > $OUT/textos-detalhe.txt
say "detalhe: $(head -c 300 $OUT/textos-detalhe.txt | tr '\n' '|')"
grep -q "Interstellar" $OUT/textos-detalhe.txt && say "OK a UI nova abriu dentro da app Android (detalhe do filme)" || say "FALHA o detalhe nao abriu"
xy=$(adb shell cat /sdcard/u.xml | python3 $UI xy "Continuar"); [ -z "$xy" ] && xy=$(adb shell cat /sdcard/u.xml | python3 $UI xy "Reproduzir")
say "toque em play: $xy"; adb shell input tap $xy
snap 02-fontes 6
adb shell uiautomator dump /sdcard/u.xml >/dev/null 2>&1
xy=$(adb shell cat /sdcard/u.xml | python3 $UI xy "Real-Debrid"); [ -z "$xy" ] && xy=$(adb shell cat /sdcard/u.xml | python3 $UI xy "1080p")
say "fonte em: $xy"; adb shell input tap $xy
sleep 15; snap 03-player 1
say "ecra: $(resumed)"
resumed | grep -q PlayerActivity && say "OK o player nativo abriu" || say "FALHA o player nativo nao abriu"
sleep 6; adb shell input keyevent BACK; sleep 6
snap 04-depois-de-voltar 1
say "ecra depois de voltar: $(resumed)"
P=$(curl -s localhost:8097/puts); say "gravado na biblioteca: $(echo "$P" | head -c 400)"
echo "$P" | python3 -c '
import sys, json
c = [x for x in json.load(sys.stdin) if x.get("_id") == "tt0816692"]
t = c[-1]["state"]["timeOffset"] if c else 0
print("OK retomou e gravou o progresso (timeOffset=%d)" % t if t >= 120000 else "FALHA progresso nao gravado ou nao retomou (timeOffset=%d)" % t)' | tee -a $R
adb logcat -d | grep -iE "gfTrace|PlayerActivity|playSession" | head -20 > $OUT/logcat.txt
