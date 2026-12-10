#!/bin/bash
# Compila o motor (classes Java puras, sem Android) + as ferramentas da bancada real para $1 (por omissão /tmp/bancada-cls). Só leitura do motor.
set -e
OUT=${1:-/tmp/bancada-cls}
SRC=android/app/src/main/java/io/github/gabrielxyz404/gabiflix; LP=tools/legendas-paridade
mkdir -p "$OUT"
javac -nowarn -encoding UTF-8 -d "$OUT" $SRC/audiosync/*.java $SRC/SubtitleAlign.java $SRC/SubtitleText.java $SRC/SubtitleSync.java $SRC/SubtitlePre.java $SRC/PreStart.java $SRC/HeaderInfo.java $SRC/HeaderDuration.java $SRC/SourceVersion.java \
  $LP/stubs/android/net/Uri.java $LP/stubs/android/util/Log.java $LP/stubs/org/json/JSONArray.java $LP/stubs/org/json/JSONObject.java $LP/stubs/PlayerActivity.java tools/bancada-real/java/*.java
echo "compilado em $OUT"
