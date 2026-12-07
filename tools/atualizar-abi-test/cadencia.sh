#!/bin/bash
# Cadência do ecrã na TV (emulador de TV, vídeo de 24 quadros/s servido em /teste.mkv). Prova: com o interruptor desligado (omissão) o player faz o
# mesmo que antes (nenhuma linha "cadência:", mesmo tempo até ao primeiro quadro); ligado, lê a cadência e decide; com um modo de mentira, pausa, espera 3 s e
# retoma sem a recuperação mexer; e o botão Ajustes mostra a informação do vídeo e o interruptor.
# uso: cadencia.sh <apk> <rótulo> [com-novo 1|0]   (com-novo=0 no APK da main, que ainda não tem o interruptor: só mede o tempo do primeiro quadro)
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
abrir() {  # nome extras...
  local nome=$1; shift
  adb shell am force-stop $PKG; sleep 1; adb shell pm clear $PKG >/dev/null 2>&1; adb logcat -c
  # (os extras gf* só passam da TvHomeActivity ao player quando há gfTestSubs: por isso a legenda de teste vai sempre)
  adb shell am start -n $PKG/.tv.TvHomeActivity --es gfTestUrl "$BASE/teste.mkv" --es gfTestSubs "$BASE/teste.srt" --es gfRx 1 "$@" > $OUT/am-$nome.txt 2>&1
}
estado() { adb shell am broadcast -a io.github.gabrielxyz404.gabiflix.TEST --es cmd estado --es val 0 >/dev/null 2>&1; sleep 1; glog | grep "ESTADO tempo=" | tail -1; }

# 1) tempo até ao primeiro quadro, 3 vezes, com o interruptor desligado (omissão)
for i in 1 2 3; do
  abrir omissao-$i
  sleep 20
  glog | grep -E "GFPERF.*(primeiro quadro|play\(\) chamado)" | sed "s/^/abertura $i: /" >> $RES
  [ "$i" = 1 ] && snap 1-omissao 0.3
  glog | grep -a -E "GabiFlixPlayer|GFPERF|GFLIFE|AndroidRuntime" > $OUT/logcat-omissao-$i.txt
  glog | grep -a -E "cadência:" > $OUT/omissao-$i-cadencia.txt
  N=$(wc -l < $OUT/omissao-$i-cadencia.txt)
  if [ "$NOVO" = 1 ]; then [ "$N" = 0 ] && ok omissao-$i-sem-linhas-cadencia SIM || ok omissao-$i-sem-linhas-cadencia "NAO ($N)"; fi
  glog | grep -E "FATAL EXCEPTION" > $OUT/crash-omissao-$i.txt
done
[ "$NOVO" = 1 ] || { cat $RES; exit 0; }
estado | tee -a $RES
ESTADO1=$(estado | grep -o "tocando=[a-z]*")
[ "$ESTADO1" = "tocando=true" ] && ok omissao-a-tocar SIM || ok omissao-a-tocar "NAO ($ESTADO1)"

# 2) ligado, sem modo melhor (o emulador só tem um): lê a cadência, decide que não há troca, o filme não pára
abrir ligado --es gfMatchRate 1
sleep 22
glog | grep -a -E "GabiFlixPlayer|GFPERF|GFLIFE|AndroidRuntime" > $OUT/logcat-ligado.txt
glog | grep -a -E "cadência:" | tee $OUT/ligado-cadencia.txt >> $RES
grep -q "cadência: filme 24 quadros/s" $OUT/ligado-cadencia.txt && ok ligado-leu-24-quadros SIM || ok ligado-leu-24-quadros NAO
grep -q "sem troca" $OUT/ligado-cadencia.txt && ok ligado-sem-troca SIM || ok ligado-sem-troca NAO
snap 2-ligado 0.3
estado | grep -q "tocando=true" && ok ligado-a-tocar SIM || ok ligado-a-tocar NAO

# 3) ligado com um modo de mentira: pausa, espera os 3 s, retoma; a recuperação não mexe; o tempo do filme volta a andar
abrir falso --es gfMatchRate 1 --es gfMatchRateFake 1
sleep 8
snap 3-falso-em-pausa 0.2
sleep 14
glog | grep -a -E "GabiFlixPlayer|GFPERF|GFLIFE|AndroidRuntime" > $OUT/logcat-falso.txt
glog | grep -a -E "cadência:|recuperação:" | tee $OUT/falso-log.txt >> $RES
grep -q "cadência: pedido o modo" $OUT/falso-log.txt && ok falso-pediu-o-modo SIM || ok falso-pediu-o-modo NAO
grep -q "cadência: tempo-limite em" $OUT/falso-log.txt && ok falso-esperou-o-tempo-limite SIM || ok falso-esperou-o-tempo-limite NAO
grep -q "cadência: filme a continuar" $OUT/falso-log.txt && ok falso-retomou SIM || ok falso-retomou NAO
grep "tempo-limite em" $OUT/falso-log.txt | head -1 | tee -a $RES
grep -q "recuperação:" $OUT/falso-log.txt && ok falso-recuperacao-nao-mexeu "NAO (mexeu)" || ok falso-recuperacao-nao-mexeu SIM
T1=$(estado | grep -o "tempo=[0-9]*" | cut -d= -f2); sleep 6; T2=$(estado | grep -o "tempo=[0-9]*" | cut -d= -f2)
echo "tempo do filme: $T1 -> $T2 ms" | tee -a $RES
[ -n "$T1" ] && [ -n "$T2" ] && [ "$T2" -gt "$((T1+3000))" ] && ok falso-filme-anda-depois SIM || ok falso-filme-anda-depois NAO
glog | grep -E "FATAL EXCEPTION" > $OUT/crash-falso.txt; [ -s $OUT/crash-falso.txt ] && ok falso-sem-crash NAO || ok falso-sem-crash SIM

# 4) botão Ajustes: informação do vídeo e interruptor (ligar e desligar escreve a escolha). O caminho até ao botão é às cegas e confere-se pelas fotos
abrir ajustes
sleep 20
# sem fotos pelo meio: os controlos escondem-se sozinhos poucos segundos depois da última tecla e, escondidos, esquerda/direita correm o filme
adb shell 'for k in DPAD_DOWN DPAD_DOWN DPAD_DOWN DPAD_DOWN DPAD_DOWN DPAD_DOWN DPAD_RIGHT DPAD_RIGHT DPAD_RIGHT DPAD_RIGHT DPAD_CENTER; do input keyevent $k; sleep 0.3; done'   # baixo é idempotente na linha dos botões (acaba em Legendas); depois Áudio, Ecrã, Ajustes, e o último não tem nada à direita; o OK abre o diálogo
sleep 1.5
snap 5-ajustes-aberto 0.3
for t in 1 2 3; do dump | python3 $UI texts > $OUT/ajustes-textos.txt; grep -q 'Ajustar a TV' $OUT/ajustes-textos.txt && break; sleep 2; done; cat $OUT/ajustes-textos.txt >> $RES
grep -qi "Ajustar a TV ao filme" $OUT/ajustes-textos.txt && ok ajustes-tem-o-interruptor SIM || ok ajustes-tem-o-interruptor NAO
grep -q "Vídeo: " $OUT/ajustes-textos.txt && ok ajustes-mostra-o-video SIM || ok ajustes-mostra-o-video NAO
key DPAD_CENTER; sleep 1
snap 6-ajustes-ligado 0.4
glog | grep -a -E "GabiFlixPlayer|GFPERF|GFLIFE|AndroidRuntime" > $OUT/logcat-ajustes.txt
glog | grep -a "cadência: interruptor" | tail -2 | tee -a $RES
glog | grep -q "cadência: interruptor ligado" && ok ajustes-liga SIM || ok ajustes-liga NAO
key DPAD_CENTER; sleep 1
glog | grep -q "cadência: interruptor desligado" && ok ajustes-desliga SIM || ok ajustes-desliga NAO
adb shell am broadcast -a io.github.gabrielxyz404.gabiflix.TEST --es cmd videostats --es val 0 >/dev/null 2>&1; sleep 1
glog | grep "VIDEOSTATS" | tail -1 | tee -a $RES
glog | grep -E "FATAL EXCEPTION" > $OUT/crash-ajustes.txt; [ -s $OUT/crash-ajustes.txt ] && ok ajustes-sem-crash NAO || ok ajustes-sem-crash SIM
cat $RES
exit 0
