#!/bin/bash
# Atualização na TV (botão Atualizar do Início): lê a release "tv" e descarrega o APK do processador. O teste abre antes o MainActivity só para apontar
# o AppUpdate para a release de mentira (a TvHomeActivity não tem esse gancho).
# uso: tv.sh <apk do cliente, versionCode 3> <rótulo> <APK esperado> <pasta da release de mentira>
set -x
PKG=io.github.gabrielxyz404.gabiflix
CLI=$1; ROT=$2; ESPERADO=$3; REL=${4:-test-release}
OUT=shots/tv-atualizar-$ROT; mkdir -p $OUT
LOG=${LOG:-servidor.log}
UI=tools/android-subs-test/ui.py
RES=$OUT/resultado.txt; : > $RES
ok() { echo "$1: $2" | tee -a $RES; }
adb uninstall $PKG >/dev/null 2>&1
adb install -r "$CLI" || { ok instalar-cliente NAO; exit 0; }
adb shell settings put global hide_error_dialogs 1
dump() { adb shell uiautomator dump /sdcard/u.xml >/dev/null 2>&1; adb shell cat /sdcard/u.xml 2>/dev/null; }
snap() { sleep "${2:-0.5}"; adb exec-out screencap -p > "$OUT/$1.png"; }
tem() { dump | python3 $UI texts | grep -qi "$1"; }
esperar() { for i in $(seq 1 $2); do tem "$1" && return 0; sleep 2; done; return 1; }
key() { for k in "$@"; do adb shell input keyevent "$k"; sleep 0.8; done; }
adb wait-for-device; for i in $(seq 1 30); do [ "$(adb shell getprop sys.boot_completed | tr -d '\r')" = 1 ] && break; sleep 2; done
sleep 10
adb shell getprop ro.product.cpu.abilist > $OUT/abilist.txt
adb shell pm clear $PKG >/dev/null 2>&1
adb shell appops set $PKG REQUEST_INSTALL_PACKAGES deny >/dev/null 2>&1
adb logcat -c; : > $LOG
adb shell am start -n $PKG/.MainActivity --es gfTestRelease http://10.0.2.2:8000/$REL/ >/dev/null
sleep 8
adb shell am start -n $PKG/.tv.TvHomeActivity --es gfTestRelease http://10.0.2.2:8000/$REL/ >/dev/null
sleep 12
snap 1-inicio 0.5
key DPAD_UP DPAD_RIGHT DPAD_RIGHT
snap 2-botao 0.5
key DPAD_CENTER
if esperar "Nova versão do FramePlay" 15; then ok 1-dialogo SIM; else ok 1-dialogo NAO; fi
snap 3-dialogo 0.5
dump | python3 $UI texts > $OUT/dialogo-textos.txt
key DPAD_CENTER
sleep 20
snap 4-depois-de-instalar 0.5
cp $LOG $OUT/servidor.log
grep -E "GET /$REL/.*(\.apk|\.json)" $LOG | awk '{print $3, $4, $5}' > $OUT/pedidos.txt
cat $OUT/pedidos.txt
grep -q "^/$REL/tv.json 200" $OUT/pedidos.txt && ok 2-leu-tv.json SIM || ok 2-leu-tv.json NAO
grep -q "^/$REL/android.json" $OUT/pedidos.txt && ok 3-nao-leu-android.json-na-TV "NAO (leu)" || ok 3-nao-leu-android.json-na-TV SIM
grep -q "^/$REL/$ESPERADO 200" $OUT/pedidos.txt && ok 4-descarregou-$ESPERADO SIM || ok 4-descarregou-$ESPERADO NAO
OUTROS=$(grep "\.apk" $OUT/pedidos.txt | grep -v "^/$REL/$ESPERADO " | wc -l)
[ "$OUTROS" = 0 ] && ok 5-nenhum-outro-apk SIM || ok 5-nenhum-outro-apk "NAO ($OUTROS)"
adb logcat -d | grep "GFUpdate" > $OUT/gfupdate-log.txt
grep -E "TV: procura|apks da release" $OUT/gfupdate-log.txt | tee -a $RES
adb logcat -d | grep -E "FATAL EXCEPTION" | head -20 > $OUT/crash.txt
[ -s $OUT/crash.txt ] && ok 6-sem-crash NAO || ok 6-sem-crash SIM
cat $RES
exit 0
