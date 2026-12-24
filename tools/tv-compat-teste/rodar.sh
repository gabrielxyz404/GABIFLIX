#!/bin/bash
# Prova de compatibilidade num emulador de TV: instala o APK, abre a página inicial, navega com o comando (DPAD), abre uma ficha, volta e confere que a app
# não fechou com erro. Corre dentro do emulador (android-emulator-runner). Sem rede própria nem chaves: só abre o site público do app.
#   $1 = pasta de saída   $2 = etiqueta do cenário   (opcional WM_SIZE=1280x720 WM_DENSITY=213 para forçar 720p)
# Sai com 1 se alguma verificação falhar; o que mediu fica em $OUT/resultado.txt e as capturas em $OUT/*.png
OUT=${1:-out}; ROT=${2:-cenario}; mkdir -p "$OUT"
PKG=io.github.gabrielxyz404.gabiflix
APK=${APK:-apks/app.apk}
FALHAS=0
res() { echo "$*" | tee -a "$OUT/resultado.txt"; }
ok() { res "OK    $*"; }
mau() { res "FALHA $*"; FALHAS=$((FALHAS+1)); }

adb wait-for-device
for i in $(seq 1 120); do [ "$(adb shell getprop sys.boot_completed | tr -d '\r')" = 1 ] && break; sleep 2; done
sleep 8
adb shell input keyevent HOME; sleep 2
API=$(adb shell getprop ro.build.version.sdk | tr -d '\r')
res "cenario=$ROT api=$API abi=$(adb shell getprop ro.product.cpu.abi | tr -d '\r') modelo=$(adb shell getprop ro.product.model | tr -d '\r')"
if [ -n "$WM_SIZE" ]; then adb shell wm size "$WM_SIZE"; [ -n "$WM_DENSITY" ] && adb shell wm density "$WM_DENSITY"; sleep 2; fi
res "ecra=$(adb shell wm size | tr '\n\r' '  ') $(adb shell wm density | tr '\n\r' '  ')"
res "ram=$(adb shell grep MemTotal /proc/meminfo | tr -s ' \r' ' ') heapsize=$(adb shell getprop dalvik.vm.heapsize | tr -d '\r') lowram=$(adb shell getprop ro.config.low_ram | tr -d '\r')"

shot() { sleep "${2:-2}"; adb exec-out screencap -p > "$OUT/$ROT-$1.png" 2>/dev/null; }
foco() { adb shell dumpsys window 2>/dev/null | grep -E "mCurrentFocus|mFocusedApp" | tr -d '\r' | head -2 | tr '\n' ' '; }
# espera até $2 s que a janela com foco seja a atividade $1
espera() { for i in $(seq 1 "${2:-30}"); do foco | grep -q "$1" && return 0; sleep 1; done; return 1; }
viva() { adb shell pidof $PKG >/dev/null 2>&1 && [ -n "$(adb shell pidof $PKG | tr -d '\r')" ]; }
key() { for k in "$@"; do adb shell input keyevent "$k"; sleep 0.7; done; }
# lê o ecrã para /sdcard/ui.xml: apaga o anterior (o dump falha com o ecrã a mexer e ficava o velho a ser lido) e tenta até 5 vezes
dump_ui() {
  adb shell rm -f /sdcard/ui.xml
  for t in 1 2 3 4 5; do adb shell uiautomator dump /sdcard/ui.xml >/dev/null 2>&1; adb shell ls /sdcard/ui.xml >/dev/null 2>&1 && return 0; sleep 1; done
}

adb logcat -c
if adb install -r -t "$APK" 2>&1 | tee "$OUT/install.txt" | grep -q Success; then ok "instalou"; else mau "instalação: $(tail -2 "$OUT/install.txt" | tr '\n' ' ')"; exit 1; fi

# diagnóstico (ramo descartável): porque é que o foco se lê vazio no Android 5.1
adb shell monkey -p $PKG -c android.intent.category.LEANBACK_LAUNCHER 1 >/dev/null 2>&1; espera TvHomeActivity 45; sleep 10
for n in 1 2 3; do
  res "dump $n: $(adb shell uiautomator dump /sdcard/ui.xml 2>&1 | tr -d '\r' | head -5 | tr '\n' ' ')"
  res "ls: $(adb shell ls -l /sdcard/ui.xml 2>&1 | tr -d '\r')"
  adb shell cat /sdcard/ui.xml > "$OUT/ui$n.xml" 2>/dev/null; cp "$OUT/ui$n.xml" "$OUT/$ROT-ui$n.png"
  res "bytes=$(stat -c %s "$OUT/ui$n.xml") focused=$(grep -o 'focused="true"' "$OUT/ui$n.xml" | wc -l)"
  adb shell input keyevent DPAD_LEFT; sleep 2
done
shot diag 1
adb shell dumpsys activity top | tr -d '\r' > "$OUT/$ROT-top.png"
exit 0
# 1. página inicial (o ícone da TV)
adb shell monkey -p $PKG -c android.intent.category.LEANBACK_LAUNCHER 1 >/dev/null 2>&1
if espera "TvHomeActivity" 45; then ok "abre a página inicial da TV"; else mau "a página inicial não ficou em primeiro plano em 45 s ($(foco))"; fi
shot inicio-4s 4
# Início com «Continuar a ver» (histórico de mentira): o painel do destaque não pode subir para o logo
adb shell am force-stop $PKG; sleep 2
adb shell input keyevent DPAD_RIGHT
adb shell am start -n $PKG/.tv.TvHomeActivity --ez gfTestHomeContinue true >/dev/null 2>&1
espera "TvHomeActivity" 30
shot inicio-continuar-4s 4
adb shell am force-stop $PKG; sleep 2
adb shell monkey -p $PKG -c android.intent.category.LEANBACK_LAUNCHER 1 >/dev/null 2>&1
espera "TvHomeActivity" 30
shot inicio 8
adb shell am start -W -S -n $PKG/.tv.TvHomeActivity 2>/dev/null | grep -E "ThisTime|TotalTime|WaitTime" | tr -d '\r' | tr '\n' ' ' | sed 's/^/arranque frio (emulador, só para comparar cenários): /' | tee -a "$OUT/resultado.txt"; echo | tee -a "$OUT/resultado.txt" >/dev/null
espera "TvHomeActivity" 30

# 2. navegação só com o comando
key DPAD_RIGHT DPAD_RIGHT DPAD_RIGHT DPAD_DOWN DPAD_DOWN DPAD_LEFT DPAD_UP DPAD_RIGHT DPAD_DOWN
shot navega 1
if viva && foco | grep -q "$PKG"; then ok "navega com DPAD sem fechar ($(foco))"; else mau "a app fechou ou perdeu o foco ao navegar ($(foco))"; fi

# 2a. MEDIÇÕES (arranque, memória, tamanho do APK) para comparar antes/depois: 5 arranques a frio (mediana) (am start -W e «Displayed»), depois 30 s de navegação e o PSS total
ms_de() { awk -v s="$1" 'BEGIN{ m=0; if (match(s,/\+[0-9]+s/)) { m+=substr(s,RSTART+1,RLENGTH-2)*1000 } if (match(s,/[0-9]+ms/)) { m+=substr(s,RSTART,RLENGTH-2) } print m }'; }
MED_T=""; MED_D=""
for n in 1 2 3 4 5; do
  adb shell am force-stop $PKG; sleep 3; adb logcat -c
  adb shell input keyevent DPAD_RIGHT
  t=$(adb shell am start -W -S -n $PKG/.tv.TvHomeActivity 2>/dev/null | tr -d '\r' | awk '/TotalTime/{print $2}')
  sleep 6
  dl=$(adb logcat -d 2>/dev/null | tr -d '\r' | grep -E "Displayed .*TvHomeActivity" | tail -1 | grep -oE '\+[0-9]+s?[0-9]*m?s' | tail -1)
  MED_T="$MED_T ${t:-0}"; MED_D="$MED_D $(ms_de "${dl:-}")"
done
med() { echo "$@" | tr ' ' '\n' | grep -v '^$' | sort -n | awk '{a[NR]=$1} END{print a[int((NR+1)/2)]}'; }
espera "TvHomeActivity" 20
sleep 4
for i in $(seq 1 10); do adb shell input keyevent DPAD_RIGHT; sleep 0.8; adb shell input keyevent DPAD_RIGHT; sleep 0.8; adb shell input keyevent DPAD_DOWN; sleep 0.7; adb shell input keyevent DPAD_LEFT; sleep 0.7; done
shot inicio-depois-30s 1
PSS=$(adb shell dumpsys meminfo $PKG 2>/dev/null | tr -d '\r' | awk '/TOTAL PSS:/{for(i=1;i<=NF;i++) if($i=="PSS:"){print $(i+1); exit}} /^ *TOTAL +[0-9]/{print $2; exit}' | head -1)
APKB=$(stat -c %s "$APK" 2>/dev/null || echo 0)
res "MEDIDA cenario=$ROT api=$API arranque_total_ms=$(med $MED_T) arranque_displayed_ms=$(med $MED_D) (total: $MED_T | displayed: $MED_D) pss_kb_apos_30s=${PSS:-0} pss_mb=$(( ${PSS:-0} / 1024 )) apk_bytes=$APKB apk_mb=$(( APKB / 1048576 ))"
if viva; then ok "medições feitas com a app viva"; else mau "a app morreu durante a navegação de 30 s das medições"; fi

# 2c. o Início «Trilho»: os caminhos do comando (em todos os emuladores, Android 5 incluído)
source "$(dirname "$0")/inicio.sh"

# 2b. a abertura sai sempre e nunca volta: arranque a frio com a abertura, ~3 s depois não há vista dela; abre-se e fecha-se outra atividade e continua sem haver
adb shell settings put global animator_duration_scale 1
adb shell am force-stop $PKG; sleep 2
adb logcat -c
adb shell input keyevent DPAD_RIGHT
adb shell am start -n $PKG/.tv.TvHomeActivity --ez gfAbertura true >/dev/null 2>&1
espera "TvHomeActivity" 30; sleep 3
temab() { adb shell dumpsys activity top 2>/dev/null | grep -c 'Abertura\$Camada'; }
nab() { adb logcat -d -s GFABERTURA:I | grep -c "$1"; }
if [ "$(nab montada)" -ge 1 ]; then
  if [ "$(nab fim)" -ge 1 ] && [ "$(temab)" = 0 ]; then ok "abertura: montada e já removida 3 s depois"; else mau "abertura: continua no ecrã 3 s depois (fim=$(nab fim) vistas=$(temab))"; fi
  adb shell am start -n $PKG/.tv.TvDetailActivity --ez gfPerf true --es gfTestMeta '{"id":"tt0133093","type":"movie","name":"The Matrix"}' >/dev/null 2>&1
  espera "TvDetailActivity" 20; sleep 2; key BACK; sleep 3
  if foco | grep -q TvHomeActivity && [ "$(nab montada)" = 1 ] && [ "$(temab)" = 0 ]; then ok "abertura não volta depois de abrir e fechar a ficha"; else mau "abertura voltou ou a Início perdeu o foco (montada=$(nab montada) vistas=$(temab) $(foco))"; fi
else
  res "abertura: não chegou a montar-se neste emulador (imagens não prontas a tempo), sem verificação"
fi
shot abertura 1

# 3. abre uma ficha (filme de teste) e volta. O JSON vai num ficheiro de comandos: o adb shell comia as aspas dele.
cat > "$OUT/go.sh" <<'GO'
am start -n io.github.gabrielxyz404.gabiflix/.tv.TvHomeActivity --ez gfPerf true --es gfTestMeta '{"id":"tt0133093","type":"movie","name":"The Matrix"}'
GO
adb push "$OUT/go.sh" /data/local/tmp/go.sh 2>&1 | tail -1
adb shell am force-stop $PKG; sleep 2
adb shell input keyevent DPAD_RIGHT   # um emulador recém-arrancado está em modo de toque: sem uma tecla nenhuma vista aceita foco
adb shell sh /data/local/tmp/go.sh 2>&1 | tr -d '\r' | tee -a "$OUT/resultado.txt"
if espera "TvDetailActivity" 30; then ok "abre a ficha de um título"; else mau "a ficha não abriu em 30 s ($(foco))"; fi
shot ficha 8
key DPAD_DOWN DPAD_RIGHT DPAD_LEFT DPAD_UP
if viva && foco | grep -q "TvDetailActivity"; then ok "navega na ficha com DPAD"; else mau "a ficha fechou ao navegar ($(foco))"; fi
key BACK
sleep 3
if viva; then ok "BACK na ficha não fecha a app com erro ($(foco))"; else mau "a app morreu ao voltar da ficha"; fi
shot volta 1

# 3a. pesquisa -> abrir um resultado -> a ficha fica aberta (antes voltava à página inicial). Pokémon: série com muitas temporadas.
# gfTestQueryGrid: o foco entra no primeiro resultado quando chega (como carregar em «Procurar»); depois só falta o OK do comando.
adb shell am force-stop $PKG; sleep 2
adb shell input keyevent DPAD_RIGHT
adb shell am start -n $PKG/.tv.TvHomeActivity --es gfTestQuery pokemon --ez gfTestQueryGrid true 2>&1 | tr -d '\r' | tail -1 | tee -a "$OUT/resultado.txt"
if espera "TvSearchActivity" 30; then ok "abre a pesquisa"; else mau "a pesquisa não abriu em 30 s ($(foco))"; fi
sleep 18; shot pesquisa 1
key DPAD_CENTER
if espera "TvDetailActivity" 25; then ok "pesquisa -> abrir resultado: a ficha abre"; else mau "pesquisa -> abrir resultado: a ficha não abriu ($(foco))"; fi
sleep 10; shot pesquisa-ficha 1
if viva && foco | grep -q "TvDetailActivity"; then ok "pesquisa -> abrir resultado: a ficha fica aberta 10 s depois"; else mau "pesquisa -> abrir resultado: a ficha fechou ou a app morreu ($(foco))"; fi
key DPAD_DOWN DPAD_UP
if viva && foco | grep -q "TvDetailActivity"; then ok "a ficha aberta da pesquisa navega com DPAD"; else mau "a ficha da pesquisa fechou ao navegar ($(foco))"; fi
key BACK; sleep 2
foco | grep -q "TvDetailActivity" && { key BACK; sleep 2; }   # a ficha desceu à segunda página: o primeiro BACK só a sobe
if viva && foco | grep -q "TvSearchActivity"; then ok "BACK da ficha volta à pesquisa"; else mau "BACK da ficha não voltou à pesquisa ($(foco))"; fi
# a mesma ficha aberta direto (série do Pokémon, só com id/tipo/nome como a pesquisa passa)
adb shell am force-stop $PKG; sleep 2
adb shell input keyevent DPAD_RIGHT
cat > "$OUT/go2.sh" <<'GO'
am start -n io.github.gabrielxyz404.gabiflix/.tv.TvHomeActivity --es gfTestMeta '{"id":"tt0168366","type":"series","name":"Pokémon","poster":""}'
GO
adb push "$OUT/go2.sh" /data/local/tmp/go2.sh 2>&1 | tail -1
adb shell sh /data/local/tmp/go2.sh 2>&1 | tr -d '\r' | tail -1
if espera "TvDetailActivity" 25; then ok "ficha da série Pokémon abre"; else mau "ficha da série Pokémon não abriu ($(foco))"; fi
sleep 12; shot ficha-pokemon 1
if viva && foco | grep -q "TvDetailActivity"; then ok "ficha da série Pokémon fica aberta"; else mau "ficha da série Pokémon fechou ($(foco))"; fi
key BACK; sleep 2

# 3b. o leitor (VLC) com um vídeo de teste servido pelo runner (10.0.2.2): abre, toca, pausa e sai sem fechar a app
if [ -n "$VIDEO" ]; then
  adb shell am force-stop $PKG; sleep 2
  adb shell input keyevent DPAD_RIGHT
  adb shell am start -n $PKG/.tv.TvHomeActivity --es gfTestUrl "$VIDEO" 2>&1 | tr -d '\r' | tail -1 | tee -a "$OUT/resultado.txt"
  if espera "PlayerActivity" 40; then ok "abre o leitor"; else mau "o leitor não abriu em 40 s ($(foco))"; fi
  sleep 15; shot leitor 1
  if viva && foco | grep -q "PlayerActivity"; then ok "o leitor continua aberto 15 s depois"; else mau "o leitor fechou ou a app morreu em 15 s ($(foco))"; fi
  key DPAD_CENTER DPAD_RIGHT DPAD_CENTER
  sleep 2
  if viva && foco | grep -q "PlayerActivity"; then ok "pausa/avança com o comando sem fechar"; else mau "o leitor fechou ao usar o comando ($(foco))"; fi
  key BACK; sleep 3
  if viva; then ok "BACK no leitor sai sem matar a app"; else mau "a app morreu ao sair do leitor"; fi
fi

# 3c. «em uso»: o App regista o início, a batida e o fim da reprodução a partir do ciclo de vida do leitor (conta de mentira, API de mentira nesta máquina)
if [ -n "$VIDEO" ]; then
  : > "$OUT/emuso.log"
  python3 -I "$(dirname "$0")/emuso_mock.py" 8001 "$OUT/emuso.log" & EMPID=$!
  adb shell am force-stop $PKG; sleep 2
  adb shell input keyevent DPAD_RIGHT
  adb shell am start -n $PKG/.tv.TvHomeActivity --es gfTestUrl "$VIDEO" --es gfTestEmUsoApi http://10.0.2.2:8001/ >/dev/null 2>&1
  espera "PlayerActivity" 40; sleep 8
  if grep -q '^playingStart rd tv' "$OUT/emuso.log"; then ok "em uso: o início foi registado (rd, tv)"; else mau "em uso: sem playingStart ($(tr '\n' ' ' < "$OUT/emuso.log"))"; fi
  sleep 60
  if grep -q '^playingBeat' "$OUT/emuso.log"; then ok "em uso: batida ao fim de 60 s"; else mau "em uso: sem batida ($(tr '\n' ' ' < "$OUT/emuso.log"))"; fi
  for n in 1 2 3; do foco | grep -q PlayerActivity && { key BACK; sleep 2; }; done; sleep 3
  if grep -q '^playingStop' "$OUT/emuso.log"; then ok "em uso: o fim foi registado ao fechar o leitor"; else mau "em uso: sem playingStop ($(tr '\n' ' ' < "$OUT/emuso.log"))"; fi
  kill $EMPID 2>/dev/null
fi

# 4. memória e erros do sistema
adb shell dumpsys meminfo $PKG 2>/dev/null | grep -E "TOTAL PSS|TOTAL:|Java Heap|Native Heap|Graphics" | head -6 | tr -s ' ' | sed 's/^/mem: /' | tee -a "$OUT/resultado.txt"
# 4b. auditoria visual: capturas de todos os ecrãs (só em dois cenários: 1080p api34 e 720p api28)
case "$ROT" in api34-1080p-2gb|api28-720p-1gb) source "$(dirname "$0")/telas.sh" ;; esac
adb logcat -d > "$OUT/$ROT-logcat.txt" 2>/dev/null
# só conta o processo da app (o emulador tem erros próprios noutros processos, p. ex. com.android.tv)
if awk -v p="Process: $PKG" '/FATAL EXCEPTION/{getline n; if (index(n,p)) f=1} END{exit !f}' "$OUT/$ROT-logcat.txt" || grep -q "ANR in $PKG" "$OUT/$ROT-logcat.txt"; then
  mau "erro fatal ou ANR da app no registo:"; grep -E -A14 "FATAL EXCEPTION|ANR in $PKG" "$OUT/$ROT-logcat.txt" | grep -E -B1 -A14 "Process: $PKG|ANR in" | head -40 | tee -a "$OUT/resultado.txt"
else ok "sem erro fatal nem ANR da app no registo"; fi
if grep -E "NoSuchMethodError|NoClassDefFoundError|AbstractMethodError|IncompatibleClassChangeError|SSLHandshakeException|CertPathValidatorException" "$OUT/$ROT-logcat.txt" | grep -q "gabiflix"; then
  mau "erros de versão/TLS no registo (NoSuchMethod, NoClassDef, SSL...):"; grep -E "NoSuchMethodError|NoClassDefFoundError|SSLHandshakeException|CertPathValidatorException" "$OUT/$ROT-logcat.txt" | head -8 | tee -a "$OUT/resultado.txt"
else ok "sem NoSuchMethod/NoClassDef/TLS no registo"; fi
for f in "$OUT/$ROT-inicio.png"; do
  S=$(stat -c %s "$f" 2>/dev/null || echo 0)
  if [ "$S" -gt 15000 ]; then ok "captura da página inicial não está vazia ($S bytes)"; else mau "captura da página inicial vazia ($S bytes)"; fi
done
res "total de falhas: $FALHAS"
[ "$FALHAS" = 0 ]
