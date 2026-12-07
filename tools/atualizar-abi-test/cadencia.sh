#!/bin/bash
# Cadência automática do ecrã na TV (emulador de TV; vídeo de 24 quadros/s em /teste.mkv e, para os episódios, ok.mp4 pelo servidor de episódios).
# O emulador só tem UM modo de ecrã, por isso o "ecrã de mentira" (extra gfMatchRateFake=ok: 60 Hz id 1 e 24 Hz id 1001, a TV troca em 0,8 s) faz o papel
# da TV: a escolha do modo, o pedido, a espera, a cobertura, a retoma, o regresso e o episódio seguinte correm o caminho verdadeiro; só a troca física é de mentira.
# uso: cadencia.sh <apk> <rótulo> [novo 1|0]   (novo=0 no APK da main, que ainda não tem a cadência: só mede o tempo até ao primeiro quadro)
set -x
PKG=io.github.gabrielxyz404.gabiflix
APK=$1; ROT=$2; NOVO=${3:-1}
OUT=shots/cadencia-$ROT; mkdir -p $OUT
UI=tools/android-subs-test/ui.py
RES=$OUT/resultado.txt; : > $RES
ok() { echo "$1: $2" | tee -a $RES; }
BASE=http://10.0.2.2:8000
adb uninstall $PKG >/dev/null 2>&1
adb install -r "$APK" || { ok instalar NAO; exit 0; }
adb shell settings put global hide_error_dialogs 1
adb wait-for-device; for i in $(seq 1 30); do [ "$(adb shell getprop sys.boot_completed | tr -d '\r')" = 1 ] && break; sleep 2; done
sleep 8
adb shell dumpsys display | grep -E "mSupportedModes|DisplayModeRecord|supportedModes|mActiveModeId|defaultModeId" | head -8 > $OUT/modos-do-ecra.txt
dump() { adb shell uiautomator dump /sdcard/u.xml >/dev/null 2>&1; adb shell cat /sdcard/u.xml 2>/dev/null; }
snap() { sleep "${2:-0.5}"; adb exec-out screencap -p > "$OUT/$1.png"; }
key() { for k in "$@"; do adb shell input keyevent "$k"; sleep 0.8; done; }
glog() { adb logcat -d 2>/dev/null | grep -a -v 'I vlc\|D vlc'; }
elog() { adb logcat -d -v epoch 2>/dev/null | grep -a -E "GabiFlixPlayer|GFPERF"; }
abrir() {  # nome extras...   (os extras gf* só passam da TvHomeActivity ao player quando há gfTestSubs: por isso a legenda de teste vai sempre)
  local nome=$1; shift
  adb shell am force-stop $PKG; sleep 1; adb shell pm clear $PKG >/dev/null 2>&1; adb logcat -c
  adb shell am start -n $PKG/.tv.TvHomeActivity --es gfTestUrl "$BASE/teste.mkv" --es gfTestSubs "$BASE/teste.srt" --es gfRx 1 "$@" > $OUT/am-$nome.txt 2>&1
}
estado() { adb shell am broadcast -a io.github.gabrielxyz404.gabiflix.TEST --es cmd estado --es val 0 >/dev/null 2>&1; sleep 1; glog | grep "ESTADO tempo=" | tail -1; }
fatal() { glog | grep -E "FATAL EXCEPTION" > $OUT/crash-$1.txt; [ -s $OUT/crash-$1.txt ] && ok $1-sem-crash NAO || ok $1-sem-crash SIM; }
# o brilho máximo (0 a 1) de uma faixa do ecrã: 0 = preto
brilho() { convert "$1" -alpha off -colorspace Gray -crop 1300x160+600+0 +repage -format "%[fx:maxima]" info: 2>/dev/null || echo "?"; }

# 1) a abertura com a cadência DESLIGADA (gfMatchRate=0), 3 vezes: nenhuma linha "cadência:", o tempo até ao primeiro quadro (a main não tem o interruptor: igual)
for i in 1 2 3; do
  if [ "$NOVO" = 1 ]; then abrir desligado-$i --es gfMatchRate 0; else abrir desligado-$i; fi
  sleep 20
  glog | grep -E "GFPERF.*(primeiro quadro|play\(\) chamado)" | sed "s/^/abertura $i: /" >> $RES
  [ "$i" = 1 ] && snap 1-desligado 0.3
  glog | grep -a -E "cadência:" > $OUT/desligado-$i-cadencia.txt
  N=$(wc -l < $OUT/desligado-$i-cadencia.txt)
  if [ "$NOVO" = 1 ]; then [ "$N" = 0 ] && ok desligado-$i-sem-linhas-cadencia SIM || ok desligado-$i-sem-linhas-cadencia "NAO ($N)"; fi
  fatal desligado-$i
done
[ "$NOVO" = 1 ] || { cat $RES; exit 0; }

# 2) ligada POR OMISSÃO (sem extras): lê os 24 quadros/s ainda a carregar e, como o emulador só tem um modo, não troca nada; o filme toca
abrir omissao
sleep 20
glog | grep -a -E "cadência:" | tee $OUT/omissao-cadencia.txt >> $RES
grep -q "cadência: filme 24 quadros/s (faixa, a carregar)" $OUT/omissao-cadencia.txt && ok omissao-leu-24-quadros-a-carregar SIM || ok omissao-leu-24-quadros-a-carregar "NAO (ver o ficheiro)"
grep -q "sem troca (a TV não tem modo melhor" $OUT/omissao-cadencia.txt && ok omissao-sem-troca SIM || ok omissao-sem-troca NAO
estado | grep -q "tocando=true" && ok omissao-a-tocar SIM || ok omissao-a-tocar NAO
fatal omissao

# 3) a TV de mentira que troca (ok): pedido ANTES do primeiro quadro, cobertura preta durante a espera, retoma, 24 Hz ao tocar, regresso ao modo normal ao sair
abrir troca --es gfMatchRateFake ok --es gfMatchRateMs 2800   # a espera dura 2,8 s + 0,5 s para dar tempo às fotos (cada foto demora 1 a 2 s no emulador)
: > $OUT/fotos-troca.txt
for i in 1 2 3 4 5 6 7 8 9 10; do
  T=$(date +%s.%N); adb exec-out screencap -p > "$OUT/troca-$i.png"; T2=$(date +%s.%N); echo "$i $T $(brilho $OUT/troca-$i.png) $T2" >> $OUT/fotos-troca.txt
done
sleep 10
snap 2-troca-a-tocar 0.2
elog > $OUT/troca-epoch.txt
glog | grep -a -E "cadência:" | tee $OUT/troca-cadencia.txt >> $RES
grep -q "cadência: filme 24 quadros/s (faixa, a carregar)" $OUT/troca-cadencia.txt && ok troca-leu-a-carregar-antes-do-1-quadro SIM || ok troca-leu-a-carregar-antes-do-1-quadro NAO
grep -q "cadência: pedido o modo 1920x1080 a 24 Hz (id 1001), escondido atrás do A carregar" $OUT/troca-cadencia.txt && ok troca-pediu-escondido SIM || ok troca-pediu-escondido NAO
grep -q "cadência: troca confirmada" $OUT/troca-cadencia.txt && ok troca-confirmada SIM || ok troca-confirmada NAO
grep -q "cadência: filme a continuar" $OUT/troca-cadencia.txt && ok troca-retomou SIM || ok troca-retomou NAO
grep -q "ecrã agora 1920x1080 a 24 Hz" $OUT/troca-cadencia.txt && ok troca-ecra-a-24-hz SIM || ok troca-ecra-a-24-hz NAO
python3 tools/atualizar-abi-test/cobertura.py $OUT/troca-epoch.txt $OUT/fotos-troca.txt | tee -a $RES
estado | grep -q "tocando=true" && ok troca-a-tocar SIM || ok troca-a-tocar NAO
T1=$(estado | grep -o "tempo=[0-9]*" | cut -d= -f2); sleep 5; T2=$(estado | grep -o "tempo=[0-9]*" | cut -d= -f2)
echo "tempo do filme: $T1 -> $T2 ms" | tee -a $RES
[ -n "$T1" ] && [ -n "$T2" ] && [ "$T2" -gt "$((T1+3000))" ] && ok troca-filme-anda SIM || ok troca-filme-anda NAO
# sair (Voltar): escurece, o modo volta ao normal escondido e só depois fecha
adb logcat -c
adb shell input keyevent KEYCODE_BACK
sleep 0.15; adb exec-out screencap -p > $OUT/3-a-sair.png
sleep 4
glog | grep -a -E "cadência:" | tee $OUT/sair-cadencia.txt >> $RES
grep -q "cadência: a sair, escurece e volta ao modo normal" $OUT/sair-cadencia.txt && ok sair-escurece SIM || ok sair-escurece NAO
grep -q "cadência: pedido largado, a TV volta ao modo normal" $OUT/sair-cadencia.txt && ok sair-largou-o-pedido SIM || ok sair-largou-o-pedido NAO
grep -q "cadência: ecrã 1920x1080 a 60 Hz em .* a fechar" $OUT/sair-cadencia.txt && ok sair-fechou-a-60-hz SIM || ok sair-fechou-a-60-hz NAO
adb shell dumpsys activity activities | grep -m1 -E "mResumedActivity|ResumedActivity" | grep -q PlayerActivity && ok sair-ainda-no-player NAO || ok sair-ainda-no-player-nao SIM
snap 4-depois-de-sair 0.5
fatal troca

# 4) a troca FALHA (a TV nunca confirma): passados 3 s o filme continua no modo atual, sem erro, e o pedido é largado
abrir falha --es gfMatchRateFake 1
sleep 16
glog | grep -a -E "cadência:|recuperação:" | tee $OUT/falha-cadencia.txt >> $RES
grep -q "cadência: pedido o modo" $OUT/falha-cadencia.txt && ok falha-pediu SIM || ok falha-pediu NAO
grep -q "cadência: tempo-limite em" $OUT/falha-cadencia.txt && ok falha-esperou-o-tempo-limite SIM || ok falha-esperou-o-tempo-limite NAO
grep -q "cadência: pedido largado, o filme fica no modo atual" $OUT/falha-cadencia.txt && ok falha-largou-o-pedido SIM || ok falha-largou-o-pedido NAO
grep -q "cadência: filme a continuar" $OUT/falha-cadencia.txt && ok falha-retomou SIM || ok falha-retomou NAO
grep -q "recuperação:" $OUT/falha-cadencia.txt && ok falha-recuperacao-nao-mexeu "NAO (mexeu)" || ok falha-recuperacao-nao-mexeu SIM
snap 5-falha-a-tocar 0.2
T1=$(estado | grep -o "tempo=[0-9]*" | cut -d= -f2); sleep 5; T2=$(estado | grep -o "tempo=[0-9]*" | cut -d= -f2)
echo "tempo do filme: $T1 -> $T2 ms" | tee -a $RES
[ -n "$T1" ] && [ -n "$T2" ] && [ "$T2" -gt "$((T1+3000))" ] && ok falha-filme-anda SIM || ok falha-filme-anda NAO
fatal falha

# 5) migração do valor guardado: quem tinha "desligado" (a omissão antiga, sem versão) passa a ligado uma vez
abrir migracao --es gfRateOld 0
sleep 14
glog | grep -a -E "cadência:" > $OUT/migracao-cadencia.txt
grep -q "valor guardado da versão antiga (desligado) passa a ligado, uma vez" $OUT/migracao-cadencia.txt && ok migracao-viu-o-valor-antigo-desligado SIM || ok migracao-viu-o-valor-antigo-desligado NAO
grep -q "cadência: filme 24 quadros/s" $OUT/migracao-cadencia.txt && ok migracao-passou-a-ligado SIM || ok migracao-passou-a-ligado NAO
# segunda abertura SEM apagar nada: a migração não se repete (a escolha guarda-se)
adb shell am force-stop $PKG; sleep 1; adb logcat -c
adb shell am start -n $PKG/.tv.TvHomeActivity --es gfTestUrl "$BASE/teste.mkv" --es gfTestSubs "$BASE/teste.srt" --es gfRx 1 > $OUT/am-migracao2.txt 2>&1
sleep 14
glog | grep -a -E "cadência:" > $OUT/migracao2-cadencia.txt
grep -q "versão antiga" $OUT/migracao2-cadencia.txt && ok migracao-nao-se-repete NAO || ok migracao-nao-se-repete SIM

# 6) o interruptor nas Definições da TV (Início > Perfil): "Ajustar a TV ao filme: ligado" muda para desligado e a escolha guarda-se
adb shell am force-stop $PKG; sleep 1; adb shell pm clear $PKG >/dev/null 2>&1; adb logcat -c
adb shell am start -n $PKG/.tv.TvHomeActivity --es gfTestApi $BASE --ez gfTestApiLive true > $OUT/am-perfil.txt 2>&1
sleep 12
key DPAD_UP DPAD_RIGHT DPAD_RIGHT DPAD_RIGHT
key DPAD_CENTER
sleep 1.5
dump | python3 $UI texts > $OUT/perfil-textos.txt; cat $OUT/perfil-textos.txt >> $RES
snap 6-perfil-ligado 0.3
grep -q "Ajustar a TV ao filme: ligado" $OUT/perfil-textos.txt && ok perfil-mostra-ligado SIM || ok perfil-mostra-ligado NAO
key DPAD_CENTER
sleep 1
glog | grep -a "cadência: interruptor" | tail -1 | tee -a $RES
glog | grep -q "cadência: interruptor desligado" && ok perfil-desliga SIM || ok perfil-desliga NAO
# a escolha guardou-se: abrir o filme sem extras já não lê a cadência
adb shell am force-stop $PKG; sleep 1; adb logcat -c
adb shell am start -n $PKG/.tv.TvHomeActivity --es gfTestUrl "$BASE/teste.mkv" --es gfTestSubs "$BASE/teste.srt" --es gfRx 1 --es gfTestApi $BASE --ez gfTestApiLive true > $OUT/am-perfil2.txt 2>&1
sleep 14
glog | grep -a -E "cadência: filme|cadência: pedido|cadência: sem troca" > $OUT/perfil-depois-cadencia.txt
[ -s $OUT/perfil-depois-cadencia.txt ] && ok perfil-guardou-desligado "NAO (leu a cadência)" || ok perfil-guardou-desligado SIM
fatal perfil
cat $RES
exit 0
