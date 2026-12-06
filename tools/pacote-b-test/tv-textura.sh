#!/bin/bash
# Item 7 (SÓ MEDIR, nada muda no app): TextureView (gfTexture=1, o que a TV usa hoje) contra SurfaceView (gfTexture=0) a tocar o mesmo filme 1080p no emulador de TV.
# Mede: vista usada, camadas no SurfaceFlinger (uma camada própria do vídeo é o que deixa o HDR chegar à TV), CPU do app, quadros mostrados/perdidos, janky do gfxinfo.
# O emulador NÃO tem o descodificador, a GPU nem o HDR do Fire TV Stick 4K Max: isto mostra a diferença de estrutura e de carga, não os números do Stick.
APK=$1; L=${2:-depois}; P=tv
. "$(dirname "$0")/comum.sh"
RES=$OUT/resultado-$P-textura.txt; : > "$RES"
set -x
if [ -z "$SEM_PREP" ]; then pronto; instala "$APK"; fi
adb shell wm size reset >/dev/null 2>&1
medir() {   # $1 = 1 (TextureView) ou 0 (SurfaceView); $2 = arquivo
  local modo=$1 f=$2 nome; [ "$modo" = 1 ] && nome=TextureView || nome=SurfaceView
  RATE=6000 servidor; adb shell am force-stop $PKG; sleep 1; adb logcat -c
  abre_player $f --es gfTexture $modo
  sleep 28
  adb shell dumpsys gfxinfo $PKG reset >/dev/null 2>&1
  local pid=$(pidapp)
  local a=$(adb shell cat /proc/$pid/stat | awk '{print $14+$15}'); local ta=$(date +%s)
  sleep 30
  local b=$(adb shell cat /proc/$pid/stat | awk '{print $14+$15}'); local tb=$(date +%s)
  tst videostats; sleep 1.5
  local st=$(adb logcat -d | grep VIDEOSTATS | tail -1 | sed 's/.*VIDEOSTATS/VIDEOSTATS/')
  local gfx=$(adb shell dumpsys gfxinfo $PKG 2>/dev/null | grep -E "Total frames rendered|Janky frames|50th percentile|90th percentile|95th percentile|99th percentile" | tr -s ' ' | tr '\n' ';')
  local camadas=$(adb shell dumpsys SurfaceFlinger 2>/dev/null | grep -E "SurfaceView|TextureView" | grep -ci "gabiflix")
  local primeiro=$(adb logcat -d | grep -E "GFPERF.*primeiro quadro" | tail -1 | sed 's/.*player +//')
  say "item7 $nome ($f): $st | cpu_jiffies_por_s=$(awk "BEGIN{printf \"%.1f\", ($b-$a)/($tb-$ta)}") | camadas_SurfaceView_do_app_no_SurfaceFlinger=$camadas | primeiro_quadro=[$primeiro] | gfxinfo=[$gfx]"
  snap "textura-$nome" 0.3
  adb shell input keyevent KEYCODE_BACK; sleep 3; adb shell input keyevent KEYCODE_BACK; sleep 2
  pkill -f tools/player/queda.py
}
for f in ok1080.mp4; do for r in 1 2; do medir 1 $f; medir 0 $f; done; done
say "FIM"
exit 0
