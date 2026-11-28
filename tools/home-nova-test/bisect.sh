#!/bin/bash
V=$1; APK=$2; PKG=io.github.gabrielxyz404.gabiflix; mkdir -p shots
adb install -r "$APK"; adb shell wm size 1080x2400; adb shell wm density 420
adb shell am start -n $PKG/.MainActivity --es gfTestWeb "http://10.0.2.2:8099/index.html" --es gfTestRelease "http://10.0.2.2:8099/sem-release/"
for t in 5 15 30 45 60 75; do sleep 12; echo "t~$t estado: $(timeout 10 adb get-state 2>&1)" | tee -a shots/$V-estado.txt; timeout 20 adb exec-out screencap -p > shots/$V-$t.png; done
exit 0
