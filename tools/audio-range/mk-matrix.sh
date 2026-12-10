#!/bin/bash
# Gera (com o ffmpeg) os ficheiros de teste do AudioOnlyRange: contentores e codecs variados, vários áudios e legendas, sem Cues, com Cluster de tamanho desconhecido,
# WebM, MP4 com o moov no fim e à frente, MOV. Uso: mk-matrix.sh PASTA [segundos] [WxH]
set -e
OUT=${1:?pasta}; DUR=${2:-90}; SZ=${3:-640x360}
HERE="$(cd "$(dirname "$0")" && pwd)"
mkdir -p "$OUT"; cd "$OUT"
python3 "$HERE/speechish.py" sp1.wav $DUR 1
python3 "$HERE/speechish.py" sp2.wav $DUR 2
python3 - <<PY
def ts(ms): return "%02d:%02d:%02d,%03d"%(ms//3600000,ms//60000%60,ms//1000%60,ms%1000)
open("sub.srt","w").write("\n".join("%d\n%s --> %s\nlinha %d\n"%(i+1,ts(i*4000),ts(i*4000+2500),i) for i in range(int($DUR/4))))
PY
V="-f lavfi -i testsrc2=size=$SZ:rate=24 -t $DUR -c:v libx264 -preset ultrafast -g 48 -b:v 3M -maxrate 3M -bufsize 3M -x264-params nal-hrd=cbr:force-cfr=1 -pix_fmt yuv420p"
# vídeo comum (reaproveitado por copia) para as variantes serem rápidas
ffmpeg -v error -y -f lavfi -i testsrc2=size=$SZ:rate=24 -t $DUR -c:v libx264 -preset ultrafast -g 48 -b:v 3M -maxrate 3M -bufsize 3M -x264-params nal-hrd=cbr:force-cfr=1 -pix_fmt yuv420p vid.mkv
A="-i vid.mkv -i sp1.wav -i sp2.wav"
# 1) multi: AC3 5.1 eng (padrão), AAC eng estéreo, AAC por, comentário mono, 2 legendas
ffmpeg -v error -y $A -i sub.srt -filter_complex "[1:a]aformat=channel_layouts=mono,pan=5.1|FL=c0|FR=c0|FC=0.7*c0|LFE=0.2*c0|BL=0.3*c0|BR=0.3*c0[a51];[1:a]aformat=channel_layouts=stereo[a2];[2:a]aformat=channel_layouts=stereo[a3];[2:a]volume=0.5,aformat=channel_layouts=mono[a4]" \
  -map 0:v -map "[a51]" -map "[a2]" -map "[a3]" -map "[a4]" -map 3:s -c:v copy -c:a:0 ac3 -b:a:0 640k -c:a:1 aac -b:a:1 128k -c:a:2 aac -b:a:2 128k -c:a:3 aac -b:a:3 64k -c:s srt \
  -metadata:s:a:0 language=eng -metadata:s:a:1 language=eng -metadata:s:a:2 language=por -metadata:s:a:3 language=eng -metadata:s:a:3 title="Director Commentary" -metadata:s:s:0 language=por \
  -disposition:a:0 default -disposition:a:1 0 -disposition:a:2 0 -disposition:a:3 comment -shortest multi.mkv
# 2) um codec por ficheiro (mesmo áudio), para provar cada um separadamente
mk1() { # nome codec-args extensao
  ffmpeg -v error -y -i vid.mkv -i sp1.wav -map 0:v -map 1:a -c:v copy $2 -shortest "$1.$3"
}
mk1 c-aac "-c:a aac -b:a 160k -ac 2" mkv
mk1 c-ac3 "-c:a ac3 -b:a 384k -ac 2" mkv
mk1 c-eac3 "-c:a eac3 -b:a 224k -ac 2" mkv
mk1 c-flac "-c:a flac -ac 2" mkv
mk1 c-opus "-c:a libopus -b:a 96k -ac 2" mkv
mk1 c-vorbis "-c:a libvorbis -b:a 128k -ac 2" mkv
mk1 c-mp3 "-c:a libmp3lame -b:a 128k -ac 2" mkv
mk1 c-dts "-c:a dca -strict -2 -b:a 768k -ac 2" mkv || echo "sem codificador dts"
mk1 c-truehd "-c:a truehd -strict -2 -ac 2" mkv || echo "sem codificador truehd"
# 3) estrutura do contentor
ffmpeg -v error -y -i multi.mkv -c copy -f matroska - > nocues.mkv   # saída sem seek: sem Cues
ffmpeg -v error -y -i multi.mkv -c copy -cluster_time_limit 1000 -write_crc32 0 smallcl.mkv
ffmpeg -v error -y -i multi.mkv -c copy -live 1 -f matroska live.mkv || echo "sem -live"
ffmpeg -v error -y -i multi.mkv -c copy -cues_to_front 1 cuesfront.mkv || echo "sem cues_to_front"
ffmpeg -v error -y -i vid.mkv -i sp1.wav -map 0:v -map 1:a -c:v libvpx-vp9 -b:v 1M -deadline realtime -cpu-used 8 -c:a libopus -b:a 96k -ac 2 -shortest wm.webm || echo "sem vp9/opus"
ffmpeg -v error -y -i sp1.wav -c:a aac -b:a 128k -ac 2 audioonly.mkv
# 4) MP4/MOV
ffmpeg -v error -y -i vid.mkv -i sp1.wav -i sp2.wav -map 0:v -map 1:a -map 2:a -c:v copy -c:a aac -b:a 128k -ac 2 -metadata:s:a:0 language=eng -metadata:s:a:1 language=por -shortest mp4-end.mp4
ffmpeg -v error -y -i mp4-end.mp4 -c copy -movflags +faststart mp4-fs.mp4
ffmpeg -v error -y -i vid.mkv -i sp1.wav -map 0:v -map 1:a -c:v copy -c:a ac3 -b:a 384k -ac 2 -shortest mp4-ac3.mp4
ffmpeg -v error -y -i vid.mkv -i sp1.wav -map 0:v -map 1:a -c:v copy -c:a aac -b:a 128k -ac 2 -shortest -f mov mov-aac.mov
ffmpeg -v error -y -i vid.mkv -i sp1.wav -map 0:v -map 1:a -c:v copy -c:a flac -strict -2 -ac 2 -shortest mp4-flac.mp4 || echo "sem flac em mp4"
ffmpeg -v error -y -i vid.mkv -i sp1.wav -map 0:v -map 1:a -c:v copy -c:a libopus -b:a 96k -ac 2 -shortest mp4-opus.mp4 || echo "sem opus em mp4"
rm -f vid.mkv sp1.wav sp2.wav
ls -la
