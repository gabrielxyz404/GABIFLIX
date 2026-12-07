#!/bin/bash
# Atualização dentro do app (celular): que APK da release descarrega e se instala por cima sem perder nada.
# uso: telemovel.sh <apk do cliente, versionCode 3> <rótulo> <APK que se espera descarregado> <APK alvo (versionCode 999) para o adb install -r> <pasta da release de mentira>
# Nunca publica o app.
set -x
PKG=io.github.gabrielxyz404.gabiflix
CLI=$1; ROT=$2; ESPERADO=$3; ALVO=$4; REL=${5:-test-release}
OUT=shots/atualizar-$ROT; mkdir -p $OUT
LOG=${LOG:-servidor.log}
UI=tools/android-subs-test/ui.py
RES=$OUT/resultado.txt; : > $RES
ok() { echo "$1: $2" | tee -a $RES; }
adb uninstall $PKG >/dev/null 2>&1
adb install -r "$CLI" || { ok instalar-cliente NAO; exit 0; }
adb shell wm size 1080x2400; adb shell wm density 420
adb shell settings put global hide_error_dialogs 1
adb shell settings put system screen_off_timeout 600000
adb shell pm disable-user --user 0 com.google.android.apps.nexuslauncher >/dev/null 2>&1
dump() { adb shell uiautomator dump /sdcard/u.xml >/dev/null 2>&1; adb shell cat /sdcard/u.xml 2>/dev/null; }
snap() { sleep "${2:-0.5}"; adb exec-out screencap -p > "$OUT/$1.png"; }
topact() { adb shell dumpsys activity activities 2>/dev/null | grep -E "topResumedActivity|mResumedActivity" | head -2 | tr -s ' '; }
tem() { dump | python3 $UI texts | grep -qi "$1"; }
esperar() { for i in $(seq 1 $2); do tem "$1" && return 0; sleep 2; done; return 1; }
tocar() { local xy; xy=$(dump | python3 $UI xy "$1"); [ -n "$xy" ] && adb shell input tap $xy && return 0; echo "NAO ACHEI: $1" >> $RES; return 1; }
abrir() { adb shell am force-stop $PKG; sleep 1; adb shell am start -a android.intent.action.MAIN -c android.intent.category.LAUNCHER -n $PKG/.MainActivity --es gfTestRelease http://10.0.2.2:8000/$REL/ >/dev/null; }

adb wait-for-device; for i in $(seq 1 30); do [ "$(adb shell getprop sys.boot_completed | tr -d '\r')" = 1 ] && break; sleep 2; done
sleep 15
adb shell getprop ro.product.cpu.abilist > $OUT/abilist.txt
adb logcat -c
for tentativa in 1 2 3; do
  adb shell pm clear $PKG >/dev/null 2>&1; adb shell appops set $PKG REQUEST_INSTALL_PACKAGES deny >/dev/null 2>&1
  adb shell am broadcast -a android.intent.action.CLOSE_SYSTEM_DIALOGS >/dev/null 2>&1
  : > $LOG
  abrir
  esperar "Nova versão do FramePlay" 14 && break
  echo "sem diálogo na tentativa $tentativa: $(topact)" >> $OUT/passos.txt
done
if tem "Nova versão do FramePlay"; then ok 1-dialogo SIM; else ok 1-dialogo NAO; fi
snap 1-dialogo 0.5
tocar "Instalar"
snap 2-a-transferir 0.4
if esperar "Allow from this source" 60; then ok 2-pede-permissao SIM; else ok 2-pede-permissao NAO; fi
adb shell appops set $PKG REQUEST_INSTALL_PACKAGES allow
adb shell input keyevent KEYCODE_BACK
for i in $(seq 1 15); do topact | grep -qi "packageinstaller" && break; sleep 2; done
snap 3-instalador 1.5
if topact | grep -qi "packageinstaller"; then ok 3-instalador-do-sistema SIM; else ok 3-instalador-do-sistema NAO; fi

# o que foi descarregado (o registo do servidor): só o APK esperado
cp $LOG $OUT/servidor.log
grep -E "GET /$REL/.*\.apk" $LOG | awk '{print $3, $4, $5}' > $OUT/apks-descarregados.txt
cat $OUT/apks-descarregados.txt
if grep -q "^/$REL/$ESPERADO 200" $OUT/apks-descarregados.txt; then ok 4-descarregou-$ESPERADO SIM; else ok 4-descarregou-$ESPERADO NAO; fi
OUTROS=$(grep -v "^/$REL/$ESPERADO " $OUT/apks-descarregados.txt | wc -l)
if [ "$OUTROS" = 0 ]; then ok 5-nenhum-outro-apk SIM; else ok 5-nenhum-outro-apk "NAO ($OUTROS)"; fi
echo "tamanho descarregado: $(grep "^/$REL/$ESPERADO 200" $OUT/apks-descarregados.txt | head -1 | awk '{print $3}') bytes" | tee -a $RES
adb logcat -d | grep "GFUpdate" > $OUT/gfupdate-log.txt
grep "apks da release" $OUT/gfupdate-log.txt | tail -1 | tee -a $RES

# por cima: o APK alvo instala-se sem desinstalar (os dados ficam) e a app abre sem aviso novo
adb shell am force-stop com.google.android.packageinstaller; adb shell am force-stop com.android.packageinstaller
adb shell am force-stop $PKG
R=$(adb install -r "$ALVO" 2>&1 | tr -d '\r' | tail -1); echo "adb install -r: $R" | tee -a $RES
case "$R" in *Success*) ok 6-instalou-por-cima SIM;; *) ok 6-instalou-por-cima "NAO ($R)";; esac
adb shell dumpsys package $PKG | grep -m1 versionCode | tee $OUT/versao.txt
grep -q "versionCode=999" $OUT/versao.txt && ok 7-versionCode-999 SIM || ok 7-versionCode-999 NAO
adb logcat -c
abrir; sleep 25
snap 4-depois-de-atualizar 0.3
tem "Nova versão do FramePlay" && ok 8-sem-aviso-depois SIM-NAO-DEVIA || ok 8-sem-aviso-depois SIM
adb logcat -d | grep "GFUpdate" | tail -5 > $OUT/gfupdate-depois.txt
adb logcat -d | grep -E "FATAL EXCEPTION" | head -20 > $OUT/crash.txt
[ -s $OUT/crash.txt ] && ok 9-sem-crash NAO || ok 9-sem-crash SIM
cat $RES
exit 0
