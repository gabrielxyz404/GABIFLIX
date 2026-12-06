#!/bin/bash
# $1 = pasta de saída; $2 = "prova" (capturas, navegação e funções, antes e depois) ou "medidas" (métricas antes/depois). RAPIDO=1 encurta as medições.
OUT=${1:-out}; MODO=${2:-prova}; mkdir -p "$OUT"
D="$(cd "$(dirname "$0")" && pwd)"
adb wait-for-device
for i in $(seq 1 90); do [ "$(adb shell getprop sys.boot_completed | tr -d '\r')" = 1 ] && break; sleep 2; done
sleep 8
adb shell input keyevent HOME; sleep 2
if [ "$MODO" = prova ]; then
  RETOMAR=1 python3 "$D/prova.py" apks/novo.apk depois "$OUT" 2>&1 | tee -a "$OUT/log-depois.txt"
  [ "${PIPESTATUS[0]}" = 75 ] && exit 1
  # a main de antes, só nos cenários novos (Semelhantes e elenco): mostra o que muda (as verificações novas falham nela, como esperado)
  [ -f "$OUT/resultado-base.json" ] || SO=semelhantes-rapido,semelhantes-refina,elenco python3 "$D/prova.py" apks/base.apk base "$OUT" 2>&1 | tee "$OUT/log-base.txt"
else
  python3 "$D/medir.py" apks/base.apk antes "$OUT" 2>&1 | tee "$OUT/log-medir-antes.txt"
  python3 "$D/medir.py" apks/novo.apk depois "$OUT" 2>&1 | tee "$OUT/log-medir-depois.txt"
  python3 "$D/abab.py" apks/base.apk apks/novo.apk "$OUT" 2>&1 | tee "$OUT/log-abab.txt"
fi
exit 0
