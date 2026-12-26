#!/bin/bash
# $1 = perfil (tel|tv)  $2 = apk  $3 = rótulo
# Prova no emulador do PRÓXIMO EPISÓDIO automático e da FONTE DE RESERVA (servidor local tools/player/episodios.py, que faz de addons de fontes e de fichas):
#   A) fim do episódio 1: cartão "Próximo episódio em 10 s" -> toca sozinho o episódio 2 (fonte igual: mesmo addon, grupo e qualidade) e guarda o 1 como visto
#   B) Cancelar (celular: toque; TV: Voltar) -> fica no episódio 1, o cartão não volta
#   C) TV, controle remoto: OK = Ver agora; esquerda + OK = Cancelar
#   D) episódio 2 -> 3 (sem fonte igual): fecha o player e pede a janela de fontes
#   E) filme: nunca mostra o cartão
#   F) fonte morta de vez a meio: desiste e passa para a fonte de reserva da mesma qualidade na mesma posição
#   G) link expirado a meio: o addon dá o link novo do mesmo arquivo e continua sem trocar de fonte
#   H) TV: o Continuar a ver oferece o episódio 2 depois de acabar o 1 (biblioteca de mentira)
#   I) fotogramas/memória com o cartão à vista (antes/depois pela matriz do workflow)
set -x
PKG=io.github.gabrielxyz404.gabiflix
P=${1:-tel}; APK=${2}; L=${3:-depois}
OUT=shots; mkdir -p $OUT
RES=$OUT/resultado-$P-$L.txt; : > $RES
UI=tools/android-subs-test/ui.py
BASE=http://10.0.2.2:8000
BASES="Teste=$BASE/a1,Outro=$BASE/a2"   # sem "|": a linha de comandos do adb o trataria como pipe
adb install -r "$APK" || exit 1
adb root >/dev/null 2>&1; sleep 3
if [ "$P" = tel ]; then adb shell wm size 1080x2400; adb shell wm density 420; fi
adb shell settings put global hide_error_dialogs 1
adb shell settings put secure immersive_mode_confirmations confirmed
adb shell pm disable-user --user 0 com.google.android.apps.nexuslauncher >/dev/null 2>&1
adb logcat -G 16M
say() { echo "$*" | tee -a $RES; }
snap() { adb exec-out screencap -p > "$OUT/$L-$P-$1.png"; }
dump() { adb shell uiautomator dump /sdcard/u.xml >/dev/null 2>&1; adb shell cat /sdcard/u.xml 2>/dev/null; }
resumed() { adb shell dumpsys activity activities | grep -m1 -E "mResumedActivity|ResumedActivity" | tr -d '\r'; }
inplayer() { resumed | grep -q PlayerActivity; }
tst() { adb shell am broadcast -a io.github.gabrielxyz404.gabiflix.TEST -p $PKG --es cmd "$1" --es val "${2:-0}" >/dev/null 2>&1; }
glog() { adb logcat -d | grep -E "GabiFlixPlayer"; }
has() { glog | grep -c "$1"; }
prefs() { adb shell cat /data/data/$PKG/shared_prefs/$1.xml 2>/dev/null | tr -d '\r' | tr '\n' ' ' | cut -c1-700; }
start_server() {
  pkill -f tools/player/episodios.py; sleep 1; rm -f /tmp/ep.log
  RATE_KBPS=${RATE:-250} FAIL_AT=${FAILAT:-6000000} LOG=/tmp/ep.log nohup python3 tools/player/episodios.py /tmp/media 8000 >/tmp/ep.out 2>&1 &
  sleep 2; curl -s http://127.0.0.1:8000/a1/stream/series/ttep01:1:1.json | head -c 120; echo
}
# open_ep ARQUIVO TIPO IDVIDEO N [extras...]   (N = número do episódio, para o nome da fonte atual)
open_ep() {
  local f=$1 t=$2 vid=$3 n=$4; shift 4
  adb shell am force-stop $PKG; sleep 1; adb shell pm clear $PKG >/dev/null; adb logcat -c
  local ex="--es gfBases $BASES --es gfMetaBase $BASE/a1 --es gfSrcAddon Teste --es gfSrcName [RD+]_Teste_1080p --es gfSrcFile Show.S01E0$n.1080p.WEB-DL.DDP5.1.x265-NTb.mkv --es gfSrcTitle 1.0GB --es gfFlowMinLenMs 60000 --es gfTrace 1 --es gfRx 1"
  if [ "$P" = tel ]; then adb shell am start -n $PKG/.PlayerActivity --es url "$BASE/$f" --esa subs "$BASE/film.srt" --es type $t --es id $vid --es title "Teste_T1_E$n" $ex "$@"
  else adb shell am start -n $PKG/.tv.TvHomeActivity --es gfTestUrl "$BASE/$f" --es gfTestSubs "$BASE/film.srt" --es gfTestType $t --es gfTestId $vid --es gfTestTitle "Teste_T1_E$n" $ex "$@"; fi
}
waitlog() { local pat=$1 max=$2 i=0; while [ $i -lt $max ]; do [ "$(has "$pat")" -gt 0 ] && return 0; sleep 1; i=$((i+1)); done; return 1; }
finish_case() { adb logcat -v epoch -d | grep -E "GabiFlixPlayer|AndroidRuntime|FATAL|ANR in" | tail -1200 > $OUT/log-$1-$P.txt; cp /tmp/ep.log $OUT/servidor-$1-$P.txt 2>/dev/null; }
fatais() { adb logcat -d | grep -cE 'FATAL EXCEPTION|ANR in'; }

adb shell input keyevent KEYCODE_WAKEUP
# o comando de teste pode chegar enquanto a janela ainda se refaz (mudança de tamanho/rotação): repete até aparecer no log
seek255() { sleep 14; for k in 1 2 3 4; do tst seek 255; sleep 2; [ "$(has "ação do usuário seek")" -gt 0 ] && return 0; done; return 1; }

# ---------- S) o filme que não chega a abrir: aviso aos 15 s, troca sozinha aos 25 s ----------
if [ "$SO" = arranque ]; then
  # sem tocar em nada; no telemóvel com um ponto guardado, que tem de passar para a fonte nova
  start_server; X=; [ "$P" = tel ] && X="--el start 120000"
  open_ep 'lento.mp4?s=90' series ttep01:1:1 1 $X
  if waitlog "FONTE_LENTA não abriu ao fim de 15 s trocou=nao" 40; then say "S1: aviso aos 15 s: SIM"; else say "S1: aviso aos 15 s: NAO"; fi
  sleep 1; snap S1-aviso
  if waitlog "fonte de reserva: trocando para Outro" 25; then say "S1: trocou sozinha: SIM ($(glog | grep 'fonte de reserva: trocando' | tail -1 | sed 's/.*trocando/trocando/'))"; else say "S1: trocou sozinha: NAO"; fi
  sleep 14; snap S1-depois
  say "S1: a fonte nova anda: $(glog | grep 'GFPERF\|tempo a andar' | grep -c 'tempo a andar') vez(es); servidor: $(grep -c 'ep1-b.mp4 pedido' /tmp/ep.log) pedido(s) da outra; no player: $(inplayer && echo SIM || echo NAO)"
  finish_case S1
  # Continuar: não volta a incomodar nem troca
  start_server; open_ep 'lento.mp4?s=90' series ttep01:1:1 1; waitlog "trocou=nao (aviso)" 40; sleep 1
  if [ "$P" = tv ]; then adb shell input keyevent DPAD_LEFT; sleep 1; snap S2-continuar; adb shell input keyevent DPAD_CENTER; else adb shell input tap $(dump | python3 $UI xy "Continuar"); fi
  sleep 25; say "S2: «Continuar»: registado $(has 'FONTE_LENTA continuar'); trocas $(has 'fonte de reserva: trocando') (0 = certo); no player: $(inplayer && echo SIM || echo NAO)"
  finish_case S2
  # abre pouco depois do aviso: o aviso sai e fica nessa fonte
  start_server; open_ep 'lento.mp4?s=17' series ttep01:1:1 1; waitlog "trocou=nao (aviso)" 40
  if waitlog "FONTE_LENTA abriu ao fim de" 15; then say "S3: abriu e o aviso saiu: SIM"; else say "S3: abriu e o aviso saiu: NAO"; fi
  sleep 12; snap S3-aberto; say "S3: trocas $(has 'fonte de reserva: trocando') (0 = certo)"
  finish_case S3
  # o botão de trocar
  start_server; open_ep 'lento.mp4?s=90' series ttep01:1:1 1; waitlog "trocou=nao (aviso)" 40; sleep 1
  if [ "$P" = tv ]; then adb shell input keyevent DPAD_CENTER; else adb shell input tap $(dump | python3 $UI xy "Trocar para outra fonte 1080p"); fi
  if waitlog "trocou=sim (mesma resolucao" 8; then say "S4: botão «Trocar»: SIM"; else say "S4: botão «Trocar»: NAO"; fi
  finish_case S4
  # abertura normal: nada
  start_server; open_ep ep1.mp4 series ttep01:1:1 1; sleep 30; say "S5: abertura normal, linhas de fonte lenta: $(has FONTE_LENTA) (0 = certo)"
  say "S: fatais=$(fatais)"; finish_case S5
  exit 0
fi

# ---------- 0) «Saltar abertura» (capítulo do ficheiro) ----------
start_server; open_ep ep1.mp4 series ttep01:1:1 1
if waitlog "Saltar abertura» à vista" 60; then say "0: botão «Saltar abertura»: SIM"; else say "0: botão «Saltar abertura»: NAO"; fi
sleep 1; snap 0-abertura
for k in 1 2 3 4 5; do a=$(adb shell date +%s.%N); snap 0-abertura-$k; say "0: foto $k entre $a e $(adb shell date +%s.%N)"; sleep 2; done
if [ "$P" = tv ]; then adb shell input keyevent DPAD_CENTER; else xy=$(dump | python3 $UI xy "Saltar abertura"); adb shell input tap $xy; fi
sleep 3; say "0: salto: $(glog | grep 'saltar abertura/resumo' | tail -1 | sed 's/.*saltar/saltar/')"
finish_case 0

# ---------- L) desativar as legendas com uma fala à vista: ela sai ----------
start_server; open_ep ep1.mp4 series ttep01:1:1 1
sleep 14; tst seek 100; sleep 5
for k in 1 2 3 4 5 6 7 8; do n=$(glog | grep 'legenda do app: tempo' | tail -1); echo "$n" | grep -q '(nada)' || break; sleep 0.4; done
tst track -1; sleep 2; snap L-desativada
say "L: legenda desativada com uma fala à vista: a fala saiu $(has 'a fala à vista saiu') vez(es) (1 = certo)"
finish_case L

# ---------- A) o episódio 1 chega aos créditos: cartão e passa sozinho para o 2 ----------
start_server; open_ep ep1.mp4 series ttep01:1:1 1
seek255
if waitlog "cartão à vista" 25; then say "A: cartão à vista: SIM ($(glog | grep 'cartão à vista' | tail -1 | sed 's/.*próximo/próximo/'))"; else say "A: cartão à vista: NAO"; fi
sleep 2; snap A-cartao; say "A: créditos: $(glog | grep 'créditos: começam' | tail -1 | sed 's/.*créditos/créditos/')"
say "A: textos no ecrã: $(dump | python3 $UI texts | tr '\n' '|' | cut -c1-200)"
if waitlog "tocando ttep01:1:2" 16; then say "A: passou sozinho para o episódio 2: SIM"; else say "A: passou sozinho para o episódio 2: NAO"; fi
sleep 12; snap A-episodio2
say "A: fonte escolhida: $(glog | grep 'próximo episódio: ttep01:1:2' | tail -1 | sed 's/.*próximo/próximo/')"
say "A: pedidos do servidor: $(grep -E 'ep2' /tmp/ep.log | head -3 | tr '\n' '|')"
say "A: episódio 1 guardado como terminado (gf-chain): $(prefs gf-chain)"
say "A: no player ainda: $(inplayer && echo SIM || echo NAO); título: $(dump | python3 $UI texts | head -3 | tr '\n' '|')"
say "A: áudio/legenda no 2: $(glog | grep -E 'áudio:' | tail -2 | sed 's/.*áudio/áudio/' | tr '\n' '|')"
say "A: fatais=$(fatais)"
finish_case A

# ---------- B) Cancelar ----------
start_server; open_ep ep1.mp4 series ttep01:1:1 1
seek255
waitlog "cartão à vista" 25; sleep 1   # sem foto: no emulador demora mais do que a contagem
if [ "$P" = tel ]; then xy="2246 664"; say "B: toque em Cancelar em $xy"; adb shell input tap $xy
else adb shell input keyevent KEYCODE_BACK; fi
sleep 14; snap B-depois
say "B: cancelado no log: $(has 'cancelado pela pessoa'); passou para o 2: $(has 'tocando ttep01:1:2'); ainda no player: $(inplayer && echo SIM || echo NAO); pedidos do 2 no servidor: $(grep -c 'ep2.mp4 pedido' /tmp/ep.log)"
say "B: o cartão voltou?: $(has 'cartão à vista' ) vez(es) no total (1 = não voltou)"
finish_case B

# ---------- C) TV: controle remoto ----------
if [ "$P" = tv ]; then
  start_server; open_ep ep1.mp4 series ttep01:1:1 1
  seek255; waitlog "cartão à vista" 25; sleep 1
  adb shell input keyevent DPAD_CENTER   # OK = Ver agora (já vem selecionado)
  if waitlog "tocando ttep01:1:2" 6; then say "C: OK no cartão = ver agora (antes dos 10 s): SIM"; else say "C: OK no cartão = ver agora: NAO"; fi
  start_server; open_ep ep1.mp4 series ttep01:1:1 1
  seek255; waitlog "cartão à vista" 25; sleep 1
  adb shell input keyevent KEYCODE_BACK; sleep 3
  say "C: Voltar = ficar nos créditos: $(has 'cancelado pela pessoa'); ainda no episódio 1: $(inplayer && echo SIM || echo NAO)"
  adb shell input keyevent KEYCODE_BACK; sleep 2
  say "C: Voltar depois do cartão cancelado ainda sai do player (comportamento normal): $(inplayer && echo NAO_SAIU || echo SAIU)"
  finish_case C
fi

# ---------- D) sem fonte igual: janela de fontes ----------
start_server; open_ep ep2.mp4 series ttep01:1:2 2
seek255
waitlog "cartão à vista" 25; sleep 2; snap D-cartao
say "D: texto do cartão: $(dump | python3 $UI texts | grep -i 'escolher a fonte' | tr '\n' '|')"
sleep 14
say "D: pedido de janela de fontes guardado (gf-next-pick): $(prefs gf-next-pick)"
say "D: o player fechou: $(inplayer && echo NAO || echo SIM); log: $(glog | grep 'sem fonte igual' | tail -1 | sed 's/.*próximo/próximo/')"
finish_case D

# ---------- E) filme: nunca mostra o cartão ----------
start_server; open_ep ep1.mp4 movie tt0000009 1
sleep 14; tst seek 262; sleep 12; snap E-filme
say "E: filme: cartão à vista $(has 'cartão à vista') vez(es) (0 = correto); no player: $(inplayer && echo SIM || echo NAO)"
finish_case E

# ---------- F) fonte morta de vez a meio: reserva ----------
FAILAT=8000000 start_server; open_ep morre.mp4 series ttep01:1:1 1
t0=$(date +%s)
if waitlog "fonte de reserva: trocando" 120; then say "F: trocou de fonte depois de $(( $(date +%s) - t0 )) s: SIM ($(glog | grep 'fonte de reserva: trocando' | tail -1 | sed 's/.*fonte/fonte/'))"; else say "F: trocou de fonte: NAO"; fi
sleep 20; snap F-depois
say "F: desistiu antes de trocar: $(glog | grep 'recuperação: desistiu' | tail -1 | sed 's/.*recuperação/recuperação/')"
say "F: servidor: $(grep -E 'FALHA|ep1-b' /tmp/ep.log | head -4 | tr '\n' '|')"
say "F: posição depois da troca: $(glog | grep -E 'pos [0-9]+ spu' | tail -1 | sed 's/.* pos/pos/'); aviso: $(glog | grep 'Fonte trocada' | tail -1 | sed 's/.*AVISO/AVISO/')"
say "F: trocas (máx 3): $(has 'fonte de reserva: trocando')  fatais=$(fatais)"
adb logcat -v epoch -d | grep GabiFlixPlayer > $OUT/gl-F-$P.txt; say "F: tempo da fonte morta até voltar a tocar (alvo <= 45 s): $(python3 tools/player/ttr.py $OUT/gl-F-$P.txt 'fonte de reserva: trocando')"
finish_case F

# ---------- G) link expirado a meio: o addon dá o link novo ----------
FAILAT=8000000 start_server; open_ep "expira.mp4?t=1" series ttep01:1:1 1
t0=$(date +%s)
if waitlog "o addon deu um link novo" 120; then say "G: link renovado pelo addon depois de $(( $(date +%s) - t0 )) s: SIM"; else say "G: link renovado: NAO"; fi
sleep 20; snap G-depois
say "G: servidor: $(grep -E 'FALHA|expira' /tmp/ep.log | head -5 | tr '\n' '|')"
adb logcat -v epoch -d | grep GabiFlixPlayer > $OUT/gl-G-$P.txt; say "G: tempo do link expirado até voltar a tocar (alvo <= 45 s): $(python3 tools/player/ttr.py $OUT/gl-G-$P.txt 'o addon deu um link novo')"
say "G: posição: $(glog | grep -E 'pos [0-9]+ spu' | tail -1 | sed 's/.* pos/pos/'); trocou de fonte: $(has 'fonte de reserva: trocando') (0 = correto)"
finish_case G

# ---------- H) TV: Continuar a ver depois de acabar o episódio 1 ----------
if [ "$P" = tv ]; then
  adb shell am force-stop $PKG; sleep 1; adb shell pm clear $PKG >/dev/null; adb logcat -c
  adb shell am start -n $PKG/.tv.TvHomeActivity --es gfTestEpisodeEnd tt0903747; sleep 14; snap H-pagina
  say "H: botão principal da série depois de acabar o E1: $(dump | python3 $UI texts | grep -E 'Temporada|Continuar|Assistir' | head -3 | tr '\n' '|')"
  adb logcat -v epoch -d | grep -E "GFTest|AndroidRuntime|FATAL" | tail -20 > $OUT/log-H-$P.txt
fi

# ---------- I) custo do cartão: fotogramas e memória ----------
start_server; open_ep ep1.mp4 series ttep01:1:1 1
sleep 20; adb shell dumpsys gfxinfo $PKG reset >/dev/null; sleep 20
say "I: sem cartão (20 s): $(adb shell dumpsys gfxinfo $PKG | grep -E 'Total frames rendered|Janky frames' | tr -d '\r' | tr '\n' ' ')"
mem0=$(adb shell dumpsys meminfo $PKG | grep -m1 'TOTAL PSS' | tr -s ' ')
tst seek 255; waitlog "cartão à vista" 25; adb shell dumpsys gfxinfo $PKG reset >/dev/null; sleep 8
say "I: com o cartão à vista (8 s): $(adb shell dumpsys gfxinfo $PKG | grep -E 'Total frames rendered|Janky frames' | tr -d '\r' | tr '\n' ' ')"
say "I: memória antes do cartão:$mem0 | com o cartão: $(adb shell dumpsys meminfo $PKG | grep -m1 'TOTAL PSS' | tr -s ' ')"
adb shell input keyevent KEYCODE_BACK; sleep 1
pkill -f tools/player/episodios.py
say "FIM"
exit 0
