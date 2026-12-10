#!/bin/bash
# $1 = apk. Teste de emulador das legendas v5 com servidores falsos (nada de serviços reais, nem chaves):
#  rocky     : 3 PT de 25 fps (escala 1,0427, +0,5/+0,3/+0,7 s) sem referência: o consenso junta-as e o áudio tem de aplicar escala ~1,04 (automático)
#  rockyi    : o Rocky REAL do build 197: 1 PT de 25 fps + 3 EN, todas m="i" (nenhuma casa com o hash): o v5 tem de receber as EN para o consenso e aplicar escala ~1,0427
#  rockyref  : 1 PT de 25 fps + referência eng no addon: ficam certas (texto no arranque e/ou áudio), nunca erradas
#  corte     : 2 PT iguais com um corte de 9 s aos 40 %: o áudio NUNCA aplica um deslocamento global (recusa / outra montagem)
#  certa     : 2 PT já certas: "já certa", nada se mexe
#  botao     : o mesmo do rocky, mas pelo botão "Sincronizar automaticamente" (automático desligado; o mesmo toque por broadcast)
PKG=io.github.gabrielxyz404.gabiflix
APK=$1
OUT=shots; mkdir -p $OUT
BASE=http://10.0.2.2:8000
adb install -r "$APK" || exit 1
adb root >/dev/null 2>&1; sleep 3
adb shell settings put global hide_error_dialogs 1
glog() { adb logcat -v epoch -d 2>/dev/null; }
snap() { adb exec-out screencap -p > "$OUT/$1.png"; }
FAILS=0
ok() { echo "OK   $1" | tee -a $OUT/resultado.txt; }
bad() { echo "FALHA $1" | tee -a $OUT/resultado.txt; FAILS=$((FAILS+1)); }
filtra() { glog | grep -E "GabiFlixPlayer|AUDIOSYNC|GFCrash|AndroidRuntime|FATAL" > $OUT/log-$1.txt; }
start() {   # $1 = nome, $2 = porta do addon, resto = extras
  local nome=$1 porta=$2; shift 2
  adb shell am force-stop $PKG; sleep 1; adb shell pm clear $PKG >/dev/null; adb logcat -c
  : > /tmp/server-bytes.log
  adb shell "am start -n $PKG/.tv.TvHomeActivity --es gfTestUrl $BASE/t.mkv --es gfTestSubs $BASE/rk1.srt --es gfTestType movie --es gfTestId tt9999999 --es gfTestTitle 'Filme Teste' \
    --es gfBases '[{\"n\":\"fake\",\"b\":\"http://10.0.2.2:$porta\"}]' --es gfMetaBase http://10.0.2.2:$porta --es gfSubsBase http://10.0.2.2:$porta --es gfSrcAddon fake --es gfSrcName 'Fake 1080p' \
    --es gfSrcFile Filme.Teste.1985.1080p.BluRay.x264-AAA.mkv --es gfSrcTitle Filme.Teste.1985.1080p.BluRay.x264-AAA.mkv --es gfNoReport true --es gfTrace 1 --es gfRx 1 $*" > $OUT/am-$nome.txt 2>&1
}
espera() { for i in $(seq 1 $2); do sleep 6; glog | grep -qE "$1" && return 0; done; return 1; }

for cen in rocky rockyi rockyref corte certa; do
  case $cen in rocky) P=8011;; rockyref) P=8012;; corte) P=8013;; certa) P=8014;; rockyi) P=8015;; esac
  start $cen $P --es gfAudioStartSec 8
  espera "AUDIOSYNC resultado:" 80; sleep 4; snap $cen-1; filtra $cen
  grep -E "AUDIOSYNC (resultado|v5):" $OUT/log-$cen.txt | cut -c1-600 | head -4 | tee -a $OUT/resultado.txt
  grep -E "AndroidRuntime|FATAL" $OUT/log-$cen.txt | grep -v "VM exiting" | grep . >/dev/null && bad "$cen: erro fatal" || true
  case $cen in
    rocky)
      grep -E "v5 estado=APPLY" $OUT/log-$cen.txt >/dev/null && ok "rocky: o árbitro aplicou (APPLY)" || bad "rocky: sem APPLY"
      grep -E "aplicado: atraso -?[0-9]+ ms, escala 1\.04[0-9]*" $OUT/log-$cen.txt >/dev/null && ok "rocky: escala ~1,0427 aplicada" || bad "rocky: escala não aplicada" ;;
    rockyi)
      grep -E "referências=0\+[1-3] só para o consenso" $OUT/log-$cen.txt >/dev/null && ok "rockyi: o produto recebeu as EN sem hash para o consenso" || bad "rockyi: sem as EN para o consenso"
      grep -E "sem legenda de referência" $OUT/log-$cen.txt >/dev/null && bad "rockyi: apareceu 'sem legenda de referência' havendo outras legendas" || ok "rockyi: sem 'sem legenda de referência'"
      grep -E "v5 estado=APPLY" $OUT/log-$cen.txt >/dev/null && ok "rockyi: o árbitro aplicou (APPLY)" || bad "rockyi: sem APPLY"
      grep -E "aplicado: atraso -?[0-9]+ ms, escala 1\.04[0-9]*" $OUT/log-$cen.txt >/dev/null && ok "rockyi: escala ~1,0427 aplicada" || bad "rockyi: escala não aplicada" ;;
    rockyref)
      grep -E "AUDIOSYNC resultado:" $OUT/log-$cen.txt | grep -E "v5 estado=(ALREADY_ALIGNED|APPLY)|já estava certa|aceita" >/dev/null && ok "rockyref: certa (ALREADY_ALIGNED/APPLY)" || bad "rockyref: sem veredito certo"
      grep -E "v5 estado=(REJECT|SEGMENT_MISMATCH)" $OUT/log-$cen.txt >/dev/null && bad "rockyref: o árbitro recusou uma legenda certa" || ok "rockyref: sem recusa" ;;
    corte)
      grep -E "aplicado: atraso -?[0-9]+ ms, escala 1\.0000" $OUT/log-$cen.txt >/dev/null && bad "corte: aplicou um deslocamento GLOBAL a uma legenda com corte" || ok "corte: nenhum deslocamento global aplicado"
      grep -E "v5 estado=(SEGMENT_MISMATCH|NEED_MORE|REJECT)|montagem|cortes" $OUT/log-$cen.txt >/dev/null && ok "corte: a outra montagem foi detetada ou ficou sem prova" || echo "corte: veredito" | tee -a $OUT/resultado.txt ;;
    certa)
      grep -E "aplicado:" $OUT/log-$cen.txt >/dev/null && bad "certa: MEXEU numa legenda certa" || ok "certa: nada mexido"
      grep -E "AUDIOSYNC resultado:" $OUT/log-$cen.txt | grep -E "ALREADY_ALIGNED|já estava certa|já está sincronizada" >/dev/null && ok "certa: já certa" || echo "certa: sem veredito 'já certa' nos logs" | tee -a $OUT/resultado.txt ;;
  esac
done

# botão: automático desligado; o toque do botão por broadcast (mesmo caminho do painel)
start botao 8011 --es gfAudioAuto false
sleep 30
adb shell am broadcast -a io.github.gabrielxyz404.gabiflix.TEST --es cmd sync --es val 1 >/dev/null
espera "AUDIOSYNC botão:" 80; sleep 3; snap botao-1; filtra botao
grep -E "AUDIOSYNC (botão|v5):" $OUT/log-botao.txt | cut -c1-600 | head -3 | tee -a $OUT/resultado.txt
grep -E "AUDIOSYNC v5: v5 estado=APPLY" $OUT/log-botao.txt >/dev/null && ok "botão: usa o motor v5 (APPLY)" || bad "botão: sem o v5"
grep -E "sem referência de tempo" $OUT/log-botao.txt >/dev/null && bad "botão: ainda aparece 'sem referência de tempo'" || ok "botão: sem a mensagem 'sem referência de tempo'"
start botaoi 8015 --es gfAudioAuto false
sleep 30
adb shell am broadcast -a io.github.gabrielxyz404.gabiflix.TEST --es cmd sync --es val 1 >/dev/null
espera "AUDIOSYNC botão:" 80; sleep 3; snap botaoi-1; filtra botaoi
grep -E "AUDIOSYNC (botão|v5):" $OUT/log-botaoi.txt | cut -c1-600 | head -3 | tee -a $OUT/resultado.txt
grep -E "AUDIOSYNC v5: v5 estado=APPLY" $OUT/log-botaoi.txt >/dev/null && ok "botão (Rocky real, m=i): v5 APPLY" || bad "botão (Rocky real, m=i): sem APPLY"
grep -E "sem legenda de referência" $OUT/log-botaoi.txt >/dev/null && bad "botão (Rocky real): apareceu 'sem legenda de referência'" || ok "botão (Rocky real): sem 'sem legenda de referência'"
cp /tmp/server-bytes.log $OUT/server-bytes.log 2>/dev/null
echo "FALHAS=$FAILS" | tee -a $OUT/resultado.txt
exit $((FAILS>0))
