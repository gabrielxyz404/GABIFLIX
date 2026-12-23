#!/bin/bash
# $1 = apk novo, $2 = apk da main, $3 = tel|tv, $4 = repetições. Tempo do play() ao primeiro quadro e ao filme a andar, com um serviço que demora 1200 ms a dar o link.
PKG=io.github.gabrielxyz404.gabiflix; O=$PWD/shots; mkdir -p $O; K=$3; N=${4:-4}; RES=${RES:-1200}
URL=http://10.0.2.2:8000/r/$RES/f.mkv
adb root >/dev/null; sleep 5; adb wait-for-device; adb logcat -G 16M; adb shell settings put global hide_error_dialogs 1; adb shell settings put secure immersive_mode_confirmations confirmed
# $1 = nome do registo, $2 = ponto de retoma (ms), resto = extras do leitor
abre() { local n=$1 p=$2; shift 2; if [ "$PRONTO" = 1 ]; then adb shell input keyevent 4; sleep 2; adb shell input keyevent 3; else adb shell am force-stop $PKG; fi; sleep 3; adb logcat -c; curl -s "http://127.0.0.1:8000/marca/$n"
  local X="--es gfStartMs $p $*"
  if [ $K = tv ]; then adb shell "am start -n $PKG/.tv.TvHomeActivity --es gfTestUrl $URL --es gfTestSubs http://10.0.2.2:8000/nada.srt $X" >/dev/null
  else adb shell "am start -n $PKG/.PlayerActivity --es url $URL --es title Teste $X" >/dev/null; fi
  local j; for j in $(seq 1 45); do adb logcat -d -v time | grep -aq 'a andar no ponto certo' && break; sleep 1; done; sleep 1
  adb logcat -d -v time > $O/log-$n.txt; }
ms() { grep -aoE "player \+[0-9]+ ms: $2" $O/log-$1.txt | head -1 | grep -oE '[0-9]+' | head -1; }
mede() { local v=$1 c=$2 p=$3 i; shift 3; for i in $(seq 1 $N); do abre $v-$c-$i $p "$@"; echo "$K $v $c quadro=$(ms $v-$c-$i 'primeiro quadro') andar=$(ms $v-$c-$i 'a andar no ponto certo')" | tee -a $O/r-$K.txt; done; }
if [ -n "$BASE" ]; then adb install -r "$2" >/dev/null || exit 1; abre aquece1 0; mede base inicio 0; mede base meio 300000; fi
adb install -r "$1" >/dev/null || exit 1
abre aquece2 0; mede novo inicio 0; mede novo meio 300000; mede noponto meio 300000 --es gfAbrirNoPonto 1
if [ $K = tel ]; then mede rmedia meio 300000 --es gfAbrirNoPonto 1 --es gfRapido media; mede rsalto meio 300000 --es gfRapido salto; fi
# link já conhecido (o que acontece com «Continuar»: a ficha pede o link antes do toque): a app fica viva entre aberturas
PRONTO=1; mede pronto inicio 0; mede pronto meio 300000 --es gfAbrirNoPonto 1
python3 - $O/r-$K.txt <<'PY' | tee -a $O/r-$K.txt
import re,sys,statistics as s
d={}
for l in open(sys.argv[1]):
    m=re.match(r'(\w+) (\w+) (\w+) quadro=(\d+) andar=(\d+)',l)
    if m: d.setdefault((m[1],m[3],m[2]),[]).append((int(m[4]),int(m[5])))
for k,v in sorted(d.items()): print('MEDIANA',*k,'quadro',int(s.median(x[0] for x in v)),'andar',int(s.median(x[1] for x in v)),'n',len(v))
PY
