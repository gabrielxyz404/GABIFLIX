#!/bin/bash
# blender.sh <pasta>: o áudio 5.1 e as legendas dos filmes abertos da Blender (Tears of Steel, Sintel) nos espelhos oficiais, só no CI.
# Escreve <pasta>/tos.ac3, <pasta>/tos_<lang>.srt, <pasta>/sintel.mka, <pasta>/sintel_<lang>.srt e <pasta>/candidatos.txt (ffprobe de cada candidato: canais).
set -u
D="$1"; mkdir -p "$D"; cd "$D"
MIRRORS="https://download.blender.org https://ftp.nluug.nl/pub/graphics/blender https://mirror.freedif.org/blender https://mirrors.dotsrc.org/blender"
get() {  # $1 = caminho relativo, $2 = ficheiro de saída
  for m in $MIRRORS; do
    if curl -fsSL --retry 2 --connect-timeout 20 -o "$2" "$m/$1"; then echo "obtido $1 de $m"; return 0; fi
  done
  echo "NAO CONSEGUI $1"; return 1
}
index() {  # $1 = pasta relativa -> lista de hrefs
  for m in $MIRRORS; do
    if curl -fsSL --connect-timeout 20 "$m/$1/" -o idx.html; then grep -o 'href="[^"?][^"]*"' idx.html | sed 's/href="//;s/"$//' | grep -v '^/' ; return 0; fi
  done
  return 1
}
: > candidatos.txt
probe() {  # $1 = url
  for m in $MIRRORS; do
    r=$(timeout 90 ffprobe -v error -select_streams a -show_entries stream=codec_name,channels,channel_layout -of csv=p=0 "$m/$1" 2>/dev/null | tr '\n' ';')
    if [ -n "$r" ]; then echo "$1 -> $r" >> candidatos.txt; return; fi
  done
  echo "$1 -> (sem resposta)" >> candidatos.txt
}
echo "== Tears of Steel"
index demo/movies/ToS > tos_index.txt || echo "sem índice ToS"
get "demo/movies/ToS/Surround-TOS_DVDSURROUND-Dolby%205.1.ac3" tos.ac3
probe "demo/movies/ToS/tears_of_steel_1080p.mov"
probe "demo/movies/ToS/tears_of_steel_surround.webm"
index demo/movies/ToS/subtitles > tos_subs.txt || echo "sem índice das legendas"
cat tos_subs.txt
for f in $(grep -i '\.srt$' tos_subs.txt); do
  lang=$(echo "$f" | sed -E 's/\.srt$//I' | grep -oiE '(en|es|fr|de|nl|it|pt|ru|pl|ja|zh|hr|ca|cs|tr|ar|he)$' | tr 'A-Z' 'a-z' | head -1)
  [ -n "$lang" ] && get "demo/movies/ToS/subtitles/$f" "tos_$lang.srt"
done
echo "== Sintel"
index durian/movies > sintel_index.txt || echo "sem índice Sintel"
cat sintel_index.txt | head -50
for f in $(grep -iE '^Sintel.*\.(mkv|mp4|mov|avi)$' sintel_index.txt | head -8); do probe "durian/movies/$f"; done
MKV=$(grep -iE '^Sintel.*720p.*\.mkv$' sintel_index.txt | head -1)
[ -z "$MKV" ] && MKV=$(grep -iE '^Sintel.*\.mkv$' sintel_index.txt | head -1)
if [ -n "$MKV" ] && get "durian/movies/$MKV" sintel.mkv; then
  ffprobe -v error -show_entries stream=index,codec_type,codec_name,channels,channel_layout:stream_tags=language -of compact sintel.mkv > sintel_streams.txt
  cat sintel_streams.txt
  # a faixa de áudio com mais canais
  A=$(ffprobe -v error -select_streams a -show_entries stream=index,channels -of csv=p=0 sintel.mkv | sort -t, -k2 -nr | head -1 | cut -d, -f1)
  ffmpeg -v error -y -i sintel.mkv -map 0:$A -c:a copy sintel.mka
  i=0
  for s in $(ffprobe -v error -select_streams s -show_entries stream=index -of csv=p=0 sintel.mkv); do
    lang=$(ffprobe -v error -select_streams $s -show_entries stream_tags=language -of csv=p=0 sintel.mkv | head -1)
    [ -z "$lang" ] && lang="x$i"
    ffmpeg -v error -y -i sintel.mkv -map 0:$s -c:s srt "sintel_${lang}.srt" || true
    i=$((i+1))
  done
  rm -f sintel.mkv
fi
ls -la
