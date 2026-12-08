#!/bin/bash
# TV (emulador Android TV API 30). $1 = apk, $2 = rótulo (antes|depois). Prova do 4K real na TV: a SurfaceView só entra em 4K/HDR, os controles ficam por cima,
# a legenda aparece, o Preencher funciona, o recuo para a TextureView numa falha simulada, e a fonte que diz 4K e não é fica como "não é 4K" na próxima lista.
# Só servidores de mentira locais (nenhum addon, nenhuma chave). Filmes em /tmp/media: uhd.mp4 (3840x2160 HEVC), ok1080.mp4, film.srt.
APK=$1; L=${2:-depois}; P=tv
. "$(dirname "$0")/../pacote-b-test/comum.sh"
IMG=tools/4k-real-test/img.py
: > "$RES"
set -x
pronto
instala "$APK"
{ echo "perfil=$P versao=$L"; adb shell getprop ro.build.version.sdk; adb shell wm size; adb shell getprop ro.product.cpu.abi; } | tr -d '\r' >> "$RES"
pkill -f tools/player/queda.py; sleep 1
RATE_KBPS=20000 FAIL_AT=900000000 LOG=/tmp/queda.log nohup python3 tools/player/queda.py /tmp/media 8000 >/tmp/queda.out 2>&1 &
sleep 2; curl -sI http://127.0.0.1:8000/uhd.mp4 | head -1

glog() { adb logcat -d | grep -E "GabiFlixPlayer"; }
png() { echo "$OUT/$L-$P-$1.png"; }
# $1 = arquivo; resto = extras já com aspas para o shell do aparelho, ex.: --es gfSrcName '[RD+] 4k'
joga() {
  local f=$1; shift
  adb shell am force-stop $PKG; sleep 1; adb shell pm clear $PKG >/dev/null; sleep 1; adb logcat -c
  adb shell "am start -n $PKG/.tv.TvHomeActivity --es gfTestUrl '$BASE/$f' --es gfTestSubs '$BASE/film.srt' --es gfTrace 1 --es gfRx 1 $*" >/dev/null
}
vstats() { tst videostats; sleep 1.5; adb logcat -d | grep "VIDEOSTATS" | tail -1 | sed 's/.*VIDEOSTATS/VIDEOSTATS/' | cut -c1-260; }
espera_vista() {   # espera até 40 s por "vista:" no registo
  for i in $(seq 1 40); do glog | grep -q "vista: .*\(SurfaceView desenha\|fica TextureView\|volta à TextureView\|desconhecida\)" && return 0; sleep 1; done; return 1
}
legenda() {   # procura o texto de uma legenda (sobreposição) em até 8 leituras
  for i in $(seq 1 8); do tem "entendendo\|medo\|obrigado\|amigo\|minha casa\|tempo" && { echo sim; return; }; sleep 0.7; done; echo nao
}
sf() {   # camadas do SurfaceFlinger com SurfaceView e o tamanho do buffer
  adb shell dumpsys SurfaceFlinger > /tmp/sf-$1.txt 2>/dev/null
  cp /tmp/sf-$1.txt "$OUT/sf-$L-$1.txt" 2>/dev/null
  grep -E "SurfaceView|VLCVideoLayout" /tmp/sf-$1.txt | head -4 | cut -c1-160 | tr '\n' ';'
  grep -A30 -E "SurfaceView" /tmp/sf-$1.txt | grep -m2 -E "activeBuffer|buffer=|3840|2160" | tr -s ' ' | tr '\n' ';'
}

guarda() { glog | grep -E "vista:|4K real|evento Vout|zoom Preencher|INFO4K|onCreate|onStop|onDestroy|FATAL" | cut -c1-240 > "$OUT/log-$L-$1.txt"; }
# aquecimento: a primeira abertura do libVLC neste emulador é lenta (cache de plugins)
joga ok1080.mp4; sleep 20; adb shell input keyevent KEYCODE_BACK; sleep 3

# ------------- caso 1: 4K nativo -------------
joga uhd.mp4; espera_vista; sleep 8
say "4K: $(glog | grep 'vista:' | sed 's/.*vista:/vista:/' | tr '\n' '|' | cut -c1-500)"
say "4K: $(vstats)"
say "4K: SurfaceFlinger: $(sf 4k)"
snap 4k-tocando 0.5
guarda 4k; say "4K: atividade=$(ativ)"
say "4K: ecrã preto=$(python3 $IMG preto $(png 4k-tocando))"
say "4K: legenda no ecrã=$(legenda)"
# controles por cima: com eles escondidos, depois mostrados
sleep 9; snap 4k-controles-escondidos 0.3
adb shell input keyevent KEYCODE_DPAD_CENTER; sleep 1.2; snap 4k-controles-mostrados 0.3
say "4K: controles: diferença na base=$(python3 $IMG dif $(png 4k-controles-escondidos) $(png 4k-controles-mostrados) base) no topo=$(python3 $IMG dif $(png 4k-controles-escondidos) $(png 4k-controles-mostrados) topo) textos=[$(textos 220)]"
say "4K: depois dos controles: $(vstats)"
sleep 8; snap 4k-controles-sumiram 0.3
say "4K: depois de os controles sumirem: preto=$(python3 $IMG preto $(png 4k-controles-sumiram)) $(vstats)"
adb shell input keyevent KEYCODE_MENU; sleep 1.5; snap 4k-info 0.3
say "4K: MENU: $(glog | grep INFO4K | tail -1 | sed 's/.*INFO4K/INFO4K/')"

# ------------- caso 2: 1080p fica na TextureView -------------
joga ok1080.mp4; sleep 14
say "1080p: $(glog | grep 'vista:' | sed 's/.*vista:/vista:/' | tr '\n' '|' | cut -c1-300)"
say "1080p: $(vstats)"
guarda 1080; snap 1080-tocando 0.5; say "1080p: preto=$(python3 $IMG preto $(png 1080-tocando)) legenda=$(legenda)"

# ------------- caso 3: fonte que diz HDR (1080p) passa a SurfaceView -------------
joga ok1080.mp4 --es gfSrcName "'[RD+] Torrentio HDR10 DV 1080p'"; espera_vista; sleep 6
say "HDR dito: $(glog | grep 'vista:' | sed 's/.*vista:/vista:/' | tr '\n' '|' | cut -c1-400)"
say "HDR dito: $(vstats)"; guarda hdr; snap hdr-tocando 0.5; say "HDR dito: preto=$(python3 $IMG preto $(png hdr-tocando))"

# ------------- caso 4: Preencher com SurfaceView (4K) -------------
joga uhd.mp4 --es gfOvScript "'tela:1@16000'"; espera_vista
for t in 1 2 3 4 5 6 7 8 9 10 11; do sleep 3; snap preencher-t$t 0.2; say "Preencher t=$t: preto=$(python3 $IMG preto $(png preencher-t$t)) $(glog | grep -c 'zoom Preencher: vista') zooms"; done
glog | cut -c1-260 > "$OUT/log-$L-preencher-completo.txt"
say "Preencher: $(glog | grep -E 'zoom Preencher|tela: modo|barras' | tail -4 | sed 's/.*GabiFlixPlayer: //' | cut -c1-200 | tr '\n' '|')"
guarda preencher
say "Preencher: diferença do ecrã inteiro t1/t11=$(python3 $IMG dif $(png preencher-t1) $(png preencher-t11) tudo) legenda=$(legenda) $(vstats)"
cp $(png preencher-t1) $(png preencher-antes); cp $(png preencher-t11) $(png preencher-depois)

# ------------- caso 5: falha simulada (nenhum quadro / erro do libVLC) -> TextureView no mesmo ponto -------------
for sim in frames erro; do
  joga uhd.mp4 --es gfSurfaceFail $sim; sleep 24
  say "falha[$sim]: $(glog | grep 'vista:' | sed 's/.*vista:/vista:/' | tr '\n' '|' | cut -c1-700)"
  say "falha[$sim]: $(vstats)"
  guarda falha-$sim; snap falha-$sim 0.4
  say "falha[$sim]: preto=$(python3 $IMG preto $(png falha-$sim)) legenda=$(legenda) estado: $(estado)"
done

# ------------- caso 6: a fonte dizia 4K e o filme é 1080p -> "não é 4K" na lista seguinte -------------
lista() {   # $1 = rótulo
  adb shell am force-stop $PKG; sleep 1; adb logcat -c
  adb shell am start -n $PKG/.tv.TvHomeActivity --ez gfTestPicker true --ez gfTest4k true >/dev/null
  sleep 9; snap "lista-$1" 0.3
  say "lista[$1]: $(textos 700)"
}
adb shell am force-stop $PKG; sleep 1; adb shell pm clear $PKG >/dev/null
lista antes-de-ver
joga ok1080.mp4 --es gfSrcName "'[TB+] Torrentio 4k'" --es gfSrcFile "Filme.2024.NaoE4K.2160p.WEB-DL.x265-GRP.mkv" --es gfSrcTitle "'7.5 GB'" --es gfSrcClaim4k 1; sleep 16
say "medida: $(glog | grep '4K real' | sed 's/.*4K real/4K real/' | tr '\n' '|' | cut -c1-300)"
adb shell input keyevent KEYCODE_BACK; sleep 3
lista depois-de-ver

pkill -f tools/player/queda.py
adb logcat -d | grep -E "GabiFlixPlayer|AndroidRuntime|FATAL|ANR in" | tail -600 > "$OUT/log-$L.txt"
say "fatais: $(grep -cE 'FATAL|ANR in' $OUT/log-$L.txt)"
