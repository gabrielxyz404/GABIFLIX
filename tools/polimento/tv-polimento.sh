#!/bin/bash
# TV no emulador, antes (main) e depois (este commit) alternados na mesma corrida. $1 apk antes, $2 apk depois, $3 repetições, $4 endereço do site da branch (http://10.0.2.2:8099/)
# Mede: abertura a frio, memória e quadros ao navegar no catálogo (↓ → ←), fotos do Continuar a ver (nome e T/E), e a pesquisa por "homem aranha" (nome em português).
set -x
PKG=io.github.gabrielxyz404.gabiflix
A=$1; D=$2; N=${3:-2}; SITE=${4:-http://10.0.2.2:8099/}
OUT=shots; mkdir -p $OUT
R=$OUT/polimento-tv.txt
UI=tools/android-subs-test/ui.py
adb shell settings put global hide_error_dialogs 1
adb shell settings put system screen_off_timeout 600000
snap() { sleep "${2:-1}"; adb exec-out screencap -p > "$OUT/$V-$rep-$1.png"; }
texts() { adb shell uiautomator dump /sdcard/u.xml >/dev/null 2>&1; adb shell cat /sdcard/u.xml 2>/dev/null | python3 $UI texts | head -${1:-12} | tr '\n' '|'; }
mem() { adb shell dumpsys meminfo $PKG | grep -E "TOTAL PSS:|TOTAL:" | head -1 | tr -s ' '; }
frames() { adb shell dumpsys gfxinfo $PKG | grep -E "Total frames rendered|Janky frames:|50th percentile|90th percentile|95th percentile|99th percentile" | head -6 | tr -s ' ' | tr '\n' ';'; }
for rep in $(seq 1 $N); do
  for V in antes depois; do
    APK=$A; [ $V = depois ] && APK=$D
    adb uninstall $PKG >/dev/null 2>&1
    adb install -r -d "$APK" >/dev/null
    adb shell am start -W -n $PKG/.tv.TvHomeActivity --es gfTestSite "$SITE" >/dev/null; sleep 14
    adb shell am force-stop $PKG; sleep 2
    T=$(adb shell am start -W -n $PKG/.tv.TvHomeActivity --es gfTestSite "$SITE" | grep -E "TotalTime" | tr -dc '0-9')
    sleep 12
    snap 01-inicio 0.5
    # catálogo da Netflix: desce 8 fileiras, anda para os lados em cada uma, e sobe
    adb shell input keyevent DPAD_CENTER; sleep 12
    snap 02-catalogo 0.5
    M0=$(mem)
    adb shell dumpsys gfxinfo $PKG reset >/dev/null
    adb shell input keyevent DPAD_DOWN; sleep 1; adb shell input keyevent DPAD_DOWN; sleep 1   # abas -> hero -> 1.ª fileira
    for r in 1 2 3 4 5 6 7 8; do
      adb shell input keyevent DPAD_DOWN; sleep 0.5
      for k in 1 2 3 4 5 6; do adb shell input keyevent DPAD_RIGHT; sleep 0.25; done
      for k in 1 2 3 4 5 6; do adb shell input keyevent DPAD_LEFT; sleep 0.25; done
    done
    sleep 1; snap 03-catalogo-fundo 0.3
    F=$(frames); M1=$(mem)
    # Continuar a ver (com histórico de mentira: um título de série mostra "T2 E5")
    adb shell am force-stop $PKG; sleep 1
    adb shell am start -n $PKG/.tv.TvHomeActivity --ez gfTestHomeContinue true --es gfTestSite "$SITE"
    snap 04-continuar 18
    CT=$(texts 14)
    # pesquisa por título em português (a partir da Início: ↑ vai aos ícones; → Pesquisar; OK; escreve)
    adb shell am force-stop $PKG; sleep 1
    if [ $V = depois ]; then
      adb shell am start -n $PKG/.tv.TvHomeActivity --es gfTestSite "$SITE" --es gfTestQuery "homem aranha"
    else  # a versão antiga não tem o atalho de teste: vai pelos botões e escreve com o teclado
      adb shell am start -n $PKG/.tv.TvHomeActivity; sleep 12
      adb shell input keyevent DPAD_UP; sleep 1; adb shell input keyevent DPAD_RIGHT; sleep 1; adb shell input keyevent DPAD_CENTER; sleep 3
      adb shell input text "homem%saranha"
    fi
    sleep 25; snap 05-pesquisa 0.5
    ST=$(texts 10)
    echo "rep=$rep $V | abertura_ms=$T | mem_catalogo_inicio=[$M0] | mem_apos_navegar=[$M1] | quadros=[$F] | continuar=[$CT] | pesquisa_pt=[$ST]" >> $R
  done
done
cat $R
exit 0
