#!/bin/bash
# $1 = perfil  $2 = apk  $3 = antes|depois. Passagens: normal, com legenda (motor a correr) e, no "depois", com o seek rápido ligado.
export RATE_MBPS=20   # ligação de 20 Mbps com o filme a ~8 Mbps
P=$1; APK=$2; V=$3
REP=5 timeout 1500 bash tools/avancar-rapido/run-android.sh $P $APK $V
SUBS=1 REP=3 timeout 1200 bash tools/avancar-rapido/run-android.sh $P $APK $V-leg
if [ "$V" = depois ]; then
  EXTRA="--es gfFastSeek 1" REP=5 timeout 1500 bash tools/avancar-rapido/run-android.sh $P $APK depois-rapido
  EXTRA="--es gfFastSeek 1" SUBS=1 REP=3 timeout 1200 bash tools/avancar-rapido/run-android.sh $P $APK depois-rapido-leg
  EXTRA="--es gfNetCache 1000" REP=4 timeout 1500 bash tools/avancar-rapido/run-android.sh $P $APK depois-cache1000
fi
