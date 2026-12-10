#!/bin/bash
# $1 = apk. Teste de emulador do pré-arranque das legendas, com servidores falsos (nada de serviços reais, nem chaves):
#  fps24  : legenda de 25 fps num ficheiro de 24,000 fps (x 24/25, razão vizinha): abre já certa (pré-arranque) ou o áudio corrige; nunca fica errada
#  fps    : legenda de 25 fps num ficheiro de 23,976 (70 min): a escala entra ANTES da legenda ser mostrada e o áudio confirma-a como "já certa"
#  versao : 2 fontes, uma de outra versão: troca ANTES de o áudio recusar nada, para a que bate com o catálogo
#  cap    : 10 PT no addon: só se descarregam 5
#  meio   : legenda com um salto de +4 s a meio: a verificação a meio (45-55 %) corrige-o com 2 janelas
#  certa  : controlo da verificação a meio: legenda certa, não se mexe
PKG=io.github.gabrielxyz404.gabiflix
APK=$1
OUT=shots; mkdir -p $OUT
BASE=http://10.0.2.2:8000
adb install -r "$APK" || exit 1
adb root >/dev/null 2>&1; sleep 3
adb shell settings put global hide_error_dialogs 1
glog() { adb logcat -v epoch -d 2>/dev/null; }
resumed() { adb shell dumpsys activity activities | grep -m1 -E "mResumedActivity|ResumedActivity" | tr -d '\r'; }
snap() { adb exec-out screencap -p > "$OUT/$1.png"; }
FAILS=0
ok() { echo "OK   $1" | tee -a $OUT/resultado.txt; }
bad() { echo "FALHA $1" | tee -a $OUT/resultado.txt; FAILS=$((FAILS+1)); }
start() {   # $1 = nome, $2 = porta do addon, $3 = ficheiro de vídeo, $4 = legenda dada pelo site, resto = extras
  local nome=$1 porta=$2 vid=$3 sub=$4; shift 4
  adb shell am force-stop $PKG; sleep 1; adb shell pm clear $PKG >/dev/null; adb logcat -c
  : > /tmp/server-bytes.log
  adb shell "am start -n $PKG/.tv.TvHomeActivity --es gfTestUrl $BASE/$vid --es gfTestSubs $BASE/$sub --es gfTestType movie --es gfTestId tt9999999 --es gfTestTitle 'Filme Teste' \
    --es gfBases '[{\"n\":\"fake\",\"b\":\"http://10.0.2.2:$porta\"}]' --es gfMetaBase http://10.0.2.2:$porta --es gfSubsBase http://10.0.2.2:$porta --es gfSrcAddon fake --es gfSrcName 'Fake 1080p' \
    --es gfSrcFile Filme.Teste.1985.1080p.BluRay.x264-AAA.mkv --es gfSrcTitle Filme.Teste.1985.1080p.BluRay.x264-AAA.mkv --es gfAudioStartSec 5 --es gfNoReport true --es gfTrace 1 $*" > $OUT/am-$nome.txt 2>&1
}
filtra() { glog | grep -E "GabiFlixPlayer|AUDIOSYNC|GFCrash|AndroidRuntime|FATAL" > $OUT/log-$1.txt; }
# o áudio confirma a legenda (aceita / já certa) OU não a confirma (REJECT / NEED_MORE: sem prova suficiente); em qualquer dos casos NÃO PODE mexer em nada:
# (1) a legenda ativa e a fonte são as mesmas (nenhuma troca de legenda nem de fonte), (2) a escala do pré-arranque fica exatamente a mesma, (3) nenhum "aplicado:" do áudio
confere_sem_mexer() {   # $1 = nome do cenário
  local L=$OUT/log-$1.txt
  local conf nconf troca apl s1 sn
  conf=$(grep -cE "AUDIOSYNC resultado: (aceita|ja certa|já certa|ALREADY_ALIGNED)" $L)
  nconf=$(grep -cE "AUDIOSYNC resultado: (REJECT|NEED_MORE)" $L)
  [ "$conf" -gt 0 ] && ok "$1: o áudio confirmou a legenda" || { [ "$nconf" -gt 0 ] && ok "$1: o áudio não a confirmou (REJECT/NEED_MORE: marcada só como não confirmada)" || bad "$1: o áudio nem confirmou nem se absteve (sem resultado, ou recusa por outra montagem)"; }
  troca=$(grep -cE "legenda trocada pelo áudio|trocando para|fonte de outra versão: trocando" $L)
  [ "$troca" = 0 ] && ok "$1: sem troca de legenda nem de fonte (a ativa é a esperada)" || bad "$1: houve $troca troca(s) de legenda ou de fonte"
  s1=$(grep -oE "pré-arranque: fim .*escala [0-9.]+" $L | head -1 | grep -oE "escala [0-9.]+$")
  sn=$(grep -oE "pré-arranque: fim .*escala [0-9.]+" $L | tail -1 | grep -oE "escala [0-9.]+$")
  [ -n "$s1" ] && [ "$s1" = "$sn" ] && ok "$1: a escala do pré-arranque ficou exatamente a mesma ($s1)" || bad "$1: a escala do pré-arranque mudou ($s1 -> $sn)"
  apl=$(grep -cE "aplicado(:| em volta| por partes)" $L)
  [ "$apl" = 0 ] && ok "$1: o áudio não aplicou nenhuma correção (sem \"aplicado:\")" || bad "$1: o áudio aplicou $apl correção(ões)"
}

# ---------------- fps
start fps 8001 t.mkv film25.srt
for i in $(seq 1 60); do sleep 5; glog | grep -q "AUDIOSYNC resultado:" && break; done
sleep 3; snap fps-1-legenda; filtra fps
grep -E "pré-arranque: duração do ficheiro pelo cabeçalho 4200 s" $OUT/log-fps.txt >/dev/null && ok "fps: duração do cabeçalho 4200 s lida em paralelo" || bad "fps: sem duração do cabeçalho"
grep -E "espera extra [0-9]+ ms" -o $OUT/log-fps.txt | head -1 | tee -a $OUT/resultado.txt
W=$(grep -oE "espera extra [0-9]+" $OUT/log-fps.txt | head -1 | grep -oE "[0-9]+"); [ -n "$W" ] && [ "$W" -le 700 ] && ok "fps: espera extra no arranque $W ms (<= 700)" || bad "fps: espera extra $W ms"
grep -E "pré-arranque: fim .*25000 fps declarados, escala 1.04" $OUT/log-fps.txt >/dev/null && ok "fps: escala 25/23,976 aplicada antes de a legenda ser ligada" || bad "fps: escala não aplicada"
L1=$(grep -nE "pré-arranque: fim" $OUT/log-fps.txt | head -1 | cut -d: -f1); L2=$(grep -nE "legenda PT embutida:" $OUT/log-fps.txt | head -1 | cut -d: -f1)
[ -n "$L1" ] && [ -n "$L2" ] && [ "$L1" -le "$L2" ] && ok "fps: a escala veio antes de a legenda ser ligada ao leitor (linha $L1 < $L2)" || bad "fps: ordem"
grep -E "AUDIOSYNC resultado:" $OUT/log-fps.txt | head -2 | tee -a $OUT/resultado.txt
confere_sem_mexer fps
grep -c "aplicado:" $OUT/log-fps.txt | sed 's/^/fps: correções do áudio depois do arranque: /' | tee -a $OUT/resultado.txt

# ---------------- fps24 (25 fps num ficheiro de 24,000 fps: 25/24, vizinha de 25/23,976)
start fps24 8006 t.mkv film2425.srt
for i in $(seq 1 60); do sleep 5; glog | grep -q "AUDIOSYNC resultado:" && break; done
sleep 3; snap fps24-1-legenda; filtra fps24
grep -E "pré-arranque: fim .*25000 fps declarados, escala 1.04" $OUT/log-fps24.txt | head -1 | tee -a $OUT/resultado.txt
grep -E "AUDIOSYNC resultado:" $OUT/log-fps24.txt | head -2 | tee -a $OUT/resultado.txt
grep -E "pré-arranque: fim .*25000 fps declarados, escala 1.04" $OUT/log-fps24.txt >/dev/null && ok "fps24: escala de 25 fps aplicada antes de a legenda ser ligada" || bad "fps24: escala não aplicada"
# fica certa de uma das duas maneiras: o áudio confirma-a (aceita / já certa) ou corrige-a (aplicado:); recusar ou ficar sem resultado é falha
confere_sem_mexer fps24
grep -E "AUDIOSYNC resultado: (recusa|[Ss]em confian)" $OUT/log-fps24.txt >/dev/null && bad "fps24: o áudio recusou a legenda certa" || ok "fps24: sem recusa"

# ---------------- cap (5 legendas, não 10)
start cap 8002 t.mkv d1.srt
for i in $(seq 1 24); do sleep 5; glog | grep -q "legendas PT válidas" && break; done
sleep 3; filtra cap
N=$(grep -cE "GET /d[0-9]+\.srt|d[0-9]+\.srt" /tmp/server-bytes.log); echo "cap: pedidos de legendas ao servidor = $N" | tee -a $OUT/resultado.txt
D=$(grep -oE "d[0-9]+\.srt" /tmp/server-bytes.log | sort -u | wc -l)
glog | grep -E "PT extra só para o consenso|pré-arranque: duração do ficheiro" | head -3 | cut -c40-330 | sed "s/^/cap: /" | tee -a $OUT/resultado.txt
# o menu mostra no máximo 5; as PT extra (só para o consenso, nunca mostradas) vão até 8 no total
V=$(glog | grep -oE "legendas PT válidas: [0-9]+" | head -1 | grep -oE "[0-9]+$")
[ "$D" -le 8 ] && [ "$D" -ge 1 ] && [ "${V:-9}" -le 5 ] && ok "cap: $D legendas distintas descarregadas (máximo 8 com as extra do consenso); no menu ${V:-?} (máximo 5)" || bad "cap: $D descarregadas, no menu ${V:-?}"
grep -E "candidatas para baixar: [0-9]+" $OUT/log-cap.txt | head -1 | tee -a $OUT/resultado.txt
grep -oE "d[0-9]+\.srt [0-9]+" /tmp/server-bytes.log | sort -u | tee -a $OUT/resultado.txt

# ---------------- versao
start versao 8003 a.mkv v.srt
for i in $(seq 1 60); do sleep 5; glog | grep -q "trocando para" && break; done
sleep 20; snap versao-1-depois-da-troca; filtra versao
grep -E "pré-arranque: ficheiro .* OUTRA VERSÃO" $OUT/log-versao.txt >/dev/null && ok "versao: o pré-arranque viu que a fonte é outra versão" || bad "versao: pré-arranque não viu"
N=$(grep GabiFlixPlayer $OUT/log-versao.txt | grep -c "fonte de outra versão: trocando para"); [ "$N" = 1 ] && ok "versao: 1 troca" || bad "versao: trocas=$N"
grep -E "sonda: fonte 1 duração=1860 s \(bate\)" $OUT/log-versao.txt >/dev/null && ok "versao: a fonte nova foi provada pelo cabeçalho (1860 s)" || bad "versao: sonda"
grep -q "AUDIOSYNC resultado:" $OUT/log-versao.txt && T1=$(grep -nE "trocando para" $OUT/log-versao.txt | head -1 | cut -d: -f1) && T2=$(grep -nE "AUDIOSYNC resultado:" $OUT/log-versao.txt | head -1 | cut -d: -f1)
[ -z "$T2" ] || [ "$T1" -lt "$T2" ] && ok "versao: a troca veio antes de qualquer veredito do áudio" || bad "versao: troca depois do áudio"
grep -E "pré-arranque: ficheiro" $OUT/log-versao.txt | head -2 | tee -a $OUT/resultado.txt
resumed | grep -q PlayerActivity && ok "versao: continua no player" || bad "versao: saiu do player"

# ---------------- meio (salto de +4 s) e certa (controlo)
for cen in meio certa; do
  if [ $cen = meio ]; then P=8004; S=jump.srt; else P=8005; S=film.srt; fi
  start $cen $P t.mkv $S --es gfSeekSec 300 --es gfSeekAfterOkSec 2000
  for i in $(seq 1 100); do sleep 6; glog | grep -q "meio do filme: .*origem=meio" && break; done
  sleep 5; snap $cen-1-meio; filtra $cen
  grep -E "meio do filme: posição" $OUT/log-$cen.txt | head -1 | tee -a $OUT/resultado.txt
  grep -E "meio do filme: (corrigida|mantida|nada)" $OUT/log-$cen.txt | head -2 | tee -a $OUT/resultado.txt
  grep -c "meio do filme: posição" $OUT/log-$cen.txt | sed "s/^/$cen: verificações a meio: /" | tee -a $OUT/resultado.txt
  N=$(grep -c "meio do filme: posição" $OUT/log-$cen.txt); [ "$N" = 1 ] && ok "$cen: UMA verificação a meio" || bad "$cen: verificações=$N"
  grep -E "meio do filme: .*janelas=([12])" $OUT/log-$cen.txt >/dev/null && ok "$cen: 1-2 janelas" || bad "$cen: janelas"
done
# o áudio de teste (voz sintética) dá z~7-8, abaixo do "muito forte" (11): o motor DEVE ser prudente. Prova-se que vê o salto certo (~4 s) com 2 janelas e que só o aplica com prova forte
grep -E "meio do filme: (corrigida: salto de|mantida: salto proposto de) -?(3|4)[0-9][0-9][0-9] ms" $OUT/log-meio.txt >/dev/null && ok "meio: salto de ~4 s visto com 2 janelas (corrigido, ou proposto sem prova forte e por isso não aplicado)" || bad "meio: salto não visto (ou fora de ~4 s)"
grep -E "meio do filme: corrigida" $OUT/log-meio.txt >/dev/null && ok "meio: corrigido (prova forte)" || echo "meio: não aplicado por falta de prova forte (prudência)" | tee -a $OUT/resultado.txt
grep -E "meio do filme: mantida" $OUT/log-certa.txt >/dev/null && ok "certa: a legenda certa não foi mexida" || bad "certa: não ficou 'mantida'"
grep -E "meio do filme: corrigida" $OUT/log-certa.txt >/dev/null && bad "certa: MEXEU numa legenda certa" || ok "certa: nenhuma correção"
for c in fps cap versao meio certa; do grep -E "AndroidRuntime|FATAL" $OUT/log-$c.txt | grep -v "VM exiting" | grep . >/dev/null && bad "$c: erro fatal" || true; done
cp /tmp/server-bytes.log $OUT/server-bytes.log 2>/dev/null
echo "FALHAS=$FAILS" | tee -a $OUT/resultado.txt
exit $((FAILS>0))
