#!/bin/bash
# $1 = apk de teste. Prova que o leitor do telemóvel toca um filme transferido (file://…, gfOffline, gfSubsLocais): legendas locais, progresso guardado,
# nenhum pacote do app para a rede (contador do iptables para o uid do app, com a rede LIGADA) e nenhum aviso de fonte lenta. Nunca publica o app.
PKG=io.github.gabrielxyz404.gabiflix; OUT=shots; mkdir -p $OUT; M=/tmp/media; FAILS=0
adb install -r "$1" || exit 1
adb root >/dev/null; sleep 4; adb wait-for-device
adb shell settings put global hide_error_dialogs 1
adb logcat -G 16M
adb shell settings put secure immersive_mode_confirmations confirmed
U=$(adb shell stat -c %u /data/data/$PKG | tr -d '\r')
D=/data/data/$PKG/files/transferidos
adb shell "mkdir -p $D"
adb push $M/film.mkv "$D/f.mkv" >/dev/null; for l in pt en de; do adb push $M/$l.srt "$D/leg $l.srt" >/dev/null; done
adb shell "mv $D/f.mkv '$D/O filme é este.mkv'; chown -R $U:$U /data/data/$PKG/files; restorecon -R /data/data/$PKG/files; ls -la $D"
URL="file://$D/O%20filme%20%C3%A9%20este.mkv"
SUBS="[{\"path\":\"$D/leg pt.srt\",\"lang\":\"por\",\"name\":\"Filme\"},{\"path\":\"$D/leg en.srt\",\"lang\":\"eng\",\"name\":\"Movie\"},{\"path\":\"$D/leg de.srt\",\"lang\":\"ger\",\"name\":\"Film\"}]"
for T in iptables ip6tables; do adb shell "$T -N GFUID; $T -I OUTPUT 1 -m owner --uid-owner $U ! -o lo -j GFUID; $T -A GFUID -j RETURN"; done
pkts() { local n=0; for T in iptables ip6tables; do n=$((n + $(adb shell "$T -nvxL GFUID" | awk '/RETURN/{s+=$1} END{print s+0}'))); done; echo $n; }
zero() { for T in iptables ip6tables; do adb shell "$T -Z GFUID"; done; }
log() { adb logcat -d -v time; }
prefs() { adb shell "cat /data/data/$PKG/shared_prefs/$(grep -oP 'LAST_PREFS = "\K[^"]+' android/app/src/main/java/io/github/gabrielxyz404/gabiflix/PlayerActivity.java).xml" | tr -d '\r'; }
ok() { if [ "$2" = 1 ]; then echo "OK    $1" | tee -a $OUT/r.txt; else echo "FALHA $1" | tee -a $OUT/r.txt; FAILS=$((FAILS+1)); fi; }
has() { log | grep -qE "$1" && echo 1 || echo 0; }
not() { log | grep -qE "$1" && echo 0 || echo 1; }
# $1 = nome, resto = extras
abre() { local n=$1; shift; adb shell am force-stop $PKG; sleep 2; adb logcat -c; zero; adb shell "am start -n $PKG/.PlayerActivity --es type movie --es id tt0000001 --es title 'Filme transferido' $*" > $OUT/am-$n.txt; }
fecha() { log > $OUT/log-$1.txt; adb exec-out screencap -p > $OUT/$1.png; }
BAS="--es url '$URL' --ei gfOffline 1 --es gfSubsLocais '$SUBS' --es gfBases '[{\"n\":\"x\",\"b\":\"http://10.0.2.2:8000/addon\"}]' --es gfSubBases '[{\"n\":\"y\",\"b\":\"http://10.0.2.2:8000/legendas\"}]'"

echo "== 1 português, do início, até o acerto pelo áudio acabar"
abre pt "$BAS --es gfAudioStartSec 5"
for i in $(seq 1 60); do sleep 5; [ "$(has 'AUDIOSYNC resultado')" = 1 ] && break; done; sleep 5; fecha pt
ok "tocou (tempo a andar)" $(has 'tempo a andar')
ok "leu as 3 legendas transferidas" $(has 'transferidas: PT=1 DE=1 EN=1 de 3')
ok "a portuguesa é válida e entrou" $(has 'PT válidas: 1 de 1')
ok "o acerto pelo áudio ouviu o ficheiro e acabou" $(has 'AUDIOSYNC resultado.*janelas=[1-9]')
ok "sem aviso de fonte lenta nem de ligação" $(not 'FONTE_LENTA|recuperação: refazendo')
ok "relatórios não enviados" $(not 'versão de teste, não enviado|POST ')
adb shell input keyevent 4; sleep 1; adb shell input keyevent 4; sleep 4; prefs | tee $OUT/prefs-pt.txt
P=$(prefs)
ok "progresso guardado com o mesmo link" $(echo "$P" | grep -qF "$URL" && echo "$P" | grep -q 'tt0000001' && [ "$(echo "$P" | grep -oP 'name="time" value="\K[0-9]+')" -gt 20000 ] && echo 1 || echo 0)
N=$(pkts); ok "zero pacotes para a rede (contou $N)" $([ "$N" = 0 ] && echo 1 || echo 0)

echo "== 2 perfil alemão, a retomar aos 120 s"
abre de "$BAS --es gfSubLang de --el start 120000"
sleep 40; fecha de
ok "legenda alemã em uso" $(has 'DE válidas: 1 de 1')
ok "retomou no ponto" $([ "$(prefs | grep -oP 'name="time" value="\K[0-9]+')" -gt 118000 ] && echo 1 || echo 0)
N=$(pkts); ok "zero pacotes para a rede (contou $N)" $([ "$N" = 0 ] && echo 1 || echo 0)

echo "== 3 até ao fim: fica como visto"
LEN=$(($(ffprobe -v error -show_entries format=duration -of csv=p=0 $M/film.mkv | cut -d. -f1) * 1000))
abre fim "$BAS --el start $((LEN-100000))"
sleep 135; log > $OUT/log-fim.txt; prefs | tee $OUT/prefs-fim.txt
ok "acabou e ficou como visto" $(prefs | grep -q 'name="ended" value="true"' && echo 1 || echo 0)

echo "== 4 série: sem procurar o episódio seguinte"
adb shell am force-stop $PKG; sleep 2; adb logcat -c; zero
adb shell "am start -n $PKG/.PlayerActivity --es type series --es id tt0000002:1:1 --es title Serie $BAS --es gfFlowMinLenMs 1000 --el start $((LEN-100000))" >/dev/null
sleep 135; log > $OUT/log-serie.txt; N=$(pkts); ok "zero pacotes na série (contou $N)" $([ "$N" = 0 ] && echo 1 || echo 0)

echo "== 5 o ficheiro já não existe"
abre falta "--es url 'file://$D/nao-existe.mkv' --ei gfOffline 1"
sleep 45; fecha falta
ok "diz que o ficheiro falta" $(has 'o ficheiro transferido já não existe')

echo "== 5b a marca offline: sai com o leitor, mas não apaga a de outro que já abriu (sempre no mesmo processo)"
abre marca1 "$BAS"; sleep 12; PID=$(adb shell pidof $PKG | tr -d '\r'); adb logcat -c
adb shell "am start -f 0x10008000 -n $PKG/.PlayerActivity --es type movie --es id tt0000003 --es title B $BAS" >/dev/null; sleep 20; log > $OUT/log-marca2.txt
ok "transferido -> transferido: o antigo fechou" $(has 'PlayerActivity.onDestroy')
ok "transferido -> transferido: o novo continua calado" $(has 'ANALISE: filme transferido')
ok "transferido -> transferido: nada tenta sair" $(not 'versão de teste, não enviado')
adb shell input keyevent 4; sleep 1; adb shell input keyevent 4; sleep 4; adb logcat -c
adb shell "am start -n $PKG/.PlayerActivity --es type movie --es id tt0000004 --es title C --es url 'http://10.0.2.2:8000/film.mkv'" >/dev/null; sleep 40; log > $OUT/log-marca3.txt
ok "depois de fechar, um filme online volta a relatar" $([ "$(has 'ANALISE: versão de teste, não enviado')" = 1 ] && [ "$(not 'filme transferido, não enviado')" = 1 ] && echo 1 || echo 0)
ok "foi tudo no mesmo processo" $([ -n "$PID" ] && [ "$(adb shell pidof $PKG | tr -d '\r')" = "$PID" ] && echo 1 || echo 0)

echo "== 5c só uma legenda inglesa: traduz-se sozinha (motor de mentira, o emulador não tem o verdadeiro)"
EN1="[{\"path\":\"$D/leg en.srt\",\"lang\":\"eng\",\"name\":\"Movie\"}]"
abre inglesa "--es url '$URL' --ei gfOffline 1 --es gfSubsLocais '$EN1' --es gfTrFake 1"
for i in $(seq 1 18); do sleep 5; [ "$(has 'no aparelho: (fim|faixa .* pronta)')" = 1 ] && break; done; sleep 5; fecha inglesa
ok "uma só inglesa chega" $(has 'há uma inglesa, sem confirmação.*o filme é transferido')
ok "a tradução acabou bem" $(has 'no aparelho: faixa .* pronta')
N=$(pkts); ok "zero pacotes para a rede (contou $N)" $([ "$N" = 0 ] && echo 1 || echo 0)

echo "== 5d duas legendas ao lado do vídeo: o libVLC não as carrega sozinho e a retoma não cai"
adb shell "cp '$D/leg pt.srt' '$D/O filme é este.srt'; cp '$D/leg en.srt' '$D/O filme é este.en.srt'; chown -R $U:$U $D; restorecon -R $D"
abre vizinhas "--es url '$URL' --ei gfOffline 1 --es gfSubsLocais '[]' --el start 120000"
sleep 40; fecha vizinhas
ok "retomou sem cair" $([ "$(prefs | grep -oP 'name="time" value="\K[0-9]+')" -gt 118000 ] && [ "$(not 'Fatal signal|FATAL EXCEPTION')" = 1 ] && echo 1 || echo 0)
log | grep -iE 'legenda|spu|sub' | cut -c1-200 | tail -30 > $OUT/vizinhas-faixas.txt
ok "o libVLC não juntou as legendas vizinhas" $(not 'inglês no menu: a do vídeo')

echo "== 6 controlo: um filme online tem de contar pacotes"
abre online "--es url 'http://10.0.2.2:8000/film.mkv'"
sleep 20; fecha online; N=$(pkts); ok "o contador funciona (contou $N)" $([ "$N" -gt 0 ] && echo 1 || echo 0)
ok "sem quedas da app" $(cat $OUT/log-*.txt | grep -qE 'FATAL EXCEPTION|Fatal signal' && echo 0 || echo 1)
echo "FALHAS=$FAILS" | tee -a $OUT/r.txt
[ $FAILS = 0 ]
