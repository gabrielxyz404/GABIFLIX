#!/bin/bash
# $1 = perfil (tel|tv). Roda o player com legendas conhecidas e confere: legenda escolhida, atraso (aplica e restaura),
# diálogo de sincronização (toque no celular, controle remoto na TV), os 3 modos de Tela (16:9 e 2,39:1), rotação, PLAY/PAUSE.
set -x
PKG=io.github.gabrielxyz404.gabiflix
P=${1:-tel}
OUT=shots; mkdir -p $OUT
LOG=$OUT/steps.txt
adb install -r android/app/build/outputs/apk/release/app-release.apk
if [ "$P" = tel ]; then adb shell wm size 1080x2400; adb shell wm density 420; fi
adb shell wm size > $OUT/wm.txt
N=0
snap() { N=$((N+1)); adb exec-out screencap -p > "$OUT/$(printf %02d $N)-$P-$1.png"; echo "snap $N $1" >> $LOG; }
note() { echo "[$(date +%T)] $*" | tee -a $LOG; }
dump() { adb shell uiautomator dump /sdcard/u.xml >/dev/null 2>&1; adb shell cat /sdcard/u.xml 2>/dev/null; }
key() { for k in "$@"; do adb shell input keyevent $k; sleep 0.7; done; }
glog() { adb logcat -d -s GabiFlixPlayer:I | sed 's/^.*GabiFlixPlayer: //' ; }
mark() { adb shell log -t GabiFlixPlayer "=== $* ==="; }
W=2400; [ "$P" = tv ] && W=1920   # tela do player (celular em paisagem)
H=1080

launch() { # $1 = video, $2.. = legendas (nomes)
  v=$1; shift
  subs=""; for s in "$@"; do subs="$subs,http://10.0.2.2:8000/$s"; done; subs=${subs#,}
  adb shell am force-stop $PKG; sleep 1
  if [ "$P" = tel ]; then
    if [ -n "$subs" ]; then adb shell am start -n $PKG/.PlayerActivity --es url "http://10.0.2.2:8000/$v" --esa subs "$subs"
    else adb shell am start -n $PKG/.PlayerActivity --es url "http://10.0.2.2:8000/$v"; fi
  else
    if [ -n "$subs" ]; then adb shell am start -n $PKG/.tv.TvHomeActivity --es gfTestUrl "http://10.0.2.2:8000/$v" --es gfTestSubs "$subs"
    else adb shell am start -n $PKG/.tv.TvHomeActivity --es gfTestUrl "http://10.0.2.2:8000/$v"; fi
  fi
}
show_controls() {
  if [ "$P" = tel ]; then
    xy=$(dump | python3 tools/android-subs-test/ui.py xy "Voltar")
    [ -z "$xy" ] && adb shell input tap $((W/2)) $((H/3))
  else key DPAD_DOWN; fi
  sleep 1
}
pause() { adb shell input keyevent KEYCODE_MEDIA_PAUSE; sleep 1.5; }
play() { adb shell input keyevent KEYCODE_MEDIA_PLAY; sleep 1; }
click() { # texto
  if [ "$P" = tel ]; then
    for t in 1 2 3 4; do
      xy=$(dump | python3 tools/android-subs-test/ui.py xy "$1"); [ -n "$xy" ] && break
      case "$1" in Português*) adb shell input swipe $((W/2)) $((H*2/3)) $((W/2)) $((H/4)) 300;; *) show_controls;; esac
    done
    [ -n "$xy" ] && adb shell input tap $xy || note "NÃO ACHEI: $1"
  else
    for t in $(seq 1 12); do
      d=$(dump | python3 tools/android-subs-test/ui.py nav "$1")
      if [ "$d" = HERE ]; then [ -z "${FOCO_FEITO:-}" ] && { FOCO_FEITO=1; snap "00-foco-$1"; }; adb shell input keyevent DPAD_CENTER; note "TV: OK em '$1' após $t passos"; sleep 1; return; fi
      if [ "$d" = NONE ]; then show_controls; continue; fi
      adb shell input keyevent $d; sleep 0.6
    done
    note "TV: NÃO CHEGUEI em '$1'"
  fi
  sleep 1
}
texts() { dump | python3 tools/android-subs-test/ui.py texts > "$OUT/$(printf %02d $N)-$P-$1.txt"; }
wait_ready() { sleep ${1:-35}; }

# ramos android-subs-run-so-<secção>-*: só essa secção (ex.: 8a-2), para provar uma mudança em minutos; antes de publicar corre-se tudo
if [ -n "${SO_SECAO:-}" ]; then
  adb logcat -c; [ "$P" = tel ] && { adb root; sleep 3; }
  S=$SO_SECAO; unset SO_SECAO
  sed -n "/^# =* $S\\. /,/^note \".* falhas=/p" "$0" > /tmp/secao.sh; [ -s /tmp/secao.sh ] || { note "FALHA: não há a secção $S"; exit 1; }
  source /tmp/secao.sh; glog > $OUT/player-full.txt; ! grep -q FALHA $LOG; exit $?
fi

# ================= 1. escolha da legenda (consenso: a1+a2 iguais, b deslocada) =================
adb logcat -c
if [ "$P" = tel ]; then adb root; sleep 3; fi
launch teste.mkv a1.srt a2.srt b.srt
wait_ready 40
pause
snap 1-inicio
note "log após anexar:"; glog | grep -E "ranking|escolhida|candidatas|válidas|consenso|atraso da legenda ativa|embutida" | tee -a $LOG
show_controls; click "Legendas"; sleep 1; snap 2-menu-legendas; texts menu
k=0
for i in 3 1 2 3 1; do
  k=$((k+1))
  click "Português $i"; mark "escolheu item $i"; sleep 1; snap 3-escolhe-$i-1s; play; sleep 7; snap 3-escolhe-$i-8s; sleep 8; snap 3-escolhe-$i-16s; pause
  if [ $k -lt 5 ]; then show_controls; click "Legendas"; sleep 1; fi
done
glog | grep -E "atraso da legenda" | tee -a $LOG

# ================= 2. atraso: aplica, guarda =================
show_controls; click "Legendas"; sleep 1; click "Sincronizar legenda"; sleep 1; snap 4-sync-dialogo; texts sync
mark "atraso +5 +1 +1"
click "+5 s"; click "+1 s"; click "+1 s"; sleep 1; snap 5-sync-mais7; texts sync7
click "Fechar"; sleep 1
play; sleep 4; pause; snap 6-atraso-aplicado
glog | grep -E "atraso da legenda" | tail -5 | tee -a $LOG

# ================= 3. sincronizar pela fala =================
show_controls; click "Legendas"; sleep 1; click "Sincronizar legenda"; sleep 1; click "Sincronizar pela fala"; sleep 2; snap 7-fala-lista; texts fala
adb shell input keyevent DPAD_DOWN; adb shell input keyevent DPAD_DOWN; sleep 1
[ "$P" = tel ] && { xy=$(dump | python3 tools/android-subs-test/ui.py xy "Cancelar"); [ -n "$xy" ] && adb shell input tap $xy; } || key BACK
sleep 1
click "Fechar" ; sleep 1

# ================= 4. restaura o atraso depois de sair e voltar =================
mark "SAIU"
adb shell am force-stop $PKG; sleep 2
launch teste.mkv a1.srt a2.srt b.srt
mark "VOLTOU"
sleep 14; snap 8-restaura-aviso
wait_ready 25
pause; snap 9-restaura-pausado
glog | sed -n '/=== VOLTOU ===/,$p' | grep -E "atraso da legenda|escolhida" | tee -a $LOG

# ================= 5. embutida + baixadas (mapeamento das faixas com legenda embutida) =================
launch emb.mkv a1.srt a2.srt b.srt
mark "EMB+BAIXADAS"
wait_ready 40; pause; snap 10-emb-inicio
show_controls; click "Legendas"; sleep 1; snap 11-emb-menu; texts embmenu
click "Português 2"; sleep 1; play; sleep 11; pause; snap 12-emb-escolhe-2
glog | sed -n '/=== EMB+BAIXADAS ===/,$p' | grep -E "embutida|escolhida|atraso" | tee -a $LOG

# ================= 6. PLAY não pausa quando já está tocando =================
launch teste.mkv a1.srt a2.srt b.srt
mark "PLAYPLAY"
wait_ready 30
adb shell input keyevent KEYCODE_MEDIA_PLAY; sleep 1
snap 13-play-play-a
sleep 4
snap 13-play-play-b
adb shell input keyevent KEYCODE_MEDIA_PAUSE; sleep 1; adb shell input keyevent KEYCODE_MEDIA_PAUSE; sleep 1
snap 13-pause-pause-c
sleep 3
snap 13-pause-pause-d

# ================= 6b. tradução no aparelho: MKV com inglesa embutida, 0 PT, 0 referências do addon (celular; a TV nunca traduz) =================
TRFAIL=0
if [ "$P" = tel ]; then
  adb root >/dev/null 2>&1; sleep 4   # o adbd pode ter reiniciado: sem root o PlayerActivity (não exportada) não arranca por am start
  adb shell am force-stop $PKG; sleep 1
  adb logcat -c
  mark "TRADUCAO"
  adb shell am start -n $PKG/.PlayerActivity --es url "http://10.0.2.2:8000/embten.mkv" --es gfTrFake 1
  for t in $(seq 1 24); do sleep 5; glog | grep -q 'tradução no aparelho: faixa' && break; done
  sleep 3; snap 13b-traducao
  glog | grep -E "tradução no aparelho|legendas PT válidas|legenda PT embutida" | tee -a $LOG | tee $OUT/traducao-log.txt
  grep -q 'tradução no aparelho: arrancou' $OUT/traducao-log.txt || { note "FALHA TRADUCAO: não registou o arranque"; TRFAIL=1; }
  grep -q 'inglesa embutida lida' $OUT/traducao-log.txt || { note "FALHA TRADUCAO: não leu a inglesa embutida"; TRFAIL=1; }
  grep -q 'faixa "PT (tradução no aparelho)" pronta (fonte embutida' $OUT/traducao-log.txt || { note "FALHA TRADUCAO: a faixa PT (tradução no aparelho) não apareceu"; TRFAIL=1; }
  pause; show_controls; click "Legendas"; sleep 1; snap 13c-traducao-menu; texts trmenu
  grep -q "tradução no aparelho" "$OUT/$(printf %02d $N)-$P-trmenu.txt" || { note "FALHA TRADUCAO: a faixa não está no menu de legendas"; TRFAIL=1; }
  # o painel Detalhes mostra as decisões
  click "Sincronizar legenda"; sleep 1; xy=$(dump | python3 tools/android-subs-test/ui.py xy "Detalhes"); [ -n "$xy" ] && { adb shell input tap $xy; sleep 1; snap 13d-traducao-detalhes; texts trdet; grep -q "Tradução no aparelho" "$OUT/$(printf %02d $N)-$P-trdet.txt" || { note "FALHA TRADUCAO: Detalhes sem as linhas da tradução"; TRFAIL=1; }; }
  note "TRADUCAO falhas=$TRFAIL"
fi

# ================= 6c. inglês de recurso, inglesa inteira do addon e fonte morta ao abrir (só celular) =================
if [ "$P" = tel ]; then
  ENFAIL=0
  # (i) sem PT e com a tradução desligada: o inglês está no menu, NÃO se liga sozinho, e liga-se quando a pessoa o escolhe
  adb shell am force-stop $PKG; sleep 1; adb logcat -c; mark "INGLES-VIDEO"
  adb shell am start -n $PKG/.PlayerActivity --es url "http://10.0.2.2:8000/embten.mkv" --es gfTraducao 0 --es gfTrace 1
  for t in $(seq 1 16); do sleep 5; glog | grep -q 'inglês no menu: a do vídeo' && break; done
  sleep 6; snap 13e-ingles-nao-liga-sozinho
  pause; show_controls; click "Legendas"; sleep 1; snap 13f-ingles-menu; texts enmenu
  grep -q "Inglês (do vídeo)" "$OUT/$(printf %02d $N)-$P-enmenu.txt" || { note "FALHA INGLES: não está no menu"; ENFAIL=1; }
  spu() { glog | grep -oE "pos [0-9]+ spu=-?[0-9]+" | tail -1; }
  note "INGLES antes de escolher: $(spu)"
  spu | grep -q "spu=-1$" || { note "FALHA INGLES: havia uma legenda ligada sem ninguém escolher"; ENFAIL=1; }
  click "Inglês (do vídeo)"; sleep 1; snap 13f2-ingles-escolhido; click "Fechar"; play; sleep 14; snap 13f3-ingles-a-tocar   # o libVLC já tinha lido uns segundos à frente: a 1.ª fala aparece até ~8 s depois de escolher
  note "INGLES depois de escolher: $(spu)"
  spu | grep -q "spu=-1$" && { note "FALHA INGLES: escolher não ligou a legenda"; ENFAIL=1; }
  glog | grep -E "inglês|inglesa|tradução no aparelho" | tee -a $LOG | tee $OUT/ingles-log.txt

  # (ii) um addon entrega a inglesa inteira: confirma-se pelo índice do vídeo e não se lê fala a fala
  python3 tools/android-subs-test/addon-falso.py 8001 http://10.0.2.2:8000/en.srt >/dev/null 2>&1 &
  ADDON=$!; sleep 2
  adb shell pm clear $PKG >/dev/null; adb logcat -c; mark "INGLES-ADDON"
  adb shell am start -n $PKG/.PlayerActivity --es url "http://10.0.2.2:8000/embten.mkv" --es gfTrFake 1 --es type movie --es id tt0000002 --es gfSubsBase http://10.0.2.2:8001
  for t in $(seq 1 24); do sleep 5; glog | grep -q 'tradução no aparelho: faixa' && break; done
  sleep 3; snap 13g-addon
  glog | grep -E "inglês|inglesa|tradução no aparelho" | tee -a $LOG | tee $OUT/ingles-addon-log.txt
  grep -q 'inglesa do addon confirmada pelo índice do vídeo' $OUT/ingles-addon-log.txt || { note "FALHA INGLES: não usou a inglesa inteira do addon"; ENFAIL=1; }
  grep -q 'faixa "PT (tradução no aparelho)" pronta' $OUT/ingles-addon-log.txt || { note "FALHA INGLES: a traduzida não entrou"; ENFAIL=1; }
  pause; show_controls; click "Legendas"; sleep 1; snap 13h-addon-menu; texts enaddon

  # (ii-a) tradução por partes: as primeiras falas entram antes de o resto estar feito; e na segunda vez já está guardada
  adb shell pm clear $PKG >/dev/null; adb logcat -c; mark "TRADUCAO-PARTES"
  adb shell am start -n $PKG/.PlayerActivity --es url "http://10.0.2.2:8000/embten.mkv" --es gfTrFake 1 --es gfTrLento 9000 --es type movie --es id tt0000002 --es gfSubsBase http://10.0.2.2:8001
  for t in $(seq 1 40); do sleep 2; glog | grep -q 'tradução no aparelho: faixa' && break; done
  glog | grep -q 'tradução no aparelho: completa' && note "FALHA PARTES (cenário): acabou depressa demais para provar"
  sleep 1; snap 13m-primeiras-falas
  for t in $(seq 1 30); do glog | grep -q 'tradução no aparelho: completa' && break; sleep 3; done
  sleep 4; snap 13n-completa
  glog | grep -E "tradução no aparelho|legenda do app|FATAL" | tee -a $LOG | tee $OUT/partes-log.txt
  grep -q 'pronta (fonte .*primeiras' $OUT/partes-log.txt || { note "FALHA PARTES: as primeiras falas não entraram antes do fim"; ENFAIL=1; }
  grep -q 'tradução no aparelho: completa' $OUT/partes-log.txt || { note "FALHA PARTES: o resto não se juntou"; ENFAIL=1; }
  adb shell am force-stop $PKG; sleep 2
  adb shell run-as $PKG sh -c 'rm -rf cache/*' 2>/dev/null || adb shell rm -rf /data/data/$PKG/cache/*   # limpar a cache do sistema não pode apagar as traduções
  adb logcat -c; mark "TRADUCAO-GUARDADA"
  adb shell am start -n $PKG/.PlayerActivity --es url "http://10.0.2.2:8000/embten.mkv" --es gfTrFake 1 --es type movie --es id tt0000002 --es gfSubsBase http://10.0.2.2:8001
  for t in $(seq 1 30); do sleep 2; glog | grep -q 'tradução no aparelho: faixa' && break; done
  glog | grep -E "tradução no aparelho" | tee -a $LOG | tee $OUT/guardada-log.txt
  grep -q 'já estava traduzid\|já estava traduzido' $OUT/guardada-log.txt || { note "FALHA GUARDADA: voltou a traduzir"; ENFAIL=1; }
  kill $ADDON 2>/dev/null

  # (ii-b) há PT e há inglês no vídeo: o botão traduz na mesma, sem apagar as PT, e liga a traduzida
  adb shell pm clear $PKG >/dev/null; adb logcat -c; mark "BOTAO-TRADUZIR"
  adb shell am start -n $PKG/.PlayerActivity --es url "http://10.0.2.2:8000/embten.mkv" --esa subs "http://10.0.2.2:8000/a1.srt,http://10.0.2.2:8000/b.srt" --es gfTrFake 1 --es gfTrace 1
  for t in $(seq 1 16); do sleep 5; glog | grep -q 'inglês no menu: a do vídeo' && break; done
  sleep 5; glog | sed -n '/=== BOTAO-TRADUZIR/,$p' | grep -q 'faixa "PT (tradução no aparelho)" pronta' && { note "FALHA BOTAO: traduziu sem ninguém pedir, havendo PT"; ENFAIL=1; }
  pause; show_controls; click "Legendas"; sleep 1; snap 13j-botao; texts botao
  grep -q "Português" "$OUT/$(printf %02d $N)-$P-botao.txt" || note "FALHA BOTAO (cenário): não havia PT"
  click "Traduzir do inglês"; snap 13k-a-traduzir; play
  for t in $(seq 1 30); do sleep 3; glog | grep -q 'tradução pedida: ligada' && break; done
  sleep 3; snap 13l-traduzida; texts traduzida
  glog | grep -E "tradução|inglês" | tee -a $LOG | tee $OUT/botao-log.txt
  grep -q 'tradução pedida: ligada' $OUT/botao-log.txt || { note "FALHA BOTAO: a traduzida não foi ligada"; ENFAIL=1; }
  grep -q "tradução no aparelho" "$OUT/$(printf %02d $N)-$P-traduzida.txt" && grep -q "^.*Português" "$OUT/$(printf %02d $N)-$P-traduzida.txt" || { note "FALHA BOTAO: falta a traduzida ou a PT na lista"; ENFAIL=1; }

  # (ii-c) perfil em espanhol, sem legendas espanholas: traduz para espanhol; mudar para português traduz para português; voltar reaproveita a espanhola
  adb shell pm clear $PKG >/dev/null; adb logcat -c; mark "LINGUA-ES"
  adb shell am start -n $PKG/.PlayerActivity --es url "http://10.0.2.2:8000/embten.mkv" --es gfTrFake 1 --es gfSubLang es --es gfLinguas pt --es gfTrace 1
  for t in $(seq 1 30); do sleep 4; glog | grep -q 'faixa "Español (tradução no aparelho)" pronta' && break; done
  sleep 8; snap 13m-espanhol; pause; show_controls; click "Legendas"; sleep 1; snap 13n-espanhol-menu; texts esmenu
  click "Português"; for t in $(seq 1 30); do sleep 3; glog | grep -q 'faixa "PT (tradução no aparelho)" pronta' && break; done
  sleep 3; snap 13o-para-portugues; pause; show_controls; click "Legendas"; sleep 1; click "Español"; sleep 6; snap 13p-volta-espanhol; play; sleep 6
  glog | sed -n '/=== LINGUA-ES/,$p' | grep -E "tradução|língua das legendas|legendas em|legenda do app|FATAL" | tee -a $LOG > $OUT/lingua-log.txt
  grep -q 'faixa "Español (tradução no aparelho)" pronta' $OUT/lingua-log.txt || { note "FALHA LINGUA: não traduziu para espanhol"; ENFAIL=1; }
  grep -q 'legenda do app.*Usted no sabe' $OUT/lingua-log.txt || { note "FALHA LINGUA: a espanhola não aparece no filme"; ENFAIL=1; }
  grep -q 'faixa "PT (tradução no aparelho)" pronta' $OUT/lingua-log.txt || { note "FALHA LINGUA: ao mudar para português não traduziu para português"; ENFAIL=1; }
  grep -q "Legenda em português (tradução no aparelho) pronta" $OUT/lingua-log.txt || { note "FALHA LINGUA: a portuguesa pedida ficou só no menu"; ENFAIL=1; }
  sed -n '/faixa "PT (/,$p' $OUT/lingua-log.txt | grep -q 'ligada a faixa .*(espanhol)' || { note "FALHA LINGUA: ao voltar não reaproveitou a espanhola"; ENFAIL=1; }

  # (iii) a fonte está morta ao abrir: o leitor não se fecha sozinho
  adb shell am force-stop $PKG; sleep 1; adb logcat -c; mark "FONTE-MORTA"
  adb shell am start -n $PKG/.PlayerActivity --es url "http://10.0.2.2:8000/nao-existe.mkv"
  sleep 45; snap 13i-fonte-morta
  glog | grep -E "recuperação|ciclo: finish" | tee -a $LOG | tee $OUT/fonte-morta-log.txt
  adb shell dumpsys activity activities | grep -m1 -E "mResumedActivity|ResumedActivity" | grep -q PlayerActivity || { note "FALHA FONTE MORTA: o leitor fechou-se"; ENFAIL=1; }
  note "INGLES falhas=$ENFAIL"
fi

# ================= 6e. a legenda que o teste traduziu e conferiu pelo áudio entra logo ao abrir =================
VFFAIL=0
verificada() {   # título, ficheiro conferido (vazio = outro)
  local k; k=$(printf '%s\n\nverificada\n' "$1" | sha1sum | cut -c1-40)
  local d=/data/data/$PKG/no_backup/traducoes/verificadas
  sed 's/ALFA/VERIFICADA/' /tmp/video/a1.srt > /tmp/verif.srt; printf '%s' "$2" > /tmp/verif.id; cp /tmp/verif.srt /tmp/video/verif.srt
  [ "$P" = tv ] && return 0
  # como a própria app (run-as): a imagem da TV não deixa o adb ser root
  adb push /tmp/verif.srt /data/local/tmp/verif.srt >/dev/null; adb push /tmp/verif.id /data/local/tmp/verif.id >/dev/null
  adb shell run-as $PKG sh -c "'mkdir -p no_backup/traducoes/verificadas && cp /data/local/tmp/verif.srt no_backup/traducoes/verificadas/$k.srt && cp /data/local/tmp/verif.id no_backup/traducoes/verificadas/$k.id'" \
    || { adb shell mkdir -p $d; adb push /tmp/verif.srt $d/$k.srt >/dev/null; adb push /tmp/verif.id $d/$k.id >/dev/null; adb shell chown -R $(adb shell stat -c %u:%g /data/data/$PKG | tr -d '\r') /data/data/$PKG/no_backup; }
  adb shell run-as $PKG ls no_backup/traducoes/verificadas 2>/dev/null || adb shell ls $d
}
adb root >/dev/null 2>&1; sleep 3
adb shell pm clear $PKG >/dev/null; verificada tt0000005 ""
adb logcat -c; mark "VERIFICADA-SEM-PT"
if [ "$P" = tv ]; then adb shell am start -n $PKG/.tv.TvHomeActivity --es gfTestUrl "http://10.0.2.2:8000/embten.mkv" --es gfTestSubs "''" --es gfTestType movie --es gfTestId tt0000005 --es gfTrace 1 --es gfVerificada http://10.0.2.2:8000/verif.srt
else adb shell am start -n $PKG/.PlayerActivity --es url "http://10.0.2.2:8000/embten.mkv" --es type movie --es id tt0000005 --es gfTrace 1; fi
sleep 30; snap 13s-verificada
glog | sed -n '/=== VERIFICADA-SEM-PT/,$p' > $OUT/verificada.txt
grep -q 'legenda traduzida verificada: encontrada' $OUT/verificada.txt || { note "FALHA VERIFICADA: não a encontrou"; VFFAIL=1; }
grep 'legenda do app: tempo' $OUT/verificada.txt | tail -1 | grep -q VERIFICADA || { note "FALHA VERIFICADA: não ficou ligada"; VFFAIL=1; }
adb shell am force-stop $PKG; sleep 1
adb logcat -c; mark "VERIFICADA-COM-PT"
if [ "$P" = tv ]; then adb shell am start -n $PKG/.tv.TvHomeActivity --es gfTestUrl "http://10.0.2.2:8000/teste.mkv" --es gfTestSubs http://10.0.2.2:8000/a2.srt --es gfTestType movie --es gfTestId tt0000005 --es gfTrace 1 --es gfVerificada http://10.0.2.2:8000/verif.srt
else adb shell am start -n $PKG/.PlayerActivity --es url "http://10.0.2.2:8000/teste.mkv" --esa subs "http://10.0.2.2:8000/a2.srt" --es type movie --es id tt0000005 --es gfTrace 1; fi
sleep 35
glog | sed -n '/=== VERIFICADA-COM-PT/,$p' > $OUT/verificada-pt.txt
grep -q 'legenda traduzida verificada: encontrada (outro ficheiro' $OUT/verificada-pt.txt || { note "FALHA VERIFICADA: com PT não a viu"; VFFAIL=1; }
grep 'legenda do app: tempo' $OUT/verificada-pt.txt | tail -1 | grep -q VERIFICADA && { note "FALHA VERIFICADA: noutro ficheiro trocou a PT"; VFFAIL=1; }
pause; show_controls; click "Legendas"; sleep 1; snap 13t-verificada-menu; texts vfmenu
grep -q "Legenda traduzida" "$OUT/$(printf %02d $N)-$P-vfmenu.txt" || { note "FALHA VERIFICADA: não está no menu"; VFFAIL=1; }
adb shell am force-stop $PKG
note "VERIFICADA falhas=$VFFAIL"

# ================= 6f. episódio seguinte instantâneo: o anterior prepara o hash e as legendas, o seguinte abre sem nova pesquisa =================
NXFAIL=0
python3 tools/android-subs-test/addon-falso.py 8003 http://10.0.2.2:8000/en.srt http://10.0.2.2:8000/a2.srt > $OUT/proximo-addon.txt 2>&1 & NXA=$!; sleep 1
abre_ep() {   # id, extras
  if [ "$P" = tv ]; then adb shell am start --activity-clear-task -n $PKG/.tv.TvHomeActivity --es gfTestUrl "http://10.0.2.2:8000/teste.mkv" --es gfTestSubs "''" --es gfTestType series --es gfTestId "$1" --es gfSubsBase http://10.0.2.2:8003 $2
  else adb shell am start -n $PKG/.PlayerActivity --es url "http://10.0.2.2:8000/teste.mkv" --es type series --es id "$1" --es gfSubsBase http://10.0.2.2:8003 $2; fi
}
adb shell am force-stop $PKG; sleep 1; adb logcat -c; mark "PROXIMO-ANTERIOR"
abre_ep "tt0000007:1:1" "--es gfPrepararProximo tt0000007:1:2~~http://10.0.2.2:8000/teste.mkv"
for t in $(seq 1 20); do sleep 3; glog | grep -q 'próximo episódio preparado' && break; done
glog | grep -E "próximo episódio" | tee -a $LOG | tee $OUT/proximo-prep.txt
grep -q 'próximo episódio preparado: hash sim, PT=1' $OUT/proximo-prep.txt || { note "FALHA PROXIMO: não preparou"; NXFAIL=1; }
N1=$(grep -c 'PESQUISA tt0000007:1:2' $OUT/proximo-addon.txt)
# o seguinte abre no MESMO processo (como o openNext): fecha só o leitor, sem force-stop
adb shell input keyevent KEYCODE_BACK; sleep 2
adb logcat -c; mark "PROXIMO-SEGUINTE"
abre_ep "tt0000007:1:2" ""
sleep 20; snap 13u-proximo
glog | sed -n '/=== PROXIMO-SEGUINTE/,$p' > $OUT/proximo.txt
N2=$(grep -c 'PESQUISA tt0000007:1:2' $OUT/proximo-addon.txt)
note "pesquisas do seguinte: na preparação $N1, ao abrir $((N2 - N1))"
grep -q 'legendas deste episódio já preparadas' $OUT/proximo.txt || { note "FALHA PROXIMO: o seguinte não usou a preparação"; NXFAIL=1; }
[ "$N1" -ge 1 ] && [ "$N2" = "$N1" ] || { note "FALHA PROXIMO: o seguinte voltou a pesquisar"; NXFAIL=1; }
grep 'legenda do app: tempo' $OUT/proximo.txt | grep -q CHARLIE || { note "FALHA PROXIMO: a legenda PT não ficou no ecrã"; NXFAIL=1; }
kill $NXA 2>/dev/null; adb shell am force-stop $PKG
note "PROXIMO falhas=$NXFAIL"

# ================= 6g. «Saltar abertura»: ao preparar o ep. 2 compara-se o início dos dois episódios; o ep. 2 mostra o botão e salta =================
ABFAIL=0
python3 tools/android-subs-test/addon-falso.py 8003 http://10.0.2.2:8000/en.srt > /dev/null 2>&1 & ABA=$!; sleep 1
abre_ab() {   # id, ficheiro, extras
  if [ "$P" = tv ]; then adb shell am start --activity-clear-task -n $PKG/.tv.TvHomeActivity --es gfTestUrl "http://10.0.2.2:8000/$2" --es gfTestSubs "''" --es gfTestType series --es gfTestId "$1" --es gfSubsBase http://10.0.2.2:8003 $3
  else adb shell am start -n $PKG/.PlayerActivity --es url "http://10.0.2.2:8000/$2" --es type series --es id "$1" --es gfSubsBase http://10.0.2.2:8003 $3; fi
}
adb shell am force-stop $PKG; sleep 1; adb logcat -c; mark "ABERTURA-EP1"
abre_ab "tt0000009:1:1" ep1.mkv "--es gfPrepararProximo tt0000009:1:2~~http://10.0.2.2:8000/ep2.mkv"
for t in $(seq 1 80); do sleep 3; glog | grep -qE 'abertura encontrada|abertura: (sem trecho|a escuta)' && break; done
glog | grep -E "abertura|AUDIOSYNC captura" | tee -a $LOG | tee $OUT/abertura-prep.txt
grep -q 'abertura encontrada' $OUT/abertura-prep.txt || { note "FALHA ABERTURA: não achou a abertura comum"; ABFAIL=1; }
# esperado: ep1 60-100 s, ep2 20-60 s (com 1,5 s de folga)
python3 - $OUT/abertura-prep.txt <<'PY' || { note "FALHA ABERTURA: trecho errado"; ABFAIL=1; }
import re, sys
t = open(sys.argv[1]).read(); m = re.search(r"A ([\d.]+)-([\d.]+) s, B ([\d.]+)-([\d.]+) s", t)
ok = m and abs(float(m.group(1)) - 60) < 1.5 and abs(float(m.group(2)) - 100) < 1.5 and abs(float(m.group(3)) - 20) < 1.5 and abs(float(m.group(4)) - 60) < 1.5
print("abertura medida:", m.groups() if m else None); sys.exit(0 if ok else 1)
PY
adb shell input keyevent KEYCODE_BACK; sleep 2
adb logcat -c; mark "ABERTURA-EP2"
abre_ab "tt0000009:1:2" ep2.mkv ""
for t in $(seq 1 20); do sleep 2; glog | grep -q 'Saltar abertura» à vista' && break; done
sleep 1; snap 13v-saltar-abertura
if [ "$P" = tv ]; then key KEYCODE_DPAD_CENTER
else xy=$(dump | python3 tools/android-subs-test/ui.py xy "Saltar abertura"); [ -n "$xy" ] && adb shell input tap $xy || note "aviso ABERTURA: não achei o botão na árvore"; fi
sleep 4; snap 13w-depois-de-saltar
glog | sed -n '/=== ABERTURA-EP2/,$p' | grep -E "abertura|Saltar|saltar" | tee -a $LOG > $OUT/abertura-ep2.txt
grep -q 'Saltar abertura» à vista' $OUT/abertura-ep2.txt || { note "FALHA ABERTURA: o botão não apareceu"; ABFAIL=1; }
grep -q 'saltar abertura/resumo: .* -> 5[89] s\|saltar abertura/resumo: .* -> 6[01] s' $OUT/abertura-ep2.txt || { note "FALHA ABERTURA: não saltou para o fim da abertura"; ABFAIL=1; }
kill $ABA 2>/dev/null; adb shell am force-stop $PKG
note "ABERTURA falhas=$ABFAIL"

# ================= 6h. lembrar áudio e legenda por série (como a Netflix) =================
# episódio 1: escolhe-se à mão o inglês e desliga-se a legenda; episódio 2 (outro ficheiro, outra ordem das faixas) repõe a LÍNGUA e o TIPO (desligada);
# um filme novo, sem memória própria, usa a última língua escolhida à mão (preferência global)
MEMFAIL=0
lembra() {   # $1 = ficheiro, $2 = tipo (series|movie), $3 = id
  adb shell am force-stop $PKG; sleep 1; adb logcat -c; mark "LEMBRAR $3"
  if [ "$P" = tv ]; then adb shell am start -n $PKG/.tv.TvHomeActivity --es gfTestUrl "http://10.0.2.2:8000/$1" --es gfTestSubs http://10.0.2.2:8000/a1.srt --es gfTestType $2 --es gfTestId $3 --es gfTrace 1 --es gfRx 1
  else adb shell am start -n $PKG/.PlayerActivity --es url "http://10.0.2.2:8000/$1" --esa subs "http://10.0.2.2:8000/a1.srt" --es type $2 --es id $3 --es gfTrace 1 --es gfRx 1; fi
}
teste() { adb shell am broadcast -a io.github.gabrielxyz404.gabiflix.TEST --es cmd "$1" --es val "$2" >/dev/null; }
adb shell pm clear $PKG >/dev/null
lembra dual.mkv series tt0000007:1:1; sleep 30; snap 13u-lembrar-ep1
teste audionext 1; sleep 2; teste track -1; sleep 4; snap 13v-lembrar-ep1-escolheu
glog | sed -n '/=== LEMBRAR tt0000007:1:1/,$p' > $OUT/lembrar-ep1.txt
grep -q 'áudio: escolha guardada' $OUT/lembrar-ep1.txt || { note "FALHA LEMBRAR: não guardou o áudio escolhido à mão"; MEMFAIL=1; }
grep -q 'legenda: tipo de escolha guardado: off' $OUT/lembrar-ep1.txt || { note "FALHA LEMBRAR: não guardou 'legenda desligada'"; MEMFAIL=1; }
lembra dual.mkv series tt0000007:1:2; sleep 30; snap 13w-lembrar-ep2
glog | sed -n '/=== LEMBRAR tt0000007:1:2/,$p' > $OUT/lembrar-ep2.txt
grep -q 'áudio: a língua lembrada (da série)' $OUT/lembrar-ep2.txt || { note "FALHA LEMBRAR: o episódio 2 não repôs o áudio da série"; MEMFAIL=1; }
grep -q 'legenda: tipo lembrado reposto (off)' $OUT/lembrar-ep2.txt || { note "FALHA LEMBRAR: o episódio 2 não repôs a legenda desligada"; MEMFAIL=1; }
grep -oE "pos [0-9]+ spu=-?[0-9]+" $OUT/lembrar-ep2.txt | tail -1 | grep -q "spu=-1$" || { note "FALHA LEMBRAR: a legenda ficou ligada no episódio 2"; MEMFAIL=1; }
lembra dual-rev.mkv series tt0000007:1:3; sleep 30; snap 13x-lembrar-ep3-outra-ordem
glog | sed -n '/=== LEMBRAR tt0000007:1:3/,$p' > $OUT/lembrar-ep3.txt
grep -q 'áudio: a língua lembrada (da série)' $OUT/lembrar-ep3.txt || { note "FALHA LEMBRAR: com as faixas noutra ordem não repôs a língua"; MEMFAIL=1; }
lembra dual.mkv movie tt0000009; sleep 30; snap 13y-lembrar-filme-novo
glog | sed -n '/=== LEMBRAR tt0000009/,$p' > $OUT/lembrar-filme.txt
grep -q 'áudio: a língua lembrada (preferida)' $OUT/lembrar-filme.txt || { note "FALHA LEMBRAR: o filme novo não usou a língua preferida"; MEMFAIL=1; }
grep -q 'legenda: tipo lembrado reposto' $OUT/lembrar-filme.txt && { note "FALHA LEMBRAR: o filme novo herdou a legenda de outra série"; MEMFAIL=1; }
adb shell am force-stop $PKG
note "LEMBRAR falhas=$MEMFAIL"

# ================= 6i. ALEMAO: legendas em alemão como opção (o português continua a ser a omissão) =================
# addon falso com PT (CHARLIE) e DE (DEUTSCH): o episódio 1 abre em português; escolhe-se «Deutsch» no painel e a legenda alemã aparece no ecrã;
# o episódio 2 da mesma série abre já em alemão (língua lembrada por série); um filme novo, sem memória, abre em português
ALFAIL=0
python3 tools/android-subs-test/addon-falso.py 8004 http://10.0.2.2:8000/en.srt http://10.0.2.2:8000/a2.srt http://10.0.2.2:8000/de.srt > $OUT/alemao-addon.txt 2>&1 & ALA=$!; sleep 1
abre_al() {   # tipo, id
  adb shell am force-stop $PKG; sleep 1; adb logcat -c; mark "ALEMAO $2"
  if [ "$P" = tv ]; then adb shell am start --activity-clear-task -n $PKG/.tv.TvHomeActivity --es gfTestUrl "http://10.0.2.2:8000/teste.mkv" --es gfTestSubs "''" --es gfTestType $1 --es gfTestId "$2" --es gfSubsBase http://10.0.2.2:8004 --es gfLinguas de --es gfTrace 1
  else adb shell am start -n $PKG/.PlayerActivity --es url "http://10.0.2.2:8000/teste.mkv" --es type $1 --es id "$2" --es gfSubsBase http://10.0.2.2:8004 --es gfLinguas de --es gfTrace 1; fi
}
adb shell pm clear $PKG >/dev/null
abre_al series tt0000011:1:1; sleep 40
glog | sed -n '/=== ALEMAO tt0000011:1:1/,$p' > $OUT/alemao-ep1.txt
grep -q 'língua das legendas: pt (omissão)' $OUT/alemao-ep1.txt || { note "FALHA ALEMAO: o episódio 1 não abriu em português por omissão"; ALFAIL=1; }
grep 'legenda do app: tempo' $OUT/alemao-ep1.txt | tail -1 | grep -q CHARLIE || { note "FALHA ALEMAO: o episódio 1 não mostra a legenda PT"; ALFAIL=1; }
grep -q 'legendas DE' $OUT/alemao-ep1.txt && { note "FALHA ALEMAO: descarregou as alemãs com a língua em português"; ALFAIL=1; }
snap 13z-alemao-ep1-pt
pause; show_controls; click "Legendas"; sleep 1; snap 13z-alemao-painel-pt; texts alpt
grep -q "Língua" "$OUT/$(printf %02d $N)-$P-alpt.txt" || { note "FALHA ALEMAO: o painel não tem a linha «Língua»"; ALFAIL=1; }
grep -q "Deutsch" "$OUT/$(printf %02d $N)-$P-alpt.txt" || { note "FALHA ALEMAO: o painel não tem «Deutsch»"; ALFAIL=1; }
click "Deutsch"; sleep 10; snap 13z-alemao-painel-de; texts alde
grep -q "Deutsch 1" "$OUT/$(printf %02d $N)-$P-alde.txt" || { note "FALHA ALEMAO: a lista não mostra a legenda «Deutsch 1»"; ALFAIL=1; }
grep -q "Português 1" "$OUT/$(printf %02d $N)-$P-alde.txt" && { note "FALHA ALEMAO: a lista ainda mostra as portuguesas"; ALFAIL=1; }
click "Fechar"; play; sleep 14; snap 13z-alemao-legenda-no-ecra
glog | sed -n '/=== ALEMAO tt0000011:1:1/,$p' > $OUT/alemao-ep1b.txt
grep -q 'legendas DE: .* no menu' $OUT/alemao-ep1b.txt || { note "FALHA ALEMAO: não descarregou as alemãs ao escolher «Deutsch»"; ALFAIL=1; }
grep 'legenda do app: tempo' $OUT/alemao-ep1b.txt | tail -1 | grep -q DEUTSCH || { note "FALHA ALEMAO: a legenda alemã não apareceu no ecrã"; ALFAIL=1; }
grep -q 'língua das legendas: de (escolha da pessoa)' $OUT/alemao-ep1b.txt || { note "FALHA ALEMAO: não registou a escolha"; ALFAIL=1; }
abre_al series tt0000011:1:2; sleep 40
glog | sed -n '/=== ALEMAO tt0000011:1:2/,$p' > $OUT/alemao-ep2.txt
grep -q 'língua das legendas: de (lembrada)' $OUT/alemao-ep2.txt || { note "FALHA ALEMAO: o episódio 2 não herdou a língua"; ALFAIL=1; }
grep 'legenda do app: tempo' $OUT/alemao-ep2.txt | tail -1 | grep -q DEUTSCH || { note "FALHA ALEMAO: o episódio 2 não abriu com a legenda alemã"; ALFAIL=1; }
grep -q 'legendas PT válidas' $OUT/alemao-ep2.txt && { note "FALHA ALEMAO: o episódio 2 descarregou as PT"; ALFAIL=1; }
snap 13z-alemao-ep2-de
abre_al movie tt0000012; sleep 40
glog | sed -n '/=== ALEMAO tt0000012/,$p' > $OUT/alemao-filme.txt
grep -q 'língua das legendas: pt (omissão)' $OUT/alemao-filme.txt || { note "FALHA ALEMAO: o filme novo não abriu em português"; ALFAIL=1; }
grep 'legenda do app: tempo' $OUT/alemao-filme.txt | tail -1 | grep -q CHARLIE || { note "FALHA ALEMAO: o filme novo não mostra a legenda PT"; ALFAIL=1; }
snap 13z-alemao-filme-pt
kill $ALA 2>/dev/null; adb shell am force-stop $PKG; adb shell pm clear $PKG >/dev/null
note "ALEMAO falhas=$ALFAIL"

# ================= 6j. PERFIL: a língua das legendas e do áudio é a do perfil em uso, e o que se escolhe à mão fica só nesse perfil =================
# TV: o gancho escolhe o perfil como a TV (Perfis.select) e o player recebe-o por TvBase.profileExtras; telemóvel: os mesmos extras que a ponte do site manda
PFFAIL=0
python3 tools/android-subs-test/addon-falso.py 8005 http://10.0.2.2:8000/en.srt http://10.0.2.2:8000/a2.srt http://10.0.2.2:8000/de.srt > $OUT/perfil-addon.txt 2>&1 & PFA=$!; sleep 1
abre_pf() {   # perfil (pt|de|en), ficheiro, id, marca, língua do áudio do perfil (opcional)
  adb shell am force-stop $PKG; sleep 1; adb logcat -c; mark "PERFIL $4"
  aud=""
  if [ "$P" = tv ]; then
    [ -n "${5:-}" ] && aud="--es gfTestPerfilAudio $5"
    adb shell am start --activity-clear-task -n $PKG/.tv.TvHomeActivity --es gfTestPerfil $1 $aud --es gfTestUrl "http://10.0.2.2:8000/$2" --es gfTestSubs "''" --es gfTestType movie --es gfTestId $3 --es gfSubsBase http://10.0.2.2:8005 --es gfLinguas pt,de --es gfTrace 1 --es gfRx 1
  else
    [ -n "${5:-}" ] && aud="--es gfAudioLang $5"
    adb shell am start -n $PKG/.PlayerActivity --es url "http://10.0.2.2:8000/$2" --es type movie --es id $3 --es gfPerfil ${1}0001 --es gfSubLang $1 $aud --es gfSubsBase http://10.0.2.2:8005 --es gfLinguas pt,de --es gfTrace 1 --es gfRx 1
  fi
}
pflog() { glog | sed -n "/=== PERFIL $1 ===/,\$p" > $OUT/perfil-$1.txt; }
pfq() { grep -q "$2" $OUT/perfil-$1.txt || { note "FALHA PERFIL $1: $3"; PFFAIL=1; }; }
pfecra() { grep 'legenda do app: tempo' $OUT/perfil-$1.txt | grep -v '(nada)' | tail -1 | grep -q "$2" || { note "FALHA PERFIL $1: no ecrã não está a legenda $2"; PFFAIL=1; }; }
painel() {   # nome da captura, textos que o painel tem de ter
  n=$1; shift
  pause; show_controls; click "Legendas"; sleep 1; snap 13p-perfil-$n-painel; texts pf$n
  for t in "$@"; do grep -q "$t" "$OUT/$(printf %02d $N)-$P-pf$n.txt" || { note "FALHA PERFIL $n: o painel não tem «$t»"; PFFAIL=1; }; done
}
adb shell pm clear $PKG >/dev/null
# o mesmo título em cada perfil, sem escolher nada
abre_pf de teste.mkv tt0000021 de1; sleep 40; snap 13p-perfil-de-legenda; pflog de1
pfq de1 'língua das legendas: de (do perfil)' "não abriu em alemão pela língua do perfil"; pfecra de1 DEUTSCH
painel de "Português" "Deutsch" "Deutsch 1"; click "Fechar"
abre_pf pt teste.mkv tt0000021 pt1; sleep 40; snap 13p-perfil-pt-legenda; pflog pt1
pfq pt1 'língua das legendas: pt (do perfil)' "não abriu em português"; pfecra pt1 CHARLIE
painel pt "Português" "Deutsch" "Português (Brasil) 1"; click "Fechar"
abre_pf en teste.mkv tt0000021 en1; sleep 40; snap 13p-perfil-en-legenda; pflog en1
pfq en1 'língua das legendas: en (do perfil)' "não abriu em inglês"; pfecra en1 '\[EN '
painel en "Português" "English" "English 1"; click "Fechar"
# escolha à mão num perfil não mexe no outro: no «de» escolhe-se Português; no «pt» (que continua pelo perfil) escolhe-se Deutsch; cada um volta com a sua
abre_pf de teste.mkv tt0000021 de2; sleep 35; painel de2 "Deutsch"; click "Português"; sleep 8; click "Fechar"; play; sleep 6; pflog de2
pfq de2 'língua das legendas: pt (escolha da pessoa)' "não registou a escolha"
abre_pf pt teste.mkv tt0000021 pt2; sleep 35; pflog pt2
pfq pt2 'língua das legendas: pt (do perfil)' "herdou a escolha do outro perfil"
painel pt2 "Deutsch"; click "Deutsch"; sleep 10; click "Fechar"; play; sleep 6; pflog pt2
pfq pt2 'língua das legendas: de (escolha da pessoa)' "não registou a escolha"
abre_pf de teste.mkv tt0000021 de3; sleep 40; snap 13p-perfil-de-escolheu-pt; pflog de3
pfq de3 'língua das legendas: pt (lembrada)' "perdeu a sua escolha ou apanhou a do outro"; pfecra de3 CHARLIE
abre_pf pt teste.mkv tt0000021 pt3; sleep 40; snap 13p-perfil-pt-escolheu-de; pflog pt3
pfq pt3 'língua das legendas: de (lembrada)' "perdeu a sua escolha"; pfecra pt3 DEUTSCH
# áudio: dual.mkv abre em japonês; o perfil pede inglês. A faixa escolhida à mão fica só nesse perfil
abre_pf pt dual.mkv tt0000022 au1 en; sleep 30; pflog au1
pfq au1 'áudio: a língua do perfil (en)' "não escolheu o áudio do perfil"
for i in 1 2; do adb shell am broadcast -a io.github.gabrielxyz404.gabiflix.TEST --es cmd audionext --es val 1 >/dev/null; sleep 4; done; pflog au1   # inglês -> desativado -> japonês
pfq au1 'áudio: escolha guardada' "não guardou o áudio escolhido à mão"
abre_pf de dual.mkv tt0000022 au2 en; sleep 30; pflog au2
pfq au2 'áudio: a língua do perfil (en)' "o outro perfil apanhou a escolha do primeiro"
abre_pf pt dual.mkv tt0000022 au3 en; sleep 30; pflog au3
grep -qE 'áudio: (voltou à faixa guardada|a faixa guardada já era a em uso|a língua lembrada \(da série\)).*apan' $OUT/perfil-au3.txt || { note "FALHA PERFIL au3: não repôs a faixa escolhida à mão"; PFFAIL=1; }
cat $OUT/perfil-*.txt | grep -E "^perfil=|língua das legendas|áudio:" >> $LOG
kill $PFA 2>/dev/null; adb shell am force-stop $PKG; adb shell pm clear $PKG >/dev/null
note "PERFIL falhas=$PFFAIL"

# ================= 6m. MOTOR (só TV): motor da Fire TV (Media3/Exo) e a reserva automática para o VLC =================
# 1) com o Exo (extra gfMotor=exo): primeiro quadro, tempo a andar, salto, legenda da app no ecrã, troca de faixa de áudio;
# 2) ficheiros que o Exo não toca (AC3 e DTS sem descodificador no emulador): têm de cair no VLC sozinhos, na mesma posição;
# 3) o item «Motor: Fire TV / VLC» do painel de legendas: alterna nos dois sentidos e reabre o filme na mesma posição
MOTFAIL=0
if [ "$P" = tv ]; then
  adb shell pm clear $PKG >/dev/null
  motor_launch() { # $1 = ficheiro, $2 = motor
    adb shell am force-stop $PKG; sleep 1; adb logcat -c; mark "MOTOR $1 $2"
    adb shell am start -n $PKG/.tv.TvHomeActivity --es gfTestUrl "http://10.0.2.2:8000/$1" --es gfTestSubs http://10.0.2.2:8000/a1.srt --es gfMotor $2 --es gfTrace 1 --es gfRx 1
  }
  pos_now() { glog | grep -oE "^pos [0-9]+" | tail -1 | grep -oE "[0-9]+"; }
  motfail() { note "FALHA MOTOR: $*"; MOTFAIL=1; }
  # ---- 1. Exo ----
  motor_launch dual.mkv exo; sleep 30
  snap 6m-exo-1-a-tocar
  glog > $OUT/motor-exo.txt
  grep -q 'motor: exo (extra gfMotor)' $OUT/motor-exo.txt || motfail "o extra gfMotor=exo não escolheu o Exo"
  grep -q 'motor Exo: faixas lidas' $OUT/motor-exo.txt || motfail "o Exo não leu as faixas"
  grep -q 'ciclo: evento Vout, saídas=1' $OUT/motor-exo.txt || motfail "o Exo não deu o primeiro quadro (Vout)"
  grep -q 'motor da Fire TV não deu' $OUT/motor-exo.txt && motfail "o Exo caiu na reserva num vídeo normal"
  P1=$(pos_now); sleep 4; P2=$(pos_now); note "MOTOR exo: tempo $P1 -> $P2"
  [ -n "$P1" ] && [ -n "$P2" ] && [ $((P2-P1)) -ge 2500 ] || motfail "o tempo não anda com o Exo ($P1 -> $P2)"
  teste seek 100; sleep 6; P3=$(pos_now); note "MOTOR exo: depois do salto para 100 s: $P3"
  [ -n "$P3" ] && [ "$P3" -ge 99000 ] && [ "$P3" -lt 115000 ] || motfail "o salto de 10 s... para 100 s não chegou ($P3)"
  glog | grep -q 'legenda do app: tempo [0-9]* ms.*ALFA' || motfail "a legenda da app não apareceu com o Exo"
  snap 6m-exo-2-salto-e-legenda
  teste estado 1; sleep 1; A1=$(glog | grep -oE "ESTADO .* audio=-?[0-9]+" | tail -1 | grep -oE "audio=-?[0-9]+")
  teste audionext 1; sleep 3; teste estado 1; sleep 1; A2=$(glog | grep -oE "ESTADO .* audio=-?[0-9]+" | tail -1 | grep -oE "audio=-?[0-9]+")
  note "MOTOR exo: áudio $A1 -> $A2"
  [ -n "$A1" ] && [ -n "$A2" ] && [ "$A1" != "$A2" ] || motfail "a troca de faixa de áudio não mudou a faixa ($A1 -> $A2)"
  teste videostats; sleep 1; glog | grep VIDEOSTATS | tail -1 | tee -a $LOG
  snap 6m-exo-3-audio-trocado
  # salto de 10 s pelo botão do comando (tecla →) depois da troca
  P4=$(pos_now); show_controls; key DPAD_RIGHT; sleep 3; P5=$(pos_now); note "MOTOR exo: tecla → $P4 -> $P5"
  # ---- 1b. legenda EMBUTIDA de texto com o Exo: as falas chegam do motor e a app desenha-as (as mesmas do VLC) ----
  motor_launch emb.mkv exo; sleep 32
  glog > $OUT/motor-exo-emb.txt
  grep -q 'legenda do app: ligada (embutida, falas do motor Exo)' $OUT/motor-exo-emb.txt || motfail "a legenda embutida não passou a ser desenhada pela app com o Exo"
  grep -q 'legenda do app: tempo [0-9]* ms.*EMB' $OUT/motor-exo-emb.txt || motfail "a fala da legenda embutida não apareceu com o Exo"
  snap 6m-exo-4-legenda-embutida
  teste delay 3000; sleep 12; glog > $OUT/motor-exo-emb-atraso.txt
  grep -q 'atraso da legenda: 3000 ms' $OUT/motor-exo-emb-atraso.txt || motfail "o atraso manual não entrou com o Exo"
  # com +3 s, cada fala só aparece 3 s depois do começo dela (o relógio do filme menos o atraso cai dentro da fala)
  python3 - $OUT/motor-exo-emb-atraso.txt <<'PY' || motfail "com o atraso de +3 s as falas embutidas do Exo não aparecem 3 s mais tarde"
import re, sys
n = ok = 0
for l in open(sys.argv[1], errors="replace"):
    m = re.search(r"legenda do app: tempo (\d+) ms, atraso 3000 ms.*EMB \d+ @(\d+)s", l)
    if m:
        n += 1
        if int(m.group(1)) - int(m.group(2)) * 1000 >= 3000 - 300: ok += 1
print("falas com atraso:", n, "certas:", ok); sys.exit(0 if n >= 1 and ok == n else 1)
PY
  snap 6m-exo-5-legenda-embutida-atraso
  # ---- 2. reserva: o Exo não tem descodificador para o áudio (AC3, DTS) ----
  for f in ac3.mkv dts.mkv; do
    motor_launch $f exo; sleep 35
    snap 6m-reserva-$f
    glog > $OUT/motor-reserva-$f.txt
    grep -q 'motor da Fire TV não deu: .*volto ao VLC' $OUT/motor-reserva-$f.txt || motfail "$f: o Exo não caiu na reserva"
    grep -q 'motor: filme aberto com o vlc' $OUT/motor-reserva-$f.txt || motfail "$f: o VLC não reabriu o filme"
    R1=$(pos_now); sleep 4; R2=$(pos_now); note "MOTOR reserva $f: tempo $R1 -> $R2"
    [ -n "$R1" ] && [ -n "$R2" ] && [ $((R2-R1)) -ge 2500 ] || motfail "$f: o tempo não anda depois da reserva ($R1 -> $R2)"
    grep -q 'legenda do app: tempo [0-9]* ms.*ALFA' $OUT/motor-reserva-$f.txt || glog | grep -q 'legenda do app: tempo [0-9]* ms.*ALFA' || motfail "$f: a legenda da app não voltou depois da reserva"
  done
  # ---- 3. o botão «Motor» do painel de legendas (começa com o VLC) ----
  motor_launch dual.mkv vlc; sleep 30
  B1=$(pos_now)
  pause; show_controls; click "Legendas"; sleep 1; snap 6m-botao-1-painel; texts painel-motor
  click "Motor:"; sleep 12
  glog > $OUT/motor-botao.txt
  grep -q 'motor: troca vlc -> exo' $OUT/motor-botao.txt || motfail "o botão não trocou do VLC para o Exo"
  grep -q 'motor: filme aberto com o exo' $OUT/motor-botao.txt || motfail "o botão não reabriu o filme com o Exo"
  B2=$(pos_now); note "MOTOR botão vlc->exo: tempo $B1 -> $B2"
  [ -n "$B1" ] && [ -n "$B2" ] && [ "$B2" -ge $((B1-3000)) ] || motfail "o filme não ficou na mesma posição ao trocar ($B1 -> $B2)"
  snap 6m-botao-2-com-exo
  pause; show_controls; click "Legendas"; sleep 1; click "Motor:"; sleep 12
  glog | grep -q 'motor: troca exo -> vlc' || motfail "o botão não trocou do Exo para o VLC"
  B3=$(pos_now); note "MOTOR botão exo->vlc: tempo $B2 -> $B3"
  [ -n "$B3" ] && [ "$B3" -ge $((B2-3000)) ] || motfail "o filme não ficou na mesma posição ao voltar ao VLC ($B2 -> $B3)"
  snap 6m-botao-3-de-volta-ao-vlc
  adb logcat -d | grep -E "FATAL EXCEPTION" | head -5 >> $OUT/crash.txt
  adb shell am force-stop $PKG; adb shell pm clear $PKG >/dev/null
fi
note "MOTOR falhas=$MOTFAIL"

# ================= 6n. SOLTAR (só TV): sair do filme para o início solta o leitor; voltar retoma no mesmo ponto =================
# Corre duas vezes no mesmo APK: "antes" com gfNoBgRelease=1 (o comportamento da main: o leitor fica a segurar tudo) e "depois" (solta ao fim de 10 s).
# Regista `dumpsys meminfo` (TOTAL PSS e Native Heap) com o filme a tocar e 25 s depois de sair; confere que o log periódico do AUDIOSYNC
# deixa de aparecer e que voltar ao filme retoma no ponto (>= 95 s depois de saltar para 100 s).
SOLFAIL=0
if [ "$P" = tv ]; then
  solfail() { note "FALHA SOLTAR: $*"; SOLFAIL=1; }
  meminfo() { # $1 = rótulo; escreve "PSS=<KB> NATIVO=<KB>"
    adb shell dumpsys meminfo $PKG > $OUT/meminfo-$1.txt 2>&1
    pss=$(grep -m1 -oE "TOTAL PSS: +[0-9]+" $OUT/meminfo-$1.txt | grep -oE "[0-9]+"); [ -z "$pss" ] && pss=$(grep -m1 -E "^ +TOTAL +[0-9]+" $OUT/meminfo-$1.txt | awk '{print $2}')
    nat=$(grep -m1 -E "Native Heap" $OUT/meminfo-$1.txt | awk '{print $3}')
    note "SOLTAR memória $1: TOTAL PSS=${pss:-?} KB, Native Heap=${nat:-?} KB"
  }
  soltar_run() { # $1 = rótulo (antes|depois); $2 = extra opcional (--es gfNoBgRelease 1)
    adb shell pm clear $PKG >/dev/null
    adb shell am force-stop $PKG; sleep 1; adb logcat -c; mark "SOLTAR $1"
    adb shell am start -n $PKG/.tv.TvHomeActivity --es gfTestUrl "http://10.0.2.2:8000/teste.mkv" --es gfTestSubs http://10.0.2.2:8000/a1.srt --es gfMotor exo --es gfTrace 1 --es gfRx 1 $2
    sleep 30
    teste seek 100; sleep 10
    S0=$(pos_now); note "SOLTAR $1: a tocar em $S0 ms"
    meminfo $1-a-tocar
    adb shell input keyevent KEYCODE_HOME; mark "SOLTAR $1 saiu"
    sleep 14; mark "SOLTAR $1 depois-de-14s"
    sleep 11
    meminfo $1-fora-25s
    glog | sed -n "/=== SOLTAR $1 depois-de-14s/,\$p" > $OUT/soltar-$1-depois.txt
    NLOG=$(grep -c "AUDIOSYNC estado:" $OUT/soltar-$1-depois.txt); note "SOLTAR $1: linhas periódicas do AUDIOSYNC entre os 14 s e os 25 s fora: $NLOG"
    glog | grep -E "leitor solto ao sair" | tee -a $LOG
    adb shell monkey -p $PKG -c android.intent.category.LEANBACK_LAUNCHER 1 >/dev/null 2>&1 || adb shell monkey -p $PKG -c android.intent.category.LAUNCHER 1 >/dev/null 2>&1
    sleep 25
    glog | sed -n "/=== SOLTAR $1 saiu/,\$p" > $OUT/soltar-$1-volta.txt
    S1=$(pos_now); sleep 4; S2=$(pos_now); note "SOLTAR $1: depois de voltar, tempo $S1 -> $S2"
    snap 6n-soltar-$1-voltou
    meminfo $1-voltou
  }
  soltar_run antes "--es gfNoBgRelease 1"
  grep -q "leitor solto ao sair" $OUT/soltar-antes-volta.txt && solfail "com gfNoBgRelease o leitor não devia soltar"
  antes_log=$NLOG
  soltar_run depois ""
  grep -q "leitor solto ao sair: a soltar" $OUT/soltar-depois-volta.txt || solfail "o leitor não foi solto depois de sair"
  grep -q "leitor solto ao sair: pss=" $OUT/soltar-depois-volta.txt || solfail "faltou a migalha de memória do leitor solto"
  [ "${antes_log:-0}" -ge 1 ] || solfail "no 'antes' o log do AUDIOSYNC devia continuar a aparecer (prova de que o teste mede)"
  [ "$NLOG" = 0 ] || solfail "o log periódico do AUDIOSYNC continuou depois de sair ($NLOG linhas)"
  grep -q "leitor solto: a tela voltou, reabre no ponto" $OUT/soltar-depois-volta.txt || solfail "ao voltar, a tela não reabriu"
  [ -n "$S1" ] && [ "$S1" -ge 95000 ] && [ -n "$S2" ] && [ $((S2-S1)) -ge 2500 ] || solfail "depois de voltar o filme não retomou perto dos 100 s a andar ($S1 -> $S2)"
  adb logcat -d | grep -E "FATAL EXCEPTION" | head -5 >> $OUT/crash.txt
  adb shell am force-stop $PKG; adb shell pm clear $PKG >/dev/null
fi
note "SOLTAR falhas=$SOLFAIL"

# ================= 6o. ARRANQUE (só TV): do clique ao filme a andar, a retomar a meio, "antigo" (extra gfArranqueAntigo) vs "novo" no mesmo APK =================
# Fonte local com a latência de um debrid (1 s por pedido, 4 MB/s): tools/android-subs-test/latencia.py na porta 8001. O emulador NÃO reflete a rede real da Fire TV.
# Mede o "tempo a andar" que o próprio leitor regista (etiqueta GFPERF), 3 vezes por modo; o filme retoma aos ~100 s guardados na primeira execução.
ARRFAIL=0
if [ "$P" = tv ]; then
  python3 tools/android-subs-test/latencia.py 8001 /tmp/video 1000 4000000 >/dev/null 2>&1 &
  LATPID=$!
  sleep 2
  adb shell pm clear $PKG >/dev/null
  arr_launch() { # $1 = extra opcional
    adb shell am force-stop $PKG; sleep 2; adb logcat -c; mark "ARRANQUE $1"
    CLICK=$(date +%s%3N)
    adb shell am start -W -n $PKG/.tv.TvHomeActivity --es gfTestUrl "http://10.0.2.2:8001/teste.mkv" --es gfTestSubs http://10.0.2.2:8000/a1.srt --es gfMotor exo --es gfTrace 1 --es gfRx 1 --es gfStartMs 100000 $1 >/dev/null
  }
  for i in 1 2 3; do
    for modo in antigo novo ponto; do
      case $modo in antigo) arr_launch "--es gfArranqueAntigo 1";; novo) arr_launch "";; ponto) arr_launch "--es gfAbrirNoPonto 1";; esac
      sleep 28
      adb logcat -d -s GFPERF:I | sed 's/^.*GFPERF *: //' > $OUT/arranque-$modo-$i.txt; glog | grep -E "arranque: ponto|retomada" >> $OUT/arranque-$modo-$i.txt
      L=$(grep -E "player \+[0-9]+ ms: (a andar no ponto certo|tempo a andar|primeiro quadro|play\(\) chamado)" $OUT/arranque-$modo-$i.txt | tr '\n' ' ')
      T=$(echo "$L" | grep -oE "\+[0-9]+ ms: a andar no ponto certo" | grep -oE "^\+[0-9]+" | tr -d '+')
      note "ARRANQUE $modo #$i: a andar no ponto certo +${T:-?} ms | $L"
      echo "$modo ${T:-0}" >> $OUT/arranque-tempos.txt
    done
  done
  for modo in antigo novo ponto; do
    v=$(grep "^$modo " $OUT/arranque-tempos.txt | awk '{print $2}' | sort -n | tr '\n' ' ')
    note "ARRANQUE $modo (ms, ordenados): $v"
  done
  AN=$(grep "^novo " $OUT/arranque-tempos.txt | awk '{s+=$2;n++} END{print (n? int(s/n):0)}'); AA=$(grep "^antigo " $OUT/arranque-tempos.txt | awk '{s+=$2;n++} END{print (n? int(s/n):0)}')
  note "ARRANQUE média: antigo=$AA ms, novo=$AN ms"
  [ "$AN" -gt 0 ] && [ "$AA" -gt 0 ] || { note "FALHA ARRANQUE: não mediu"; ARRFAIL=1; }
  [ "$AN" -le $((AA + 500)) ] || { note "FALHA ARRANQUE: o novo ficou mais lento ($AN > $AA)"; ARRFAIL=1; }
  adb logcat -d | grep -E "FATAL EXCEPTION" | head -5 >> $OUT/crash.txt
  kill $LATPID 2>/dev/null
  adb shell am force-stop $PKG; adb shell pm clear $PKG >/dev/null
fi
note "ARRANQUE falhas=$ARRFAIL"

# ================= 6p. LENTA: «Esta fonte está lenta» =================
# O servidor de teste local (latencia.py, porta 8010) serve lenta.mkv (~2,5 Mbps) a ~1,2 Mbps: o leitor pára a meio, ≥ 3 vezes / ≥ 10 s.
# Caso A: a lenta é 4K e o addon falso (fontes-lenta.py, porta 8011) tem OUTRA 4K e uma 1080p: o aviso aparece (captura) com «Trocar para outra fonte 4K» e reabre na outra 4K no mesmo ponto.
# Caso B: só há a fonte lenta: o botão diz «Escolher outra fonte» (captura) e «Continuar» fecha o aviso sem sair do filme.
LENFAIL=0
lenfail() { note "FALHA LENTA: $1"; LENFAIL=$((LENFAIL+1)); }
python3 tools/android-subs-test/latencia.py 8010 /tmp/video 300 150000 >/dev/null 2>&1 &
LENLAT=$!
lenta_abre() {   # $1 = modo do addon (leve|sem), $2 = porta do addon
  python3 tools/android-subs-test/fontes-lenta.py $2 http://10.0.2.2:8010/lenta.mkv http://10.0.2.2:8000/teste.mkv $1 >/dev/null 2>&1 &
  LENADD=$!; sleep 1
  adb shell am force-stop $PKG; sleep 1; adb shell pm clear $PKG >/dev/null; adb logcat -c; mark "LENTA $1"
  X="--es gfBases '[{\"n\":\"fake\",\"b\":\"http://10.0.2.2:$2\"}]' --es gfMetaBase http://10.0.2.2:$2 --es gfSrcAddon fake --es gfSrcName Fake_2160p --es gfSrcFile Filme.Lento.2008.2160p.UHD.BluRay.REMUX.DTS-X.7.1.mkv --es gfSrcTitle '58.3 GB' --es gfTrace 1 --es gfRx 1"
  if [ "$P" = tv ]; then adb shell "am start -n $PKG/.tv.TvHomeActivity --es gfTestUrl http://10.0.2.2:8010/lenta.mkv --es gfTestSubs '' --es gfTestType movie --es gfTestId tt0000020 --es gfTestTitle 'Filme Lento' $X"
  else adb shell "am start -n $PKG/.PlayerActivity --es url http://10.0.2.2:8010/lenta.mkv --es type movie --es id tt0000020 --es title 'Filme Lento' $X"; fi
}
lenta_espera_aviso() {   # espera o aviso pela deteção real (até ~4 min); se não vier, força-o e diz
  for t in $(seq 1 120); do sleep 2; glog | grep -q "FONTE_LENTA paragens=.*(aviso)" && return 0; done
  lenfail "a deteção não disparou sozinha em 4 min (forço o aviso só para ver o resto)"; teste lenta 1; sleep 3; return 1
}
# --- caso A
lenta_abre leve 8011
lenta_espera_aviso
for t in $(seq 1 10); do sleep 1; glog | grep -q "fonte lenta: .*mesma resolucao=sim" && break; done
sleep 1; DUMPA=$(dump); snap 13z-lenta-aviso
glog | sed -n '/=== LENTA leve/,$p' > $OUT/lenta-aviso.txt
grep -q "FONTE_LENTA paragens=" $OUT/lenta-aviso.txt || lenfail "A: sem a linha FONTE_LENTA"
grep -q "mesma resolucao=sim 2160p" $OUT/lenta-aviso.txt || lenfail "A: não achou outra fonte 4K"
echo "$DUMPA" | python3 tools/android-subs-test/ui.py texts > $OUT/lenta-aviso-textos.txt
grep -q "Esta fonte está lenta" $OUT/lenta-aviso-textos.txt || lenfail "A: o título do aviso não está no ecrã"
grep -q "Trocar para outra fonte 4K" $OUT/lenta-aviso-textos.txt || lenfail "A: falta o botão «Trocar para outra fonte 4K»"
if [ "$P" = tv ]; then key KEYCODE_DPAD_CENTER   # o foco já vem no botão de trocar
else xy=$(echo "$DUMPA" | python3 tools/android-subs-test/ui.py xy "Trocar para outra fonte 4K"); [ -n "$xy" ] && adb shell input tap $xy || lenfail "A: não achei o botão na árvore"; fi
for t in $(seq 1 15); do sleep 2; glog | grep -q "fonte de reserva: trocando para" && break; done
sleep 25; snap 13z-lenta-depois-de-trocar
glog | sed -n '/=== LENTA leve/,$p' > $OUT/lenta-troca.txt
grep -q "FONTE_LENTA .* trocou=sim (mesma resolucao 2160p)" $OUT/lenta-troca.txt || lenfail "A: não registou a troca"
grep "fonte de reserva: trocando para" $OUT/lenta-troca.txt | grep -q "2160p" || lenfail "A: não trocou para a outra fonte 4K"
POS=$(grep -oE "trocando para .* em [0-9]+ ms" $OUT/lenta-troca.txt | grep -oE "em [0-9]+" | head -1 | grep -oE "[0-9]+")
note "LENTA A: trocou no ponto ${POS:-?} ms"
[ -n "$POS" ] && [ "$POS" -ge 3000 ] || lenfail "A: a troca não manteve o ponto (${POS:-?} ms)"
glog | grep -E "arranque: ponto|retomada|a andar no ponto certo|tempo a andar" | tail -3 >> $LOG
adb shell dumpsys activity activities | grep -m1 -E "mResumedActivity" | grep -q "PlayerActivity" || { lenfail "A: depois de trocar não está no leitor"; adb logcat -d -b crash | tail -80 | cut -c1-220 | tee $OUT/queda-nativa.txt; }
adb logcat -d | grep -E "FATAL EXCEPTION" | head -5 >> $OUT/crash.txt
kill $LENADD 2>/dev/null
# --- caso B
lenta_abre sem 8012
lenta_espera_aviso
for t in $(seq 1 10); do sleep 1; glog | grep -q "fonte lenta: .*outra=nenhuma" && break; done
sleep 1; DUMPB=$(dump); snap 13z-lenta-sem-leve   # o aviso só fica 12 s: uma única leitura da árvore serve para o texto e para o toque
glog | sed -n '/=== LENTA sem/,$p' > $OUT/lenta-sem.txt
grep -q "outra=nenhuma" $OUT/lenta-sem.txt || lenfail "B: devia não haver fonte mais leve"
echo "$DUMPB" | python3 tools/android-subs-test/ui.py texts > $OUT/lenta-sem-textos.txt
grep -q "Escolher outra fonte" $OUT/lenta-sem-textos.txt || lenfail "B: o botão devia dizer «Escolher outra fonte»"
if [ "$P" = tv ]; then key KEYCODE_DPAD_LEFT KEYCODE_DPAD_CENTER   # esquerda = Continuar
else xy=$(echo "$DUMPB" | python3 tools/android-subs-test/ui.py xy "Continuar"); [ -n "$xy" ] && adb shell input tap $xy || lenfail "B: não achei «Continuar»"; fi
sleep 3
glog | sed -n '/=== LENTA sem/,$p' | grep -q "FONTE_LENTA continuar trocou=nao" || lenfail "B: «Continuar» não fechou o aviso"
adb shell dumpsys activity activities | grep -m1 -E "mResumedActivity" | grep -q "PlayerActivity" || lenfail "B: «Continuar» saiu do leitor"
# escondido, o OK não pode ser tomado pelo aviso: na TV continua a pausar/tocar como sempre
if [ "$P" = tv ]; then key KEYCODE_DPAD_CENTER; sleep 2; glog | sed -n '/=== LENTA sem/,$p' | grep -q "FONTE_LENTA .*trocou=sim" && lenfail "B: o OK com o aviso escondido acionou a troca"; fi
adb logcat -d | grep -E "FATAL EXCEPTION" | head -5 >> $OUT/crash.txt
kill $LENADD $LENLAT 2>/dev/null
adb shell am force-stop $PKG; adb shell pm clear $PKG >/dev/null
note "LENTA falhas=$LENFAIL"

# ================= 6q. BUFFER4K: buffer num vídeo 2160p de débito alto =================
# TV (Exo): «main40» (extra gfBufferMb=40, o comportamento da main) contra «adaptativo». Telemóvel (libVLC): «antes» (gfNetCache=3000) contra «depois» (8000 ms, o que um 4K usa num telefone com >= 4 GB).
# buffer4k.mkv (2160p, ~25 Mbps) servido por latencia.py (porta 8020, um servidor novo por corrida: as quedas caem sempre nos mesmos instantes) a 12 MB/s nominais,
# com uma «queda da rede» de 16 s a cada 45 s. Com 40 MB à frente (~13 s) a queda faz parar; com 96 MB (~30 s) não. O débito é moderado de propósito: a rede do
# emulador tem de encher o teto, senão não se mede a memória com ele cheio. Regista o MB decidido, o pico de PSS / Java Heap / Native (de 5 em 5 s durante 90 s),
# o tempo parado, as paragens (GFPERF) e os pedidos de memória do sistema (onTrimMemory).
# TV (Exo): «main40» (extra gfBufferMb=40, o comportamento da main) contra «adaptativo». Telemóvel (libVLC): «antes» (gfNetCache=3000) contra «depois» (8000 ms, o que um 4K usa num telefone com >= 4 GB).
# buffer4k.mkv (~70 Mbps, 2160p) servido por latencia.py (porta 8020) a ~200 Mbps com uma «queda da rede» de 7 s a cada 25 s: com 40 MB à frente (a main: ~4 s) a queda
# faz parar; com mais à frente não. Corre duas vezes no mesmo APK: «main40» (extra gfBufferMb=40, o comportamento da main) e «adaptativo» (o teto que a app decide).
# Regista o MB decidido, o pico de PSS/Native (dumpsys meminfo de 5 em 5 s durante 60 s), as paragens (GFPERF) e os pedidos de memória do sistema (onTrimMemory).
BUFFAIL=0
if true; then
  buffail() { note "FALHA BUFFER4K: $*"; BUFFAIL=$((BUFFAIL+1)); }
  pos_now() { glog | grep -oE "^pos [0-9]+" | tail -1 | grep -oE "[0-9]+"; }
  buffer4k_run() {   # $1 = rótulo (main40|adaptativo), $2 = extra opcional
    adb shell am force-stop $PKG; sleep 1; adb shell pm clear $PKG >/dev/null; adb logcat -c; mark "BUFFER4K $1"
    python3 tools/android-subs-test/latencia.py 8020 /tmp/video 600 12000000 45 9 >/dev/null 2>&1 &
    BUFLAT=$!
    sleep 1
    X="--es gfSrcName Fake_2160p --es gfSrcFile Filme.Buffer.2020.2160p.UHD.mkv --es gfTrace 1 --es gfRx 1"
    if [ "$P" = tv ]; then adb shell "am start -n $PKG/.tv.TvHomeActivity --es gfTestUrl http://10.0.2.2:8020/buffer4k.mkv --es gfTestSubs '' --es gfMotor exo $X $2"
    else adb shell "am start -n $PKG/.PlayerActivity --es url http://10.0.2.2:8020/buffer4k.mkv $X $2"; fi
    sleep 25
    B0=$(pos_now); T0=$(date +%s); PEAK=0; PEAKN=0; PEAKJ=0
    for i in $(seq 1 18); do
      sleep 5
      adb shell dumpsys meminfo $PKG > $OUT/buffer4k-$1-meminfo.txt 2>&1
      pss=$(grep -m1 -oE "TOTAL PSS: +[0-9]+" $OUT/buffer4k-$1-meminfo.txt | grep -oE "[0-9]+"); [ -z "$pss" ] && pss=$(grep -m1 -E "^ +TOTAL +[0-9]+" $OUT/buffer4k-$1-meminfo.txt | awk '{print $2}')
      nat=$(grep -m1 -E "Native Heap" $OUT/buffer4k-$1-meminfo.txt | awk '{print $3}')
      jav=$(grep -m1 -E "Java Heap:" $OUT/buffer4k-$1-meminfo.txt | awk '{print $3}')
      [ -n "$jav" ] && [ "$jav" -gt "$PEAKJ" ] && PEAKJ=$jav
      [ -n "$pss" ] && [ "$pss" -gt "$PEAK" ] && PEAK=$pss
      [ -n "$nat" ] && [ "$nat" -gt "$PEAKN" ] && PEAKN=$nat
    done
    B1=$(pos_now); T1=$(date +%s)
    WALL=$((T1-T0)); PLAYED=$(( (${B1:-0}-${B0:-0})/1000 )); STALL=$((WALL-PLAYED)); [ $STALL -lt 0 ] && STALL=0
    glog | sed -n "/=== BUFFER4K $1/,\$p" > $OUT/buffer4k-$1.txt
    adb logcat -d -s GFPERF:I | sed 's/^.*GFPERF *: //' > $OUT/buffer4k-$1-perf.txt
    NSTOP=$(grep -c "parou para encher o buffer" $OUT/buffer4k-$1-perf.txt)
    DEC=$(grep -m1 -oE "buffer: [0-9]+ MB \([^)]*\)" $OUT/buffer4k-$1.txt)
    NTRIM=$(grep -c "o sistema pediu memória" $OUT/buffer4k-$1.txt)
    START=$(grep -m1 -oE "player \+[0-9]+ ms: (a andar no ponto certo|tempo a andar)" $OUT/buffer4k-$1-perf.txt | grep -oE "\+[0-9]+")
    snap 6q-buffer4k-$1
    note "BUFFER4K $1: decisão=[${DEC:-?}] pico PSS=$((PEAK/1024)) MB pico Java=$((PEAKJ/1024)) MB pico Native=$((PEAKN/1024)) MB | 90 s: tocou ${PLAYED}s de ${WALL}s (parado ~${STALL}s), paragens=$NSTOP | pedidos de memória do sistema=$NTRIM | arranque +${START:-?} ms"
    echo "$1 $((PEAK/1024)) $NSTOP $STALL $NTRIM" >> $OUT/buffer4k-resumo.txt
    adb logcat -d | grep -E "FATAL EXCEPTION" | head -5 >> $OUT/crash.txt
    kill $BUFLAT 2>/dev/null
  }
  if [ "$P" = tv ]; then
    buffer4k_run main40 "--es gfBufferMb 40"
    buffer4k_run adaptativo ""
    grep -qE "buffer: 40 MB .*forçado" $OUT/buffer4k-main40.txt || buffail "o extra gfBufferMb=40 não ficou registado"
    AD=$(grep -m1 -oE "buffer: [0-9]+ MB" $OUT/buffer4k-adaptativo.txt | grep -oE "[0-9]+")
    [ -n "$AD" ] && [ "$AD" -ge 40 ] || buffail "a decisão do teto não ficou registada (adaptativo)"
    read -r _ PA SA TA NA < <(grep "^adaptativo " $OUT/buffer4k-resumo.txt)
    read -r _ PM SM TM NM < <(grep "^main40 " $OUT/buffer4k-resumo.txt)
    [ "${PA:-0}" -gt 0 ] || buffail "não mediu a memória"
    [ "${PA:-0}" -le 450 ] || buffail "o pico de PSS ficou em ${PA} MB (> 450 MB)"
    [ "${NA:-0}" = 0 ] || buffail "o sistema pediu memória durante o filme (onTrimMemory) $NA vezes"
    note "BUFFER4K comparação: main40 (pico ${PM:-?} MB, paragens ${SM:-?}, parado ~${TM:-?} s) -> adaptativo ${AD:-?} MB (pico ${PA:-?} MB, paragens ${SA:-?}, parado ~${TA:-?} s)"
  else
    buffer4k_run antes "--es gfPrefetchKb 65536 --es gfNetCache 3000"
    buffer4k_run depois "--es gfPrefetchKb 65536 --es gfNetCache 1500"
    buffer4k_run antes2 "--es gfPrefetchKb 65536 --es gfNetCache 3000"
    buffer4k_run depois2 "--es gfPrefetchKb 65536 --es gfNetCache 1500"
    read -r _ PA SA TA NA < <(grep "^depois " $OUT/buffer4k-resumo.txt)
    read -r _ PM SM TM NM < <(grep "^antes " $OUT/buffer4k-resumo.txt)
    [ "${PA:-0}" -gt 0 ] || buffail "não mediu a memória"
    [ "${NA:-0}" = 0 ] || buffail "o sistema pediu memória durante o filme (onTrimMemory) $NA vezes"
    note "BUFFER4K comparação telemóvel: antes (pico ${PM:-?} MB, parado ~${TM:-?} s) -> 64 MB à frente (pico ${PA:-?} MB, paragens ${SM:-?} -> ${SA:-?}, parado ~${TA:-?} s)"
  fi
  adb shell dumpsys activity activities | grep -m1 -E "mResumedActivity" | grep -q "PlayerActivity" || buffail "depois dos 90 s já não está no leitor"
  adb shell am force-stop $PKG; adb shell pm clear $PKG >/dev/null
fi
note "BUFFER4K falhas=$BUFFAIL"

# ================= 7. três modos de Tela (16:9 e 2,39:1) =================
scales() { # rótulo
  for i in 1 2 3; do
    show_controls; click "Ecrã:"; sleep 1; play; sleep 5; pause; snap 14-$1-modo$i
  done
}
scales 169
launch wide.mkv a1.srt a2.srt b.srt
wait_ready 35; pause; snap 15-wide-ajustar
scales wide

# ================= 8. rotação do celular (reverso) =================
if [ "$P" = tel ]; then
  adb shell settings put system accelerometer_rotation 0
  adb shell settings put system user_rotation 3; sleep 4; snap 16-gira-reverso
  adb shell settings put system user_rotation 1; sleep 4; snap 17-gira-normal
  adb shell settings put system user_rotation 0; sleep 4; snap 18-retrato-pedido
  adb shell dumpsys activity activities | grep -m3 -E "mResumedActivity|mCurrentOrientation" >> $LOG
  adb shell settings put system user_rotation 1
fi
# ================= 8a. a tradução do telemóvel fica na conta e a TV recebe-a (o servidor das contas verdadeiro, a correr no computador) =================
NVFAIL=0
TK=$(printf 'a%.0s' $(seq 1 64)); NV="--es gfNuvem http://10.0.2.2:8002/api/ --es gfNuvemChave $TK"
adb root >/dev/null 2>&1; sleep 4
tvnv() { adb shell am force-stop $PKG; sleep 1; adb logcat -c; mark "$1"; shift; adb shell am start -n $PKG/.tv.TvHomeActivity --es gfTestUrl "http://10.0.2.2:8000/embten.mkv" --es gfTestType movie "$@"; }
if [ "$P" = tel ]; then
  node --no-warnings cloudflare/contas/local.mjs 8002 $TK > $OUT/nuvem.txt 2>&1 & NUV=$!; sleep 2
  adb shell pm clear $PKG >/dev/null; adb logcat -c; mark "NUVEM-ENVIA"
  adb shell am start -n $PKG/.PlayerActivity --es url "http://10.0.2.2:8000/embten.mkv" --es gfTrFake 1 --es type movie --es id tt0000003 $NV
  for t in $(seq 1 30); do sleep 3; glog | grep -q 'tradução na conta:' && break; done
  adb shell am force-stop $PKG; sleep 2
  adb shell am start -n $PKG/.PlayerActivity --es url "http://10.0.2.2:8000/embten.mkv" --es gfTrFake 1 --es type movie --es id tt0000003 $NV
  sleep 30
  grep -q 'subtitlePut tt0000003 {"result":{"success":true' $OUT/nuvem.txt || { note "FALHA NUVEM: o telemóvel não enviou"; NVFAIL=1; }
  [ "$(grep -c subtitlePut $OUT/nuvem.txt)" = 1 ] || { note "FALHA NUVEM: enviou mais do que uma vez"; NVFAIL=1; }
else
  # o caso do utilizador: a TV abre sem legendas, o telemóvel traduz entretanto, a legenda aparece; sai, volta a entrar e continua lá
  node --no-warnings cloudflare/contas/local.mjs 8002 $TK > $OUT/nuvem.txt 2>&1 & NUV=$!; sleep 2
  tvnv NUVEM-TV --es gfTestSubs "''" --es gfTestId tt0000003 --es gfTrace 1 $NV
  for t in $(seq 1 15); do sleep 3; glog | grep -q 'legenda da conta: ainda não há' && break; done
  sed 's/ALFA/CONTA/' /tmp/video/a1.srt > /tmp/conta.srt
  python3 -c "import json,urllib.request as u; r=u.urlopen(u.Request('http://127.0.0.1:8002/api/subtitlePut',json.dumps({'authKey':'$TK','title':'tt0000003','lang':'pt','file':'','srt':open('/tmp/conta.srt').read()}).encode())); print(r.read())"
  for t in $(seq 1 30); do sleep 4; glog | grep -q 'legenda da conta: recebida' && break; done
  sleep 12; snap 40-nuvem-tv
  glog | grep -q 'legenda da conta: recebida' || { note "FALHA NUVEM: a TV aberta não recebeu a legenda feita entretanto"; NVFAIL=1; }
  glog | grep 'legenda do app: tempo' | tail -1 | grep -q CONTA || { note "FALHA NUVEM: a legenda não aparece no filme"; NVFAIL=1; }
  tvnv NUVEM-VOLTA --es gfTestSubs "''" --es gfTestId tt0000003 --es gfTrace 1 $NV
  sleep 45; snap 41-nuvem-volta
  glog | grep 'legenda do app: tempo' | tail -1 | grep -q CONTA || { note "FALHA NUVEM: ao voltar a entrar a legenda desapareceu"; NVFAIL=1; }
  pause; show_controls; click "Legendas"; sleep 1; snap 42-nuvem-menu; texts nvmenu
  grep -q "Deutsch" "$OUT/$(printf %02d $N)-$P-nvmenu.txt" && { note "FALHA NUVEM: o menu mostra alemão sem ninguém o pedir"; NVFAIL=1; }
  grep -q "English" "$OUT/$(printf %02d $N)-$P-nvmenu.txt" || { note "FALHA NUVEM: falta o inglês como segunda língua"; NVFAIL=1; }
  grep -q "Legenda traduzida" "$OUT/$(printf %02d $N)-$P-nvmenu.txt" || { note "FALHA NUVEM: não está no menu"; NVFAIL=1; }
  # com PT de um addon: não mexe na escolhida, fica só no menu
  tvnv NUVEM-COM-PT --es gfTestSubs http://10.0.2.2:8000/a2.srt --es gfTestId tt0000003 --es gfTrace 1 $NV
  sleep 45; snap 43-nuvem-com-pt
  glog | grep -q 'legenda da conta: recebida' || { note "FALHA NUVEM: com PT não a pôs no menu"; NVFAIL=1; }
  glog | grep 'legenda do app: tempo' | tail -1 | grep -q CHARLIE || { note "FALHA NUVEM: trocou a legenda que já estava"; NVFAIL=1; }
  # sem sessão: o filme abre na mesma
  tvnv NUVEM-SESSAO --es gfTestSubs "''" --es gfTestId tt0000003
  sleep 25; glog | grep -q 'legenda da conta: sem sessão' || { note "FALHA NUVEM: sem sessão não tratado"; NVFAIL=1; }
fi
glog | grep -E "legenda da conta|tradução na conta" | tee -a $LOG
adb logcat -d | grep -q "$TK" && adb logcat -d -s GabiFlixPlayer | grep -q "$TK" && { note "FALHA NUVEM: a chave apareceu no registo"; NVFAIL=1; }
kill $NUV 2>/dev/null
note "NUVEM falhas=$NVFAIL"

# ================= 8a-2. o vídeo é outro (outra série com o nome desta): avisa, não perde minutos a sincronizar e só traduz a inglesa do próprio vídeo =================
OVFAIL=0
launch outro.mkv outro-pt1.srt outro-pt2.srt outro-pt3.srt; mark "OUTRO"
for t in $(seq 1 25); do sleep 2; glog | grep -q VIDEO_OUTRO && break; done
snap 44-outro-aviso; texts outro
glog | grep -q VIDEO_OUTRO || { note "FALHA OUTRO: não deu pelo vídeo errado"; OVFAIL=1; }
grep -q "não batem com este vídeo" "$OUT/$(printf %02d $N)-$P-outro.txt" || { note "FALHA OUTRO: o aviso não está no ecrã"; OVFAIL=1; }
sleep 14; pause; show_controls; click "Legendas"; sleep 1
# na TV vai-se à coluna da direita e sobe-se até ao botão (a ajuda do click anda às voltas entre a lista e o ajuste manual)
[ "$P" = tv ] && { key DPAD_RIGHT; for t in 1 2 3 4; do [ "$(dump | python3 tools/android-subs-test/ui.py nav "Sincronizar automaticamente")" = HERE ] && break; key DPAD_UP; done; }
click "Sincronizar automaticamente"; sleep 2; snap 45-outro-sincronizar
glog | grep -q 'não analisa, o vídeo parece ser outro' || { note "FALHA OUTRO: foi sincronizar em vez de avisar"; OVFAIL=1; }
glog | sed -n '/=== OUTRO ===/,$p' | grep -q 'decisão=análise' && { note "FALHA OUTRO: analisou o áudio sozinho"; OVFAIL=1; }
if [ "$P" = tel ]; then
  adb shell am force-stop $PKG; sleep 1; adb logcat -c
  adb shell am start -n $PKG/.PlayerActivity --es url "http://10.0.2.2:8000/outro.mkv" --esa subs "http://10.0.2.2:8000/outro-pt1.srt,http://10.0.2.2:8000/outro-pt2.srt,http://10.0.2.2:8000/outro-pt3.srt" --es gfTrFake 1
  for t in $(seq 1 40); do sleep 3; glog | grep -qE 'tradução no aparelho: (faixa .* pronta|fim:)' && break; done
  sleep 3; snap 46-outro-traduzida; glog | grep -E 'tradução' | tail -12 | tee -a $LOG
  glog | grep -q 'pronta (fonte embutida' || { note "FALHA OUTRO: não traduziu a inglesa do próprio vídeo"; OVFAIL=1; }
fi
# com outras fontes: passa sozinha para o ficheiro que é mesmo o episódio (a 3.ª da lista; a 2.ª é outra cópia do errado) e a legenda portuguesa fica certa
python3 tools/android-subs-test/fontes-outro.py 8013 http://10.0.2.2:8000 >/dev/null 2>&1 & OVADD=$!; sleep 1
adb shell am force-stop $PKG; sleep 1; adb logcat -c; mark "OUTRO TROCA"
SB="http://10.0.2.2:8000/outro-pt1.srt,http://10.0.2.2:8000/outro-pt2.srt,http://10.0.2.2:8000/outro-pt3.srt"
X="--es gfBases '[{\"n\":\"fake\",\"b\":\"http://10.0.2.2:8013\"}]' --es gfMetaBase http://10.0.2.2:8013 --es gfSrcAddon fake --es gfSrcName Fake_2160p --es gfSrcFile Serie.S01E01.2160p.WEB-DL.mkv --es gfSrcTitle '6.5 GB' --es gfTrace 1"
if [ "$P" = tv ]; then adb shell "am start -n $PKG/.tv.TvHomeActivity --es gfTestUrl http://10.0.2.2:8000/outro.mkv --es gfTestSubs '$SB' --es gfTestType series --es gfTestId tt0000030:1:1 --es gfTestTitle 'Serie' $X"
else adb shell "am start -n $PKG/.PlayerActivity --es url http://10.0.2.2:8000/outro.mkv --esa subs '$SB' --es type series --es id tt0000030:1:1 --es title 'Serie' $X"; fi
for t in $(seq 1 30); do sleep 2; glog | grep -q "vídeo errado: trocando para" && break; done
sleep 25; snap 47-outro-trocada; texts trocada
glog | grep -E 'vídeo errado|VIDEO_OUTRO|legenda padrão|alinhamento:' | cut -c1-240 | tee -a $LOG
glog | grep -q "vídeo errado: trocando para .*S01E01.2160p.HMAX" || { note "FALHA OUTRO: não passou para o episódio certo"; OVFAIL=1; }
[ "$(glog | grep -c 'VIDEO_OUTRO')" = 1 ] || { note "FALHA OUTRO: depois da troca devia estar certo"; OVFAIL=1; }
glog | sed -n '/vídeo errado: trocando para/,$p' | grep -q 'legenda do app: .*Você não sabe' || { note "FALHA OUTRO: sem legenda portuguesa no ecrã depois da troca"; OVFAIL=1; }
kill $OVADD 2>/dev/null
note "OUTRO falhas=$OVFAIL"

# ================= 8b. os textos do leitor na língua da app (só no telemóvel: na TV é o mesmo leitor) =================
TXFAIL=0
if [ "$P" = tel ]; then
  adb root >/dev/null 2>&1; sleep 4
  textos() {   # língua, «Legendas», «Sincronizar», «Fechar», «Áudio»
    adb shell am force-stop $PKG; sleep 1; adb logcat -c; mark "TEXTOS-$1"
    adb shell am start -n $PKG/.PlayerActivity --es url "http://10.0.2.2:8000/embten.mkv" --es gfUiLang $1 --es gfTrFake 1
    sleep 25; pause; show_controls; snap "30-$1-comandos"; texts "$1-comandos"
    click "$2"; sleep 1; snap "31-$1-painel"; texts "$1-painel"
    grep -q "$4" "$OUT/$(printf %02d $N)-$P-$1-painel.txt" || { note "FALHA TEXTOS $1: o painel das legendas não está na língua"; TXFAIL=1; }
    grep -qE "Legendas|Fechar|Reportar|Sincronizar auto|Ajuste manual|Repor$" "$OUT/$(printf %02d $N)-$P-$1-painel.txt" && { note "FALHA TEXTOS $1: ficou português no painel"; TXFAIL=1; }
    click "$4"; click "$5"; sleep 1; snap "32-$1-audio"; texts "$1-audio"; adb shell input keyevent BACK; sleep 1
    adb logcat -d | grep -o "TEXTO SEM TRADUÇÃO: .*" | sort -u | tee "$OUT/textos-$1.txt"
    grep -vE "TRADUÇÃO: (FramePlay|English|Track|embten)" "$OUT/textos-$1.txt" | grep -q . && { note "FALHA TEXTOS $1: há textos por traduzir (textos-$1.txt)"; TXFAIL=1; }
    adb logcat -d | grep -q "FATAL EXCEPTION" && { note "FALHA TEXTOS $1: rebentou"; TXFAIL=1; }
  }
  textos en Subtitles Sync Close Audio
  textos de Untertitel Abgleichen Schließen Ton
  note "TEXTOS falhas=$TXFAIL"
fi
note "fim dos cenários do player"
adb logcat -d | grep -E "FATAL EXCEPTION|AndroidRuntime: |ANR in|has died" | grep -v "RuntimeInit\|boot image\|lock profiling\|Calling main\|Shutting down" | head -40 > $OUT/crash.txt
glog > $OUT/player-full.txt
adb logcat -d | grep -E "ActivityManager.*(PlayerActivity|Displayed)" | tail -40 > $OUT/am.txt

# ================= 9. celular: site dentro do app (WebView), Voltar =================
if [ "$P" = tel ]; then
  adb shell am force-stop $PKG
  adb shell monkey -p $PKG -c android.intent.category.LAUNCHER 1; sleep 20; snap 19-webview
  adb shell settings put system user_rotation 1; sleep 4; snap 20-webview-gira
  adb shell settings put system user_rotation 0; sleep 3
  adb shell input keyevent BACK; sleep 2; snap 21-webview-voltar
  adb shell dumpsys activity activities | grep -m2 mResumedActivity >> $LOG
  adb logcat -d | grep -E "FATAL EXCEPTION" | head >> $OUT/crash.txt
fi
exit $(( ${OVFAIL:-0} + ${NVFAIL:-0} + ${TXFAIL:-0} + ${TRFAIL:-0} + ${ENFAIL:-0} + ${VFFAIL:-0} + ${NXFAIL:-0} + ${ABFAIL:-0} + ${MEMFAIL:-0} + ${ALFAIL:-0} + ${MOTFAIL:-0} + ${SOLFAIL:-0} + ${ARRFAIL:-0} + ${LENFAIL:-0} + ${BUFFAIL:-0} + ${PFFAIL:-0} ))
