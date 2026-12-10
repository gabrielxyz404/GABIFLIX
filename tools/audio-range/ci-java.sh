#!/bin/bash
# Prova em Java (sem Android) do AudioOnlyRange: matriz de contentores/codecs, tempo absoluto (clique), bytes por janela de 90 s em 1080p/4K, filmes públicos.
# Corre no CI (Ubuntu). Resultados em res/.
set -x
cd "$(dirname "$0")/../.."
mkdir -p res classes media
SRC=android/app/src/main/java/io/github/gabrielxyz404/gabiflix/audiorange
javac -d classes $SRC/*.java tools/audio-range/ArTest.java 2>&1 | tee res/compile.txt
ffmpeg -version | head -1 | tee res/ffmpeg.txt
# 1) matriz
tools/audio-range/mk-matrix.sh media/mx 90 640x360 > res/mk-matrix.txt 2>&1
tools/audio-range/run-matrix.sh media/mx classes 2>&1 | tee res/matriz.txt
python3 tools/audio-range/click-test.py media/click classes 2>&1 | tee res/click.txt
# 2) bytes por janela de 90 s: 1080p 8 Mbps e 4K 40 Mbps sintéticos (CBR com enchimento), AAC/AC3 (e o resto à parte)
tools/audio-range/mk-big.sh media/big 150 > res/mk-big.txt 2>&1
for f in fhd.mkv fhd.mp4 uhd.mkv uhd.mp4; do
  java -cp classes ArTest media/big/$f 20,50 90 --label $f --max-lag 2048 2>&1 | grep -E "^(INFO|RESULT|TOTAL)" | tee -a res/janelas-sinteticos.txt
  # só AC3 5.1 (a pesada) e, com latência de 60 ms por pedido, o tempo real
  java -cp classes ArTest media/big/$f 20 90 --label $f-ac3 --codecs ac3 --max-lag 2048 2>&1 | grep -E "^(INFO|RESULT|TOTAL)" | tee -a res/janelas-sinteticos.txt
  java -cp classes ArTest media/big/$f 20 90 --label $f-rtt60 --rtt 60 --max-lag 2048 2>&1 | grep -E "^(INFO|RESULT|TOTAL)" | tee -a res/janelas-sinteticos.txt
done
# 3) o botão bytes x pedidos (readAhead no MKV, mergeGap no MP4) no 1080p
for ra in 256 512 1024 2048 4096 8192; do java -cp classes ArTest media/big/fhd.mkv 20 90 --label fhd.mkv-ra$ra --ra $ra --max-lag 2048 2>&1 | grep -E "^RESULT" | tee -a res/botao.txt; done
for mg in 1024 4096 16384 65536; do java -cp classes ArTest media/big/fhd.mp4 20 90 --label fhd.mp4-merge$mg --merge $mg --max-lag 2048 2>&1 | grep -E "^RESULT" | tee -a res/botao.txt; done
rm -rf media/big media/mx media/click
# 4) filmes de código aberto da Blender (melhor esforço: o servidor pode estar lento)
dl() { curl -fL --retry 3 --connect-timeout 20 --max-time 1500 -o "media/$1" "$2" && ls -la "media/$1" || echo "sem $1"; }
dl sintel.mkv https://download.blender.org/durian/movies/Sintel.2010.1080p.mkv
dl bbb.mov https://download.blender.org/peach/bigbuckbunny_movies/big_buck_bunny_1080p_h264.mov
dl tos.mov https://download.blender.org/demo/movies/ToS/tears_of_steel_1080p.mov
dl tos4k.mov https://download.blender.org/demo/movies/ToS/tearsofsteel_4k.mov
for f in sintel.mkv bbb.mov tos.mov tos4k.mov; do
  [ -f media/$f ] || continue
  ffprobe -v error -show_entries stream=index,codec_type,codec_name,channels,width,height,bit_rate:format=duration,size -of compact media/$f 2>&1 | tee -a res/filmes-ffprobe.txt
  java -cp classes ArTest media/$f 60,200,330 90 --label $f --max-lag 2048 2>&1 | grep -E "^(INFO|RESULT|TOTAL)" | tee -a res/filmes.txt
  rm -f media/$f
done
python3 tools/audio-range/summarize.py res/janelas-sinteticos.txt res/botao.txt res/filmes.txt > res/tabela.md 2>/dev/null
cat res/tabela.md
