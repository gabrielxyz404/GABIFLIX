#!/bin/bash
# $1 = nome do branch (tv-fluidez-run-...). "rapido" no nome encurta tudo; "so-novo" mede só a versão nova (sem comparação).
OUT=out; mkdir -p "$OUT"
adb wait-for-device
for i in $(seq 1 90); do [ "$(adb shell getprop sys.boot_completed | tr -d '\r')" = 1 ] && break; sleep 2; done
sleep 8
adb shell input keyevent HOME; sleep 2
export RAPIDO=0
[[ "$1" == *rapido* ]] && export RAPIDO=1
D="$(dirname "$0")"
if [[ "$1" != *so-novo* ]]; then
  python3 "$D/medir.py" apks/base.apk base "$OUT" 2>&1 | tee "$OUT/log-base.txt"
fi
ABERTURA=1 python3 "$D/medir.py" apks/novo.apk novo "$OUT" 2>&1 | tee "$OUT/log-novo.txt"
exit 0
