#!/bin/bash
# $1 = pasta de saída, $2 = gfHero deste branch (1 A, 2 B, 3 C). O emulador já está ligado (android-emulator-runner).
OUT=${1:-out}; N=${2:-1}; mkdir -p "$OUT"
D="$(cd "$(dirname "$0")" && pwd)"
adb wait-for-device
for i in $(seq 1 90); do [ "$(adb shell getprop sys.boot_completed | tr -d '\r')" = 1 ] && break; sleep 2; done
sleep 8
adb shell input keyevent HOME; sleep 2
python3 "$D/capturar.py" apks/novo.apk "$OUT" "$N" 2>&1 | tee -a "$OUT/log.txt"
exit 0
