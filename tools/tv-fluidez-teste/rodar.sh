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
# corre <rótulo> <apk base|novo> <abertura 0|1>: só as fases do arranque (frio/quente e quadros dos primeiros segundos); regista a ordem em ordem.txt
corre() {
  echo "$1" >> "$OUT/ordem.txt"
  SO_ARRANQUE=1 ABERTURA=$3 python3 "$D/medir.py" apks/$2.apk "$1" "$OUT" 2>&1 | tee "$OUT/log-$1.txt"
}
if [[ "$1" == *so-arranque* ]]; then
  # só o arranque, em várias ordens, e com a abertura ligada e desligada na MESMA apk (novosem = a versão nova sem a camada): separa o custo da camada do resto da mudança
  corre base base 0; corre novo novo 1; corre novosem novo 0; corre base2 base 0; corre novosem2 novo 0; corre novo2 novo 1
  corre novo3 novo 1; corre novosem3 novo 0; corre base3 base 0
  python3 "$D/ordem.py" "$OUT" | tee "$OUT/ordem.md"
  exit 0
fi
if [[ "$1" == *so-capturas* ]]; then   # só as capturas do aspeto da versão nova (1080p, dados de exemplo)
  SO_CAPTURAS=1 ABERTURA=0 python3 "$D/medir.py" apks/novo.apk novo "$OUT" 2>&1 | tee "$OUT/log-novo.txt"
  exit 0
fi
if [[ "$1" != *so-novo* ]]; then
  ABERTURA=1 python3 "$D/medir.py" apks/base.apk base "$OUT" 2>&1 | tee "$OUT/log-base.txt"
fi
ABERTURA=1 python3 "$D/medir.py" apks/novo.apk novo "$OUT" 2>&1 | tee "$OUT/log-novo.txt"
exit 0
