#!/bin/bash
# bisseção rápida do bloqueio da prova: só a versão nova e só alguns cenários (SO), com provas do momento do bloqueio (evidencia-depois.txt)
OUT=${1:-out}; mkdir -p "$OUT"
D="$(cd "$(dirname "$0")" && pwd)"
adb wait-for-device
for i in $(seq 1 90); do [ "$(adb shell getprop sys.boot_completed | tr -d '\r')" = 1 ] && break; sleep 2; done
sleep 8
adb shell input keyevent HOME; sleep 2
export SO=${SO:-filme-progresso,trailer-abre,filme-sem-progresso,serie}
VOLTAR=1 python3 "$D/prova.py" apks/novo.apk ${2:-depois} "$OUT" 2>&1 | tee "$OUT/log-${2:-depois}.txt"
exit 0
