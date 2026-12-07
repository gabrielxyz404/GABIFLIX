#!/bin/bash
# Corre no emulador Android TV 1080p: (1) antes/depois dos logótipos nos cartões (capturas com o foco em Netflix, Disney+ e CineTime, e a página de serviço);
# (2) as medições de fluidez da base e da nova (quadros lentos etc., tools/tv-fluidez-teste); (3) o tv-test.sh com o APK novo.
# $1 = nome do branch. Resultados em out/.
OUT=out; mkdir -p "$OUT/fotos-antes-depois"
adb wait-for-device
for i in $(seq 1 90); do [ "$(adb shell getprop sys.boot_completed | tr -d '\r')" = 1 ] && break; sleep 2; done
sleep 8
adb shell input keyevent HOME; sleep 2
adb shell input keyevent KEYCODE_DPAD_RIGHT; sleep 1
PKG=io.github.gabrielxyz404.gabiflix
fotos() {  # $1 = apk, $2 = rótulo
  adb install -r -g "$1" >/dev/null 2>&1
  adb shell am force-stop $PKG; sleep 2
  adb shell monkey -p $PKG -c android.intent.category.LEANBACK_LAUNCHER 1 >/dev/null 2>&1; sleep 14
  adb shell input keyevent KEYCODE_DPAD_RIGHT; sleep 2
  shot() { adb exec-out screencap -p > "$OUT/fotos-antes-depois/$2-$1.png"; }
  shot inicio-netflix-foco; adb shell input keyevent KEYCODE_DPAD_CENTER; sleep 9; shot servico-netflix; adb shell input keyevent KEYCODE_BACK; sleep 3
  for i in 1; do adb shell input keyevent KEYCODE_DPAD_RIGHT; sleep 2.5; done; shot inicio-disney-foco
  for i in 1 2 3 4 5 6 7; do adb shell input keyevent KEYCODE_DPAD_RIGHT; sleep 1; done; sleep 2.5; shot inicio-cinetime-foco; adb shell input keyevent KEYCODE_DPAD_CENTER; sleep 9; shot servico-cinetime; adb shell input keyevent KEYCODE_BACK; sleep 3
  for i in 1 2 3 4 5 6 7 8; do adb shell input keyevent KEYCODE_DPAD_LEFT; sleep 0.8; done; sleep 1.5
  adb shell input keyevent KEYCODE_DPAD_RIGHT; sleep 1.5; adb shell input keyevent KEYCODE_DPAD_CENTER; sleep 9; shot servico-disney
  adb shell input keyevent KEYCODE_BACK; sleep 2
}
fotos apks/base.apk antes 2>&1 | tail -3
fotos apks/novo.apk depois 2>&1 | tail -3
# fluidez antes/depois
bash novo/tools/tv-fluidez-teste/rodar-polir.sh "$1"
# prova tv-test com o APK novo
mkdir -p novo/android/app/build/outputs/apk/release && cp apks/novo.apk novo/android/app/build/outputs/apk/release/app-release.apk
( cd novo && bash tools/tv-test.sh > ../$OUT/tv-test.log 2>&1; mkdir -p ../$OUT/tv-test-shots; cp -r shots/* ../$OUT/tv-test-shots/ 2>/dev/null )
exit 0
