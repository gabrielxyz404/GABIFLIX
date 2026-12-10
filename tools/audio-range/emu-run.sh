#!/bin/bash
# No emulador de TV: o mesmo filme de teste, três vezes -- captura antiga (gfAudioRange=off), nova (on) e as duas lado a lado (compare: o PCM novo x o antigo,
# correlação e desvio, e os bytes de cada um). Mostra também a decisão da sincronização nos três casos (tem de ser igual). $1 = apk. Nunca publica o app.
PKG=io.github.gabrielxyz404.gabiflix
APK=$1
OUT=shots; mkdir -p $OUT
BASE=http://10.0.2.2:8000
adb install -r "$APK" || exit 1
adb root >/dev/null 2>&1; sleep 3
adb shell settings put global hide_error_dialogs 1
adb shell settings put secure anr_show_background 0 2>/dev/null
glog() { adb logcat -v epoch -d 2>/dev/null; }
resumed() { adb shell dumpsys activity activities | grep -m1 -E "mResumedActivity|ResumedActivity" | tr -d '\r'; }
run_case() { # nome modo
  local name=$1 mode=$2
  adb shell am force-stop $PKG; sleep 1; adb shell pm clear $PKG >/dev/null; adb logcat -c
  : > /tmp/server-bytes.log
  local t0=$(date +%s)
  adb shell am start -n $PKG/.tv.TvHomeActivity --es gfTestUrl "$BASE/film.mkv" --es gfTestSubs "$BASE/film.srt" --es gfAudioStartSec 5 --es gfNoReport true --es gfAudioRange $mode > $OUT/am-$name.txt 2>&1
  local done=0
  while [ $(( $(date +%s) - t0 )) -lt 560 ]; do
    sleep 6
    resumed | grep -q PlayerActivity || { echo "$name: saiu do player"; break; }
    if glog | grep -q "AUDIOSYNC resultado:"; then done=1; break; fi
  done
  sleep 5
  glog | grep -E "AUDIOSYNC|AudioRange|libc|DEBUG|AndroidRuntime|am_crash|am_proc_died" > $OUT/log-$name.txt
  echo "== $name (modo $mode) analise_terminou=$done em $(( $(date +%s) - t0 )) s" | tee -a $OUT/resultado.txt
  grep -E "RANGE|COMPARA" $OUT/log-$name.txt | sed 's/^[0-9.]* //' | head -40 | tee -a $OUT/resultado.txt
  grep -E "captura [0-9]+ s \+" $OUT/log-$name.txt | sed 's/^[0-9.]* //' | head -20 | tee -a $OUT/resultado.txt
  grep -E "AUDIOSYNC resultado:" $OUT/log-$name.txt | tail -1 | sed 's/^[0-9.]* //' | tee -a $OUT/resultado.txt
  grep -cE "FATAL EXCEPTION|Fatal signal" $OUT/log-$name.txt | sed "s/^/$name linhas fatais: /" | tee -a $OUT/resultado.txt
  cp /tmp/server-bytes.log $OUT/servidor-$name.txt 2>/dev/null
  awk '{s+=substr($4,6)} END {printf "servidor enviou %.1f MB no total (inclui o filme a tocar no player)\n", s/1048576}' /tmp/server-bytes.log | tee -a $OUT/resultado.txt
  adb exec-out screencap -p > $OUT/$name.png
}
run_case antigo off
run_case comparar compare
run_case novo on
echo FIM >> $OUT/resultado.txt
exit 0
