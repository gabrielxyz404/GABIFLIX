#!/bin/bash
# $1 = pasta de saída. Corre as provas da TV do «Continuar a ver» no emulador: a app nova (depois) e a main de antes (antes), no mesmo servidor de mentira.
# Se o emulador (poucos recursos) deixar de responder, o passo falha (exit 1) e a tentativa seguinte, com emulador novo, só faz o que falta.
OUT=${1:-out}; mkdir -p "$OUT"
D="$(cd "$(dirname "$0")" && pwd)"
adb wait-for-device
for i in $(seq 1 90); do [ "$(adb shell getprop sys.boot_completed | tr -d '\r')" = 1 ] && break; sleep 2; done
sleep 8
adb shell input keyevent HOME; sleep 2
FALTA=0
for par in "novo depois" "base antes"; do
  set -- $par
  [ -f "$OUT/feito-$2" ] && continue
  timeout 700 python3 -u "$D/tv_continuar.py" apks/$1.apk $2 "$OUT" 2>&1 | tee -a "$OUT/log-$2.txt"
  r=${PIPESTATUS[0]}
  if [ "$r" = 0 ]; then touch "$OUT/feito-$2"; else FALTA=1; rm -f "$OUT"/resultado-$2.json; fi
done
exit $FALTA
