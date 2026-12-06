#!/bin/bash
# TV (emulador Android TV API 30, 2 GB). $1 = apk, $2 = rótulo (antes|depois). Prova: fechar o player rápido, os ecrãs da TV e o player não recriam com mudanças de
# configuração (teclado Bluetooth, tema, letra, densidade, tamanho do ecrã) e a TV mantém o comportamento de áudio. Sem addons nem chaves: só o site público e filmes de mentira locais.
APK=$1; L=${2:-depois}; P=tv
. "$(dirname "$0")/comum.sh"
: > "$RES"
set -x
pronto
instala "$APK"
{ echo "perfil=$P versao=$L"; adb shell getprop ro.build.version.sdk; adb shell wm size; adb shell grep MemTotal /proc/meminfo; adb shell getprop ro.product.cpu.abi; } | tr -d '\r' >> "$RES"
tecla() { for k in "$@"; do adb shell input keyevent "$k"; sleep 0.9; done; }
atual() { ativ; }

# ---------- 1) fechar o player com a ligação pendurada ----------
fecha_caso() {   # $1 nome  $2 arquivo  $3 segundos até Voltar  resto = extras
  local nome=$1 f=$2 espera=$3; shift 3
  servidor; adb shell am force-stop $PKG; sleep 1; adb logcat -c
  abre_player $f "$@"
  sleep $espera
  local t=$(now); adb shell input keyevent KEYCODE_BACK
  local out=""; for i in $(seq 1 100); do if ! inplayer; then out=$(awk "BEGIN{printf \"%.1f\", $(now) - $t}"); break; fi; sleep 0.1; done
  sleep 9
  snap "fechar-$nome" 0.2
  local blk=$(adb logcat -d | grep "GFPERF.*onDestroy bloqueou" | tail -1 | sed -E 's/.*tela ([0-9]+) ms.*/\1/')
  local tudo=$(adb logcat -d | grep "GFPERF.*onDestroy bloqueou" | tail -1 | sed -E 's/.*inteiro ([0-9]+) ms.*/\1/')
  local fila=$(adb logcat -d | grep "GFPERF.*libVLC solto na fila" | tail -1 | sed -E 's/.*fila em ([0-9]+) ms.*/\1/')
  local anr=$(adb logcat -d | grep -cE "ANR in|Input dispatching timed out|am_anr")
  local skip=$(adb logcat -d | grep -E "Choreographer.*Skipped [0-9]+ frames" | sed -E 's/.*Skipped ([0-9]+) frames.*/\1/' | sort -n | tail -1)
  say "fechar $nome: onDestroy_bloqueou_ms=${blk:-n/d} onDestroy_inteiro_ms=${tudo:-n/d} libvlc_solto_na_fila_ms=${fila:-n/d} saiu_do_player_s=${out:-NAO_SAIU} anr=$anr max_quadros_perdidos=${skip:-0} ecra_depois=$(atual)"
  pkill -f tools/player/queda.py
}
for n in 1 2 3; do fecha_caso "pendurado-$n" pendura.mp4 16; done
FAILAT=1000 fecha_caso "pendurado-no-inicio-1" pendura.mp4 6
FAILAT=1000 fecha_caso "pendurado-no-inicio-2" pendura.mp4 6
if [ "$L" = depois ]; then
  for n in 1 2 3; do fecha_caso "pendurado-antigo-$n" pendura.mp4 16 --es gfCloseSync 1; done
  FAILAT=1000 fecha_caso "pendurado-no-inicio-antigo-1" pendura.mp4 6 --es gfCloseSync 1
  FAILAT=1000 fecha_caso "pendurado-no-inicio-antigo-2" pendura.mp4 6 --es gfCloseSync 1
  for n in 1 2; do fecha_caso "normal-$n" ok.mp4 14; done
  for n in 1 2; do fecha_caso "normal-antigo-$n" ok.mp4 14 --es gfCloseSync 1; done
fi
servidor; adb shell am force-stop $PKG; sleep 1; adb logcat -c
abre_player pendura.mp4; sleep 16; adb shell input keyevent KEYCODE_BACK; sleep 0.4
abre_player ok.mp4; sleep 26
say "reabrir logo: ecra=$(atual) tocando=$(tocando) $(adb logcat -d | grep 'libVLC anterior: esperou' | tail -1 | sed 's/.*esperou/esperou/') fatais=$(adb logcat -d | grep -cE 'FATAL EXCEPTION|ANR in')"
adb logcat -d | grep -E "GFLIFE|ciclo: finish|libVLC anterior|FATAL|AndroidRuntime|ActivityTaskManager.*Start" | cut -c1-300 > $OUT/reabrir-$L.log
snap reabrir-logo 0.2
adb shell input keyevent KEYCODE_BACK; sleep 3; pkill -f tools/player/queda.py

# ---------- 2) mudanças de configuração com os ecrãs da TV abertos (Início > Catálogo > Ficha) e depois com o player ----------
adb shell am force-stop $PKG; sleep 1; adb logcat -c
adb shell monkey -p $PKG -c android.intent.category.LEANBACK_LAUNCHER 1 >/dev/null 2>&1
sleep 14; say "ecras: inicio=$(atual)"; snap config-inicio 0.2
# uma ronda de mudanças com CADA ecrã à frente (Início, Catálogo, Ficha): os ecrãs abertos antes ficam parados por baixo
ronda_ecra() {   # $1 = nome do ecrã
  adb logcat -b events -c
  config_ronda
  say "config ecras ($1 à frente): ecra_agora=$(atual) eventos_durante_a_ronda[$(eventos)] fatais=$(adb logcat -d | grep -cE 'FATAL EXCEPTION')"
  snap "config-$1-depois" 0.3
}
ronda_ecra inicio
tecla DPAD_RIGHT DPAD_RIGHT DPAD_CENTER; sleep 12; say "ecras: catalogo=$(atual)"
ronda_ecra catalogo
tecla DPAD_DOWN DPAD_DOWN DPAD_CENTER; sleep 10; say "ecras: ficha=$(atual)"
ronda_ecra ficha
adb logcat -b events -c
tecla BACK; sleep 3; say "config ecras: ao voltar ao catalogo: ecra=$(atual) eventos[$(eventos)]"; snap config-catalogo-voltar 0.2
tecla BACK; sleep 3; say "config ecras: ao voltar ao inicio: ecra=$(atual) eventos[$(eventos)] fatais=$(adb logcat -d | grep -cE 'FATAL EXCEPTION')"; snap config-inicio-voltar 0.2

servidor; adb shell am force-stop $PKG; sleep 1; adb logcat -c
abre_player ok.mp4; sleep 24
P0=$(pidapp); snap config-player-antes 0.2
adb logcat -b events -c
config_ronda
snap config-player-depois 0.5
say "config player: criacoes_do_player=$(cria_player) (esperado 1) pid_igual=$([ "$P0" = "$(pidapp)" ] && echo sim || echo NAO) tocando_no_fim=$(tocando) ecra=$(atual) eventos[$(eventos)] mudancas_sem_recriar=$(adb logcat -d | grep -c 'GFLIFE.*onConfigurationChanged')"

# ---------- 3) a TV mantém o comportamento de áudio: auscultadores a sair não pausam, o foco não é pedido ----------
adb shell am broadcast -a android.media.AUDIO_BECOMING_NOISY >/dev/null 2>&1; sleep 2
say "audio na TV (inalterado): tocando_depois_de_BECOMING_NOISY=$(tocando) (esperado true) pedidos_de_foco_do_app=$(adb logcat -d | grep -c 'áudio: foco')"
adb shell input keyevent KEYCODE_BACK; sleep 3; adb shell input keyevent KEYCODE_BACK; sleep 2
pkill -f tools/player/queda.py
# ---------- 4) item 7: só medir TextureView x SurfaceView (nada muda no app) ----------
[ "$L" = depois ] && [ -f /tmp/media/ok1080.mp4 ] && SEM_PREP=1 OUT=$OUT bash "$(dirname "$0")/tv-textura.sh" "$APK" depois
say "FIM"
exit 0
