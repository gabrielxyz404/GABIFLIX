#!/bin/bash
OUT=${1:-out}; mkdir -p "$OUT"
D="$(cd "$(dirname "$0")" && pwd)"
adb wait-for-device
for i in $(seq 1 90); do [ "$(adb shell getprop sys.boot_completed | tr -d '\r')" = 1 ] && break; sleep 2; done
sleep 8
adb shell input keyevent HOME; sleep 2
mkdir -p "$OUT/base" "$OUT/novo"
python3 "$D/medir_fontes.py" apks/novo.apk "$OUT/novo" "${VARIANTES:-0,1,2,4,8,16,32,64,128,256,512,4096,8192,65536,131072,262144,524288,1048576,2097152,4194304,8388608,16773118}" 2>&1 | tee "$OUT/log.txt"
exit 0
