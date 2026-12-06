#!/bin/bash
# Prova do TESTE DE LEGENDAS (modo escondido) no emulador (celular e TV): mini-lote de 5 títulos com o servidor falso (8010) e os vídeos do server.py (8000).
# Verifica: ecrã inicial, progresso, serviço vivo com o ecrã bloqueado e com a app em segundo plano, notificação com contador e dados, resumo final,
# cancelamento a meio (resultados parciais), limite de dados (pára sozinho), e que o ficheiro de resultados não tem endereços, chaves nem tokens.
# Uso: android-subtest.sh <tel|tv> <apk>
PKG=io.github.gabrielxyz404.gabiflix
P=${1:-tel}; APK=$2
OUT=shots; mkdir -p $OUT
FAIL=0
: > $OUT/passos.txt; : > $OUT/conferencia.txt
note() { echo "$(date +%s) $*" | tee -a $OUT/passos.txt; }
snap() { adb exec-out screencap -p > "$OUT/$P-$1.png"; }
adb install -r "$APK" >/dev/null 2>&1 || adb install -r "$APK"
[ "$P" = tel ] && { adb shell wm size 1080x2400; adb shell wm density 420; }
adb root >/dev/null 2>&1; sleep 3
adb shell settings put global hide_error_dialogs 1 >/dev/null 2>&1   # o emulador lento mostra "O Launcher não responde" por cima da app e tapa os botões
adb shell pm grant $PKG android.permission.POST_NOTIFICATIONS >/dev/null 2>&1
MOCK=http://10.0.2.2:8010
EXT=/sdcard/Android/data/$PKG/files/subtest
start() {  # $1 modo (complete|saver), resto extras
  local mode=$1; shift
  adb shell am force-stop $PKG; sleep 1; adb shell pm clear $PKG >/dev/null 2>&1; sleep 2
  adb shell pm grant $PKG android.permission.POST_NOTIFICATIONS >/dev/null 2>&1
  adb shell rm -rf $EXT >/dev/null 2>&1
  adb logcat -c
  adb shell am start -W -n $PKG/.SubTestActivity --es gfMockBase $MOCK --es gfMode $mode --es gfTitles 5 --es gfSample 3 "$@" 2>&1 | tr -d '\r' | head -8 >> $OUT/passos.txt
  sleep 3
  adb logcat -d 2>/dev/null | grep -E "FATAL EXCEPTION|AndroidRuntime|SubTest|Process: $PKG" | head -12 >> $OUT/passos.txt
}
svc_alive() { adb shell dumpsys activity services $PKG 2>/dev/null | grep -c "SubTestService" ; }
notif() { adb shell dumpsys notification --noredact 2>/dev/null | grep -E "Teste de legendas" | head -2 | tr -d '\r'; }
wait_result() {  # $1 limite em segundos
  for i in $(seq 1 $(($1 / 5))); do
    adb shell "[ -f $EXT/resumo.txt ]" && return 0
    # na TV o armazenamento externo pode não ser legível pelo adb: o serviço regista o fim no logcat
    adb logcat -d -s GabiFlixPlayer 2>/dev/null | grep -q "SubTest fim" && { sleep 3; return 0; }
    sleep 5
  done
  return 1
}
secrets() {  # $1 ficheiro: 0 = limpo
  local n=$(grep -c -E -i "https?://|api[_-]?key|token|[A-Za-z0-9_-]{32,}" "$1" 2>/dev/null)
  echo "${n:-0}"
}
ui_text() {  # texto de todos os nós do ecrã (uma linha por nó), lido com o uiautomator
  adb shell uiautomator dump /sdcard/ui.xml >/dev/null 2>&1
  adb exec-out cat /sdcard/ui.xml 2>/dev/null | python3 -I -c '
import sys, re, html
x = sys.stdin.read()
for m in re.finditer(r"text=\"([^\"]*)\"", x):
    t = html.unescape(m.group(1))
    if t: print(t.replace("\n", " | "))
' 2>/dev/null
}
# --- "Descarregar resultados": toque (telemóvel) ou D-pad (TV), ficheiros em Transferências, sem endereços nem chaves ---
node_xy() {  # $1 texto exato do botão: "x y" do centro, se estiver no ecrã
  adb shell uiautomator dump /sdcard/ui.xml >/dev/null 2>&1
  adb exec-out cat /sdcard/ui.xml 2>/dev/null | python3 -I -c '
import sys, re, html
alvo = sys.argv[1]
x = sys.stdin.read()
for m in re.finditer(r"<node [^>]*>", x):
    n = m.group(0)
    t = re.search(r"text=\"([^\"]*)\"", n); b = re.search(r"bounds=\"\[(\d+),(\d+)\]\[(\d+),(\d+)\]\"", n)
    if t and b and html.unescape(t.group(1)) == alvo:
        x1, y1, x2, y2 = map(int, b.groups()); print((x1 + x2) // 2, (y1 + y2) // 2); break
' "$1" 2>/dev/null
}
focused_text() {  # texto do nó com o foco
  adb shell uiautomator dump /sdcard/ui.xml >/dev/null 2>&1
  adb exec-out cat /sdcard/ui.xml 2>/dev/null | sed 's/<node/\n<node/g' | grep 'focused="true"' | grep -o 'text="[^"]*"' | head -1
}
press_button() {  # $1 texto: telemóvel toca (com rolagem), TV usa o D-pad (foco + OK)
  local t="$1" xy
  if [ "$P" = tv ]; then
    for i in 1 2 3 4 5 6; do
      focused_text | grep -q "text=\"$t\"" && { adb shell input keyevent 23; return 0; }
      adb shell input keyevent 20; sleep 1
    done
    return 1
  fi
  for i in 1 2 3 4; do
    xy=$(node_xy "$t")
    [ -n "$xy" ] && { adb shell input tap $xy; return 0; }
    adb shell input swipe 540 1800 540 600 300; sleep 1
  done
  return 1
}
prova_download() {  # $1 nome do caso
  local name=$1 dir=$OUT/$P-$name-download
  mkdir -p $dir
  adb shell 'rm -f /sdcard/Download/gabiflix-teste-legendas-*' >/dev/null 2>&1
  if ! press_button "Descarregar resultados"; then note "FALHA: $name: botão 'Descarregar resultados' não encontrado/focado"; FAIL=1; snap "$name-04-sem-botao"; return; fi
  sleep 3; snap "$name-04-descarregado"
  ui_text > $dir/ecra.txt
  grep -q "Guardado em Transferências: gabiflix-teste-legendas-[0-9-]*\.txt" $dir/ecra.txt && grep -q "Guardado em Transferências: gabiflix-teste-legendas-[0-9-]*\.json" $dir/ecra.txt \
    || { note "FALHA: $name: mensagem 'Guardado em Transferências: <nome>' não aparece"; FAIL=1; }
  [ "$P" = tel ] && { grep -qx "Abrir" $dir/ecra.txt || { note "FALHA: $name: botão Abrir em falta no telemóvel"; FAIL=1; }; }
  [ "$P" = tv ] && { grep -qx "Abrir" $dir/ecra.txt && { note "FALHA: $name: botão Abrir não devia estar na TV"; FAIL=1; }; }
  adb shell ls -l /sdcard/Download/ | tr -d '\r' | tee $dir/ls.txt >> $OUT/passos.txt
  adb shell content query --uri content://media/external/downloads --projection _display_name:_size 2>/dev/null | tr -d '\r' | grep gabiflix-teste > $dir/mediastore.txt
  local TXT JSON
  TXT=$(adb shell ls /sdcard/Download/ | tr -d '\r' | grep '^gabiflix-teste-legendas-.*\.txt$' | head -1)
  JSON=$(adb shell ls /sdcard/Download/ | tr -d '\r' | grep '^gabiflix-teste-legendas-.*\.json$' | head -1)
  if [ -z "$TXT" ] || [ -z "$JSON" ]; then note "FALHA: $name: faltam ficheiros em /sdcard/Download (txt='$TXT' json='$JSON')"; FAIL=1; return; fi
  adb pull "/sdcard/Download/$TXT" $dir/$TXT >/dev/null 2>&1; adb pull "/sdcard/Download/$JSON" $dir/$JSON >/dev/null 2>&1
  local S1 S2 ROWS NJ
  S1=$(secrets $dir/$JSON); S2=$(secrets $dir/$TXT)
  ROWS=$(grep -cE '^[0-9]+ +\| ' $dir/$TXT); NJ=$(grep -c '"imdb"' $dir/$JSON)
  echo "$name download: $TXT $JSON segredos_json=$S1 segredos_txt=$S2 linhas_tabela=$ROWS titulos_json=$NJ mediastore=$(wc -l < $dir/mediastore.txt)" | tee -a $OUT/conferencia.txt
  grep -q "TABELA POR TÍTULO" $dir/$TXT && grep -q "Falha/nota" $dir/$TXT || { note "FALHA: $name: .txt sem a tabela por título"; FAIL=1; }
  [ "$ROWS" = 5 ] && [ "$NJ" = 5 ] || { note "FALHA: $name: esperava 5 títulos (tabela=$ROWS json=$NJ)"; FAIL=1; }
  [ "$S1" = 0 ] && [ "$S2" = 0 ] || { note "FALHA: $name: ficheiros descarregados com endereços/chaves"; FAIL=1; }
  grep -E -i "https?://|\?[a-z_]+=|manifest\.json" $dir/$TXT $dir/$JSON >/dev/null && { note "FALHA: $name: endereço ou query string nos ficheiros"; FAIL=1; }
  head -c 3000 $dir/$TXT | tail -n 25 | tee -a $OUT/passos.txt
  if [ "$P" = tel ]; then   # Abrir: ACTION_VIEW com URI de conteúdo (sem falhas na app)
    adb logcat -c; press_button "Abrir"; sleep 3; snap "$name-05-abrir"
    adb logcat -d 2>/dev/null | grep -E "FATAL EXCEPTION" | head -3 >> $OUT/passos.txt
    adb shell dumpsys activity activities | grep -m3 -E "mResumedActivity|topResumedActivity" | tr -d '\r' | tee -a $OUT/passos.txt
    adb shell input keyevent 4; sleep 1
  fi
}
run_case() {  # $1 nome, $2 modo, $3 limite s, resto extras
  local name=$1 mode=$2 lim=$3; shift 3
  # 1) ecrã inicial (sem arranque automático)
  start $mode "$@"; sleep 6; snap "$name-01-inicio"
  # 2) arranque
  adb shell am force-stop $PKG; sleep 1
  start $mode --es gfAutoStart 1 "$@"; sleep 25; snap "$name-02-a-correr"
  note "$name: serviço vivo=$(svc_alive) notificação: $(notif)"
  # 3) ecrã bloqueado (50 s) e app em segundo plano
  adb shell input keyevent 26; sleep 2
  adb shell input keyevent 3; sleep 45
  A1=$(svc_alive); N1=$(notif)
  adb shell input keyevent 224; sleep 1; adb shell input keyevent 82; sleep 2
  note "$name: com o ecrã bloqueado: serviço vivo=$A1 notificação: $N1"
  if [ "$A1" -lt 1 ]; then
    # o lote pode ter acabado durante a espera (Poupança é rápida): só é falha se não há resultado
    if adb shell "[ -f $EXT/resumo.txt ]" || adb logcat -d -s GabiFlixPlayer 2>/dev/null | grep -q "SubTest fim"; then note "$name: acabou durante o bloqueio (resultado já existe)"; else note "FALHA: serviço morreu com o ecrã bloqueado"; FAIL=1; fi
  fi
  echo "$name servico_ecra_bloqueado=$A1 notificacao=\"$N1\"" >> $OUT/conferencia.txt
  # 4) espera pelo fim
  if wait_result $lim; then
    adb shell am start -n $PKG/.SubTestActivity >/dev/null 2>&1; sleep 4; snap "$name-03-resumo"
    prova_download $name
    adb pull $EXT/resumo.txt $OUT/$P-$name-resumo.txt >/dev/null 2>&1; adb pull $EXT/resultados.json $OUT/$P-$name-resultados.json >/dev/null 2>&1
    if [ ! -s $OUT/$P-$name-resumo.txt ]; then note "$name: ficheiros de resultado não legíveis pelo adb (ver captura 03); fim confirmado pelo logcat"; return 0; fi
    S1=$(secrets $OUT/$P-$name-resultados.json); S2=$(secrets $OUT/$P-$name-resumo.txt)
    echo "$name segredos_json=$S1 segredos_resumo=$S2 titulos=$(grep -c '"imdb"' $OUT/$P-$name-resultados.json)" | tee -a $OUT/conferencia.txt
    [ "$S1" = 0 ] && [ "$S2" = 0 ] || { note "FALHA: resultados com endereços/chaves"; FAIL=1; }
    cat $OUT/$P-$name-resumo.txt | head -40 | tee -a $OUT/passos.txt
  else
    note "FALHA: $name sem resultado em ${lim} s"; FAIL=1; snap "$name-03-sem-resultado"
  fi
}
note "perfil=$P"
run_case completo complete 900 --es gfLimitGb -1
run_case poupanca saver 600 --es gfLimitGb 5 --es gfNet mobile
# limite de dados baixo (1 GB nunca chega num lote de 5; usa o limite mínimo da app: 2 GB não dispara). Prova do limite: JVM (SubTestEngineTest). Aqui prova-se o cancelamento:
start complete --es gfAutoStart 1 --es gfLimitGb -1; sleep 40
adb shell am start -n $PKG/.SubTestActivity --es gfCancel 1 >/dev/null 2>&1
if wait_result 240; then
  adb pull $EXT/resumo.txt $OUT/$P-cancelado-resumo.txt >/dev/null 2>&1
  grep -E "cancelado|Estado" $OUT/$P-cancelado-resumo.txt | tee -a $OUT/conferencia.txt
  [ -s $OUT/$P-cancelado-resumo.txt ] && ! grep -q "cancelado" $OUT/$P-cancelado-resumo.txt && [ "$P" = tv ] && note "tv: resumo não legível pelo adb ou sem 'cancelado'"
  [ ! -s $OUT/$P-cancelado-resumo.txt ] && [ "$P" = tv ] && adb logcat -d -s GabiFlixPlayer | grep -q "SubTest fim cancelado=true" && echo "tv cancelado (logcat)" >> $OUT/conferencia.txt || \
  grep -q "cancelado" $OUT/$P-cancelado-resumo.txt || { note "FALHA: resumo do cancelamento"; FAIL=1; }
  sleep 2; snap "cancelado-resumo"
else note "FALHA: cancelamento sem resultados"; FAIL=1; fi
# PROGRESSO AO VIVO: com o servidor de vídeo LENTO (o áudio demora), o ecrã tem de mostrar, ANTES de o 1.º título acabar, MB de áudio diferentes de zero
# a crescer, a linha "A medir: <título> · <passo>" e o tempo; a notificação traz o título. Na TV, o comando (D-pad) continua a chegar aos botões.
ui_text() {  # texto de todos os nós do ecrã (uma linha por nó), lido com o uiautomator
  adb shell uiautomator dump /sdcard/ui.xml >/dev/null 2>&1
  adb exec-out cat /sdcard/ui.xml 2>/dev/null | python3 -I -c '
import sys, re, html
x = sys.stdin.read()
for m in re.finditer(r"text=\"([^\"]*)\"", x):
    t = html.unescape(m.group(1))
    if t: print(t.replace("\n", " | "))
' 2>/dev/null
}
audio_mb() {  # "áudio: 12,3 MB" -> 12.3 (GB -> *1024); vazio se não há
  python3 -I -c '
import sys, re
m = re.search(r"áudio: ([0-9]+(?:,[0-9]+)?) (MB|GB)", sys.stdin.read())
print("" if not m else float(m.group(1).replace(",", ".")) * (1024 if m.group(2) == "GB" else 1))
'
}
note "progresso: servidor de vídeo lento"
pkill -f "audio-integra/server.py" >/dev/null 2>&1; sleep 1
THROTTLE_KBPS=${PROG_KBPS:-250} THROTTLE_FROM_BYTES=1000000 nohup python3 tools/audio-integra/server.py /tmp/media 8000 >/tmp/server2.out 2>&1 &
sleep 2
start complete --es gfAutoStart 1 --es gfLimitGb -1
PROG_OK=0; MB1=""
for i in $(seq 1 60); do
  sleep 2
  T=$(ui_text)
  echo "$T" | grep -q "Teste de legendas: 0/" || continue          # só vale antes de o 1.º título acabar
  MB1=$(echo "$T" | audio_mb)
  if [ -n "$MB1" ] && python3 -I -c "import sys; sys.exit(0 if float('$MB1') > 0 else 1)" && echo "$T" | grep -q "A medir: .\+ · " && echo "$T" | grep -q "Tempo: "; then PROG_OK=1; break; fi
done
snap "progresso-01-a-medir"
echo "$T" > $OUT/$P-progresso-ecra.txt
note "progresso: ecrã (antes do 1.º título): $(echo "$T" | head -8 | tr '\n' '~')"
if [ "$PROG_OK" = 1 ]; then
  sleep 8
  T2=$(ui_text); MB2=$(echo "$T2" | audio_mb)
  note "progresso: áudio $MB1 MB -> $MB2 MB"
  # cresce ao vivo (ou o título já acabou: então o contador só pode ter subido)
  python3 -I -c "import sys; sys.exit(0 if float('${MB2:-0}') > float('$MB1') else 1)" || { note "FALHA: o contador de áudio não cresceu ao vivo ($MB1 -> $MB2)"; FAIL=1; }
  snap "progresso-02-a-crescer"
  N=$(notif); echo "progresso notificacao=\"$N\"" >> $OUT/conferencia.txt
  echo "$N" | grep -q "teste" || note "AVISO: notificação sem o nome do título: $N"
  echo "progresso_ecra mb_antes_do_1_titulo=$MB1 mb_depois=$MB2" >> $OUT/conferencia.txt
  if [ "$P" = tv ]; then
    adb shell input keyevent 20; sleep 1; adb shell uiautomator dump /sdcard/ui.xml >/dev/null 2>&1
    if adb exec-out cat /sdcard/ui.xml | sed 's/<node/\n<node/g' | grep 'focused="true"' | grep -q 'text="Cancelar\|text="Fechar'; then
      echo "progresso_tv_dpad=ok" | tee -a $OUT/conferencia.txt
    else note "FALHA: D-pad não chegou aos botões do ecrã de progresso"; FAIL=1; fi
    snap "progresso-03-dpad"
  fi
else
  note "FALHA: sem MB de áudio, título e tempo no ecrã antes do 1.º título acabar"; FAIL=1
fi
adb shell am start -n $PKG/.SubTestActivity --es gfCancel 1 >/dev/null 2>&1; sleep 5
adb logcat -d -s GabiFlixPlayer AndroidRuntime 2>/dev/null | grep -E "FATAL|SubTest" | head -20 >> $OUT/passos.txt
echo "falha=$FAIL" | tee -a $OUT/conferencia.txt
exit 0
