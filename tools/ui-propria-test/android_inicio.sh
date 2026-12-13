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
case "$GITHUB_REF_NAME" in *cache*) export CACHE=1;; esac
case "$GITHUB_REF_NAME" in *diagfix*) BASES="antiga=8097|nova=8098|nova-cam=8098|nova-cam2=8098|nova-120=8098|nova-120-cam=8098|nova-pista=8098"; FASES=horizontal; RONDAS=${RONDAS:-3};; *diagidle*) BASES="antiga=8097|nova=8098|nova-sembake=8098|nova-semfade=8098"; FASES=parado; RONDAS=${RONDAS:-5};; *diag*) BASES="antiga=8097|nova=8098|nova-snap0=8098|nova-sombra0=8098|nova-fundo0=8098|nova-cv0=8098|nova-hero0=8098|nova-tudo0=8098"; FASES=horizontal; RONDAS=${RONDAS:-4};; esac
cd tools/ui-propria-test && mkdir -p /tmp/out/android-inicio && BASES="${BASES:-antiga=8097|nova=8098}" RONDAS=${RONDAS:-3} FASES="${FASES:-parado,vertical,horizontal,imagens}" OUT=/tmp/out/android-inicio python3 android_inicio.py 2>&1 | tee /tmp/out/android-inicio/android-inicio.log
adb exec-out screencap -p > /tmp/out/android-inicio/ecra.png || true
