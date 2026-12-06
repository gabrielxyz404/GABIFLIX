#!/bin/bash
# Bancada do motor de legendas v2 (celular e TV, emulador x86): ESPERA DE PRODUÇÃO (sem gfAudioStartSec), tempos desde o 1.º quadro e erro final a ±150 ms.
# Uso: android-v2.sh <tel|tv> <apk> <antes|depois> <grupo: g1|g2|g3>
# g1: S1 deslocada +3 s | S2 já certa | S3 errada + candidata certa | S4 25 fps + 4 s
# g2: S5 hash coincidente (certa) | S5b hash coincidente deslocada | S6 rede lenta e bitrate alto (servidor que imita o debrid) | S7 rebuffer | S8 saltos do utilizador
# g3: cache (2.ª abertura) | arranque do filme (6 rodadas alternadas antes/depois) | sonda do comprimento das janelas
# Material em /tmp/media (8000 normal; 8002 lento.py com redirecionamento e latência). Nunca publica nada; nenhuma URL de addon com chave.
PKG=io.github.gabrielxyz404.gabiflix
P=${1:-tel}; APK=${2}; V=${3:-depois}; G=${4:-g1}
OUT=shots; mkdir -p $OUT
CERTA=/tmp/media/certa.srt
WA=http://10.0.2.2:8000
WL=http://10.0.2.2:8002
FAIL=0
: > $OUT/passos.txt; : > $OUT/conferencia.txt; : > $OUT/tabela.txt
note() { echo "$(date +%s) $*" | tee -a $OUT/passos.txt; }
adb install -r "$APK" >/dev/null 2>&1 || adb install -r "$APK"
[ "$P" = tel ] && { adb shell wm size 1080x2400; adb shell wm density 420; }
adb root >/dev/null 2>&1; sleep 3
adb logcat -G 16M >/dev/null 2>&1
{ echo "perfil=$P versao=$V grupo=$G"; adb shell getprop ro.product.cpu.abi; adb shell nproc; adb shell grep MemTotal /proc/meminfo; } 2>&1 | tr -d '\r' > $OUT/aparelho.txt
glog() { adb logcat -v epoch -d -s GabiFlixPlayer 2>/dev/null | grep -v "^---"; }
RX() { adb shell am broadcast -a io.github.gabrielxyz404.gabiflix.TEST -p $PKG --es cmd "$1" --es val "$2" >/dev/null 2>&1; sleep 1; }
snap() { adb exec-out screencap -p > "$OUT/$1.png"; }
launchv() {  # $1 nome, $2 base, $3 video, $4 lista de legendas, resto extras (SEM gfAudioStartSec: a espera de produção)
  local name=$1 base=$2 video=$3 list=$4; shift 4
  local surl=""; for f in ${list//,/ }; do surl="$surl,$WA/$f"; done; surl=${surl#,}
  if [ "$CLEAR" != 0 ]; then adb shell am force-stop $PKG; sleep 1; adb shell pm clear $PKG >/dev/null 2>&1; sleep 2; else adb shell am force-stop $PKG; sleep 2; fi
  adb logcat -c
  note "=== $name: $video legendas=$list ($*)"
  T_LAUNCH=$(date +%s.%N)
  if [ "$P" = tel ]; then adb shell am start -n $PKG/.PlayerActivity --es url "$base/$video" --esa subs "$surl" "$@"
  else adb shell am start -n $PKG/.tv.TvHomeActivity --es gfTestUrl "$base/$video" --es gfTestSubs "$surl" "$@"; fi
}
ttff_ep() {  # epoch do 1.º quadro (a primeira linha pos > 0)
  for i in $(seq 1 90); do
    L=$(glog | grep -E " pos [1-9][0-9]* " | head -1)
    [ -n "$L" ] && { echo "$L" | awk '{print $1}'; return; }
    sleep 1
  done
  echo 0
}
RES_RE='AUDIOSYNC (aplicado|a legenda já estava certa|o áudio não tem certeza|legenda trocada pelo áudio|resultado:)'
cenario() {  # $1 nome, $2 base, $3 video, $4 legendas, $5 espera máxima (s), $6 "mexer" (0 = não pode mexer), resto extras
  local name=$1 base=$2 video=$3 list=$4 maxw=$5 touch=$6; shift 6
  launchv "$name" "$base" "$video" "$list" --es gfRx 1 --es gfNoReport true --es gfSeekSec 300 --es gfTrace 1 "$@"
  local TF=$(ttff_ep)
  note "$name: 1.º quadro em $TF (lançamento $T_LAUNCH)"
  # foto de contraste durante a análise (4 s depois de "começando"): antes = indicador "a acertar legendas…" na tela; depois = nada na tela
  if [ "$name" = S1-deslocada ] || [ "$name" = S2-ja-certa ]; then
    for i in $(seq 1 40); do glog | grep -q "AUDIOSYNC começando" && break; sleep 1; done
    sleep 4; snap "$P-$V-durante-analise-$name"
  fi
  local R=0
  local SNAPPED=0
  for i in $(seq 1 $maxw); do
    GL=$(glog)
    # a nota "Legendas acertadas": foto logo que aparece (só dura ~2,5 s); só na versão nova, no 1.º cenário deslocado de cada grupo
    if [ "$V" = depois ] && [ "$SNAPPED" = 0 ] && [ "$touch" = 1 ] && echo "$GL" | grep -q "nota Legendas acertadas: visível"; then snap "$P-$V-nota-legendas-acertadas-$name"; SNAPPED=1; fi
    R=$(echo "$GL" | grep -E "$RES_RE" | head -1 | awk '{print $1}'); [ -n "$R" ] && break; R=0; sleep 1
  done
  # a nota ainda pode aparecer logo depois do resultado (a correção é aplicada antes do registo "resultado")
  if [ "$V" = depois ] && [ "$SNAPPED" = 0 ] && [ "$touch" = 1 ] && [ "$R" != 0 ]; then
    for i in 1 2 3 4 5 6; do glog | grep -q "nota Legendas acertadas: visível" && { snap "$P-$V-nota-legendas-acertadas-$name"; break; }; sleep 0.5; done
  fi
  [ "$R" = 0 ] && note "$name: SEM RESULTADO em ${maxw} s"
  sleep 20
  glog > "$OUT/log-$P-$V-$name.txt"
  local TP=$(python3 -c "print(round(float('$R')-float('$TF'),1) if '$R'!='0' and '$TF'!='0' else -1)")
  local PERD=$(grep -o "quadros_perdidos=[0-9?-]*" "$OUT/log-$P-$V-$name.txt" | tail -1)
  local MEX=$(grep -c -E "AUDIOSYNC aplicado" "$OUT/log-$P-$V-$name.txt")
  local FIN=$(python3 -c "print(float('$R')+3 if '$R'!='0' else float('$TF')+60)")
  local ER=$(python3 tools/sincronizar/android-erro.py "$OUT/log-$P-$V-$name.txt" $CERTA --ttff $TF --final-depois $FIN --nome $name)
  local ER0=$(python3 tools/sincronizar/android-erro.py "$OUT/log-$P-$V-$name.txt" $CERTA --ttff $TF --nome "$name-total")
  local ORI=$(grep -o "origem=[a-z_]*" "$OUT/log-$P-$V-$name.txt" | tail -1)
  echo "$name perfil=$P versao=$V t_resultado_s=$TP $ORI mexeu=$MEX $PERD | final: $ER | desde_o_inicio: $ER0" | tee -a $OUT/tabela.txt $OUT/conferencia.txt
  if [ "$touch" = 0 ] && [ "$MEX" != 0 ]; then note "FALHA: $name mexeu numa legenda certa"; echo "certa_mexida_$name=1" >> $OUT/conferencia.txt; [ "$V" = depois ] && FAIL=1; fi
  snap "$P-$V-$name"
  if [ "$V" = depois ]; then   # a nota breve: nunca visível numa legenda certa; uma só vez, <= 3 s depois da correção, numa deslocada
    case "$name" in
      S2-ja-certa|S5-hash-certa) MODO=certa ;;
      S1-deslocada|S5b-hash-deslocada) MODO=desloc ;;
      *) MODO=info ;;
    esac
    python3 tools/sincronizar/nota-indicador.py "$OUT/log-$P-$V-$name.txt" $MODO --nome "$name" | tee -a $OUT/conferencia.txt $OUT/nota.txt || { note "FALHA: nota 'Legendas acertadas' em $name"; FAIL=1; }
  fi
  if [ "$V" = depois ] && [ "$name" = S1-deslocada ]; then   # ajuste manual de ±0,1 s guardado por título: abre o painel, +0,1 s duas vezes e captura
    RX painel 1; sleep 2; snap "$P-$V-painel-legendas"
    RX delay 100; sleep 1; snap "$P-$V-ajuste-mais-0,1s"
    RX delay 200; sleep 1; snap "$P-$V-ajuste-mais-0,2s"
    glog | grep -E "atraso|SUBDELAY|ajuste" | tail -5 >> $OUT/passos.txt
  fi
  [ -n "$(adb shell pidof $PKG | tr -d '\r')" ] || { note "FALHA: app morreu em $name"; FAIL=1; }
}

if [ "$G" = g1 ]; then
  cenario S1-deslocada $WA film.mkv "sub3.srt" 420 1
  cenario S2-ja-certa $WA film.mkv "certa.srt" 200 0
  cenario S3-errada-e-certa $WA film.mkv "wrong1.srt,sub3.srt" 420 1
  cenario S4-25fps $WA film.mkv "sub25.srt" 420 1
fi
if [ "$G" = g2 ]; then
  cenario S5-hash-certa $WA film.mkv "certa.srt" 200 0 --es gfTestHash 1
  cenario S5b-hash-deslocada $WA film.mkv "sub3.srt" 420 1 --es gfTestHash 1
  cenario S6-rede-lenta-bitrate-alto $WL film.mkv "sub3.srt" 600 1
  cenario S7-rebuffer http://10.0.2.2:8001 film.mkv "sub3.srt" 420 1
  # S8: saltos do utilizador durante a análise
  cenario S8-saltos $WA film.mkv "sub3.srt" 420 1 --es gfOvScript "seek:900@6000+seek:1500@14000+seek:300@22000"
fi
if [ "$G" = gn ]; then   # só a prova da nota "Legendas acertadas": deslocada, já certa, hash certa e hash deslocada
  cenario S1-deslocada $WA film.mkv "sub3.srt" 420 1
  cenario S2-ja-certa $WA film.mkv "certa.srt" 200 0
  cenario S5-hash-certa $WA film.mkv "certa.srt" 200 0 --es gfTestHash 1
  cenario S5b-hash-deslocada $WA film.mkv "sub3.srt" 420 1 --es gfTestHash 1
fi
if [ "$G" = g3 ]; then
  CLEAR=1 cenario C1-primeira-abertura $WA film.mkv "sub3.srt" 420 1
  CLEAR=0 cenario C2-segunda-abertura $WA film.mkv "sub3.srt" 120 1
  CLEAR=1
  if [ "$V" = depois ] && [ -f /tmp/apk-antes/teste.apk ]; then
    : > $OUT/ttff-T.txt
    for r in 1 2 3 4 5 6; do
      for which in antes depois; do
        if [ $which = antes ]; then APKX=/tmp/apk-main/teste.apk; else APKX=/tmp/apk/teste.apk; fi
        adb install -r -d $APKX >/dev/null 2>&1 || { adb uninstall $PKG >/dev/null 2>&1; adb install $APKX >/dev/null 2>&1; }
        launchv T-$which-$r $WA film.mkv "wrong1.srt,sub25.srt" --es gfRx 1 --es gfNoReport true --es gfTrace 1
        TF=$(ttff_ep); echo "$which $r $(python3 -c "print(round(float('$TF')-float('$T_LAUNCH'),2))")" >> $OUT/ttff-T.txt
        sleep 8
        adb logcat -d | grep -E "GFPERF.*(Vout|primeiro quadro)" | tail -1 >> $OUT/ttff-T-gfperf.txt
        L=$(glog | grep -o "perdidos=[0-9]*" | tail -1)
      done
    done
    python3 - <<'PY' | tee -a $OUT/conferencia.txt
import statistics
d = {"antes": [], "depois": []}
for l in open("shots/ttff-T.txt"):
    w, r, t = l.split(); d[w].append(float(t))
for w in d:
    v = sorted(d[w]); print("arranque_%s n=%d mediana=%.2f s min=%.2f max=%.2f" % (w, len(v), statistics.median(v), v[0], v[-1]))
PY
  fi
fi
adb logcat -d | grep -E "FATAL EXCEPTION|ANR in|Fatal signal" | head -20 > $OUT/crash.txt
NC=$(wc -l < $OUT/crash.txt | tr -d ' '); echo "quedas=$NC" >> $OUT/conferencia.txt
[ "$NC" = 0 ] || FAIL=1
echo "falha=$FAIL" > $OUT/fim.txt
cat $OUT/tabela.txt $OUT/fim.txt
exit 0
