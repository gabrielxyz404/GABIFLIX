#!/bin/bash
# Mede, no emulador, o tempo entre mandar abrir o filme e o primeiro quadro (evento Vout do libVLC), num servidor local, para dois APKs (base e novo)
# alternados; e, só no APK novo, o efeito do buffer inicial (gfNetCache) num servidor limitado. $1 = apk base, $2 = apk novo, $3 = repetições (padrão 5).
PKG=io.github.gabrielxyz404.gabiflix
BASE_APK=$1; NEW_APK=$2; N=${3:-5}
OUT=${OUT:-shots}; mkdir -p $OUT; R=$OUT/player.csv; : > $R
adb root >/dev/null 2>&1; sleep 3
adb shell settings put global hide_error_dialogs 1
adb shell settings put secure anr_show_background 0 2>/dev/null
{ echo "mem=$(adb shell grep MemTotal /proc/meminfo | tr -d '\r')"; echo "abi=$(adb shell getprop ro.product.cpu.abi | tr -d '\r')"; adb shell getprop ro.build.version.sdk | tr -d '\r'; } > $OUT/aparelho.txt
HOST=http://10.0.2.2
vout_ms() { # $1 = época (s.ms) em que mandou abrir; imprime ms até o primeiro Vout com saída, ou vazio
  local t0=$1 line
  for i in $(seq 1 90); do
    line=$(adb logcat -d -v epoch -s GabiFlixPlayer:I 2>/dev/null | grep "evento Vout, saídas=1" | head -1)
    if [ -n "$line" ]; then local t1=$(echo "$line" | awk '{print $2}'); python3 -c "print(round(($t1-$t0)*1000))"; return; fi
    sleep 0.5
  done
}
perf_lines() { adb logcat -d -v epoch -s GFPERF:I 2>/dev/null | sed 's/^ *//' ; }
epoch() { adb shell date +%s.%N | tr -d '\r' | cut -c1-14; }
instalar() { adb install -r -d "$1" >/dev/null 2>&1 || adb install -r "$1" >/dev/null 2>&1 || { adb uninstall $PKG >/dev/null 2>&1; adb install -r "$1"; }; }
# $1 = rótulo, $2 = cenário, $3 = url, resto = extras da intent
abrir_player() {
  local label=$1 cen=$2 url=$3; shift 3
  adb logcat -c
  local t0=$(epoch)
  adb shell am start -n $PKG/.PlayerActivity --es url "$url" "$@" >/dev/null 2>&1
  local ms=$(vout_ms $t0)
  echo "$label,$cen,${ms:-NA}" | tee -a $R
  perf_lines | grep -E "player \+|libvlc aquecido|parou para encher" | sed "s/^/  [$label $cen] /" >> $OUT/perf-linhas.txt
  sleep 12   # deixa tocar um pouco (conta paragens do buffer)
  perf_lines | grep -c "parou para encher" | sed "s/^/$label,$cen-paragens,/" | tee -a $R
  adb shell input keyevent KEYCODE_BACK; sleep 1; adb shell am force-stop $PKG; sleep 1
}
for round in $(seq 1 $N); do
  for v in base novo; do
    [ $v = base ] && A=$BASE_APK || A=$NEW_APK
    instalar "$A"; adb shell pm clear $PKG >/dev/null 2>&1
    # 1) processo novo (sem nada aquecido): o libVLC é criado no momento
    adb shell am force-stop $PKG; sleep 1
    abrir_player $v frio-rapido $HOST:8000/film.mkv
    # 2) app aberto e parado uns segundos antes (o APK novo já aquecido o libVLC)
    adb shell am start -n $PKG/.MainActivity --es gfTestWeb "http://10.0.2.2:8201/index.html" >/dev/null 2>&1
    sleep 11
    adb shell dumpsys meminfo $PKG 2>/dev/null | grep -E "TOTAL PSS|TOTAL  " | head -1 | tr -s ' ' | sed "s/^/$v,memoria-app-aberta-pss-kb,/" >> $OUT/memoria.txt
    abrir_player $v aquecido-rapido $HOST:8000/film.mkv
  done
done
# 3) servidor limitado (~1,5x o bitrate do filme): o efeito do buffer inicial no APK novo, sem aquecimento (isola o buffer)
instalar "$NEW_APK"; adb shell pm clear $PKG >/dev/null 2>&1
for round in $(seq 1 $N); do
  for c in 3000 2000 1500 1000; do
    adb shell am force-stop $PKG; sleep 1
    abrir_player "buf$c" limitado-1.5x $HOST:8001/film.mkv --es gfNetCache $c --es gfNoWarm 1
  done
done
for round in $(seq 1 $N); do
  for c in 3000 1500 1000; do
    adb shell am force-stop $PKG; sleep 1
    abrir_player "buf$c" limitado-1.15x $HOST:8002/film.mkv --es gfNetCache $c --es gfNoWarm 1
  done
done
adb logcat -d -v epoch 2>/dev/null | grep -E "FATAL EXCEPTION|Fatal signal|ANR in|am_crash|am_anr|has died" | head -20 > $OUT/fatais.txt
echo "linhas fatais: $(wc -l < $OUT/fatais.txt)"
