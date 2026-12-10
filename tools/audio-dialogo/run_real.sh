#!/bin/bash
# run_real.sh <pasta com blender.sh feito> <saida> <classpath> <pesos>: WAVs pela cadeia do app (libVLC, com e sem channels=1) e o bench de cada legenda.
D=$1; O=$2; CP=$3; W=$4; HERE=$(cd "$(dirname "$0")"; pwd)
mkdir -p "$O"; cd "$D"
vlcwav() { cvlc -I dummy --no-video --no-spu --no-lua --no-osd --play-and-exit "$1" --sout "#transcode{acodec=s16l,${3}samplerate=16000}:std{access=file,mux=wav,dst=$PWD/$2}" vlc://quit > "vlc_$2.log" 2>&1; }
for film in tos sintel; do
  SRC=$film.ac3; [ $film = sintel ] && SRC=sintel.mka
  [ -f $SRC ] || { echo "sem $SRC"; continue; }
  ffprobe -v error -show_entries stream=codec_name,channels,channel_layout -of compact $SRC | tee "$O/${film}_audio.txt"
  vlcwav $SRC ${film}_51.wav ""
  vlcwav $SRC ${film}_mono.wav "channels=1,"
  ffmpeg -v error -y -i $SRC -ac 2 -ar 16000 -c:a pcm_s16le ${film}_st.wav
  ls -la ${film}_*.wav
  java -cp "$CP" io.github.gabrielxyz404.gabiflix.audiosync.ProbeOrder ${film}_51.wav > "$O/${film}_ordem.txt" 2>&1 || true
  for l in en eng pt por es spa fr fre de ger it ita nl dut ru rus; do
    [ -f ${film}_$l.srt ] || continue
    bash "$HERE/run_bench.sh" "$CP" "$W" "$O" ${film}_${l}_51 ${film}_51.wav ${film}_$l.srt truth=auto mono=$PWD/${film}_mono.wav &
    while [ $(jobs -r | wc -l) -ge 3 ]; do wait -n; done
  done
  wait
  l=en; [ -f ${film}_$l.srt ] || { [ -f ${film}_eng.srt ] && l=eng; } || l=$(ls ${film}_*.srt | head -1 | sed -E 's/.*_(.*)\.srt/\1/')
  bash "$HERE/run_bench.sh" "$CP" "$W" "$O" ${film}_${l}_st ${film}_st.wav ${film}_$l.srt truth=auto
done
