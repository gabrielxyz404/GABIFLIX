#!/bin/bash
# Prova, com o próprio libVLC (a mesma cadeia sout do app), o que sai do transcode SEM channels=: número de canais, máscara, ordem. Um tom por canal.
# Uso: probe_vlc.sh <pasta de saída> <classpath do bench>   (precisa de ffmpeg, cvlc)
set -u
OUT="$1"; CP="$2"; mkdir -p "$OUT"; cd "$OUT"
FAIL=0
tones() {  # $1 = layout, $2 = n canais, $3 = lista de entradas do join, $4 = saída
  local layout=$1 n=$2 ins=$3 map=$4 f=$5
  local inputs=""; local k=0
  for fr in $ins; do inputs="$inputs -f lavfi -t 20 -i sine=frequency=$fr:sample_rate=48000"; k=$((k+1)); done
  ffmpeg -v error -y $inputs -filter_complex "join=inputs=$n:channel_layout=$layout:map=$map" "$f"
}
vlcwav() {  # $1 = entrada, $2 = saída, $3 = 'channels=N,' ou vazio
  cvlc -I dummy --no-video --no-spu --no-lua --no-osd --play-and-exit "$1" --sout "#transcode{acodec=s16l,${3}samplerate=16000}:std{access=file,mux=wav,dst=$PWD/$2}" vlc://quit > "vlc_$2.log" 2>&1 || echo "cvlc terminou com erro em $2"
}
check() {  # $1 = rótulo, $2 = wav, $3 = canais esperados
  echo "=== $1"; java -cp "$CP" io.github.gabrielxyz404.gabiflix.audiosync.ProbeOrder "$2" "$3" || FAIL=1
}
# 5.1 (traseiros "back"), 5.1(side), 5.0, 7.1, estéreo; em AC3, E-AC3, AAC, DTS, FLAC
tones 5.1 6 "440 554 660 60 880 990" "0.0-FL|1.0-FR|2.0-FC|3.0-LFE|4.0-BL|5.0-BR" t51.wav
tones "5.1(side)" 6 "440 554 660 60 880 990" "0.0-FL|1.0-FR|2.0-FC|3.0-LFE|4.0-SL|5.0-SR" t51s.wav
tones 5.0 5 "440 554 660 880 990" "0.0-FL|1.0-FR|2.0-FC|3.0-BL|4.0-BR" t50.wav
tones 7.1 8 "440 554 660 60 880 990 1100 1200" "0.0-FL|1.0-FR|2.0-FC|3.0-LFE|4.0-BL|5.0-BR|6.0-SL|7.0-SR" t71.wav
tones stereo 2 "440 554" "0.0-FL|1.0-FR" t20.wav
ffmpeg -v error -y -i t51.wav -c:a ac3 -b:a 640k t51.ac3
ffmpeg -v error -y -i t51s.wav -c:a ac3 -b:a 640k t51s.ac3
ffmpeg -v error -y -i t51.wav -c:a eac3 -b:a 768k t51.eac3
ffmpeg -v error -y -i t51.wav -c:a aac -b:a 384k t51aac.mka
ffmpeg -v error -y -i t51.wav -c:a flac t51flac.flac
ffmpeg -v error -y -i t51.wav -strict -2 -c:a dca -b:a 1509k t51dts.mka || echo "sem codificador DTS"
ffmpeg -v error -y -i t50.wav -c:a ac3 -b:a 448k t50.ac3
ffmpeg -v error -y -i t71.wav -c:a flac t71.flac
ffmpeg -v error -y -i t71.wav -c:a pcm_s16le t71pcm.wav
ffmpeg -v error -y -i t20.wav -c:a ac3 -b:a 192k t20.ac3
ffmpeg -v error -y -i t20.wav -c:a aac -b:a 128k t20aac.m4a
for t in t51.ac3 t51s.ac3 t51.eac3 t51aac.mka t51dts.mka t51flac.flac; do [ -f $t ] && { vlcwav $t "${t%.*}_multi.wav" ""; check "$t sem channels=" "${t%.*}_multi.wav" 6; }; done
vlcwav t50.ac3 t50_multi.wav ""; check "5.0 AC3 sem channels=" t50_multi.wav 5
vlcwav t71.flac t71_multi.wav ""; check "7.1 FLAC sem channels=" t71_multi.wav 8
vlcwav t71pcm.wav t71pcm_multi.wav ""; check "7.1 PCM sem channels=" t71pcm_multi.wav 8
vlcwav t20.ac3 t20_multi.wav ""; check "estéreo AC3 sem channels=" t20_multi.wav 2
vlcwav t20aac.m4a t20aac_multi.wav ""; check "estéreo AAC sem channels=" t20aac_multi.wav 2
# o mono do app hoje (channels=1) e o que ele faz com o 5.1: a que tom(ns) dá peso
vlcwav t51.ac3 t51_mono.wav "channels=1,"
java -cp "$CP" io.github.gabrielxyz404.gabiflix.audiosync.ProbeOrder t51_mono.wav 1 || true
python3 - <<'PY'
import wave, struct, math
w = wave.open("t51_mono.wav"); n = w.getnframes(); d = struct.unpack("<%dh" % n, w.readframes(n)); w.close()
def g(f):
    s1 = s2 = 0.0; c = 2*math.cos(2*math.pi*f/16000)
    for v in d[16000:16000+16000*8]:
        s = v/32768 + c*s1 - s2; s2 = s1; s1 = s
    return (s1*s1 + s2*s2 - c*s1*s2)/(16000*8)
e = {f: g(f) for f in (440, 554, 660, 60, 880, 990)}
tot = e[660]
print("MONO_VLC energia relativa ao central (660 Hz):", {f: round(v/tot, 3) for f, v in e.items()})
PY
echo "FALHAS=$FAIL"
exit $FAIL
