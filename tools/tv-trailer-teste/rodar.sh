#!/bin/bash
# $1 = apk, $2 = pasta de saída. Espera o ecrã inicial do sistema e corre a prova.
APK=$1; OUT=${2:-out}; mkdir -p "$OUT"
adb wait-for-device
for i in $(seq 1 60); do [ "$(adb shell getprop sys.boot_completed | tr -d '\r')" = 1 ] && break; sleep 2; done
sleep 5
adb shell input keyevent HOME; sleep 2
python3 "$(dirname "$0")/prova.py" "$APK" "$OUT" 2>&1 | tee "$OUT/log-prova.txt"
exit ${PIPESTATUS[0]}
