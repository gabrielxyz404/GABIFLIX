#!/bin/bash
OUT=${1:-out}; mkdir -p "$OUT"
D="$(cd "$(dirname "$0")" && pwd)"
adb wait-for-device
for i in $(seq 1 90); do [ "$(adb shell getprop sys.boot_completed | tr -d '\r')" = 1 ] && break; sleep 2; done
sleep 8
adb shell input keyevent HOME; sleep 2
mkdir -p "$OUT/base" "$OUT/novo"
python3 "$D/medir_fontes.py" apks/novo.apk "$OUT/novo" "${VARIANTES:-0,16777216,33554432,67108864,50331648}" 2>&1 | tee "$OUT/log.txt"
exit 0
