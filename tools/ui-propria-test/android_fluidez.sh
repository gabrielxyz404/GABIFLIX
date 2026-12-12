#!/bin/bash
# corre dentro do emulador (reactivecircus/android-emulator-runner): prepara o Chrome do emulador e chama android_fluidez.py
set -x
mkdir -p /tmp/out/android-fluidez
adb root || true; sleep 2
for p in 8097 8098 8099; do adb reverse tcp:$p tcp:$p; done
adb shell 'echo "chrome --no-first-run --disable-fre --no-default-browser-check --disable-notifications" > /data/local/tmp/chrome-command-line'; adb shell chmod 755 /data/local/tmp/chrome-command-line
adb shell pm clear com.android.chrome || true
adb shell am start -a android.intent.action.VIEW -d about:blank com.android.chrome; sleep 8
# fecha o aviso «Chrome notifications» («No thanks»), que tapava a página e engolia os toques
SZ=$(adb shell wm size | tail -1 | sed 's/.*: //'); W=${SZ%x*}; H=${SZ#*x}
for i in 1 2; do adb shell input tap $((W*547/1000)) $((H*726/1000)); sleep 2; done
adb exec-out screencap -p > /tmp/out/android-fluidez/ecra-antes.png 2>/dev/null || (mkdir -p /tmp/out/android-fluidez && adb exec-out screencap -p > /tmp/out/android-fluidez/ecra-antes.png)
adb forward tcp:9222 localabstract:chrome_devtools_remote
curl -s localhost:9222/json/version | head -5
cd tools/ui-propria-test && mkdir -p /tmp/out/android-fluidez && BASES="9ffae1f51=8097|7a349086c=8098|novo=8099" CENSO=1 RONDAS=${RONDAS:-3} SERV=netflix OUT=/tmp/out/android-fluidez python3 android_fluidez.py 2>&1 | tee /tmp/out/android-fluidez/android-fluidez.log
adb exec-out screencap -p > /tmp/out/android-fluidez/ecra.png || true
