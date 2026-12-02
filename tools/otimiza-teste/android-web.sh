#!/bin/bash
# Arranque do app no celular (emulador): tempo desde mandar abrir o app até a Início aparecer dentro do WebView, a frio (dados do app limpos) e a quente.
# Cada APK abre o site da sua versão (servidores locais: 8201 = site novo, 8202 = site base; os dois com o marcador injetado, que escreve "GFPERF inicio N" na consola).
# $1 = apk base, $2 = apk novo, $3 = repetições.
PKG=io.github.gabrielxyz404.gabiflix
BASE_APK=$1; NEW_APK=$2; N=${3:-5}
OUT=${OUT:-shots}; mkdir -p $OUT; R=$OUT/web.csv; : > $R
adb root >/dev/null 2>&1; sleep 3
adb shell settings put global hide_error_dialogs 1
epoch() { adb shell date +%s.%N | tr -d '\r' | cut -c1-14; }
instalar() { adb install -r -d "$1" >/dev/null 2>&1 || adb install -r "$1" >/dev/null 2>&1 || { adb uninstall $PKG >/dev/null 2>&1; adb install -r "$1"; }; }
medir() { # $1 = variante, $2 = modo, $3 = porta
  adb logcat -c; local t0=$(epoch)
  adb shell am start -n $PKG/.MainActivity --es gfTestWeb "http://10.0.2.2:$3/index.html" >/dev/null 2>&1
  local line="" n=""
  for i in $(seq 1 120); do
    line=$(adb logcat -d -v epoch 2>/dev/null | grep "GFPERF inicio" | head -1)
    [ -n "$line" ] && break; sleep 0.5
  done
  if [ -n "$line" ]; then
    local t1=$(echo "$line" | awk '{print $1}'); n=$(echo "$line" | grep -o "GFPERF inicio [0-9]*" | awk '{print $3}')
    echo "$1,$2-total-ms,$(python3 -c "print(round(($t1-$t0)*1000))")" | tee -a $R
    echo "$1,$2-na-pagina-ms,$n" | tee -a $R
  else echo "$1,$2-total-ms,NA" | tee -a $R; fi
  sleep 3
}
for round in $(seq 1 $N); do
  for v in base novo; do
    [ $v = base ] && A=$BASE_APK && PORT=8202 || { A=$NEW_APK; PORT=8201; }
    instalar "$A"
    adb shell am force-stop $PKG; adb shell pm clear $PKG >/dev/null 2>&1; sleep 1
    medir $v frio $PORT
    adb shell am force-stop $PKG; sleep 2
    medir $v quente $PORT
    adb shell am force-stop $PKG; sleep 1
  done
done
adb logcat -d -v epoch 2>/dev/null | grep -E "FATAL EXCEPTION|Fatal signal|ANR in|am_crash|am_anr" | head -20 > $OUT/fatais-web.txt
echo "linhas fatais: $(wc -l < $OUT/fatais-web.txt)"
