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
      if [ "$d" = HERE ]; then adb shell input keyevent DPAD_CENTER; note "TV: OK em '$1' após $t passos"; sleep 1; return; fi
      if [ "$d" = NONE ]; then show_controls; continue; fi
      adb shell input keyevent $d; sleep 0.6
    done
    note "TV: NÃO CHEGUEI em '$1'"
  fi
  sleep 1
}
texts() { dump | python3 tools/android-subs-test/ui.py texts > "$OUT/$(printf %02d $N)-$P-$1.txt"; }
wait_ready() { sleep ${1:-35}; }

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

  # (iii) a fonte está morta ao abrir: o leitor não se fecha sozinho
  adb shell am force-stop $PKG; sleep 1; adb logcat -c; mark "FONTE-MORTA"
  adb shell am start -n $PKG/.PlayerActivity --es url "http://10.0.2.2:8000/nao-existe.mkv"
  sleep 45; snap 13i-fonte-morta
  glog | grep -E "recuperação|ciclo: finish" | tee -a $LOG | tee $OUT/fonte-morta-log.txt
  adb shell dumpsys activity activities | grep -m1 -E "mResumedActivity|ResumedActivity" | grep -q PlayerActivity || { note "FALHA FONTE MORTA: o leitor fechou-se"; ENFAIL=1; }
  note "INGLES falhas=$ENFAIL"
fi

# ================= 6d. a tradução passa do telemóvel para a TV (o servidor verdadeiro, a correr no computador) =================
NVFAIL=0
TK=$(printf 'a%.0s' $(seq 1 64))
adb root >/dev/null 2>&1; sleep 4
if [ "$P" = tel ]; then
  node tools/servidor/local.mjs 8002 $TK > $OUT/nuvem.txt 2>&1 & NUV=$!; sleep 2
  adb shell pm clear $PKG >/dev/null; adb logcat -c; mark "NUVEM-ENVIA"
  adb shell am start -n $PKG/.PlayerActivity --es url "http://10.0.2.2:8000/embten.mkv" --es gfTrFake 1 --es type movie --es id tt0000003 --es gfNuvem http://10.0.2.2:8002 --es gfNuvemToken $TK
  for t in $(seq 1 30); do sleep 3; glog | grep -q 'legenda para a TV:' && break; done
  adb shell am force-stop $PKG; sleep 2
  adb shell am start -n $PKG/.PlayerActivity --es url "http://10.0.2.2:8000/embten.mkv" --es gfTrFake 1 --es type movie --es id tt0000003 --es gfNuvem http://10.0.2.2:8002 --es gfNuvemToken $TK
  sleep 30
  grep -q 'PUT /legenda/tt0000003 204' $OUT/nuvem.txt || { note "FALHA NUVEM: o telemóvel não enviou"; NVFAIL=1; }
  [ "$(grep -c PUT $OUT/nuvem.txt)" = 1 ] || { note "FALHA NUVEM: enviou mais do que uma vez"; NVFAIL=1; }
else
  node tools/servidor/local.mjs 8002 $TK tt0000003=/tmp/video/a1.srt > $OUT/nuvem.txt 2>&1 & NUV=$!; sleep 2
  # sem PT: entra e liga-se
  adb shell am force-stop $PKG; sleep 1; adb logcat -c; mark "NUVEM-TV"
  adb shell am start -n $PKG/.tv.TvHomeActivity --es gfTestUrl "http://10.0.2.2:8000/embten.mkv" --es gfTestSubs "''" --es gfTestType movie --es gfTestId tt0000003 --es gfTrace 1 --es gfNuvem http://10.0.2.2:8002 --es gfNuvemToken $TK
  for t in $(seq 1 24); do sleep 4; glog | grep -q 'legenda do telemóvel: faixa pronta' && break; done
  sleep 12; snap 13p-nuvem-tv
  glog | grep -q 'legenda do telemóvel: faixa pronta$' || { note "FALHA NUVEM: a TV não recebeu a legenda"; NVFAIL=1; }
  glog | grep -oE 'pos [0-9]+ spu=-?[0-9]+' | tail -1 | grep -q 'spu=-1$' && { note "FALHA NUVEM: a legenda não ficou ligada"; NVFAIL=1; }
  pause; show_controls; click "Legendas"; sleep 1; snap 13q-nuvem-menu; texts nvmenu
  grep -q "traduzida no telemóvel" "$OUT/$(printf %02d $N)-$P-nvmenu.txt" || { note "FALHA NUVEM: não está no menu"; NVFAIL=1; }
  # com PT: não mexe na escolhida, fica só no menu
  adb shell am force-stop $PKG; sleep 1; adb logcat -c; mark "NUVEM-COM-PT"
  adb shell am start -n $PKG/.tv.TvHomeActivity --es gfTestUrl "http://10.0.2.2:8000/embten.mkv" --es gfTestSubs http://10.0.2.2:8000/a2.srt --es gfTestType movie --es gfTestId tt0000003 --es gfNuvem http://10.0.2.2:8002 --es gfNuvemToken $TK
  sleep 40; snap 13r-nuvem-com-pt
  glog | sed -n '/=== NUVEM-COM-PT/,$p' > $OUT/nuvem-com-pt.txt
  grep -q 'legenda do telemóvel: faixa pronta (já há PT' $OUT/nuvem-com-pt.txt || { note "FALHA NUVEM: com PT devia ficar só no menu"; NVFAIL=1; }
  grep 'legenda do app: tempo' $OUT/nuvem-com-pt.txt | tail -1 | grep -q CHARLIE || { note "FALHA NUVEM: trocou a legenda que já estava"; NVFAIL=1; }
  # título que o telemóvel ainda não traduziu, e sem sessão: o filme abre na mesma
  adb shell am force-stop $PKG; sleep 1; adb logcat -c; mark "NUVEM-SEM"
  adb shell am start -n $PKG/.tv.TvHomeActivity --es gfTestUrl "http://10.0.2.2:8000/embten.mkv" --es gfTestSubs "''" --es gfTestType movie --es gfTestId tt0000009 --es gfNuvem http://10.0.2.2:8002 --es gfNuvemToken $TK
  sleep 25; glog | sed -n '/=== NUVEM-SEM/,$p' | grep -q 'legenda do telemóvel: ainda não há' || { note "FALHA NUVEM: 404 não tratado"; NVFAIL=1; }
  adb shell am force-stop $PKG; sleep 1; adb logcat -c; mark "NUVEM-SESSAO"
  adb shell am start -n $PKG/.tv.TvHomeActivity --es gfTestUrl "http://10.0.2.2:8000/embten.mkv" --es gfTestSubs "''" --es gfTestType movie --es gfTestId tt0000003
  sleep 25; glog | sed -n '/=== NUVEM-SESSAO/,$p' | grep -q 'legenda do telemóvel: sem sessão' || { note "FALHA NUVEM: sem sessão não tratado"; NVFAIL=1; }
fi
glog | grep -E "legenda do telemóvel|legenda para a TV" | tee -a $LOG
glog | grep -q "$TK" && { note "FALHA NUVEM: o token apareceu no registo"; NVFAIL=1; }
kill $NUV 2>/dev/null
note "NUVEM falhas=$NVFAIL"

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
exit $(( ${TRFAIL:-0} + ${ENFAIL:-0} + ${NVFAIL:-0} ))
