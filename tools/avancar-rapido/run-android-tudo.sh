#!/bin/bash
# $1 = perfil. Usa /tmp/antes.apk e /tmp/depois.apk no MESMO emulador, alternados (a máquina do CI varia muito de um job para outro).
export RATE_MBPS=20   # ligação de 20 Mbps com o filme a ~8 Mbps
P=$1; A=/tmp/antes.apk; D=/tmp/depois.apk
t() { timeout 1300 bash tools/avancar-rapido/run-android.sh "$@"; }
REP=3 t $P $A antes
REP=3 t $P $D depois
SUBS=1 REP=3 t $P $A antes-leg
SUBS=1 REP=3 t $P $D depois-leg
EXTRA="--es gfFastSeek 1" REP=3 t $P $D depois-rapido
EXTRA="--es gfNetCache 1000" REP=3 t $P $D depois-cache1000
REP=3 t $P $A antes-2
REP=3 t $P $D depois-2
