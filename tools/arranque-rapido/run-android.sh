#!/bin/bash
# Prova «arranque e saltos rápidos» no emulador (telemóvel ou TV). Uso: run-android.sh PERFIL REDE VARIANTE...
#   PERFIL = tel|tv   REDE = rapida (sem limite) | limitada (RATE_MBPS por ligação, 8 por omissão)   VARIANTES = nomes separados por vírgula (ver resolve())
# Para cada variante: REPA aberturas a frio (A = do «am start» ao 1.º quadro e ao tempo a andar, mais as marcas GFPERF), e uma sessão em que se contam as
# paragens nos primeiros STALL s e depois REPB repetições de ±10 s e de ±5 min (B = do toque ao quadro novo, pela sonda «taps»). Nada é publicado.
# Os registos em bruto ficam em shots/raw/ (uma linha «T0 <época>» e as linhas GFPERF / MEDIDA / GabiFlixPlayer); tools/arranque-rapido/analisa.py faz as tabelas.
PKG=io.github.gabrielxyz404.gabiflix
P=$1; NET=$2; LISTA=${3:-base}
REPA=${REPS%%,*}; REPB=${REPS##*,}; REPA=${REPA:-5}; REPB=${REPB:-4}; STALL=${STALL:-120}
OUT=shots; RAW=$OUT/raw; mkdir -p $RAW
BASE=http://10.0.2.2:8000; SRV=/tmp/arranque-servidor.log
adb root >/dev/null 2>&1; sleep 3
if [ "$P" = tel ]; then adb shell wm size 1080x2400; adb shell wm density 420; fi
adb shell settings put global hide_error_dialogs 1
adb shell settings put secure immersive_mode_confirmations confirmed
adb shell pm disable-user --user 0 com.google.android.apps.nexuslauncher >/dev/null 2>&1
adb logcat -G 16M
{ echo "perfil=$P rede=$NET"; adb shell getprop ro.build.version.sdk; adb shell wm size; adb shell grep MemTotal /proc/meminfo; adb shell getprop ro.product.cpu.abi; nproc; } | tr -d '\r' > $OUT/aparelho-$P-$NET.txt
RATE=0; [ "$NET" = limitada ] && RATE=${RATE_MBPS:-8}
pkill -f tools/arranque-rapido/servidor.py; sleep 1
LATENCY_MS=${LATENCY_MS:-80} RATE_MBPS=$RATE LOG=$SRV nohup python3 tools/arranque-rapido/servidor.py /tmp/media 8000 >/tmp/arranque-servidor.out 2>&1 &
sleep 2; curl -sI http://127.0.0.1:8000/filme.mkv | head -1
tst() { adb shell am broadcast -a io.github.gabrielxyz404.gabiflix.TEST -p $PKG --es cmd "$1" --es val "${2:-0}" >/dev/null 2>&1; }
perfn() { adb logcat -d -s GFPERF:I | grep -c "$1"; }
# abre o leitor como a app (telemóvel: PlayerActivity; TV: o gancho de teste da TV, que reencaminha os extras gf* quando há legendas de teste)
abre() { # $1 = extras; escreve o T0 (época do aparelho, s) em $T0F
  if [ "$P" = tel ]; then CMD="am start -n $PKG/.PlayerActivity --es url $BASE/filme.mkv --esa subs $BASE/film.srt --es gfRx 1 $1"
  else CMD="am start -n $PKG/.tv.TvHomeActivity --es gfTestUrl $BASE/filme.mkv --es gfTestSubs $BASE/film.srt --es gfRx 1 $1"; fi
  adb shell "date +%s.%N; $CMD" | tr -d '\r' | head -1 > $T0F.t
}
espera() { # $1 = padrão no GFPERF, $2 = segundos máximos
  for i in $(seq 1 $(( $2 * 4 ))); do [ "$(perfn "$1")" -gt 0 ] && return 0; sleep 0.25; done; return 1
}
guarda() { # $1 = ficheiro
  { echo "T0 $(cat $T0F.t)"; adb logcat -v epoch -d | grep -E "GFPERF|MEDIDA|GabiFlixPlayer.*(seek|recupera|ciclo: evento Vout|ESTADO tempo)|FATAL EXCEPTION|ANR in" | sed 's/^ *//'; } > $1
  echo "SRV $(wc -l < $SRV)" >> $1
}
medidas() { adb logcat -d | grep -c "MEDIDA fim"; }
caso() { # $1 = "delta,toques,intervalo"
  local before=$(medidas)
  tst taps "$1"
  for i in $(seq 1 160); do [ "$(medidas)" -gt "$before" ] && break; sleep 0.5; done
  sleep 5
}
# nome da variante -> APK e extras da intent (os ganchos gf* só existem no APK «novo»; o «antes» é a main sem eles)
resolve() {
  APK=/tmp/novo.apk; EX=""
  case $1 in
    base|base2) ;;                                        # APK da branch com os valores de produção (nada nos extras)
    c6000) EX="--es gfNetCache 6000";; c300) EX="--es gfNetCache 300";; c2000) EX="--es gfNetCache 2000";; c1500) EX="--es gfNetCache 1500";; c1000) EX="--es gfNetCache 1000";; c700) EX="--es gfNetCache 700";;
    fast) EX="--es gfFastSeek 1";;
    cj0) EX="--es gfMediaOpt :clock-jitter=0";;
    fc300) EX="--es gfMediaOpt :file-caching=300,:live-caching=300,:disc-caching=300";;
    all300) EX="--es gfNetCache 300 --es gfVlcOpt --clock-jitter=0,--file-caching=300,--live-caching=300 --es gfMediaOpt :clock-jitter=0,:file-caching=300,:live-caching=300";;
    win100) EX="--es gfSeekWin 100";; win0) EX="--es gfSeekWin 0";;
    combo) EX="--es gfNetCache 1000 --es gfFastSeek 1 --es gfSeekWin 100";;
    antes) APK=/tmp/antes.apk;; depois) ;;
    *) echo "variante desconhecida: $1"; return 1;;
  esac
}
T0F=/tmp/t0
install_for() { [ "$APK" != "$CUR" ] && { adb install -r -d "$APK" >/dev/null 2>&1 || { adb uninstall $PKG >/dev/null 2>&1; adb install -r "$APK" || exit 1; }; CUR=$APK; }; }
VARS=$(echo "$LISTA" | tr ',' ' ')
# --- A: as aberturas a frio intercaladas (repetição por fora, variante por dentro), para a deriva do emulador não favorecer a 1.ª variante ---
for r in $(seq 1 $REPA); do
  for L in $VARS; do
    resolve $L || continue; install_for
    echo "=== A $P $NET $L r$r ($EX)"
    adb shell am force-stop $PKG; sleep 1.5; adb shell pm clear $PKG >/dev/null; adb logcat -c; : > $SRV
    abre "$EX"
    espera "tempo a andar" 90 || echo "A $L r$r: sem tempo a andar"
    sleep 1
    guarda $RAW/$P-$NET-$L-A$r.txt; cp $SRV $RAW/$P-$NET-$L-A$r.srv
  done
done
# --- S e B: uma sessão por variante (paragens nos primeiros STALL s e depois os saltos) ---
for L in $VARS; do
  resolve $L || continue; install_for
  echo "=== S/B $P $NET $L ($EX)"
  adb shell am force-stop $PKG; sleep 1.5; adb shell pm clear $PKG >/dev/null; adb logcat -c; : > $SRV
  abre "$EX"
  espera "tempo a andar" 90 || echo "B $L: sem tempo a andar"
  S0=$(date +%s)
  if [ "$NET" = limitada ]; then while [ $(( $(date +%s) - S0 )) -lt $STALL ]; do sleep 2; done; else sleep 20; fi
  tst estado; sleep 1.5
  guarda $RAW/$P-$NET-$L-S.txt
  adb logcat -c
  tst seek 120; sleep 15
  for r in $(seq 1 $REPB); do
    caso "10000,1,100"; caso "-10000,1,100"
    caso "300000,1,100"; caso "-300000,1,100"
  done
  guarda $RAW/$P-$NET-$L-B.txt; cp $SRV $RAW/$P-$NET-$L-B.srv
  adb logcat -d | grep -cE "FATAL EXCEPTION|ANR in" | sed "s/^/linhas_fatais $L: /"
done
adb shell am force-stop $PKG
pkill -f tools/arranque-rapido/servidor.py
python3 tools/arranque-rapido/analisa.py $RAW $P $NET | tee $OUT/tabela-$P-$NET.md
