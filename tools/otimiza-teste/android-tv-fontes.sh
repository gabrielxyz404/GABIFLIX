#!/bin/bash
# TV (emulador): do toque em "Ver" até a lista de fontes aparecer, base contra novo (os dois com o mesmo gancho de teste: gancho_tv.py), com um servidor de mentira
# (mock_tv.py na porta 8300: addon A responde em 1,5 s, addon B em 4 s) que CONTA os pedidos. $1 = apk base, $2 = apk novo, $3 = repetições.
# Cenários: s1 = o usuário olha o título 3 s e toca em Ver; s3 = fecha a janela e toca em Ver outra vez; s2 = só olha o título (6 s) e sai.
PKG=io.github.gabrielxyz404.gabiflix
BASE_APK=$1; NEW_APK=$2; N=${3:-3}; THINK=${THINK:-3}
OUT=${OUT:-shots}; mkdir -p $OUT; R=$OUT/tv-fontes.csv; : > $R; C=$OUT/tv-fontes-pedidos.txt; : > $C
MOCK=http://127.0.0.1:8300
adb root >/dev/null 2>&1; sleep 3
adb shell settings put global hide_error_dialogs 1
adb shell settings put global window_animation_scale 0; adb shell settings put global transition_animation_scale 0; adb shell settings put global animator_duration_scale 0
instalar() { adb install -r -d "$1" >/dev/null 2>&1 || adb install -r "$1" >/dev/null 2>&1 || { adb uninstall $PKG >/dev/null 2>&1; adb install -r "$1"; }; }
cat > /tmp/go.sh <<'EOS'
am start -n io.github.gabrielxyz404.gabiflix/.tv.TvHomeActivity --es gfTestApi http://10.0.2.2:8300/ --es gfTestMeta '{"id":"tt1000001","type":"movie","name":"Filme de Teste"}'
EOS
adb push /tmp/go.sh /data/local/tmp/go.sh >/dev/null
abrir() { adb shell am force-stop $PKG; sleep 2; curl -s $MOCK/__reset >/dev/null; adb logcat -c; adb shell sh /data/local/tmp/go.sh >/dev/null 2>&1; }
esperar() { # espera um texto no logcat (GFPERF) por até $2 s; 0 se achou
  for i in $(seq 1 $(( $2 * 2 ))); do adb logcat -d -s GFPERF 2>/dev/null | grep -q "$1" && return 0; sleep 0.5; done; return 1
}
epoch() { adb logcat -d -v epoch -s GFPERF 2>/dev/null | grep "$1" | sed -n "${2:-1}p" | awk '{print $1}'; }
dms() { python3 -c "print(round(($2-$1)*1000))" 2>/dev/null || echo NA; }
pedidos() { curl -s $MOCK/__count | python3 -c "
import sys,json
j=json.load(sys.stdin); print('streamA=%d streamB=%d meta=%d addons=%d' % (sum(v for k,v in j.items() if k.startswith('stream-addA')), sum(v for k,v in j.items() if k.startswith('stream-addB')), j.get('meta',0), j.get('api-addonCollectionGet',0)))"; }
for round in $(seq 1 $N); do
  for v in base novo; do
    [ $v = base ] && A=$BASE_APK || A=$NEW_APK
    instalar "$A"; adb shell pm clear $PKG >/dev/null 2>&1
    # s1 + s3
    abrir
    if esperar "meta pronta" 40; then
      sleep $THINK
      adb shell input keyevent DPAD_CENTER                      # toca em Ver
      esperar "fontes: lista n=[0-9]* fim=false" 20; esperar "fim=true" 20
      t0=$(epoch "janela aberta" 1); t1=$(epoch "fontes: lista" 1); t2=$(epoch "fim=true" 1)
      echo "$v,s1-primeira-lista-ms,$(dms $t0 $t1)" | tee -a $R; echo "$v,s1-lista-completa-ms,$(dms $t0 $t2)" | tee -a $R
      echo "$v s1 $(pedidos)" | tee -a $C
      adb shell input keyevent BACK; sleep 1
      adb shell input keyevent DPAD_CENTER                      # toca em Ver outra vez (dentro de 3 min)
      sleep 1
      t0=$(epoch "janela aberta" 2)
      for i in $(seq 1 40); do t1=$(adb logcat -d -v epoch -s GFPERF 2>/dev/null | grep 'fontes: lista' | awk -v t="${t0:-0}" '$1>=t{print $1; exit}'); [ -n "$t1" ] && break; sleep 0.5; done
      echo "$v,s3-segunda-abertura-ms,$(dms $t0 $t1)" | tee -a $R
      sleep 5; echo "$v s3 $(pedidos)" | tee -a $C
    else echo "$v,s1-primeira-lista-ms,NA" | tee -a $R; fi
    # s2: só olha o título
    abrir
    if esperar "meta pronta" 40; then sleep 6; echo "$v s2 $(pedidos)" | tee -a $C; fi
    adb shell am force-stop $PKG
  done
done
adb logcat -d -v epoch 2>/dev/null | grep -E "FATAL EXCEPTION|Fatal signal|ANR in|am_crash|am_anr" | head -20 > $OUT/fatais-tv-fontes.txt
echo "linhas fatais: $(wc -l < $OUT/fatais-tv-fontes.txt)"
