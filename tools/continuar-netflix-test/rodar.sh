#!/bin/bash
# $1 = pasta de saída. Corre as provas da TV do «Continuar a ver» no emulador: a app nova (depois) e a main de antes (antes), no mesmo servidor de mentira.
OUT=${1:-out}; mkdir -p "$OUT"
D="$(cd "$(dirname "$0")" && pwd)"
adb wait-for-device
for i in $(seq 1 90); do [ "$(adb shell getprop sys.boot_completed | tr -d '\r')" = 1 ] && break; sleep 2; done
sleep 8
adb shell input keyevent HOME; sleep 2
timeout 780 python3 -u "$D/tv_continuar.py" apks/novo.apk depois "$OUT" 2>&1 | tee "$OUT/log-depois.txt"
timeout 780 python3 -u "$D/tv_continuar.py" apks/base.apk antes "$OUT" 2>&1 | tee "$OUT/log-antes.txt"
exit 0
