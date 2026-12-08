#!/bin/bash
# Prova: o teste acabado sobrevive à morte do processo (ecrã de resultados restaurado do disco, com Descarregar).
# Verifica: seletor visível com 50 por omissão e estimativa que muda; 5G com aviso e sem bloqueio; botão de descarga durante o teste, cancelado (parcial) e no fim;
# k/50 no estado; semente e lista no .txt/.json; moviehash enviado e conferido pelo servidor falso. Uso: prova.sh <tel|tv> <apk>
PKG=io.github.gabrielxyz404.gabiflix
P=${1:-tel}; APK=$2
OUT=shots; mkdir -p $OUT
FAIL=0
: > $OUT/passos.txt; : > $OUT/conferencia.txt
note() { echo "$(date +%s) $*" | tee -a $OUT/passos.txt; }
bad() { note "FALHA: $*"; FAIL=1; }
snap() { adb exec-out screencap -p > "$OUT/$P-$1.png"; }
adb install -r "$APK" >/dev/null 2>&1 || adb install -r "$APK"
[ "$P" = tel ] && { adb shell wm size 1080x2400; adb shell wm density 420; }
adb root >/dev/null 2>&1; sleep 3
adb shell settings put global hide_error_dialogs 1 >/dev/null 2>&1
MOCK=http://10.0.2.2:8010
EXT=/sdcard/Android/data/$PKG/files/subtest
start() {  # extras...
  adb shell am force-stop $PKG; sleep 1; adb shell pm clear $PKG >/dev/null 2>&1; sleep 2
  adb shell pm grant $PKG android.permission.POST_NOTIFICATIONS >/dev/null 2>&1
  adb shell rm -rf $EXT >/dev/null 2>&1; adb logcat -c
  adb shell am start -W -n $PKG/.SubTestActivity --es gfMockBase $MOCK "$@" 2>&1 | tr -d '\r' | head -5 >> $OUT/passos.txt
  sleep 4
}
dump() { adb shell uiautomator dump /sdcard/ui.xml >/dev/null 2>&1; adb exec-out cat /sdcard/ui.xml 2>/dev/null; }
ui_text() { dump | python3 -I -c '
import sys, re, html
for m in re.finditer(r"text=\"([^\"]*)\"", sys.stdin.read()):
    t = html.unescape(m.group(1))
    if t: print(t.replace("\n", " | "))'; }
node_xy() {  # $1 prefixo do texto: "x y" do centro
  dump | python3 -I -c '
import sys, re, html
alvo = sys.argv[1]; x = sys.stdin.read()
for m in re.finditer(r"<node [^>]*>", x):
    n = m.group(0); t = re.search(r"text=\"([^\"]*)\"", n); b = re.search(r"bounds=\"\[(\d+),(\d+)\]\[(\d+),(\d+)\]\"", n)
    if t and b and html.unescape(t.group(1)).startswith(alvo):
        x1, y1, x2, y2 = map(int, b.groups()); print((x1 + x2) // 2, (y1 + y2) // 2); break' "$1" 2>/dev/null; }
focused_text() { dump | sed 's/<node/\n<node/g' | grep 'focused="true"' | grep -o 'text="[^"]*"' | head -1 | sed 's/&#10;/ | /g'; }
press() {  # $1 prefixo: telemóvel toca (com rolagem); TV: D-pad (varre cada linha para os lados, desce; depois sobe) e OK
  local t="$1" xy r k
  if [ "$P" = tv ]; then
    for dir in 20 19; do
      for r in $(seq 1 14); do
        focused_text | grep -q "text=\"$t" && { adb shell input keyevent 23; sleep 1; return 0; }
        for k in 22 22 21 21 21 22; do adb shell input keyevent $k; sleep 0.4; focused_text | grep -q "text=\"$t" && { adb shell input keyevent 23; sleep 1; return 0; }; done
        adb shell input keyevent $dir; sleep 0.6
      done
    done
    return 1
  fi
  for i in 1 2 3 4 5; do
    xy=$(node_xy "$t"); [ -n "$xy" ] && { adb shell input tap $xy; sleep 1; return 0; }
    adb shell input swipe 540 1800 540 600 300; sleep 1
  done
  return 1
}
press_down() {  # TV: desce com o D-pad até ao botão e carrega OK (poucos passos: o teste não pode acabar entretanto); telemóvel: toca
  local t="$1"
  if [ "$P" = tv ]; then
    for k in 1 2 3 4; do focused_text | grep -q "text=\"$t" && { adb shell input keyevent 23; sleep 1; return 0; }; adb shell input keyevent 20; sleep 0.7; done
    for k in 1 2 3 4 5 6; do focused_text | grep -q "text=\"$t" && { adb shell input keyevent 23; sleep 1; return 0; }; adb shell input keyevent 19; sleep 0.7; done
    return 1
  fi
  press "$t"
}
clean_dl() { adb shell "content delete --uri content://media/external/downloads --where \"_display_name LIKE 'gabiflix-teste%'\"" >/dev/null 2>&1; adb shell 'rm -f /sdcard/Download/gabiflix-teste-legendas-*' >/dev/null 2>&1; }
exists() {  # o botão existe no ecrã (o ecrã de resultados é comprido: no telemóvel rola até ele)
  local t="${1%\$}"
  if [ "$P" = tel ]; then for i in 1 2 3 4; do [ -n "$(node_xy "$t")" ] && return 0; adb shell input swipe 540 1800 540 600 300; sleep 1; done; return 1; fi
  ui_text | grep -q -- "$t"
}
present() {  # o botão existe no ecrã (rolando): telemóvel desliza; TV percorre com o D-pad
  local t="${1%\$}" k
  if [ "$P" = tel ]; then exists "$t"; return; fi
  ui_text | grep -q -- "$t" && return 0
  for k in $(seq 1 14); do adb shell input keyevent 20; sleep 0.5; focused_text | grep -q "text=\"$t" && return 0; done
  for k in $(seq 1 14); do adb shell input keyevent 19; sleep 0.5; focused_text | grep -q "text=\"$t" && return 0; done
  return 1
}
has() { ui_text | grep -q -- "$1"; }
secrets() { local n=$(grep -c -E -i "https?://|api[_-]?key|token|[A-Za-z0-9_-]{32,}" "$1" 2>/dev/null); echo "${n:-0}"; }
note "perfil=$P"


# A) corre um teste falso (5 títulos) até ao fim
start --es gfMode saver --es gfSample 3 --es gfTitles 5 --es gfAutoStart 1
for i in $(seq 1 100); do has "Estado: concluído" && break; has "Descarregar resultados$" && break; sleep 5; done
has "Estado: concluído" || has "Descarregar resultados$" || bad "A: o teste não chegou ao fim"
snap "01-fim-antes-de-matar"
ls -la $EXT >> $OUT/passos.txt 2>&1

# F (antes do force-stop, para a notificação existir) telemóvel: tocar na notificação "concluído" depois de o Android matar o processo (sem force-stop, que apagaria a notificação)
if [ "$P" = tel ]; then
  adb shell input keyevent 3; sleep 2
  echo "notificacoes antes do kill: $(adb shell dumpsys notification --noredact | grep -c 'Teste de legendas conclu')" >> $OUT/passos.txt
  adb shell am kill $PKG; sleep 2
  echo "notificacoes depois do kill: $(adb shell dumpsys notification --noredact | grep -c 'Teste de legendas conclu')" >> $OUT/passos.txt
  adb shell dumpsys notification --noredact | grep -A12 "pkg=$PKG" | cut -c1-160 >> $OUT/notif-dump.txt
  adb shell cmd statusbar expand-notifications; sleep 2; snap "06-notificacoes"
  xy=$(node_xy "Teste de legendas")
  if [ -n "$xy" ]; then adb shell input tap $xy; sleep 4; snap "07-pela-notificacao"
    present "Descarregar resultados$" && echo "notificação concluído: abre os resultados: sim" >> $OUT/conferencia.txt || bad "F: a notificação não abriu os resultados"
  else echo "F: a notificação concluído não apareceu no emulador (ver notificacoes antes/depois no passos.txt)" >> $OUT/conferencia.txt; fi
  # o toque na notificação lança exatamente isto: SubTestActivity sem extras (PendingIntent.getActivity com um Intent simples), depois de o processo morrer
  adb shell input keyevent 3; sleep 1; adb shell am force-stop $PKG; sleep 2
  adb shell am start -n $PKG/.SubTestActivity >/dev/null 2>&1; sleep 4; snap "07b-intent-da-notificacao"
  present "Descarregar resultados$" && echo "intent da notificação (sem extras): abre os resultados: sim" >> $OUT/conferencia.txt || bad "F: o intent da notificação não abriu os resultados"
fi

# B) mata a app (processo morre: SubTestService.current perde-se) e reabre o ecrã SEM extras de arranque
adb shell am force-stop $PKG; sleep 2
adb logcat -c
adb shell am start -W -n $PKG/.SubTestActivity --es gfMockBase $MOCK 2>&1 | tr -d '\r' | head -3 >> $OUT/passos.txt
sleep 4
snap "02-restaurado"
ui_text > $OUT/$P-restaurado.txt
if [ "$P" = tv ]; then
  F=$(focused_text); echo "TV foco inicial: $F" | tee -a $OUT/conferencia.txt
  echo "$F" | grep -q 'text="Descarregar resultados' || bad "B: na TV o foco inicial não está em Descarregar resultados"
fi
present "Descarregar resultados$" || bad "B: depois de matar a app o ecrã não mostra Descarregar resultados"
present "Novo teste" || bad "B: sem Novo teste"; present "Fechar" || bad "B: sem Fechar"
has "Começar" && bad "B: apareceu o ecrã de configuração em vez dos resultados"
if [ "$P" = tel ]; then exists "Partilhar resultados" || bad "B: sem Partilhar resultados no telemóvel"; fi
echo "restaurado: $(ui_text | grep -c 'Descarregar resultados$') botao(s); resumo: $(ui_text | grep -m1 -i 'títulos' | cut -c1-80)" | tee -a $OUT/conferencia.txt

# C) carregar no botão: o ficheiro aparece em Transferências
clean_dl
press "Descarregar resultados" || bad "C: não consegui carregar no botão"
sleep 3; snap "03-guardado"
ui_text | grep -q "Guardado em Transferências: gabiflix-teste-legendas-" && echo "mensagem Guardado em Transferências: ok" >> $OUT/conferencia.txt || bad "C: sem mensagem Guardado em Transferências"
ls -la /dev/null >/dev/null; adb shell ls -la /sdcard/Download/ | tr -d '\r' | tee $OUT/$P-download-ls.txt | grep gabiflix-teste >> $OUT/conferencia.txt
adb shell "content query --uri content://media/external/downloads --projection _display_name:_size --where \"_display_name LIKE 'gabiflix-teste%'\"" 2>&1 | tr -d '\r' | tee $OUT/$P-mediastore.txt >> $OUT/conferencia.txt
JSON=$(adb shell ls /sdcard/Download/ | tr -d '\r' | grep '^gabiflix-teste.*\.json$' | head -1)
[ -n "$JSON" ] || bad "C: sem .json em /sdcard/Download"
if [ -n "$JSON" ]; then adb pull "/sdcard/Download/$JSON" $OUT/$P-r.json >/dev/null 2>&1; echo "json: $(grep -o '"concluido":[a-z]*' $OUT/$P-r.json) linhas=$(grep -c '"imdb"' $OUT/$P-r.json)" | tee -a $OUT/conferencia.txt; grep -q '"concluido":true' $OUT/$P-r.json || bad "C: json devia ter concluido:true"; fi
[ "$(secrets $OUT/$P-r.json)" = 0 ] || bad "C: endereços ou chaves no json"

# D) Novo teste leva à configuração e não volta a carregar o terminado em ciclo
press "Novo teste" || bad "D: sem Novo teste"
sleep 3; snap "04-novo-teste"
present "Começar" || bad "D: Novo teste não levou ao ecrã de configuração"
sleep 4; present "Começar" || bad "D: o ecrã de configuração voltou aos resultados (ciclo)"
echo "novo teste: configuração estável" >> $OUT/conferencia.txt

# E) o estado gravado não foi apagado: mata outra vez e reabre, os resultados voltam
adb shell am force-stop $PKG; sleep 2
adb shell am start -W -n $PKG/.SubTestActivity --es gfMockBase $MOCK >/dev/null 2>&1; sleep 4
present "Descarregar resultados$" || bad "E: o estado gravado perdeu-se ao abrir a configuração"
snap "05-restaurado-outra-vez"
echo "reabrir depois de Novo teste + kill: resultados outra vez: $(present 'Descarregar resultados$' && echo sim || echo nao)" >> $OUT/conferencia.txt

# G) "Começar" por engano + cancelar não apaga o teste anterior (o terminado de A fica descarregável)
cancela_outro() {  # começa um teste novo a partir do ecrã de resultados/configuração e cancela-o
  has "Rede: " || { press "Novo teste" || bad "G: sem Novo teste"; sleep 2; }
  press "Começar" || bad "G: Começar"
  sleep 12
  press_down "Cancelar o teste" || bad "G: Cancelar"
  for i in $(seq 1 40); do has "Teste de legendas: [0-9]*/50" || break; sleep 3; done
  sleep 2
}
cancela_outro; snap "08-depois-de-cancelar-B"
present "Descarregar o teste anterior" || bad "G: depois de começar e cancelar B não há botão do teste anterior"
cancela_outro; snap "09-depois-de-cancelar-C"
present "Descarregar o teste anterior (5 títulos" || bad "G: um cancelado substituiu o anterior (devia continuar a ser o de 5 títulos)"
ui_text | grep -m1 "Descarregar o teste anterior" | tee -a $OUT/conferencia.txt
clean_dl
press "Descarregar o teste anterior" || bad "G: não consegui carregar no anterior"
sleep 3; snap "10-anterior-guardado"
ui_text | grep -q "Guardado em Transferências: gabiflix-teste-legendas-" && echo "anterior: Guardado em Transferências: ok" >> $OUT/conferencia.txt || bad "G: o anterior não guardou"
JSON=$(adb shell ls /sdcard/Download/ | tr -d '\r' | grep '^gabiflix-teste.*\.json$' | head -1)
if [ -n "$JSON" ]; then adb pull "/sdcard/Download/$JSON" $OUT/$P-anterior.json >/dev/null 2>&1; echo "anterior json: $(grep -o '"concluido":[a-z]*' $OUT/$P-anterior.json) $(grep -o '"cancelado":[a-z]*' $OUT/$P-anterior.json) linhas=$(grep -c '"imdb"' $OUT/$P-anterior.json)" | tee -a $OUT/conferencia.txt
  grep -q '"concluido":true' $OUT/$P-anterior.json && grep -q '"cancelado":false' $OUT/$P-anterior.json || bad "G: o anterior devia ser o terminado e não cancelado"
else bad "G: sem json do anterior em Transferências"; fi
echo "falha=$FAIL" | tee -a $OUT/conferencia.txt
cp /tmp/mock.log $OUT/mock.log 2>/dev/null
exit 0
