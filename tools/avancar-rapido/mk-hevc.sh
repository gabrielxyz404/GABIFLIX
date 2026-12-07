#!/bin/bash
# Filme HEVC 10 bit HDR10 grande para a prova «avançar rápido». Codifica um pedaço de 10 s com um só GOP de 4 s e repete-o sem recodificar (-c copy).
# $1 = pasta de saída  $2 = LxA (3840x2160 no Mac, 1920x1080 nos emuladores)  $3 = minutos (10)  $4 = Mbps alvo (20)
set -e
D=${1:-/tmp/media}; SZ=${2:-3840x2160}; MIN=${3:-10}; MB=${4:-20}
mkdir -p "$D"; cd "$D"
W=${SZ%x*}; H=${SZ#*x}
# fonte com ruído (para o ritmo de dados ficar perto do alvo, como num remux) e 24 quadros/s
ffmpeg -loglevel error -y -f lavfi -i "testsrc2=size=${SZ}:rate=24,format=yuv420p10le,noise=alls=18:allf=t" -f lavfi -i "sine=frequency=440:sample_rate=48000" -t 10 \
  -c:v libx265 -preset ultrafast -b:v ${MB}M -maxrate ${MB}M -bufsize $((MB*2))M -pix_fmt yuv420p10le \
  -x265-params "keyint=96:min-keyint=96:scenecut=0:open-gop=0:colorprim=bt2020:transfer=smpte2084:colormatrix=bt2020nc:master-display=G(13250,34500)B(7500,3000)R(34000,16000)WP(15635,16450)L(10000000,1):max-cll=1000,400:hdr10=1:repeat-headers=1:log-level=error" \
  -c:a ac3 -ac 2 -b:a 192k -tag:v hvc1 clip.mkv
N=$((MIN*6))
printf "file 'clip.mkv'\n%.0s" $(seq 1 $N) > lista.txt
ffmpeg -loglevel error -y -f concat -safe 0 -i lista.txt -c copy filme-hevc10.mkv
rm -f clip.mkv lista.txt
# legendas (120 falas, uma a cada 5 s) para a prova com o motor de sincronização a correr
python3 - <<PY
def ts(s): return "%02d:%02d:%02d,000" % (s // 3600, s // 60 % 60, s % 60)
f = ["Não, você não está entendendo isso, eu já disse que não vai dar.", "Então porque você está aqui? Eu estou com muito medo, tá bem?", "Obrigado, mas isso não é tudo, ele também tem uma filha."]
open("film.srt", "w", encoding="utf-8").write("\\n".join("%d\\n%s --> %s\\n%s\\n" % (i + 1, ts(i * 5), ts(i * 5 + 4), f[i % 3]) for i in range($MIN * 12)))
PY
ls -la filme-hevc10.mkv
ffprobe -v error -show_entries stream=codec_name,pix_fmt,width,height,color_transfer:format=duration,size -of default=nw=1 filme-hevc10.mkv
