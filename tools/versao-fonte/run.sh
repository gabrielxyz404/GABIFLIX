#!/bin/bash
# $1 = apk. Teste de emulador da regra "fonte de outra versão" com um servidor falso (nada de serviços reais, nem chaves):
#  caso 1 = fontes {a (outra versão), b (compatível)}: troca automática UMA vez para b e a legenda acerta
#  caso 2 = só a fonte a: aparece a mensagem discreta e o filme continua a tocar (captura)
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
start() {   # $1 = nome, $2 = porta do addon
  adb shell am force-stop $PKG; sleep 1; adb shell pm clear $PKG >/dev/null; adb logcat -c
  adb shell "am start -n $PKG/.tv.TvHomeActivity --es gfTestUrl $BASE/a.mkv --es gfTestSubs $BASE/film.srt --es gfTestType movie --es gfTestId tt9999999 --es gfTestTitle 'Filme Teste' \
    --es gfBases '[{\"n\":\"fake\",\"b\":\"http://10.0.2.2:$2\"}]' --es gfMetaBase http://10.0.2.2:$2 --es gfSrcAddon fake --es gfSrcName 'Fake 1080p' \
    --es gfSrcFile Filme.Teste.1985.1080p.BluRay.x264-AAA.mkv --es gfSrcTitle Filme.Teste.1985.1080p.BluRay.x264-AAA.mkv --es gfAudioStartSec 5 --es gfTrace 1" > $OUT/am-$1.txt 2>&1
}
# caso 1
start troca 8001
for i in $(seq 1 90); do sleep 10; glog | grep -q "trocando para" && break; done
sleep 25; snap troca-1-depois-da-troca
for i in $(seq 1 60); do sleep 10; glog | grep -E "AUDIOSYNC resultado:" | tail -1 | grep -q . && [ "$(glog | grep -c 'trocando para')" -ge 1 ] && break; done
sleep 20; snap troca-2-fim
glog | grep -E "GabiFlixPlayer|AUDIOSYNC|AndroidRuntime|FATAL" > $OUT/log-troca.txt
N=$(grep -c "fonte de outra versão: trocando para" $OUT/log-troca.txt)
echo "troca: trocas_de_versao=$N (esperado 1)" | tee -a $OUT/resultado.txt; [ "$N" = 1 ] || FAILS=$((FAILS+1))
grep -q "sonda: fonte 1 duração=1860 s (bate)" $OUT/log-troca.txt && echo "troca: sonda mediu 1860 s pelo cabeçalho" | tee -a $OUT/resultado.txt || { echo "troca: SONDA NÃO MEDIU" | tee -a $OUT/resultado.txt; FAILS=$((FAILS+1)); }
grep -E "AUDIOSYNC resultado:" $OUT/log-troca.txt | tail -2 | tee -a $OUT/resultado.txt
grep -E "AUDIOSYNC resultado:.*(fix|ok|acert|certa)" -i $OUT/log-troca.txt | tail -1 | grep -q . && echo "troca: legenda acertou na fonte nova" | tee -a $OUT/resultado.txt || { echo "troca: LEGENDA NÃO CONFIRMADA na fonte nova" | tee -a $OUT/resultado.txt; FAILS=$((FAILS+1)); }
resumed | grep -q PlayerActivity || { echo "troca: saiu do player" | tee -a $OUT/resultado.txt; FAILS=$((FAILS+1)); }
# caso 2
adb shell am force-stop $PKG
start sem-fonte 8002
for i in $(seq 1 90); do sleep 10; glog | grep -q "sem outra fonte compatível" && break; done
sleep 5; snap sem-fonte-1-mensagem
glog | grep -E "GabiFlixPlayer|AUDIOSYNC|AndroidRuntime|FATAL" > $OUT/log-sem-fonte.txt
grep -q "sem outra fonte compatível" $OUT/log-sem-fonte.txt && echo "sem-fonte: mensagem mostrada" | tee -a $OUT/resultado.txt || { echo "sem-fonte: SEM MENSAGEM" | tee -a $OUT/resultado.txt; FAILS=$((FAILS+1)); }
grep -q "trocando para" $OUT/log-sem-fonte.txt && { echo "sem-fonte: TROCOU (não devia)" | tee -a $OUT/resultado.txt; FAILS=$((FAILS+1)); }
resumed | grep -q PlayerActivity && echo "sem-fonte: o filme continua a tocar" | tee -a $OUT/resultado.txt || { echo "sem-fonte: saiu do player" | tee -a $OUT/resultado.txt; FAILS=$((FAILS+1)); }
echo "FALHAS=$FAILS" | tee -a $OUT/resultado.txt
exit 0
