#!/bin/bash
# $1 = apk novo, $2 = apk da main, $3 = tel|tv, $4 = repetições. Tempo do play() ao primeiro quadro e ao filme a andar, com um serviço que demora 1200 ms a dar o link.
PKG=io.github.gabrielxyz404.gabiflix; O=$PWD/shots; mkdir -p $O; K=$3; N=${4:-5}; RES=${RES:-1200}
URL=http://10.0.2.2:8000/r/$RES/f.mkv
adb root >/dev/null; sleep 5; adb wait-for-device; adb logcat -G 16M; adb shell settings put global hide_error_dialogs 1; adb shell settings put secure immersive_mode_confirmations confirmed
abre() { adb shell am force-stop $PKG; sleep 3; adb logcat -c; curl -s "http://127.0.0.1:8000/marca/$1"
  if [ $K = tv ]; then adb shell "am start -n $PKG/.tv.TvHomeActivity --es gfTestUrl $URL --es gfTestSubs http://10.0.2.2:8000/nada.srt --es gfTestType movie --es gfTestId $3 --es gfTestTitle Teste" >/dev/null
  else adb shell "am start -n $PKG/.PlayerActivity --es url $URL --es type movie --es id $3 --es title Teste --el start $2" >/dev/null; fi
  for i in $(seq 1 45); do adb logcat -d -v time | grep -q 'a andar no ponto certo' && break; sleep 1; done; sleep 1
  adb logcat -d -v time > $O/log-$K-$1.txt; }
ms() { grep -oE "player \+[0-9]+ ms: $2" $O/log-$K-$1.txt | head -1 | grep -oE '[0-9]+' | head -1; }
for V in base novo; do
  [ $V = base ] && adb install -r "$2" >/dev/null || adb install -r "$1" >/dev/null || exit 1
  abre aquece-$V 0 tt0000001
  for i in $(seq 1 $N); do
    abre $V-inicio-$i 0 tt0000001; echo "$K $V inicio quadro=$(ms $V-inicio-$i 'primeiro quadro') andar=$(ms $V-inicio-$i 'a andar no ponto certo')" | tee -a $O/r-$K.txt
    [ $K = tel ] && { abre $V-meio-$i 300000 tt0000001; echo "$K $V meio quadro=$(ms $V-meio-$i 'primeiro quadro') andar=$(ms $V-meio-$i 'a andar no ponto certo')" | tee -a $O/r-$K.txt; }
  done
done
python3 - $O/r-$K.txt <<'PY' | tee -a $O/r-$K.txt
import re,sys,statistics as s
d={}
for l in open(sys.argv[1]):
    m=re.match(r'(\w+) (\w+) (\w+) quadro=(\d+) andar=(\d+)',l)
    if m: d.setdefault((m[1],m[3],m[2]),[]).append((int(m[4]),int(m[5])))
for k,v in sorted(d.items()): print('MEDIANA',*k,'quadro',int(s.median(x[0] for x in v)),'andar',int(s.median(x[1] for x in v)),'n',len(v))
PY
