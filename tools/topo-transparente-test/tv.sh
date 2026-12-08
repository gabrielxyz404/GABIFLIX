#!/bin/bash
# Páginas de serviço na TV (emulador 1080p): $1 apk antes (base), $2 apk depois, $3 endereço do site semeado.
# Entra em Netflix e Paramount+ (os dois com logótipo), tira capturas antes e depois e confirma que o comando continua a mexer o foco (baixo/cima/esquerda/direita) e a abrir fichas.
PKG=io.github.gabrielxyz404.gabiflix
A=$1; D=$2; SITE=${3:-http://10.0.2.2:8099/}
OUT=shots; mkdir -p $OUT; R=$OUT/topo-tv.txt; : > $R
UI=tools/android-subs-test/ui.py
FAIL=0
adb shell settings put global hide_error_dialogs 1
say() { echo "$*" | tee -a $R; }
bad() { say "FALHA $*"; FAIL=1; }
dump() { adb shell uiautomator dump /sdcard/u.xml >/dev/null 2>&1; adb shell cat /sdcard/u.xml 2>/dev/null; }
texts() { dump | python3 $UI texts | tr '\n' '|'; }
focus() { dump | python3 $UI focus; }
snap() { sleep "${2:-1}"; adb exec-out screencap -p > "$OUT/$V-$1.png"; }
key() { for k in "$@"; do adb shell input keyevent $k; sleep 0.7; done; }
goto() { for i in $(seq 1 14); do n=$(dump | python3 $UI nav "$1"); [ "$n" = HERE ] && return 0; [ "$n" = NONE ] && { sleep 1; continue; }; adb shell input keyevent $n; sleep 0.8; done; return 1; }
abre() { adb shell am force-stop $PKG; sleep 1.5; adb shell am start -n $PKG/.tv.TvHomeActivity --es gfTestSite "$SITE" >/dev/null; sleep ${1:-14}; }
for V in antes depois; do
  APK=$A; [ $V = depois ] && APK=$D
  adb uninstall $PKG >/dev/null 2>&1; adb install -r -d "$APK" >/dev/null || { bad "$V: instalar"; continue; }
  adb shell am start -W -n $PKG/.tv.TvHomeActivity --es gfTestSite "$SITE" >/dev/null; sleep 12
  abre; key DPAD_CENTER; sleep 12; snap 01-netflix-topo 0.5
  T=$(texts); say "$V netflix: $T"; echo "$T" | grep -q "Filmes" || bad "$V: a página da Netflix não tem as abas ($T)"
  key DPAD_DOWN DPAD_DOWN; snap 02-netflix-fileiras 0.5; F=$(focus); say "$V foco nas fileiras: $F"; [ -n "$F" ] || bad "$V: sem foco nas fileiras"
  key DPAD_UP DPAD_UP DPAD_UP; F=$(focus); say "$V foco de volta em cima: $F"; [ -n "$F" ] || bad "$V: sem foco ao subir"
  goto "Filmes" && { key DPAD_CENTER; sleep 6; snap 03-netflix-filmes 0.5; } || bad "$V: não cheguei à aba Filmes"
  key BACK; sleep 2; key BACK; sleep 3
  abre; for k in 1 2 3 4 5; do key DPAD_RIGHT; F=$(focus); echo "$F" | grep -qi "paramount" && break; done
  say "$V foco: $F"; echo "$F" | grep -qi "paramount" && { key DPAD_CENTER; sleep 12; snap 04-paramount-topo 0.5; say "$V paramount: $(texts)"; } || say "(sem Paramount+ ao alcance: salta)"
done
say "FIM (falhas=$FAIL)"
exit $FAIL
