#!/bin/bash
# corre dentro do emulador (reactivecircus/android-emulator-runner): prepara o Chrome do emulador e chama android_inicio.py
set -x
mkdir -p /tmp/out/android-inicio
adb root || true; sleep 2
for p in 8097 8098; do adb reverse tcp:$p tcp:$p; done
adb shell 'echo "chrome --no-first-run --disable-fre --no-default-browser-check --disable-notifications --disable-pull-to-refresh-effect" > /data/local/tmp/chrome-command-line'; adb shell chmod 755 /data/local/tmp/chrome-command-line
adb shell pm clear com.android.chrome || true
adb shell am start -a android.intent.action.VIEW -d about:blank com.android.chrome; sleep 8
# fecha o aviso «Chrome notifications» («No thanks»), que tapava a página e engolia os toques
SZ=$(adb shell wm size | tail -1 | sed 's/.*: //'); W=${SZ%x*}; H=${SZ#*x}
for i in 1 2; do adb shell input tap $((W*547/1000)) $((H*726/1000)); sleep 2; done
adb exec-out screencap -p > /tmp/out/android-inicio/ecra-antes.png 2>/dev/null || (mkdir -p /tmp/out/android-inicio && adb exec-out screencap -p > /tmp/out/android-inicio/ecra-antes.png)
adb forward tcp:9222 localabstract:chrome_devtools_remote
curl -s localhost:9222/json/version | head -5
cd tools/ui-propria-test && mkdir -p /tmp/out/android-inicio && BASES="antiga=8097|nova=8098" RONDAS=${RONDAS:-3} OUT=/tmp/out/android-inicio python3 android_inicio.py 2>&1 | tee /tmp/out/android-inicio/android-inicio.log
adb exec-out screencap -p > /tmp/out/android-inicio/ecra.png || true
