#!/bin/bash
# $1 = nome do branch (polir-tv-run-...). "rapido" encurta tudo; "so-novo" mede só a versão nova.
# Com "variantes" no nome: só as animações (T4) na base e nas três variantes das camadas da ficha da versão nova (gfAnim A = como estava, B = só a página que entra, C = nenhuma).
OUT=out; mkdir -p "$OUT"
adb wait-for-device
for i in $(seq 1 90); do [ "$(adb shell getprop sys.boot_completed | tr -d '\r')" = 1 ] && break; sleep 2; done
sleep 8
adb shell input keyevent HOME; sleep 2
adb shell input keyevent KEYCODE_DPAD_RIGHT; sleep 1     # um emulador novo está em modo de toque: nenhuma vista aceita foco até uma tecla de navegação (o Fire TV nunca está)
export RAPIDO=0
[[ "$1" == *rapido* ]] && export RAPIDO=1
D="$(dirname "$0")"
if [[ "$1" == *variantes* ]]; then
  export SO_T4=1
  for v in A B C A B C; do   # duas rondas, para ver o ruído do emulador
    ROT=novo$v; [ -f "$OUT/resultado-$ROT.json" ] && ROT=novo${v}2
    GF_EXTRAS="--es gfAnim $v" python3 "$D/medir.py" apks/novo.apk $ROT "$OUT" 2>&1 | tee "$OUT/log-$ROT.txt"
  done
  python3 "$D/medir.py" apks/base.apk base "$OUT" 2>&1 | tee "$OUT/log-base.txt"
  exit 0
fi
if [[ "$1" != *so-novo* ]]; then
  python3 "$D/medir.py" apks/base.apk base "$OUT" 2>&1 | tee "$OUT/log-base.txt"
fi
python3 "$D/medir.py" apks/novo.apk novo "$OUT" 2>&1 | tee "$OUT/log-novo.txt"
exit 0
