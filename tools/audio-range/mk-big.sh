#!/bin/bash
# Ficheiros sintéticos "de filme" para medir bytes por janela: 1080p 8 Mbps e 4K 40 Mbps (CBR com enchimento, como um WEB-DL/remux), 3 faixas de áudio.
# Uso: mk-big.sh PASTA [segundos]
set -e
OUT=${1:?}; DUR=${2:-150}
HERE="$(cd "$(dirname "$0")" && pwd)"
mkdir -p "$OUT"; cd "$OUT"
python3 "$HERE/speechish.py" sp1.wav $DUR 1
python3 "$HERE/speechish.py" sp2.wav $DUR 2
AUD="-i sp1.wav -i sp2.wav -filter_complex [0:a]aformat=channel_layouts=mono,pan=5.1|FL=c0|FR=c0|FC=0.7*c0|LFE=0.2*c0|BL=0.3*c0|BR=0.3*c0[a51];[0:a]aformat=channel_layouts=stereo[a2];[1:a]aformat=channel_layouts=stereo[a3]"
mkv() { # nome WxH bitrate
  ffmpeg -v error -y -f lavfi -i "testsrc2=size=$2:rate=24" -i sp1.wav -i sp2.wav \
    -filter_complex "[1:a]aformat=channel_layouts=mono,pan=5.1|FL=c0|FR=c0|FC=0.7*c0|LFE=0.2*c0|BL=0.3*c0|BR=0.3*c0[a51];[1:a]aformat=channel_layouts=stereo[a2];[2:a]aformat=channel_layouts=stereo[a3]" \
    -map 0:v -map "[a51]" -map "[a2]" -map "[a3]" -t $DUR -c:v libx264 -preset ultrafast -g 48 -b:v $3 -minrate $3 -maxrate $3 -bufsize $3 -x264-params nal-hrd=cbr:force-cfr=1 -pix_fmt yuv420p \
    -c:a:0 ac3 -b:a:0 640k -c:a:1 aac -b:a:1 128k -c:a:2 aac -b:a:2 128k \
    -metadata:s:a:0 language=eng -metadata:s:a:1 language=eng -metadata:s:a:2 language=por -disposition:a:0 default -disposition:a:1 0 -disposition:a:2 0 -shortest $1
}
mkv fhd.mkv 1920x1080 8M
ffmpeg -v error -y -i fhd.mkv -c copy fhd.mp4
mkv uhd.mkv 3840x2160 40M
ffmpeg -v error -y -i uhd.mkv -c copy uhd.mp4
rm -f sp1.wav sp2.wav
ls -la
