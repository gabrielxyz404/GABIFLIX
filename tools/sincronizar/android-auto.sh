#!/bin/bash
# Prova do MOTOR AUTOMÁTICO (zero toques) do player do Android (celular e TV) num emulador x86 (adb já ligado).
# Uso: android-prova.sh <tel|tv> <apk> <antes|depois>
# Material em /tmp/media (servido por tools/audio-integra/server.py: 8000 normal, 8001 trava as leituras longe do começo): ~90 min de um filme de domínio público
# a 23,976 fps (film.mkv), a legenda PT certa deformada para 25 fps + 4 s (sub25.srt) como legenda externa, a MESMA legenda embutida como faixa do MKV
# (film-emb.mkv), um vídeo só com música (musica.mkv, sem fala). Verdade-de-campo: certa.srt (alinhada ao áudio pelo alass).
# Cenários: 1 externa (antes/depois/segundo toque/toque durante a análise), 2 externa com a análise automática a correr quando se toca, 3 embutida,
# 4 sem fala (mensagem clara + ajuste manual), 5 rede travada (tempo limite).
# As fotos e os registros ficam em shots/. Nunca publica nada.
PKG=io.github.gabrielxyz404.gabiflix
P=${1:-tel}; APK=${2:-android/app/build/outputs/apk/release/app-release.apk}; V=${3:-depois}
OUT=shots; mkdir -p $OUT
UI=tools/android-subs-test/ui.py
CERTA=/tmp/media/certa.srt
BASE=http://10.0.2.2:8000
SLOW=http://10.0.2.2:8001
W=2400; [ "$P" = tv ] && W=1920; H=1080
FAIL=0
N=0
: > $OUT/passos.txt; : > $OUT/conferencia.txt
note() { echo "$(date +%s) $*" | tee -a $OUT/passos.txt; }
adb install -r "$APK" >/dev/null 2>&1 || adb install -r "$APK"
[ "$P" = tel ] && { adb shell wm size 1080x2400; adb shell wm density 420; }
adb shell wm size > $OUT/wm.txt
adb root >/dev/null 2>&1; sleep 3
adb logcat -G 16M >/dev/null 2>&1
{ echo "perfil=$P versao=$V"; adb shell getprop ro.product.cpu.abi; adb shell getprop ro.build.version.release; adb shell nproc; adb shell grep MemTotal /proc/meminfo; adb shell cat /proc/uptime; ls -la /tmp/media; } 2>&1 | tr -d '\r' > $OUT/aparelho.txt

dump() { adb shell uiautomator dump /sdcard/u.xml >/dev/null 2>&1; adb shell cat /sdcard/u.xml 2>/dev/null; }
snap() { N=$((N+1)); sleep "${2:-0.5}"; adb exec-out screencap -p > "$OUT/$(printf %02d $N)-$P-$V-$1.png"; note "foto $(printf %02d $N) $1"; }
texts() { dump | python3 $UI texts > "$OUT/$P-$V-$1.txt"; }
key() { for k in "$@"; do adb shell input keyevent $k; sleep 0.7; done; }
pause_v() { adb shell input keyevent KEYCODE_MEDIA_PAUSE; sleep 1; }
play_v() { adb shell input keyevent KEYCODE_MEDIA_PLAY; sleep 1; }
RX() { adb shell am broadcast -a io.github.gabrielxyz404.gabiflix.TEST -p $PKG --es cmd "$1" --es val "$2" >/dev/null 2>&1; sleep 1; }
glog() { adb logcat -v epoch -d -s GabiFlixPlayer 2>/dev/null | grep -v "^---"; }
save() { glog > "$OUT/log-$P-$V-$1.txt"; }

show_controls() { if [ "$P" = tel ]; then xy=$(dump | python3 $UI xy "Voltar"); [ -z "$xy" ] && adb shell input tap $((W/2)) $((H/3)); else key DPAD_DOWN; fi; sleep 1; }
open_subs() { if [ "$P" = tel ]; then click "Legendas"; else key DPAD_DOWN DPAD_DOWN DPAD_CENTER; sleep 1; fi; }
click() {
  if [ "$P" = tel ]; then
    for t in 1 2 3; do xy=$(dump | python3 $UI xy "$1"); [ -n "$xy" ] && break; show_controls; done
    [ -n "$xy" ] && adb shell input tap $xy || echo "NAO ACHEI: $1" >> $OUT/passos.txt
  else
    for t in $(seq 1 14); do
      d=$(dump | python3 $UI nav "$1")
      if [ "$d" = HERE ]; then adb shell input keyevent DPAD_CENTER; sleep 1; return; fi
      if [ "$d" = NONE ]; then show_controls; continue; fi
      adb shell input keyevent $d; sleep 0.7
    done
    echo "TV: NAO CHEGUEI em '$1'" >> $OUT/passos.txt
  fi
  sleep 1
}
# toque de verdade no botão do painel de legendas (o mesmo caminho do usuário)
# TV: o foco começa na legenda atual (a lista pode ter 3 linhas): anda para a direita/cima até o foco estar no botão
click_auto() {
  if [ "$P" = tel ]; then click "Sincronizar automaticamente"; return; fi
  for t in $(seq 1 12); do
    f=$(dump | python3 $UI focus)
    if [ "$f" = "Sincronizar automaticamente" ]; then adb shell input keyevent DPAD_CENTER; sleep 1; return; fi
    if [ $((t % 2)) = 1 ]; then adb shell input keyevent DPAD_RIGHT; else adb shell input keyevent DPAD_UP; fi
    sleep 0.7
  done
  echo "TV: NAO CHEGUEI em 'Sincronizar automaticamente' (foco: $f)" >> $OUT/passos.txt
  click "Sincronizar automaticamente"
}
tap_sync() { pause_v; show_controls; open_subs; sleep 1.5; texts "$1-painel"; click_auto; play_v; }

# a resposta ao toque: o aviso na tela (versão nova) ou o registro da sincronização (a antiga nem sempre mostra aviso)
RES_RE='AVISO na tela: (Legenda sincronizada|Legenda acertada|Legenda já estava certa|Já estava certa|Não consegui|Ajuste manual feito|A legenda mudou)|sincronização automática: status='
nres() { glog | grep -c -E "$RES_RE"; }
markres() { RESBASE=$(nres); }
waitres() {  # $1 = segundos; espera uma resposta NOVA ao toque (depois de markres)
  local n=$(( $1 / 3 ))
  for i in $(seq 1 $n); do [ "$(nres)" -gt "$RESBASE" ] && return 0; sleep 3; done
  note "TEMPO ESGOTADO esperando a resposta ao toque ($1 s)"; return 1
}
waitlog() {  # $1 = padrão, $2 = segundos
  local n=$(( $2 / 2 ))
  for i in $(seq 1 $n); do glog | grep -q -E "$1" && return 0; sleep 2; done
  note "TEMPO ESGOTADO esperando: $1"; return 1
}
lastep() { glog | grep -E "$1" | tail -1 | awk '{print $1}'; }
launch() {  # $1 = nome, $2 = vídeo, $3 = legenda externa ("none" = nenhuma), $4 = base, resto = extras "--es chave valor"
  local name=$1 video=$2 sub=$3 base=$4; shift 4
  adb shell am force-stop $PKG; sleep 1; adb shell pm clear $PKG >/dev/null 2>&1; sleep 2
  adb logcat -c
  local surl="none"; [ "$sub" != none ] && surl="$base/$sub"
  note "=== $name: $video legenda=$sub base=$base ($*) uptime=$(adb shell cat /proc/uptime | tr -d '\r' | cut -d' ' -f1)"
  if [ "$P" = tel ]; then adb shell am start -n $PKG/.PlayerActivity --es url "$base/$video" --esa subs "$surl" "$@"
  else adb shell am start -n $PKG/.tv.TvHomeActivity --es gfTestUrl "$base/$video" --es gfTestSubs "$surl" "$@"; fi
}
alive() { if [ -n "$(adb shell pidof $PKG | tr -d '\r')" ]; then note "app vivo ($1)"; else note "FALHA: o app não está rodando ($1)"; FAIL=1; fi; }
check() {  # $1 = nome, $2 = log, $3 = depois (epoch), resto = opções do android-check.py
  local nome=$1 lg=$2 dep=$3; shift 3
  python3 tools/sincronizar/android-check.py "$lg" "$CERTA" --depois "$dep" --nome "$nome" "$@" | tee -a $OUT/conferencia.txt
  return ${PIPESTATUS[0]}
}
seeks() {  # $1 = prefixo das fotos, resto = posições em segundos
  local pre=$1; shift
  for pos in "$@"; do RX seek $pos; sleep 15; RX estado; snap "$pre-$((pos / 60))min" 0.3; done
}

# ------------------------------------------------------------------ motor automático: várias legendas PT, SEM nenhum toque
WA=http://10.0.2.2:8000
launch2() {  # $1 = nome, $2 = lista de legendas (arquivos em /tmp/media separados por vírgula), resto = extras
  local name=$1 list=$2; shift 2
  local surl=""; for f in ${list//,/ }; do surl="$surl,$WA/$f"; done; surl=${surl#,}
  adb shell am force-stop $PKG; sleep 1; adb shell pm clear $PKG >/dev/null 2>&1; sleep 2
  adb logcat -c
  note "=== $name: film.mkv legendas=$list ($*) uptime=$(adb shell cat /proc/uptime | tr -d '\r' | cut -d' ' -f1)"
  T_LAUNCH=$(date +%s.%N)
  if [ "$P" = tel ]; then adb shell am start -n $PKG/.PlayerActivity --es url "$WA/film.mkv" --esa subs "$surl" "$@"
  else adb shell am start -n $PKG/.tv.TvHomeActivity --es gfTestUrl "$WA/film.mkv" --es gfTestSubs "$surl" "$@"; fi
}
# tempo até o primeiro quadro (o relógio do filme sai de 0): a primeira linha "pos <t>" com t > 0 (gfTrace, a cada 400 ms) menos o instante do início
ttff() {
  for i in $(seq 1 60); do
    L=$(adb logcat -v epoch -d -s GabiFlixPlayer | grep -E " pos [1-9][0-9]* " | head -1)
    [ -n "$L" ] && { E=$(echo "$L" | awk '{print $1}'); echo "$E - $T_LAUNCH" | bc -l | awk '{printf "%.1f", $1}'; return; }
    sleep 1
  done
  echo "nan"
}
cpu_pss() {  # $1 = rótulo; 3 janelas de 15 s de CPU (jiffies) e a memória, com a análise automática a correr
  local pid=$(adb shell pidof $PKG | tr -d '\r'); [ -z "$pid" ] && { note "perf $1: sem processo"; return; }
  adb shell dumpsys gfxinfo $PKG reset >/dev/null 2>&1
  local a=$(adb shell cat /proc/$pid/stat | awk '{print $14+$15}'); sleep 15
  local b=$(adb shell cat /proc/$pid/stat | awk '{print $14+$15}'); sleep 15
  local c=$(adb shell cat /proc/$pid/stat | awk '{print $14+$15}')
  local pss=$(adb shell dumpsys meminfo $PKG | grep -E "TOTAL PSS|TOTAL  " | head -1 | tr -s ' ')
  local th=$(adb shell ls /proc/$pid/task | wc -l)
  adb shell dumpsys gfxinfo $PKG | grep -E "Total frames rendered|Janky frames|90th percentile|95th percentile|99th percentile" | tr -d '\r' > $OUT/gfx-$P-$V-$1.txt
  note "perf $1: cpu_jiffies_15s=$((b-a)),$((c-b)) threads=$th meminfo: $pss"
  echo "perf_$1 cpu15=$((b-a)),$((c-b)) threads=$th $pss $(tr '\n' ' ' < $OUT/gfx-$P-$V-$1.txt)" >> $OUT/conferencia.txt
}
swep() { glog | grep -E "AUDIOSYNC aplicado|AVISO na tela: (Mudei para|Legenda ajustada|Legenda sincronizada|Legenda a desviar)" | head -1 | awk '{print int($1)+4}'; }
notices() { glog | grep -E "AVISO na tela|AUDIOSYNC (GATILHO|resultado|aplicado|troca|alternativa|marcas|legenda:)|ranking das legendas|#[0-9]+ fim=|escolhida|candidata|segunda tentativa|referência de tempo|sem referência" | cut -c1-300; }

# --- A) a 1ª é de outro filme, a 2ª de outro filme, a 3ª é a certa (25 fps + 4 s): tem de acabar na certa sincronizada, SEM tocar em nada
launch2 A-errada-primeiro "wrong1.srt,wrong2.srt,sub25.srt" --es gfRx 1 --es gfAudioStartSec 3 --es gfNoReport true --es gfSeekSec 300 --es gfTrace 1
TT=$(ttff); note "ttff A: ${TT} s"; echo "ttff_A=${TT}" >> $OUT/conferencia.txt
waitlog "AUDIOSYNC legenda ativa:" 180 || FAIL=1
sleep 20
snap A-1-quase-no-inicio 0.3
cpu_pss A-analise
if [ "$V" = depois ]; then waitlog "AUDIOSYNC aplicado|AVISO na tela: (Mudei para|Legenda ajustada|Legenda sincronizada|Legenda a desviar)" 420 && note "ok: o motor trocou/ajustou sozinho" || { note "FALHA: o motor não trocou nem ajustou sozinho"; FAIL=1; }
else sleep 240; fi
sleep 4
snap A-2-aviso-discreto 0.2
texts A-aviso
RXT=$(date +%s)
sleep 12
snap A-3-depois 0.5
seeks A-4 1800 3600 5100
save A
notices > $OUT/avisos-A.txt
check "A (zero toques, 1ª e 2ª erradas)" "$OUT/log-$P-$V-A.txt" "$(swep || echo 0)" --apos-salto 6 || { note "FALHA: depois do motor, as linhas não batem com a fala (A)"; [ "$V" = depois ] && FAIL=1; }
alive A

# --- B) a 1ª é a certa só deslocada (+3 s), a 2ª errada: acerta a ativa sozinho (zero toques)
launch2 B-deslocada "sub3.srt,wrong1.srt" --es gfRx 1 --es gfAudioStartSec 3 --es gfNoReport true --es gfSeekSec 300 --es gfTrace 1
TT=$(ttff); note "ttff B: ${TT} s"; echo "ttff_B=${TT}" >> $OUT/conferencia.txt
waitlog "AUDIOSYNC legenda ativa:" 180 || FAIL=1
if [ "$V" = depois ]; then waitlog "AUDIOSYNC aplicado|AVISO na tela: (Legenda sincronizada|Legenda ajustada|Mudei para|Legenda a desviar)" 420 || { note "FALHA: B não acertou sozinho"; FAIL=1; }; else sleep 200; fi
sleep 10
snap B-1-depois 0.5
seeks B-2 1800 3600
save B
notices > $OUT/avisos-B.txt
check "B (zero toques, +3 s)" "$OUT/log-$P-$V-B.txt" "$(swep || echo 0)" --apos-salto 6 || { note "FALHA: as linhas não batem (B)"; [ "$V" = depois ] && FAIL=1; }
alive B

# --- C) só legendas de outro filme: NÃO pode aplicar nada (nenhum aceite falso); continua mostrando a melhor ordenada
launch2 C-so-erradas "wrong1.srt,wrong2.srt" --es gfRx 1 --es gfAudioStartSec 3 --es gfNoReport true --es gfSeekSec 300 --es gfTrace 1
TT=$(ttff); echo "ttff_C=${TT}" >> $OUT/conferencia.txt
waitlog "AUDIOSYNC legenda ativa:" 180 || FAIL=1
sleep 150
snap C-1-sem-troca 0.5
save C
notices > $OUT/avisos-C.txt
if grep -q -E "AUDIOSYNC aplicado|AVISO na tela: (Mudei para|Legenda ajustada|Legenda sincronizada|Legenda a desviar)" $OUT/avisos-C.txt; then note "FALHA GRAVE: aceite falso em C (aplicou numa legenda de outro filme)"; FAIL=1; echo "aceite_falso_C=1" >> $OUT/conferencia.txt; else note "ok: C não aplicou nada"; echo "aceite_falso_C=0" >> $OUT/conferencia.txt; fi
alive C

# --- D) a única legenda já está certa (plano: nunca mexer numa certa)
launch2 D-ja-certa "certa.srt" --es gfRx 1 --es gfAudioStartSec 3 --es gfNoReport true --es gfSeekSec 300 --es gfTrace 1
TT=$(ttff); echo "ttff_D=${TT}" >> $OUT/conferencia.txt
waitlog "AUDIOSYNC legenda ativa:" 180 || FAIL=1
sleep 150
snap D-1-certa 0.5
save D
notices > $OUT/avisos-D.txt
if grep -q -E "AUDIOSYNC aplicado|AVISO na tela: (Mudei para|Legenda sincronizada|Legenda a desviar)" $OUT/avisos-D.txt; then note "FALHA: D mexeu numa legenda certa"; FAIL=1; echo "certa_mexida_D=1" >> $OUT/conferencia.txt; else echo "certa_mexida_D=0" >> $OUT/conferencia.txt; fi
check "D (já certa, sem mexer)" "$OUT/log-$P-$V-D.txt" "$(( $(date +%s) - 140 ))" --apos-salto 6 --min 0.9 || { note "FALHA: D"; FAIL=1; }
alive D

# --- T) tempo até o primeiro quadro, ANTES e DEPOIS na MESMA instância do emulador, alternados (6 rodadas cada): tira o ruído de máquina para máquina
if [ "$V" = depois ] && [ -f /tmp/apk-antes/teste.apk ]; then
  : > $OUT/ttff-T.txt
  for r in 1 2 3 4 5 6; do
    for which in antes depois; do
      if [ $which = antes ]; then APKX=/tmp/apk-antes/teste.apk; else APKX=/tmp/apk/teste.apk; fi
      adb install -r -d $APKX >/dev/null 2>&1 || { adb uninstall $PKG >/dev/null 2>&1; adb install $APKX >/dev/null 2>&1; }
      launch2 T-$which-$r "wrong1.srt,sub25.srt" --es gfRx 1 --es gfAudioStartSec 900 --es gfNoReport true --es gfTrace 1
      TT=$(ttff); echo "$which $r $TT" >> $OUT/ttff-T.txt; note "ttff T $which rodada $r: ${TT} s"
      sleep 3
    done
  done
  python3 - <<'PY' | tee -a $OUT/conferencia.txt
import statistics
d = {"antes": [], "depois": []}
for l in open("shots/ttff-T.txt"):
    w, r, t = l.split()
    try: d[w].append(float(t))
    except ValueError: pass
for w in d:
    v = sorted(d[w])
    print("ttff_T_%s n=%d mediana=%.2f s min=%.2f max=%.2f valores=%s" % (w, len(v), statistics.median(v) if v else -1, v[0] if v else -1, v[-1] if v else -1, v))
PY
fi

adb logcat -d | grep -E "FATAL EXCEPTION|ANR in|Fatal signal" | head -20 > $OUT/crash.txt
NC=$(wc -l < $OUT/crash.txt | tr -d ' ')
echo "quedas=$NC" >> $OUT/conferencia.txt
[ "$NC" = "0" ] || FAIL=1
echo "falha=$FAIL" > $OUT/fim.txt
cat $OUT/conferencia.txt $OUT/fim.txt
exit 0
