#!/bin/bash
# Língua da interface na TV (emulador android-tv): Início, catálogo, Mais Tarde, Definições e folha de Idioma em alemão e inglês (+ português e francês só no Início).
# A língua entra pelo extra gfLang (só em APK de teste, TvTestHooks). Capturas em shots/. Uso: tv-idiomas.sh <apk>
set -x
APK=${1:-android/app/build/outputs/apk/release/app-release.apk}
PKG=io.github.gabrielxyz404.gabiflix
mkdir -p shots; : > shots/log.txt
adb install -r "$APK"
n=0
shot() { sleep "${2:-3}"; n=$((n+1)); f=$(printf "%02d-%s" $n "$1"); adb exec-out screencap -p > "shots/$f.png"; echo "$f: $(adb shell dumpsys activity activities | grep -m1 mResumedActivity)" >> shots/log.txt; }
key() { for k in "$@"; do adb shell input keyevent "$k"; sleep 0.8; done; }
home() { adb shell am force-stop $PKG; sleep 1; adb shell am start -n $PKG/.tv.TvHomeActivity --es gfLang "$1" "${@:2}" >/dev/null; }
for L in de en; do
  home $L; shot "$L-inicio" 12
  key DPAD_RIGHT DPAD_RIGHT DPAD_CENTER; shot "$L-catalogo" 10
  key DPAD_DOWN DPAD_DOWN; shot "$L-catalogo-filas" 3
  key BACK BACK; sleep 2
  key DPAD_UP; shot "$L-barra-de-cima" 2
  key DPAD_RIGHT DPAD_RIGHT DPAD_RIGHT; shot "$L-barra-definicoes" 1
  key DPAD_CENTER; shot "$L-definicoes" 2
  key DPAD_CENTER; shot "$L-idioma" 2
  key BACK BACK
  home $L --ez gfTestLibrary true; shot "$L-maistarde" 8
  home $L --ez gfTestPicker true; shot "$L-fontes" 8
done
for L in pt fr es; do home $L; shot "$L-inicio" 12; done
# a escolha pelo comando: Idioma > Deutsch grava e volta ao Início já em alemão
home en; sleep 10; key DPAD_UP DPAD_RIGHT DPAD_RIGHT DPAD_RIGHT DPAD_CENTER DPAD_CENTER; shot escolher-1 1
key DPAD_DOWN DPAD_DOWN DPAD_DOWN DPAD_DOWN DPAD_CENTER; shot escolher-depois 10
adb logcat -d | grep -E "FATAL EXCEPTION|ANR in" | head -5 > shots/falhas.txt || true
