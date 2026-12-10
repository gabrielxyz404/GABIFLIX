#!/bin/bash
# Gera ficheiros de prova com ffmpeg em $1 e o esperado (ffprobe) em $1/esperado.txt: nome|fpsMilli|legendas embutidas|idiomas
set -e
O=${1:-/tmp/ci-media}; mkdir -p "$O"; cd "$O"
printf '1\n00:00:01,000 --> 00:00:03,000\nola\n\n2\n00:00:04,000 --> 00:00:06,000\nadeus\n' > a.srt
V() { echo -f lavfi -i "testsrc=size=160x120:rate=$1:duration=4"; }
ffmpeg -v error -y $(V 24000/1001) -f lavfi -i sine=d=4 -i a.srt -map 0 -map 1 -map 2 -c:v libx264 -c:a aac -c:s srt -metadata:s:s:0 language=por mkv_2397_sub.mkv
ffmpeg -v error -y $(V 25) -c:v libx264 mkv_25.mkv
ffmpeg -v error -y $(V 30000/1001) -c:v libx264 -movflags +faststart mp4_2997_fast.mp4
ffmpeg -v error -y $(V 24000/1001) -c:v libx264 mp4_2397_end.mp4
ffmpeg -v error -y $(V 25) -i a.srt -map 0 -map 1 -c:v libx264 -c:s mov_text mp4_25_sub.mp4
ffmpeg -v error -y $(V 60000/1001) -c:v libx264 -movflags +faststart mp4_5994.mp4
ffmpeg -v error -y $(V 24000/1001) -i a.srt -i a.srt -map 0 -map 1 -map 2 -c:v libx264 -c:s srt -metadata:s:s:0 language=eng -metadata:s:s:1 language=spa mkv_2397_2subs.mkv
FM=';FFMETADATA1\n[CHAPTER]\nTIMEBASE=1/1000\nSTART=0\nEND=2500\ntitle=a\n[CHAPTER]\nTIMEBASE=1/1000\nSTART=2500\nEND=4000\ntitle=b\n'
printf "$FM" > cap.txt
ffmpeg -v error -y $(V 24000/1001) -i cap.txt -map 0 -map_chapters 1 -c:v libx264 mkv_cap.mkv
: > esperado.txt
for f in mkv_2397_sub.mkv mkv_25.mkv mp4_2997_fast.mp4 mp4_2397_end.mp4 mp4_25_sub.mp4 mp4_5994.mp4 mkv_2397_2subs.mkv; do
  fps=$(ffprobe -v error -select_streams v:0 -show_entries stream=avg_frame_rate -of csv=p=0 $f | python3 -c "from fractions import Fraction;import sys;print(round(float(Fraction(sys.stdin.read().strip()))*1000))")
  ns=$(ffprobe -v error -select_streams s -show_entries stream=index -of csv=p=0 $f | wc -l)
  echo "$f|$fps|$ns" >> esperado.txt
done
cat esperado.txt
