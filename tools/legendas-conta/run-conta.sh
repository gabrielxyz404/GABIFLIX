#!/bin/bash
# $1 = apk. Teste de emulador dos addons de legendas da CONTA (gfSubBases) com servidores falsos; a "chave" e falsa.
#  conta  : o addon principal nao da PT; o da conta da 1: tem de aparecer na lista (nome) e no ANALISE (legenda=externa addon=<nome>)
#  lento  : um addon da conta demora 8 s (>3 s): nao atrasa as legendas do principal nem o leitor; a nota diz "tempo esgotado"
#  erro   : um addon da conta com HTTP 500 e outro inalcancavel: o leitor continua e as legendas do principal chegam
#  ia     : addon de traducao por IA (simulado; a 1.a resposta e um redirect, depois 202, depois uma legenda-aviso e so ao fim de ~22 s a .srt): o leitor arranca sem esperar,
#           a legenda entra em segundo plano quando chega e o nome do addon (Auto-Subs) aparece, nunca o endereco
#  segredo: a chave nunca aparece em nenhum registo (logcat completo) nem no corpo do ANALISE
PKG=io.github.gabrielxyz404.gabiflix
APK=$1
OUT=shots; mkdir -p $OUT
BASE=http://10.0.2.2:8000
CHAVE=SEGREDOCHAVE0123456789
adb install -r "$APK" || exit 1
adb root >/dev/null 2>&1; sleep 3
adb shell settings put global hide_error_dialogs 1
adb logcat -G 16M >/dev/null 2>&1   # o registo cheio de gfTrace enche o buffer de 256 KB em poucos minutos e perdia as linhas do arranque
glog() { adb logcat -v epoch -d 2>/dev/null; }
snap() { adb exec-out screencap -p > "$OUT/$1.png"; }
FAILS=0
ok() { echo "OK   $1" | tee -a $OUT/resultado.txt; }
bad() { echo "FALHA $1" | tee -a $OUT/resultado.txt; FAILS=$((FAILS+1)); }
filtra() { glog | grep -E "GabiFlixPlayer|AUDIOSYNC|GFCrash|AndroidRuntime|FATAL" > $OUT/log-$1.txt; glog > $OUT/logcat-completo-$1.txt; }
espera() { for i in $(seq 1 $2); do sleep 5; glog | grep -qE "$1" && return 0; done; return 1; }
t_de() { grep -m1 -E "$2" $OUT/log-$1.txt | awk '{print $1}'; }   # instante (epoch) da primeira linha que casa
start() {   # $1 = nome, $2 = porta do principal, $3 = gfSubBases
  local nome=$1 porta=$2 subb=$3
  adb shell am force-stop $PKG; sleep 1; adb shell pm clear $PKG >/dev/null; adb logcat -c
  local subsx="--es gfTestSubs $BASE/rk1.srt"
  # sem gfTestSubs o gancho abre o filme de demonstracao e ignora o resto: "nenhuma" nao e http, por isso nao entra como legenda do site
  if [ -n "$SEMSUBS" ]; then subsx="--es gfTestSubs nenhuma"; fi
  adb shell "am start -n $PKG/.tv.TvHomeActivity --es gfTestUrl $BASE/t.mkv $subsx --es gfTestType movie --es gfTestId tt9999999 --es gfTestTitle 'Filme Teste' \
    --es gfBases '[{\"n\":\"fake\",\"b\":\"http://10.0.2.2:$porta\"}]' --es gfMetaBase http://10.0.2.2:$porta --es gfSubsBase http://10.0.2.2:$porta --es gfSrcAddon fake --es gfSrcName 'Fake 1080p' \
    --es gfSrcFile Filme.Teste.1985.1080p.BluRay.x264-AAA.mkv --es gfSrcTitle Filme.Teste.1985.1080p.BluRay.x264-AAA.mkv --es gfNoReport true --es gfTrace 1 --es gfRx 1 --es gfAudioStartSec 8 \
    --es gfSubBases '$subb'" > $OUT/am-$nome.txt 2>&1
}
fatal() { grep -E "AndroidRuntime|FATAL" $OUT/log-$1.txt | grep -v "VM exiting" | grep . >/dev/null; }

# 1) conta: principal sem PT + addon da conta com 1 PT
: > /tmp/addon-8022.req
start conta 8021 "[{\"n\":\"Conta Fake\",\"b\":\"http://10.0.2.2:8022/$CHAVE\"}]"
espera "corpo de ANALISE" 40; sleep 3; snap conta-1; filtra conta
grep -E "addons de legendas:" $OUT/log-conta.txt | cut -c1-400 | head -2 | tee -a $OUT/resultado.txt
grep -E "addons de legendas:.*Conta Fake=1 PT" $OUT/log-conta.txt >/dev/null && ok "conta: o addon da conta deu 1 PT (nome na nota)" || bad "conta: sem a PT do addon da conta"
grep -E "candidatas para baixar: 1" $OUT/log-conta.txt >/dev/null && ok "conta: a legenda do addon da conta entrou na lista" || bad "conta: a lista nao tem a legenda da conta"
grep -E "legenda=externa addon=Conta Fake" $OUT/log-conta.txt >/dev/null && ok "conta: o ANALISE traz o nome do addon (Conta Fake)" || bad "conta: ANALISE sem o nome do addon"
grep -q "/subtitles/movie/tt9999999" /tmp/addon-8022.req && ok "conta: o addon da conta recebeu o pedido de legendas" || bad "conta: o addon da conta nao foi consultado"
fatal conta && bad "conta: erro fatal" || ok "conta: sem erro fatal"

# 2) lento: addon da conta com 8 s
start lento 8014 "[{\"n\":\"Conta Lenta\",\"b\":\"http://10.0.2.2:8023/$CHAVE\"}]"
espera "corpo de ANALISE" 40; sleep 3; snap lento-1; filtra lento
grep -E "addons de legendas:" $OUT/log-lento.txt | cut -c1-400 | head -2 | tee -a $OUT/resultado.txt
grep -E "Conta Lenta=0 PT/0 \(tempo esgotado\)" $OUT/log-lento.txt >/dev/null && ok "lento: o addon lento foi cortado (tempo esgotado)" || bad "lento: sem 'tempo esgotado'"
T0=$(t_de lento "hash=|hash não calculado"); T1=$(t_de lento "addons de legendas:")
if [ -n "$T0" ] && [ -n "$T1" ]; then D=$(python3 -c "print(round($T1-$T0,1))"); echo "lento: da pesquisa a nota = $D s" | tee -a $OUT/resultado.txt; python3 -c "import sys; sys.exit(0 if $D < 6.5 else 1)" && ok "lento: as legendas do principal chegaram em $D s (< 6,5 s), nao esperaram os 8 s" || bad "lento: a pesquisa demorou $D s"; else bad "lento: sem instantes no registo"; fi
grep -E "addons de legendas:.*-> 2 PT" $OUT/log-lento.txt >/dev/null && ok "lento: as 2 PT do principal ficaram na lista" || bad "lento: lista sem as 2 PT do principal"
grep -E "corpo de ANALISE" $OUT/log-lento.txt >/dev/null && ok "lento: o motor correu ate ao ANALISE (leitor nao encravou)" || bad "lento: sem ANALISE"
fatal lento && bad "lento: erro fatal" || ok "lento: sem erro fatal"

# 3) erro: 500 + inalcancavel (porta 8029 sem servidor)
start erro 8014 "[{\"n\":\"Conta Erro\",\"b\":\"http://10.0.2.2:8024/$CHAVE\"},{\"n\":\"Conta Morta\",\"b\":\"http://10.0.2.2:8029/$CHAVE\"}]"
espera "corpo de ANALISE" 40; sleep 3; snap erro-1; filtra erro
grep -E "addons de legendas:" $OUT/log-erro.txt | cut -c1-400 | head -2 | tee -a $OUT/resultado.txt
grep -E "Conta Erro=0 PT" $OUT/log-erro.txt >/dev/null && grep -E "Conta Morta=0 PT" $OUT/log-erro.txt >/dev/null && ok "erro: os dois addons com falha ficaram a 0 PT" || bad "erro: nota sem os dois addons"
grep -E "addons de legendas:.*-> 2 PT" $OUT/log-erro.txt >/dev/null && ok "erro: as PT do principal chegaram" || bad "erro: lista sem as PT do principal"
grep -E "corpo de ANALISE" $OUT/log-erro.txt >/dev/null && ok "erro: o motor correu ate ao ANALISE" || bad "erro: sem ANALISE"
fatal erro && bad "erro: erro fatal" || ok "erro: sem erro fatal"

# 4) ia: addon de traducao por IA (Auto-Subs simulado): 22 s ate existir a legenda; o leitor nao espera
: > /tmp/addon-8025.req
SEMSUBS=1 start ia 8021 "[{\"n\":\"Auto-Subs\",\"b\":\"http://10.0.2.2:8025/$CHAVE\"}]"
espera "legenda de IA \(Auto-Subs\): (chegou|não chegou)" 40; sleep 4; snap ia-1; filtra ia
grep -E "addons de legendas:|legenda de IA|candidatas para baixar|legendas PT válidas|hash=|hash não|Vídeo|AVISO na tela" $OUT/log-ia.txt | cut -c1-300 | head -20 | tee -a $OUT/resultado.txt
echo "ia: linhas no registo = $(wc -l < $OUT/log-ia.txt); am: $(head -c 300 $OUT/am-ia.txt)" | tee -a $OUT/resultado.txt
grep -E "addons de legendas:.*Auto-Subs=.*IA \(último recurso, usada\)" $OUT/log-ia.txt >/dev/null && ok "ia: o addon de IA é o último recurso e foi usado (sem PT humana)" || bad "ia: a nota não mostra a IA como último recurso usado"
grep -E "legenda de IA \(Auto-Subs\): a pedir em segundo plano" $OUT/log-ia.txt >/dev/null && ok "ia: o nome do addon (Auto-Subs) aparece, não 'Addon'" || bad "ia: sem o pedido em segundo plano com o nome do addon"
grep -E "legendas PT válidas: 0" $OUT/log-ia.txt >/dev/null && ok "ia: o arranque terminou sem a legenda de IA (não esperou)" || bad "ia: o arranque não terminou sem a IA"
T0=$(t_de ia "legendas PT válidas: 0"); T1=$(t_de ia "legenda de IA \(Auto-Subs\): chegou")
if [ -n "$T0" ] && [ -n "$T1" ]; then D=$(python3 -c "print(round($T1-$T0,1))"); echo "ia: arranque -> legenda de IA = $D s" | tee -a $OUT/resultado.txt; python3 -c "import sys; sys.exit(0 if $D >= 10 else 1)" && ok "ia: a legenda de IA chegou $D s depois de o leitor já estar a funcionar (>= 10 s)" || bad "ia: a legenda chegou cedo demais ($D s): a espera não foi simulada?"; else bad "ia: a legenda de IA não chegou (sem instantes no registo)"; fi
grep -E "legenda de IA \(Auto-Subs\): chegou em [0-9]+ s \(([3-9]|[1-9][0-9]) tentativas\)" $OUT/log-ia.txt >/dev/null && ok "ia: repetiu as respostas provisórias (202 e aviso) até à .srt" || bad "ia: não repetiu as respostas provisórias"
grep -E "AVISO na tela: Legenda em português \(Auto-Subs, tradução por IA\) pronta" $OUT/log-ia.txt >/dev/null && ok "ia: a legenda entrou no leitor e foi ativada com o nome do addon" || bad "ia: a legenda não entrou no leitor"
grep -c "/ia/" /tmp/addon-8025.req | awk '{ if ($1 >= 4) exit 0; else exit 1 }' && ok "ia: o servidor falso viu o redirect e as repetições" || bad "ia: poucos pedidos ao servidor falso"
grep -E "IA dt=(2[2-9]|[3-9][0-9])" /tmp/addon-8025.req >/dev/null && ok "ia: a .srt só foi servida depois de ~22 s" || bad "ia: a .srt verdadeira não foi pedida"
fatal ia && bad "ia: erro fatal" || ok "ia: sem erro fatal"

# 5) segredo: a chave nunca aparece (logcat completo de cada cenario, corpo do ANALISE, capturas de ecra nao contam)
for c in conta lento erro ia; do
  if grep -q "$CHAVE" $OUT/logcat-completo-$c.txt; then bad "segredo: a chave apareceu no logcat ($c)"; grep -n "$CHAVE" $OUT/logcat-completo-$c.txt | sed "s/$CHAVE/<CHAVE>/g" | cut -c1-200 | head -3; else ok "segredo: a chave nao aparece no logcat ($c)"; fi
done
for c in conta lento erro ia; do rm -f $OUT/logcat-completo-$c.txt; done   # nao se guarda o registo completo
echo "FALHAS=$FAILS" | tee -a $OUT/resultado.txt
exit $((FAILS>0))
