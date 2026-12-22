#!/bin/bash
# capturas da Início dos serviços na TV, antes (main, porta 8001) e depois (ramo, porta 8002)
OUT=/tmp/caps; mkdir -p $OUT; PKG=io.github.gabrielxyz404.gabiflix
adb wait-for-device; for i in $(seq 1 120); do [ "$(adb shell getprop sys.boot_completed | tr -d '\r')" = 1 ] && break; sleep 2; done; sleep 10
shot() { sleep "${2:-2}"; adb exec-out screencap -p > "$OUT/$1.png"; }
key() { for k in "$@"; do adb shell input keyevent "$k"; sleep 1; done; }
for lado in antes:8001 depois:8002; do
  n=${lado%:*}; port=${lado#*:}
  adb uninstall $PKG >/dev/null 2>&1; adb install -r -t /tmp/$n.apk
  adb shell cmd locale set-app-locales $PKG --locales pt-PT
  for sv in netflix hbo; do
    adb shell am force-stop $PKG; sleep 2; adb shell input keyevent DPAD_RIGHT
    adb shell am start -n $PKG/.tv.TvHomeActivity --es gfTestScreen catalog:$sv:0 --es gfTestSite http://10.0.2.2:$port/ >/dev/null
    shot tv-$sv-$n-1-topo 30
    key DPAD_DOWN DPAD_DOWN DPAD_DOWN; shot tv-$sv-$n-2 8
    key DPAD_DOWN DPAD_DOWN DPAD_DOWN DPAD_DOWN; shot tv-$sv-$n-3 8
    key DPAD_DOWN DPAD_DOWN DPAD_DOWN DPAD_DOWN DPAD_DOWN; shot tv-$sv-$n-4 8
  done
  adb logcat -d | grep -E "FATAL EXCEPTION" -A8 > $OUT/logcat-$n.txt; true
done
