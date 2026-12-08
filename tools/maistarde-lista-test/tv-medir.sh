#!/bin/bash
# Fluidez do Mais Tarde da TV (emulador Android TV API 30): o mesmo percurso de teclas (3 abaixo, 3 acima, 6 vezes) para o APK antes e depois; escreve a gfxinfo em shots/resultado-tv.txt.
# $1 = apk. Servidor de mentira local (site, conta, Cinemeta, imagens): tools/maistarde-lista-test/mock_tv.py. Nenhum addon, nenhuma chave.
# Cada verificação escreve "OK" ou "FALHA" em shots/resultado-tv.txt; as capturas ficam em shots/.
APK=$1; OUT=${OUT:-shots}; mkdir -p "$OUT"; RES=$OUT/resultado-tv.txt; : > "$RES"
PKG=io.github.gabrielxyz404.gabiflix
UI=tools/android-subs-test/ui.py
PORT=8321; M=http://10.0.2.2:$PORT; H=http://127.0.0.1:$PORT
say() { echo "$*" | tee -a "$RES"; }
snap() { sleep "${2:-0.6}"; adb exec-out screencap -p > "$OUT/tv-$1.png"; }
dump() { adb shell uiautomator dump /sdcard/u.xml >/dev/null 2>&1; adb shell cat /sdcard/u.xml 2>/dev/null; }
texts() { dump | python3 $UI texts 2>/dev/null; }
focus() { dump | python3 $UI focus 2>/dev/null; }
tem() { texts | grep -qiE "$1"; }
tecla() { for k in "$@"; do adb shell input keyevent "$k"; sleep 0.7; done; }
longo() { adb shell input keyevent --longpress KEYCODE_DPAD_CENTER; sleep 1.2; }
ok() { if [ "$2" = "1" ]; then say "OK    $1"; else say "FALHA $1 ${3:+($3)}"; fi; }
lib() { curl -s "$H/_lib"; }
nlib() { lib | python3 -c "
import sys,json
d=json.load(sys.stdin)
print($1)"; }
set -x
adb wait-for-device
for i in $(seq 1 90); do [ "$(adb shell getprop sys.boot_completed | tr -d '\r')" = 1 ] && break; sleep 2; done
sleep 10
adb root >/dev/null 2>&1; sleep 3
adb shell settings put global hide_error_dialogs 1
adb shell settings put system screen_off_timeout 1800000
adb logcat -G 16M >/dev/null 2>&1
adb shell input keyevent HOME; sleep 2
adb shell input keyevent KEYCODE_DPAD_DOWN; sleep 1
adb uninstall $PKG >/dev/null 2>&1; adb install -r "$APK" >/dev/null || adb install -r "$APK"
{ adb shell getprop ro.build.version.sdk; adb shell wm size; adb shell wm density; } | tr -d '\r' >> "$RES"
pkill -f mock_tv.py; nohup python3 tools/maistarde-lista-test/mock_tv.py $PORT "$PWD" >/tmp/mock.out 2>&1 &
sleep 3; curl -s "$H/_ctl?reset=1" >/dev/null; curl -s "$H/_ctl?libreset=conta" >/dev/null

abre() { adb shell am start -n $PKG/.tv.TvHomeActivity --ez gfPerf true --es gfTestSiteHosts "$M/novo/,$M/antigo/" --es gfTestApi "$M/" --ez gfTestApiLive true --ez gfTestLibrary true >/dev/null 2>&1; }
limpa() { adb shell am force-stop $PKG; adb shell pm clear $PKG >/dev/null; adb logcat -c; }
atual() { adb shell dumpsys activity activities | grep -m1 mResumedActivity | tr -d '\r'; }

limpa; curl -s "$H/_ctl?libreset=conta" >/dev/null; abre; sleep 16
snap 01-lista
adb shell dumpsys gfxinfo $PKG reset >/dev/null 2>&1
for i in $(seq 1 6); do for k in DPAD_DOWN DPAD_DOWN DPAD_DOWN DPAD_UP DPAD_UP DPAD_UP; do adb shell input keyevent $k; sleep 0.18; done; done; sleep 1
adb shell dumpsys gfxinfo $PKG | grep -E "Total frames rendered|Janky frames|50th|90th|95th|99th" | tee -a "$RES"
snap 02-fundo
exit 0
