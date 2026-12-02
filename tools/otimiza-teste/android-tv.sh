#!/bin/bash
# TV (emulador Android TV): arranque a frio e navegação com o controle, para dois APKs (base e novo) alternados; mede quadros lentos pelo gfxinfo,
# memória do app parado na Início e procura quedas/ANR no logcat. $1 = apk base, $2 = apk novo, $3 = repetições.
PKG=io.github.gabrielxyz404.gabiflix
BASE_APK=$1; NEW_APK=$2; N=${3:-3}
OUT=${OUT:-shots}; mkdir -p $OUT; R=$OUT/tv.csv; : > $R
adb root >/dev/null 2>&1; sleep 3
adb shell settings put global hide_error_dialogs 1
adb shell settings put secure anr_show_background 0 2>/dev/null
adb shell settings put global window_animation_scale 0; adb shell settings put global transition_animation_scale 0; adb shell settings put global animator_duration_scale 0
instalar() { adb install -r -d "$1" >/dev/null 2>&1 || adb install -r "$1" >/dev/null 2>&1 || { adb uninstall $PKG >/dev/null 2>&1; adb install -r "$1"; }; }
keys() { adb shell input keyevent "$@"; }
gfx() { # imprime "frames,lentos,p50,p90,p95,p99" do gfxinfo
  adb shell dumpsys gfxinfo $PKG 2>/dev/null | python3 -c "
import sys,re
t=sys.stdin.read()
g=lambda p:(re.search(p,t) or [None,'']).group(1)
print(','.join([g(r'Total frames rendered: (\d+)'),g(r'Janky frames: (\d+)'),g(r'50th percentile: (\d+)ms'),g(r'90th percentile: (\d+)ms'),g(r'95th percentile: (\d+)ms'),g(r'99th percentile: (\d+)ms')]))"
}
for round in $(seq 1 $N); do
  for v in base novo; do
    [ $v = base ] && A=$BASE_APK || A=$NEW_APK
    instalar "$A"; adb shell pm clear $PKG >/dev/null 2>&1
    # arranque a frio (3 vezes): am start -W dá o tempo até a primeira tela desenhada
    for k in 1 2 3; do
      adb shell am force-stop $PKG; sleep 2
      tt=$(adb shell am start -W -n $PKG/.tv.TvHomeActivity 2>/dev/null | grep -E "TotalTime" | grep -o "[0-9]*")
      echo "$v,arranque-frio-ms,${tt:-NA}" | tee -a $R
      sleep 6
    done
    # memória do app parado na Início
    sleep 14
    adb shell dumpsys meminfo $PKG 2>/dev/null | grep -E "TOTAL PSS|TOTAL  " | head -1 | tr -s ' ' | sed "s/^/$v,memoria-inicio,/" >> $OUT/memoria-tv.txt
    # navegação: filas rápidas de setas (como segurar o botão) e toques espaçados
    adb shell dumpsys gfxinfo $PKG reset >/dev/null 2>&1
    keys DPAD_RIGHT DPAD_RIGHT DPAD_RIGHT DPAD_RIGHT DPAD_RIGHT DPAD_RIGHT DPAD_RIGHT DPAD_RIGHT; sleep 1
    keys DPAD_LEFT DPAD_LEFT DPAD_LEFT DPAD_LEFT DPAD_LEFT DPAD_LEFT DPAD_LEFT DPAD_LEFT; sleep 1
    keys DPAD_CENTER; sleep 9                                   # abre um serviço (catálogo)
    keys DPAD_DOWN DPAD_DOWN DPAD_DOWN DPAD_DOWN DPAD_DOWN DPAD_DOWN; sleep 1
    keys DPAD_RIGHT DPAD_RIGHT DPAD_RIGHT DPAD_RIGHT DPAD_RIGHT DPAD_RIGHT DPAD_RIGHT DPAD_RIGHT; sleep 1
    keys DPAD_LEFT DPAD_LEFT DPAD_LEFT DPAD_LEFT DPAD_LEFT DPAD_LEFT DPAD_LEFT DPAD_LEFT; sleep 1
    keys DPAD_UP DPAD_UP DPAD_UP DPAD_UP DPAD_UP DPAD_UP; sleep 1
    keys DPAD_DOWN DPAD_DOWN DPAD_DOWN DPAD_DOWN; sleep 1
    keys DPAD_CENTER; sleep 8                                   # abre um título
    keys DPAD_DOWN DPAD_DOWN DPAD_UP DPAD_UP; sleep 1
    keys BACK; sleep 1; keys BACK; sleep 1
    adb exec-out screencap -p > $OUT/tv-$v-$round.png
    echo "$v,gfxinfo(frames;lentos;p50;p90;p95;p99),$(gfx)" | tee -a $R
    adb shell am force-stop $PKG
  done
done
adb logcat -d -v epoch 2>/dev/null | grep -E "FATAL EXCEPTION|Fatal signal|ANR in|am_crash|am_anr" | head -20 > $OUT/fatais-tv.txt
echo "linhas fatais: $(wc -l < $OUT/fatais-tv.txt)"
