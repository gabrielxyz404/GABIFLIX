#!/bin/bash
# $1 = app novo, $2 = app da main. Tempo do play() ao filme a andar, com um serviço que demora 1200 ms a dar o link (ver server.py)
O=$PWD/shots; mkdir -p $O; N=${N:-4}; URL=http://127.0.0.1:8000/r/1200/f.mkv; L=/tmp/frameplay-player.log
K=$(python3 - "$URL" <<'P'
import sys
h=5381
for b in sys.argv[1].encode(): h=(h*33+b)%2**64
print('fp-pos-%d'%h)
P
)
mede() { local app=$1 v=$2 c=$3 p=$4 i j B; shift 4; B=$(/usr/libexec/PlistBuddy -c 'Print :CFBundleIdentifier' "$app/Contents/Info.plist")
  for i in $(seq 1 $N); do
    defaults write "$B" "$K" -float $p; rm -f $L; curl -s "http://127.0.0.1:8000/marca/$v-$c-$i"
    env "$@" "$app/Contents/MacOS/FramePlay" --gf-test-play "$URL" - > /tmp/out.txt 2>&1 &
    for j in $(seq 1 60); do sleep 1; python3 tools/arranque-teste/mac-ler.py $L $p >/dev/null && break; done; sleep 1
    pkill -x FramePlay; sleep 2; cp $L $O/log-$v-$c-$i.txt 2>/dev/null
    echo "mac $v $c $(python3 tools/arranque-teste/mac-ler.py $L $p)" | tee -a $O/r-mac.txt
  done; }
mede "$2" aquece inicio 0 A=1; mede "$1" aquece inicio 0 A=1
for x in "inicio 0" "meio 300000"; do set -- "$1" "$2" $x
  mede "$2" base $3 $4 A=1; mede "$1" novo $3 $4 A=1; mede "$1" pronto $3 $4 FP_TEST_WARM=1; mede "$1" rapido $3 $4 FP_TEST_WARM=1 FP_FAST_SEEK=1; done
