#!/bin/bash
# Prova da escolha 50/100/300 do teste de legendas e do botão "Descarregar resultados" (emulador, celular e TV), com o servidor falso (8010) e os vídeos (8000).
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
clean_dl() { adb shell content delete --uri content://media/external/downloads --where "_display_name LIKE 'gabiflix-teste%'" >/dev/null 2>&1; adb shell 'rm -f /sdcard/Download/gabiflix-teste-legendas-*' >/dev/null 2>&1; }
exists() {  # o botão existe no ecrã (o ecrã de resultados é comprido: no telemóvel rola até ele)
  local t="$1"
  if [ "$P" = tel ]; then for i in 1 2 3 4; do [ -n "$(node_xy "$t")" ] && return 0; adb shell input swipe 540 1800 540 600 300; sleep 1; done; return 1; fi
  ui_text | grep -q -- "$t"
}
has() { ui_text | grep -q -- "$1"; }
secrets() { local n=$(grep -c -E -i "https?://|api[_-]?key|token|[A-Za-z0-9_-]{32,}" "$1" 2>/dev/null); echo "${n:-0}"; }
note "perfil=$P"

# 1) seletor: 50 por omissão, estimativa muda com 100 e 300, e volta a 50
start
snap "01-seletor-50"
ui_text > $OUT/$P-seletor-50.txt
has "✓ 50 títulos" || bad "50 não vem escolhido por omissão"
has "Estimativa: cerca de" || bad "sem estimativa"
E50=$(ui_text | grep "^Estimativa" | head -1)
press "100 títulos" || press "✓ 100 títulos" || bad "não consegui escolher 100"
has "✓ 100 títulos" || bad "100 não ficou escolhido"; snap "02-seletor-100"
E100=$(ui_text | grep "^Estimativa" | head -1)
press "300 títulos" || bad "não consegui escolher 300"
has "✓ 300 títulos" || bad "300 não ficou escolhido"; snap "03-seletor-300"
E300=$(ui_text | grep "^Estimativa" | head -1)
echo "estimativas: 50=[$E50] 100=[$E100] 300=[$E300]" | tee -a $OUT/conferencia.txt
[ "$E50" != "$E100" ] && [ "$E100" != "$E300" ] || bad "a estimativa não muda com a escolha"
press "50 títulos" || press "✓ 50 títulos"; has "✓ 50 títulos" || bad "não voltou a 50"

# 2) dados móveis (5G): aviso claro, e o teste não fica bloqueado
press "Rede: só Wi-Fi" || bad "botão da rede"
has "Atenção: em dados móveis" || bad "sem aviso de custo em dados móveis"; has "5G" || bad "estimativa sem 5G"
snap "04-rede-5g"
ui_text | grep -E "^Atenção|^Estimativa" | tee -a $OUT/conferencia.txt

# 3) Poupança (rápida no emulador), 50 títulos, em "Wi-Fi ou dados móveis": corre, mostra k/50, descarga durante o teste
start --es gfMode saver --es gfNet mobile --es gfSample 3
press "Começar" || bad "Começar"
sleep 15; snap "05-a-correr"
T=$(ui_text); echo "$T" | head -12 > $OUT/$P-a-correr.txt
echo "$T" | grep -q "Teste de legendas: [0-9]*/50" || bad "estado sem k/50: $(echo "$T" | head -3 | tr '\n' '~')"
echo "$T" | grep -q "Descarregar resultados (até agora)" || bad "botão de descarga não está visível durante o teste"
clean_dl
if press_down "Descarregar resultados (até agora)"; then
  sleep 3; snap "06-descarga-durante"
  ui_text | grep -q "Guardado em Transferências: gabiflix-teste-legendas-" && echo "descarga durante o teste: ok" >> $OUT/conferencia.txt || bad "descarga durante o teste não guardou"
else bad "não consegui carregar na descarga durante o teste"; fi
JSON=$(adb shell ls /sdcard/Download/ | tr -d '\r' | grep '\.json$' | head -1)
if [ -n "$JSON" ]; then
  adb pull "/sdcard/Download/$JSON" $OUT/$P-parcial.json >/dev/null 2>&1
  NP=$(grep -c '"imdb"' $OUT/$P-parcial.json)
  echo "parcial durante o teste: $(grep -o '"concluido":[a-z]*' $OUT/$P-parcial.json) linhas_json=$NP" | tee -a $OUT/conferencia.txt
  grep -q '"concluido":false' $OUT/$P-parcial.json || bad "parcial devia dizer concluido:false"
else bad "sem json da descarga parcial"; fi
# 4) cancelar: o botão de descarregar continua visível e os resultados parciais descarregam-se
press_down "Cancelar o teste" || bad "Cancelar (D-pad não chegou ao botão)"
for i in $(seq 1 40); do has "Teste de legendas: [0-9]*/50" || break; sleep 3; done
snap "07-cancelado"
exists "Descarregar resultados" || bad "depois de cancelar o botão Descarregar resultados não aparece"
press "Descarregar resultados" ; sleep 3; snap "08-cancelado-descarregado"   # sem limpar: o nome pode repetir-se (mesmo minuto) e a app tem de dar -2
TXT=$(adb shell ls -t /sdcard/Download/ | tr -d '\r' | grep '\.txt$' | head -1); JSON=$(adb shell ls -t /sdcard/Download/ | tr -d '\r' | grep '\.json$' | head -1)
mkdir -p $OUT/$P-cancelado; adb pull "/sdcard/Download/$TXT" $OUT/$P-cancelado/r.txt >/dev/null 2>&1; adb pull "/sdcard/Download/$JSON" $OUT/$P-cancelado/r.json >/dev/null 2>&1
NJ=$(grep -c '"leve":' $OUT/$P-cancelado/r.json); NL=$(grep -cE '^[0-9]+ \| tt[0-9]+ \| ' $OUT/$P-cancelado/r.txt)
echo "cancelado: medidos=$NJ lista_sorteada=$NL $(grep -o '"cancelado":[a-z]*' $OUT/$P-cancelado/r.json) $(grep -m1 'Semente do sorteio' $OUT/$P-cancelado/r.txt | sed 's/[0-9]\{6,\}/<semente>/')" | tee -a $OUT/conferencia.txt
[ "$NJ" -gt 0 ] && [ "$NJ" -lt 50 ] || bad "cancelado devia ter resultados parciais (medidos=$NJ)"
[ "$NL" = 50 ] || bad "a lista sorteada devia ter 50 títulos (tem $NL)"
grep -q '"semente":' $OUT/$P-cancelado/r.json && grep -q "Semente do sorteio" $OUT/$P-cancelado/r.txt || bad "sem semente no relatório"
grep -q '"cancelado":true' $OUT/$P-cancelado/r.json || bad "json sem cancelado:true"
grep -q "Rede em que os dados passaram" $OUT/$P-cancelado/r.txt || bad "relatório sem a rede usada"
[ "$(secrets $OUT/$P-cancelado/r.json)" = 0 ] && [ "$(secrets $OUT/$P-cancelado/r.txt)" = 0 ] || bad "endereços ou chaves nos ficheiros"
# moviehash: o servidor falso conferiu os hashes pedidos
CASA=$(grep -c "casa=1" /tmp/mock.log); NAO=$(grep -c "casa=0" /tmp/mock.log); FN=$(grep -c "filename=sim" /tmp/mock.log)
echo "moviehash no servidor falso: casa=1 em $CASA pedidos, casa=0 em $NAO, com filename $FN" | tee -a $OUT/conferencia.txt
[ "$CASA" -gt 0 ] || bad "nenhum pedido chegou com o moviehash certo do ficheiro"
grep -q '"hash_calculado":true' $OUT/$P-cancelado/r.json && grep -q '"pt_do_hash":1' $OUT/$P-cancelado/r.json || bad "o relatório não regista legendas PT do hash"
grep "legenda escolhida do hash\|moviehash calculado\|ficheiro identificado" $OUT/$P-cancelado/r.txt | tee -a $OUT/conferencia.txt

# 5) um teste que acaba (5 títulos): o botão está no fim
start --es gfMode saver --es gfSample 3 --es gfTitles 5 --es gfAutoStart 1
for i in $(seq 1 100); do has "Descarregar resultados$" && break; sleep 5; done
snap "09-fim"
has "Descarregar resultados$" || bad "no fim o botão Descarregar resultados não aparece"
clean_dl
press "Descarregar resultados"; sleep 3; snap "10-fim-descarregado"
ui_text | grep -q "Guardado em Transferências: gabiflix-teste-legendas-" && echo "descarga no fim: ok" >> $OUT/conferencia.txt || bad "descarga no fim não guardou"
echo "falha=$FAIL" | tee -a $OUT/conferencia.txt
cp /tmp/mock.log $OUT/mock.log 2>/dev/null
exit 0
