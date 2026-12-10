#!/bin/bash
# run_bench.sh <classpath> <pesos silero> <saida> <rotulo> <wav> <srt> [extras do DialogoBench...]
CP=$1; W=$2; O=$3; L=$4; WAV=$5; SRT=$6; shift 6
mkdir -p "$O"
java -Xmx3g -cp "$CP" io.github.gabrielxyz404.gabiflix.audiosync.DialogoBench "$L" "$WAV" "$SRT" "$W" "$@" > "$O/$L.txt" 2> "$O/$L.err" || echo "FALHOU $L" >> "$O/falhas.txt"
