#!/bin/bash
# $1 = perfil (tel|tv)  $2 = apk  $3 = rótulo (antes|depois)
# Prova «avançar rápido» no emulador: o filme HEVC 10 bit (/tmp/media/filme-hevc10.mkv) é servido por HTTP com Range e latência simulada;
# N repetições de 1 toque e de 3 toques rápidos (avançar e recuar) pelo mesmo skip() do botão, medindo barra, posição e quadro novo ("MEDIDA fim ...").
set -x
PKG=io.github.gabrielxyz404.gabiflix
P=${1:-tel}; APK=${2}; L=${3:-depois}; REP=${REP:-5}
OUT=shots; mkdir -p $OUT
RES=$OUT/resultado-$P-$L.txt; : > $RES
BASE=http://10.0.2.2:8000; SRV=/tmp/avancar-servidor.log
adb install -r "$APK" || exit 1
adb root >/dev/null 2>&1; sleep 3
if [ "$P" = tel ]; then adb shell wm size 1080x2400; adb shell wm density 420; fi
adb shell settings put global hide_error_dialogs 1
adb shell settings put secure immersive_mode_confirmations confirmed
adb shell pm disable-user --user 0 com.google.android.apps.nexuslauncher >/dev/null 2>&1
adb logcat -G 16M
say() { echo "$*" | tee -a $RES; }
snap() { adb exec-out screencap -p > "$OUT/$L-$P-$1.png"; }
tst() { adb shell am broadcast -a io.github.gabrielxyz404.gabiflix.TEST -p $PKG --es cmd "$1" --es val "${2:-0}" >/dev/null 2>&1; }
medidas() { adb logcat -d | grep -c "MEDIDA fim"; }
pkill -f tools/avancar-rapido/servidor.py; sleep 1
LATENCY_MS=${LATENCY_MS:-80} RATE_MBPS=${RATE_MBPS:-0} LOG=$SRV nohup python3 tools/avancar-rapido/servidor.py /tmp/media 8000 >/tmp/avancar-servidor.out 2>&1 &
sleep 2; curl -sI http://127.0.0.1:8000/filme-hevc10.mkv | head -1
adb shell am force-stop $PKG; sleep 1; adb shell pm clear $PKG >/dev/null; adb logcat -c
EXTRA="${EXTRA:-}"
SUBT=""; SUBTV=""
if [ "${SUBS:-0}" = 1 ]; then SUBT="--esa subs $BASE/film.srt"; SUBTV="--es gfTestSubs $BASE/film.srt"; fi
if [ "$P" = tel ]; then adb shell am start -n $PKG/.PlayerActivity --es url "$BASE/filme-hevc10.mkv" $SUBT --es gfTrace 1 --es gfRx 1 $EXTRA
else adb shell am start -n $PKG/.tv.TvHomeActivity --es gfTestUrl "$BASE/filme-hevc10.mkv" $SUBTV --es gfTrace 1 --es gfRx 1 $EXTRA; fi
ok=0
for i in $(seq 1 90); do
  tst estado; sleep 2
  l=$(adb logcat -d | grep "ESTADO tempo" | tail -1)
  echo "$l" | grep -q "tocando=true" && echo "$l" | grep -qE "tempo=[1-9][0-9]{3,}" && { ok=1; break; }
done
say "a tocar: $ok ($(echo "$l" | sed 's/.*ESTADO/ESTADO/' | cut -c1-120))"
[ $ok = 1 ] || { adb logcat -d | tail -80 > $OUT/log-falha-$P-$L.txt; snap falha; }
sleep 10
tst seek 120; sleep 12
caso() {   # $1 = "delta,toques,intervalo"   $2 = nome   $3 = capturas sim|nao
  local before=$(medidas) nreq0=$(wc -l < $SRV)
  tst taps "$1"
  if [ "${3:-nao}" = sim ]; then sleep 0.35; snap "$2-a"; sleep 0.6; snap "$2-b"; fi
  for i in $(seq 1 120); do [ "$(medidas)" -gt "$before" ] && break; sleep 0.5; done
  local nreq=$(( $(wc -l < $SRV) - nreq0 ))
  local zero=$(tail -n +$((nreq0+1)) $SRV | awk '$2=="GET" && $3==0' | wc -l)
  say "SERVIDOR caso=$2 pedidos=$nreq desde_o_inicio=$zero"
  sleep 8
}
for r in $(seq 1 $REP); do
  cap=nao; [ $r = 1 ] && cap=sim
  caso "10000,1,100" "avancar-1-r$r" $cap
  caso "-10000,1,100" "recuar-1-r$r" nao
  caso "10000,3,100" "avancar-3-r$r" $cap
  caso "-10000,3,100" "recuar-3-r$r" nao
done
adb logcat -v epoch -d > $OUT/full-$P-$L.txt
grep -E "GabiFlixPlayer|AudioSync|AUDIOSYNC|libvlc|AndroidRuntime|FATAL|ANR in|MEDIDA|seek" $OUT/full-$P-$L.txt | tail -3000 > $OUT/log-$P-$L.txt
grep -c -E "FATAL EXCEPTION|ANR in" $OUT/full-$P-$L.txt | sed 's/^/linhas_fatais=/' | tee -a $RES
rm -f $OUT/full-$P-$L.txt
cp $SRV $OUT/servidor-pedidos-$P-$L.log
python3 tools/avancar-rapido/analisa.py "$P-$L=$OUT/log-$P-$L.txt,$OUT/resultado-$P-$L.txt" | tee $OUT/tabela-$P-$L.md
pkill -f tools/avancar-rapido/servidor.py
