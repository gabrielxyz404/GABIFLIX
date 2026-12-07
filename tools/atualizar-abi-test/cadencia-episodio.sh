#!/bin/bash
# Episódio seguinte com a mesma cadência: NENHUMA troca (e o ecrã não volta atrás entre os dois). Servidor de episódios (tools/player/episodios.py, porta 8002,
# todos os episódios tocam o mesmo ok.mp4 de 24 quadros/s). A TV de mentira troca no 1.º episódio; no 2.º o ecrã já serve.
# uso: cadencia-episodio.sh <apk> <rótulo>
set -x
PKG=io.github.gabrielxyz404.gabiflix
APK=$1; ROT=$2
OUT=shots/cadencia-$ROT; mkdir -p $OUT
RES=$OUT/resultado.txt; : > $RES
ok() { echo "$1: $2" | tee -a $RES; }
BASE=http://10.0.2.2:8002
BASES="Teste=$BASE/a1,Outro=$BASE/a2"
adb uninstall $PKG >/dev/null 2>&1
adb install -r "$APK" || { ok instalar NAO; exit 0; }
adb shell settings put global hide_error_dialogs 1
adb wait-for-device; for i in $(seq 1 30); do [ "$(adb shell getprop sys.boot_completed | tr -d '\r')" = 1 ] && break; sleep 2; done
sleep 6
glog() { adb logcat -d 2>/dev/null | grep -a -E "GabiFlixPlayer|GFPERF"; }
tst() { adb shell am broadcast -a io.github.gabrielxyz404.gabiflix.TEST -p $PKG --es cmd "$1" --es val "${2:-0}" >/dev/null 2>&1; }
snap() { sleep "${2:-0.5}"; adb exec-out screencap -p > "$OUT/$1.png"; }
pkill -f tools/player/episodios.py; sleep 1; rm -f /tmp/ep.log
BASE=$BASE RATE_KBPS=2000 FAIL_AT=99000000 LOG=/tmp/ep.log nohup python3 tools/player/episodios.py /tmp/media 8002 >/tmp/ep.out 2>&1 &
sleep 2; curl -s $BASE/a1/stream/series/ttep01:1:1.json | head -c 100; echo
adb shell am force-stop $PKG; sleep 1; adb shell pm clear $PKG >/dev/null; adb logcat -c
adb shell am start -n $PKG/.tv.TvHomeActivity --es gfTestUrl "$BASE/ep1.mp4" --es gfTestSubs "$BASE/film.srt" --es gfTestType series --es gfTestId ttep01:1:1 --es gfTestTitle Teste_T1_E1 \
  --es gfBases $BASES --es gfMetaBase $BASE/a1 --es gfSrcAddon Teste --es gfSrcName "[RD+]_Teste_1080p" --es gfSrcFile Show.S01E01.1080p.WEB-DL.DDP5.1.x265-NTb.mkv --es gfSrcTitle 1.0GB \
  --es gfFlowMinLenMs 60000 --es gfTrace 1 --es gfRx 1 --es gfMatchRateFake ok > $OUT/am-ep1.txt 2>&1
sleep 16
for k in 1 2 3 4; do tst seek 255; sleep 2; glog | grep -q "ação do usuário seek" && break; done
for i in $(seq 1 40); do glog | grep -q "tocando ttep01:1:2" && break; sleep 1; done
sleep 8
snap 1-episodio-2 0.3
glog | grep -a -E "cadência:|tocando ttep01|próximo episódio: ttep01" | tee $OUT/episodio-cadencia.txt >> $RES
N1=$(grep -c "cadência: pedido o modo" $OUT/episodio-cadencia.txt)
grep -q "tocando ttep01:1:2" $OUT/episodio-cadencia.txt && ok episodio-passou-ao-2 SIM || ok episodio-passou-ao-2 NAO
[ "$N1" = 1 ] && ok episodio-uma-so-troca-nos-dois SIM || ok episodio-uma-so-troca-nos-dois "NAO ($N1 pedidos)"
grep -q "cadência: o modo 1001 passa para o player seguinte" $OUT/episodio-cadencia.txt && ok episodio-modo-herdado-na-passagem SIM || ok episodio-modo-herdado-na-passagem NAO
grep -q "cadência: herdado o modo 1001 do episódio anterior" $OUT/episodio-cadencia.txt && ok episodio-2-herdou SIM || ok episodio-2-herdou NAO
grep -q "cadência: sem troca (o ecrã já serve)" $OUT/episodio-cadencia.txt && ok episodio-2-sem-troca SIM || ok episodio-2-sem-troca NAO
grep -q "cadência: pedido largado" $OUT/episodio-cadencia.txt && ok episodio-nao-largou-entre-os-dois "NAO (largou)" || ok episodio-nao-largou-entre-os-dois SIM
adb logcat -d | grep -E "FATAL EXCEPTION" > $OUT/crash.txt; [ -s $OUT/crash.txt ] && ok episodio-sem-crash NAO || ok episodio-sem-crash SIM
pkill -f tools/player/episodios.py
cat $RES
exit 0
