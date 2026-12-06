#!/bin/bash
# Funções comuns das provas do pacote B (telemóvel e TV). Só corre no CI, em emuladores. Nunca usa endereços de addons nem chaves: servidores de mentira locais.
PKG=io.github.gabrielxyz404.gabiflix
OUT=${OUT:-shots}; mkdir -p "$OUT"
RES=$OUT/resultado-$P-$L.txt
UI=tools/android-subs-test/ui.py
BASE=http://10.0.2.2:8000
say() { echo "$*" | tee -a "$RES"; }
snap() { sleep "${2:-0.5}"; adb exec-out screencap -p > "$OUT/$L-$P-$1.png"; }
dump() { adb shell uiautomator dump /sdcard/u.xml >/dev/null 2>&1; adb shell cat /sdcard/u.xml 2>/dev/null; }
textos() { dump | python3 $UI texts 2>/dev/null | tr '\n' '|' | cut -c1-${1:-300}; }
tem() { dump | python3 $UI texts 2>/dev/null | grep -qi "$1"; }
resumed() { adb shell dumpsys activity activities | grep -m1 -E "mResumedActivity|ResumedActivity" | tr -d '\r' | sed 's/^ *//'; }
ativ() { resumed | sed -E 's/.*\/([^ }]+)[ }].*/\1/'; }
inplayer() { resumed | grep -q PlayerActivity; }
pidapp() { adb shell pidof $PKG | tr -d '\r' | awk '{print $1}'; }
now() { date +%s.%N; }
tst() { adb shell am broadcast -a io.github.gabrielxyz404.gabiflix.TEST -p $PKG --es cmd "$1" --es val "${2:-0}" >/dev/null 2>&1; }
estado() { tst estado; sleep 1.5; adb logcat -d | grep "ESTADO tempo" | tail -1 | sed 's/.*ESTADO/ESTADO/'; }
tocando() { estado | sed -n 's/.*tocando=\([a-z]*\).*/\1/p'; }
pronto() {   # espera o emulador acabar de arrancar e o sistema assentar
  adb wait-for-device
  for i in $(seq 1 90); do [ "$(adb shell getprop sys.boot_completed | tr -d '\r')" = 1 ] && break; sleep 2; done
  sleep 10
  adb root >/dev/null 2>&1; sleep 3
  adb shell settings put global hide_error_dialogs 1
  adb shell settings put secure immersive_mode_confirmations confirmed
  adb shell settings put system screen_off_timeout 1800000
  adb shell pm disable-user --user 0 com.google.android.apps.nexuslauncher >/dev/null 2>&1
  adb logcat -G 16M >/dev/null 2>&1
  adb shell input keyevent HOME; sleep 2
}
instala() { adb uninstall $PKG >/dev/null 2>&1; adb install -r "$1" >/dev/null || adb install -r "$1"; }
# servidor de quedas (liga pendurada em FAIL_AT bytes); /tmp/media tem ok.mp4, pendura.mp4, film.srt
servidor() {
  pkill -f tools/player/queda.py; sleep 1; rm -f /tmp/queda.log
  RATE_KBPS=${RATE:-250} FAIL_AT=${FAILAT:-1500000} OUT_S=40 LOG=/tmp/queda.log nohup python3 tools/player/queda.py /tmp/media 8000 >/tmp/queda.out 2>&1 &
  sleep 2; curl -sI http://127.0.0.1:8000/ok.mp4 | head -1
}
# abre o player: $1 = arquivo; resto = extras (--es chave valor). Telemóvel: PlayerActivity direto; TV: pelo TvHomeActivity (como os outros testes)
abre_player() {
  local f=$1; shift
  if [ "$P" = tel ]; then adb shell am start -n $PKG/.PlayerActivity --es url "$BASE/$f" --esa subs "$BASE/film.srt" --es gfTrace 1 --es gfRx 1 "$@" >/dev/null
  else adb shell am start -n $PKG/.tv.TvHomeActivity --es gfTestUrl "$BASE/$f" --es gfTestSubs "$BASE/film.srt" --es gfTrace 1 --es gfRx 1 "$@" >/dev/null; fi
}
# conta no registo de eventos do sistema quantas vezes cada ecrã do app foi criado, destruído ou relançado (a prova de "não recriou")
eventos() { adb logcat -b events -d 2>/dev/null | grep -E "wm_(create|destroy|relaunch|relaunch_resume)_activity" | grep "$PKG" | sed -E 's/.*(wm_[a-z_]+_activity).*\.([A-Za-z]+Activity).*/\1 \2/' | sort | uniq -c | sed 's/^ *//' | tr '\n' ';'; }
relancou() { adb logcat -d 2>/dev/null | grep -ciE "Relaunching.*$PKG|relaunch.*gabiflix" ; }
cria_player() { adb logcat -d | grep -c "GFLIFE.*PlayerActivity.onCreate"; }

rede_off() { adb shell cmd connectivity airplane-mode enable >/dev/null 2>&1 || { adb shell svc wifi disable; adb shell svc data disable; }; }
rede_on()  { adb shell cmd connectivity airplane-mode disable >/dev/null 2>&1 || { adb shell svc wifi enable; adb shell svc data enable; }; }
teclado() {   # liga um teclado Bluetooth virtual (uinput) durante $1 s: o Android muda a configuração (keyboard / hardKeyboardHidden), como no comando que reconecta
  python3 - <<'PY' > /tmp/kbd.json
import json
print(json.dumps({"id": 1, "command": "register", "name": "Teclado Bluetooth de teste", "bus": "bluetooth", "vid": 6353, "pid": 16385,
                  "configuration": [{"type": 100, "data": [1]}, {"type": 101, "data": list(range(1, 128))}], "ff_effects_max": 0}))
PY
  ( cat /tmp/kbd.json; sleep ${1:-8} ) | adb shell uinput - >/tmp/kbd.out 2>&1 &
}
# uma ronda de mudanças de configuração: tema (noite), tamanho da letra, densidade, tamanho/rotação do ecrã e teclado ligado/desligado
config_ronda() {
  adb shell cmd uimode night yes >/dev/null 2>&1; sleep 3; adb shell cmd uimode night no >/dev/null 2>&1; sleep 3
  adb shell settings put system font_scale 1.3; sleep 3; adb shell settings put system font_scale 1.0; sleep 3
  local d; d=$(adb shell wm density | grep -oE '[0-9]+' | tail -1); d=${d:-420}
  adb shell wm density $((d + 80)); sleep 3; adb shell wm density $d; sleep 3
  if [ "$P" = tel ]; then
    adb shell settings put system accelerometer_rotation 0
    adb shell settings put system user_rotation 1; sleep 3; adb shell settings put system user_rotation 0; sleep 3
  else
    adb shell wm size 1280x720; sleep 3; adb shell wm size reset; sleep 3
  fi
  if adb shell "command -v uinput" 2>/dev/null | grep -q uinput; then
    teclado 9; sleep 4
    say "  teclado virtual: $(adb shell dumpsys input 2>/dev/null | grep -c 'Teclado Bluetooth de teste') entradas no dumpsys input; uinput: $(head -c 120 /tmp/kbd.out | tr '\n' ' ')"
    sleep 7
  else say "  teclado virtual: este emulador não tem o comando uinput (a ronda fica sem o teclado)"; fi
}
