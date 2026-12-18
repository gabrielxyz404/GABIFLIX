#!/bin/bash
# Filme de prova do «arranque e saltos rápidos»: H.264 1080p CBR (por omissão 6 Mbit/s, ~parecido com um filme 1080p de debrid), GOP de 4 s, cues no fim
# (como os MKV de verdade), áudio AAC 2ch, 10 min, mais film.srt (legenda certa). Uso: mk-film.sh PASTA [minutos=10] [Mbit/s=6]
set -e
D=${1:-/tmp/media}; MIN=${2:-10}; MB=${3:-6}
mkdir -p "$D"; cd "$D"
ffmpeg -loglevel error -y -f lavfi -i "testsrc2=size=1920x1080:rate=24,noise=alls=12:allf=t" -f lavfi -i "sine=frequency=440:sample_rate=48000" -t $((MIN*60)) \
  -c:v libx264 -preset ultrafast -pix_fmt yuv420p -b:v ${MB}M -minrate ${MB}M -maxrate ${MB}M -bufsize $((MB*2))M \
  -x264-params "keyint=96:min-keyint=96:scenecut=0:nal-hrd=cbr:force-cfr=1" -c:a aac -b:a 192k -ac 2 filme.mkv
python3 - <<PY
def ts(s): return "%02d:%02d:%02d,000" % (s // 3600, s // 60 % 60, s % 60)
f = ["Não, você não está entendendo isso, eu já disse que não vai dar.", "Então porque você está aqui? Eu estou com muito medo, tá bem?", "Obrigado, mas isso não é tudo, ele também tem uma filha."]
open("film.srt", "w", encoding="utf-8").write("\\n".join("%d\\n%s --> %s\\n%s\\n" % (i + 1, ts(i * 5), ts(i * 5 + 4), f[i % 3]) for i in range($MIN * 12)))
PY
ls -la filme.mkv
ffprobe -v error -show_entries stream=codec_name,width,height,bit_rate:format=duration,size,bit_rate -of default=nw=1 filme.mkv
