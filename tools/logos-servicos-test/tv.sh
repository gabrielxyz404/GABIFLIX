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
export TECLAS=keyevent   # as duas versões medidas com o mesmo modo de teclas (comparável)
fotos() {  # $1 = apk, $2 = rótulo (antes/depois)
  L="$2"
  adb install -r -g "$1" >/dev/null 2>&1
  adb shell am force-stop $PKG; sleep 2
  adb shell monkey -p $PKG -c android.intent.category.LEANBACK_LAUNCHER 1 >/dev/null 2>&1; sleep 14
  shot() { adb exec-out screencap -p > "$OUT/fotos-antes-depois/$L-$1.png"; }
  key() { adb shell input keyevent "$1"; }
  # ao abrir, o foco está no Netflix
  shot inicio-netflix-foco; key KEYCODE_DPAD_CENTER; sleep 9; shot servico-netflix; key KEYCODE_BACK; sleep 3
  key KEYCODE_DPAD_RIGHT; sleep 2.5; shot inicio-disney-foco; key KEYCODE_DPAD_CENTER; sleep 9; shot servico-disney; key KEYCODE_BACK; sleep 3
  for i in 1 2 3 4 5 6 7; do key KEYCODE_DPAD_RIGHT; sleep 1; done; sleep 2.5; shot inicio-cinetime-foco; key KEYCODE_DPAD_CENTER; sleep 9; shot servico-cinetime; key KEYCODE_BACK; sleep 3
}
fotos apks/base.apk antes 2>&1 | tail -3
fotos apks/novo.apk depois 2>&1 | tail -3
# fluidez antes/depois
bash novo/tools/tv-fluidez-teste/rodar-polir.sh "$1"
# prova tv-test com o APK novo
mkdir -p novo/android/app/build/outputs/apk/release && cp apks/novo.apk novo/android/app/build/outputs/apk/release/app-release.apk
( cd novo && bash tools/tv-test.sh > ../$OUT/tv-test.log 2>&1; mkdir -p ../$OUT/tv-test-shots; cp -r shots/* ../$OUT/tv-test-shots/ 2>/dev/null )
exit 0
