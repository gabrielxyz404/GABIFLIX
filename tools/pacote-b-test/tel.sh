#!/bin/bash
# Telemóvel (emulador API 34). $1 = apk, $2 = rótulo (antes|depois). Prova: fechar o player rápido, sem recriar com mudanças de configuração, ecrã de erro offline,
# foco de áudio / auscultadores, WebView morta com o filme à frente. Servidores locais de mentira (site da branch 8099, filmes e quedas 8000).
APK=$1; L=${2:-depois}; P=tel
. "$(dirname "$0")/comum.sh"
: > "$RES"
set -x
pronto
adb shell wm size 1080x2400; adb shell wm density 420
instala "$APK"
{ echo "perfil=$P versao=$L"; adb shell getprop ro.build.version.sdk; adb shell wm size; adb shell getprop ro.product.cpu.abi; } | tr -d '\r' >> "$RES"
nohup python3 -m http.server 8099 >/tmp/site.log 2>&1 </dev/null &
sleep 2
SITE="http://10.0.2.2:8099/index.html"; SEM="http://10.0.2.2:8099/sem-release/"
abre_site() { adb shell am force-stop $PKG; sleep 1; adb shell am start -n $PKG/.MainActivity --es gfTestWeb "${SITE_USADO:-$SITE}" --es gfTestRelease "$SEM" "$@" >/dev/null; }

# ---------- 1) fechar o player com a ligação pendurada ----------
fecha_caso() {   # $1 nome  $2 arquivo  $3 segundos até carregar em Voltar  resto = extras do player
  local nome=$1 f=$2 espera=$3; shift 3
  servidor; adb shell am force-stop $PKG; sleep 1; adb logcat -c
  abre_site; sleep 14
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
  say "fechar $nome: onDestroy_bloqueou_ms=${blk:-n/d} onDestroy_inteiro_ms=${tudo:-n/d} libvlc_solto_na_fila_ms=${fila:-n/d} saiu_do_player_s=${out:-NAO_SAIU} anr=$anr max_quadros_perdidos=${skip:-0} ecra_depois=$(ativ)"
  pkill -f tools/player/queda.py
}
for n in 1 2 3; do fecha_caso "pendurado-$n" pendura.mp4 16; done
# ligação pendurada logo no início (nunca chega a haver imagem): Voltar durante o "A carregar"
FAILAT=1000 fecha_caso "pendurado-no-inicio-1" pendura.mp4 6
FAILAT=1000 fecha_caso "pendurado-no-inicio-2" pendura.mp4 6
if [ "$L" = depois ]; then
  for n in 1 2 3; do fecha_caso "pendurado-antigo-$n" pendura.mp4 16 --es gfCloseSync 1; done
  FAILAT=1000 fecha_caso "pendurado-no-inicio-antigo-1" pendura.mp4 6 --es gfCloseSync 1
  FAILAT=1000 fecha_caso "pendurado-no-inicio-antigo-2" pendura.mp4 6 --es gfCloseSync 1
  for n in 1 2; do fecha_caso "normal-$n" ok.mp4 14; done
  for n in 1 2; do fecha_caso "normal-antigo-$n" ok.mp4 14 --es gfCloseSync 1; done
fi
# abrir outro filme logo a seguir a fechar (o player novo espera pela libertação do anterior): sem queda nem erro
if [ "$L" = depois ]; then
  servidor; adb shell am force-stop $PKG; sleep 1; adb logcat -c
  abre_player pendura.mp4; sleep 16; adb shell input keyevent KEYCODE_BACK; sleep 0.4
  abre_player ok.mp4; sleep 14
  say "reabrir logo: ecra=$(ativ) tocando=$(tocando) esperou=$(adb logcat -d | grep -c 'libVLC anterior: esperou') ($(adb logcat -d | grep 'libVLC anterior: esperou' | tail -1 | sed 's/.*esperou/esperou/')) fatais=$(adb logcat -d | grep -cE 'FATAL EXCEPTION|ANR in')"
  snap reabrir-logo 0.2
  adb shell input keyevent KEYCODE_BACK; sleep 3
  pkill -f tools/player/queda.py
fi

# ---------- 2) mudanças de configuração: o player e a página não podem ser recriados ----------
servidor; adb shell am force-stop $PKG; sleep 1; adb logcat -c
abre_player ok.mp4; sleep 22
P0=$(pidapp); snap config-player-antes 0.2
adb logcat -b events -c
config_ronda
snap config-player-depois 0.5
say "config player: criacoes_do_player=$(cria_player) (esperado 1) pid_igual=$([ "$P0" = "$(pidapp)" ] && echo sim || echo NAO) tocando_no_fim=$(tocando) ecra=$(ativ) eventos[$(eventos)] mudancas_sem_recriar=$(adb logcat -d | grep -c 'GFLIFE.*onConfigurationChanged')"
adb shell input keyevent KEYCODE_BACK; sleep 3
pkill -f tools/player/queda.py
adb shell am force-stop $PKG; sleep 1; adb logcat -c
abre_site; sleep 20; snap config-site-antes 0.2
M0=$(pidapp)
adb logcat -b events -c
config_ronda
snap config-site-depois 0.5
say "config site: criacoes_da_MainActivity=$(adb logcat -d | grep -c 'MainActivity.onCreate') (esperado 1) pid_igual=$([ "$M0" = "$(pidapp)" ] && echo sim || echo NAO) ecra=$(ativ) eventos[$(eventos)]"
adb shell settings put system user_rotation 0

# ---------- 3) ecrã de erro quando o site não abre ----------
espera_texto() {   # $1 = texto; $2 = segundos máx; devolve o tempo até aparecer (ou vazio)
  local t=$(now); for i in $(seq 1 $(( $2 * 2 ))); do if tem "$1"; then awk "BEGIN{printf \"%.1f\", $(now) - $t}"; return 0; fi; sleep 0.5; done; return 1
}
espera_sem_texto() {
  local t=$(now); for i in $(seq 1 $(( $2 * 2 ))); do if ! tem "$1"; then awk "BEGIN{printf \"%.1f\", $(now) - $t}"; return 0; fi; sleep 0.5; done; return 1
}
adb shell am force-stop $PKG; sleep 1; adb shell pm clear $PKG >/dev/null 2>&1; adb logcat -c   # sem cache da página: offline não pode abrir de lado nenhum
rede_off; sleep 4
say "rede: desligada ($(adb shell dumpsys connectivity 2>/dev/null | grep -m1 -iE 'Active default network|mDefaultNetwork' | tr -s ' '))"
abre_site; sleep 3
T1=$(espera_texto "Tentar de novo" 25)
snap erro-offline 1
say "erro offline: ecra_de_erro_apareceu_em_s=${T1:-NAO} textos=[$(textos 200)]"
tela_antes=$(adb exec-out screencap -p | md5sum | cut -c1-8)
rede_on
T2=$(espera_sem_texto "Tentar de novo" 60)
sleep 3; snap erro-recuperou 1
say "erro offline: recuperou_sozinho_com_a_rede_em_s=${T2:-NAO} depois_tem_botao=$(tem 'Tentar de novo' && echo sim || echo nao) log=[$(adb logcat -d | grep -E 'GFUpdate.*(rede de volta|tenta abrir|o site abriu)' | sed -E 's/.*GFUpdate: //' | tr '\n' ';' | cut -c1-400)]"
# botão: o site falha com a rede ligada (servidor desligado), liga-se o servidor e carrega-se em "Tentar de novo"
SITE_USADO="http://10.0.2.2:8098/index.html"
adb shell am force-stop $PKG; sleep 1; adb logcat -c
abre_site; T3=$(espera_texto "Tentar de novo" 25)
snap erro-servidor-desligado 1
say "erro servidor desligado: ecra_de_erro_apareceu_em_s=${T3:-NAO}"
nohup python3 -m http.server 8098 >/tmp/site98.log 2>&1 </dev/null &
sleep 2
XY=$(dump | python3 $UI xy "Tentar de novo")
adb shell input tap $XY
T4=$(espera_sem_texto "Tentar de novo" 40)
sleep 2; snap erro-botao-recuperou 1
say "erro servidor desligado: botao_Tentar_de_novo_abriu_em_s=${T4:-NAO} log=[$(adb logcat -d | grep -E 'GFUpdate.*(tenta abrir|o site abriu)' | sed -E 's/.*GFUpdate: //' | tr '\n' ';' | cut -c1-300)]"

# ---------- 4) foco de áudio e auscultadores ----------
servidor; adb shell am force-stop $PKG; sleep 1; adb logcat -c
abre_player ok.mp4; sleep 22
A0=$(tocando)
R=$(adb shell am broadcast -a android.media.AUDIO_BECOMING_NOISY 2>&1 | tr -d '\r' | tr '\n' ' ' | cut -c1-200)
sleep 2
A1=$(tocando)
if [ "$A1" = true ]; then tst noisy-direto; sleep 2; A1b=$(tocando); else A1b=-; fi
say "auscultadores (BECOMING_NOISY): antes_tocando=$A0 depois_tocando=$A1 (via_hook_se_o_sistema_recusou=$A1b) resposta_adb=[$R] log=[$(adb logcat -d | grep 'áudio:' | sed -E 's/.*áudio:/áudio:/' | tail -3 | tr '\n' ';')]"
snap auscultadores 0.3
adb shell input keyevent KEYCODE_MEDIA_PLAY; sleep 3
B0=$(tocando)
tst foco-outro 2; sleep 2; B1=$(tocando)
tst foco-outro 0; sleep 3; B2=$(tocando)
say "foco (chamada, por instantes): antes=$B0 durante=$B1 depois_de_acabar=$B2 (esperado true false true)"
tst foco-outro 1; sleep 2; C1=$(tocando)
tst foco-outro 0; sleep 3; C2=$(tocando)
say "foco (perda definitiva): durante=$C1 depois_de_a_outra_app_largar=$C2 (esperado false false: só o utilizador volta a tocar)"
adb shell input keyevent KEYCODE_MEDIA_PLAY; sleep 3; C3=$(tocando)
say "foco: utilizador toca de novo: tocando=$C3 (esperado true); log=[$(adb logcat -d | grep 'áudio:' | sed -E 's/.*áudio:/áudio:/' | tail -8 | tr '\n' ';' | cut -c1-600)]"
adb shell input keyevent KEYCODE_BACK; sleep 3
pkill -f tools/player/queda.py

# ---------- 5) a WebView morre com o filme à frente: o filme tem de continuar; ao voltar a página reabre ----------
servidor; adb shell am force-stop $PKG; sleep 1; adb logcat -c
abre_site; sleep 16
adb logcat -b events -c
abre_player ok.mp4; sleep 18
say "webview: antes de matar: ecra=$(ativ) processos_webview=$(adb shell ps -A 2>/dev/null | grep -cE 'sandboxed_process|webview')"
adb shell "for p in \$(ps -A | grep -E 'sandboxed_process' | awk '{print \$2}'); do kill -9 \$p; done"
sleep 8
say "webview: depois de matar o processo da página: ecra=$(ativ) tocando=$(tocando) criacoes_da_MainActivity=$(adb logcat -d | grep -c 'MainActivity.onCreate') (esperado 1) log=[$(adb logcat -d | grep -E 'GFUpdate.*(página morta|refaz a página)' | sed -E 's/.*GFUpdate: //' | tr '\n' ';' | cut -c1-300)]"
snap webview-morta-player-a-frente 0.3
adb shell input keyevent KEYCODE_BACK; sleep 12
snap webview-refeita 0.5
say "webview: depois de Voltar: ecra=$(ativ) criacoes_da_MainActivity=$(adb logcat -d | grep -c 'MainActivity.onCreate') log=[$(adb logcat -d | grep -E 'GFUpdate.*(refaz a página|progresso do player entregue)' | sed -E 's/.*GFUpdate: //' | tr '\n' ';' | cut -c1-300)]"
pkill -f tools/player/queda.py

# ---------- 6) o progresso do player só é apagado depois de a página o confirmar ----------
sessao() { adb shell cat /data/data/$PKG/shared_prefs/gf-last-session.xml 2>/dev/null | tr -d '\r' | tr '\n' ' ' | sed -E 's/<\/?map[^>]*>//g' | cut -c1-200; }
nplayer() { abre_player ok.mp4 --es type movie --es id tt0000001; sleep 20; adb shell input keyevent KEYCODE_BACK; sleep 8; }
SITE_USADO=; servidor; adb shell am force-stop $PKG; sleep 1; adb logcat -c
abre_site; sleep 16; nplayer
say "progresso (página aberta): guardado_depois=[$(sessao)] confirmado_no_log=$(adb logcat -d | grep -c 'confirmado pela página') (esperado: guardado vazio e 1 confirmação; a versão antiga apaga sempre)"
SITE_USADO="http://10.0.2.2:8097/index.html"   # porta nunca usada: sem cache da página
adb shell am force-stop $PKG; sleep 1; adb logcat -c
abre_site; espera_texto "Tentar de novo" 25 >/dev/null; nplayer
say "progresso (página em erro, nada recebeu): guardado_depois=[$(sessao)] confirmado_no_log=$(adb logcat -d | grep -c 'confirmado pela página') (esperado: dados guardados, 0 confirmações; a versão antiga apagava e perdia o progresso)"
nohup python3 -m http.server 8097 >/tmp/site97.log 2>&1 </dev/null &
sleep 2
XY=$(dump | python3 $UI xy "Tentar de novo"); [ -n "$XY" ] && adb shell input tap $XY
espera_sem_texto "Tentar de novo" 40 >/dev/null; sleep 4
adb shell input keyevent HOME; sleep 2; adb shell am start -n $PKG/.MainActivity >/dev/null; sleep 12
say "progresso (página voltou): guardado_depois=[$(sessao)] confirmado_no_log=$(adb logcat -d | grep -c 'confirmado pela página') (esperado: vazio e 1 confirmação)"
say "FIM"
exit 0
