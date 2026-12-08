#!/bin/bash
# Mais Tarde da TV (grelha de cartazes; emulador Android TV API 30): navegar com o comando, filtros, ordens, OK longo, marcar como visto, selecionar vários e remover, estado vazio.
# $1 = apk. Servidor de mentira local (site, conta, Cinemeta, imagens): tools/maistarde-lista-test/mock_tv.py. Nenhum addon, nenhuma chave.
# Cada verificação escreve "OK" ou "FALHA" em shots/resultado-tv.txt; as capturas ficam em shots/.
APK=$1; OUT=${OUT:-shots}; mkdir -p "$OUT"; RES=$OUT/resultado-tv.txt; : > "$RES"
PKG=io.github.gabrielxyz404.gabiflix
UI=tools/android-subs-test/ui.py
PORT=8321; M=http://10.0.2.2:$PORT; H=http://127.0.0.1:$PORT
say() { echo "$*" | tee -a "$RES"; }
snap() { sleep "${2:-0.6}"; adb exec-out screencap -p > "$OUT/tv-$1.png"; }
dump() { adb shell uiautomator dump /sdcard/u.xml >/dev/null 2>&1; adb shell cat /sdcard/u.xml 2>/dev/null; }
texts() { dump | python3 $UI texts 2>/dev/null; }
focus() { dump | python3 $UI focus 2>/dev/null; }
tem() { texts | grep -qiE "$1"; }
tecla() { for k in "$@"; do adb shell input keyevent "$k"; sleep 0.7; done; }
longo() { adb shell input keyevent --longpress KEYCODE_DPAD_CENTER; sleep 1.2; }
ok() { if [ "$2" = "1" ]; then say "OK    $1"; else say "FALHA $1 ${3:+($3)}"; fi; }
lib() { curl -s "$H/_lib"; }
nlib() { lib | python3 -c "
import sys,json
d=json.load(sys.stdin)
print($1)"; }
set -x
adb wait-for-device
for i in $(seq 1 90); do [ "$(adb shell getprop sys.boot_completed | tr -d '\r')" = 1 ] && break; sleep 2; done
sleep 10
adb root >/dev/null 2>&1; sleep 3
adb shell settings put global hide_error_dialogs 1
adb shell settings put system screen_off_timeout 1800000
adb logcat -G 16M >/dev/null 2>&1
adb shell input keyevent HOME; sleep 2
adb shell input keyevent KEYCODE_DPAD_DOWN; sleep 1
adb uninstall $PKG >/dev/null 2>&1; adb install -r "$APK" >/dev/null || adb install -r "$APK"
{ adb shell getprop ro.build.version.sdk; adb shell wm size; adb shell wm density; } | tr -d '\r' >> "$RES"
pkill -f mock_tv.py; nohup python3 tools/maistarde-lista-test/mock_tv.py $PORT "$PWD" >/tmp/mock.out 2>&1 &
sleep 3; curl -s "$H/_ctl?reset=1" >/dev/null; curl -s "$H/_ctl?libreset=conta" >/dev/null

abre() { adb shell am start -n $PKG/.tv.TvHomeActivity --ez gfPerf true --es gfTestSiteHosts "$M/novo/,$M/antigo/" --es gfTestApi "$M/" --ez gfTestApiLive true --ez gfTestLibrary true >/dev/null 2>&1; }
limpa() { adb shell am force-stop $PKG; adb shell pm clear $PKG >/dev/null; adb logcat -c; }
atual() { adb shell dumpsys activity activities | grep -m1 mResumedActivity | tr -d '\r'; }

# ---------- 1. a lista ----------
limpa; curl -s "$H/_ctl?libreset=conta" >/dev/null; abre; sleep 16; snap 01-lista
T=$(texts); echo "$T" > "$OUT/textos-01.txt"
ok "abre o Mais Tarde (ecrã próprio)" $(atual | grep -q TvLibraryActivity && echo 1 || echo 0) "$(atual)"
ok "título e contagens (Tudo 28: os 5 vistos ficam escondidos)" $(echo "$T" | grep -q "Mais Tarde" && echo "$T" | grep -qE "Tudo.*28" && echo 1 || echo 0)
ok "sem filtros Por ver / Vistos" $(echo "$T" | grep -qE "Por ver|Vistos" && echo 0 || echo 1)
ok "nenhum título visto aparece (etiqueta Visto, filme visto sem marca)" $(echo "$T" | grep -qE "Visto|Visto Sem Marca" && echo 0 || echo 1)
ok "títulos em português (nenhum nome em inglês da conta)" $(echo "$T" | grep -q "Original EN" && echo 0 || echo 1)
ok "há cartazes com ano e tipo (descrição de cada cartaz)" $(echo "$T" | grep -qE "20[0-9]{2} · (Filme|Série)" && echo 1 || echo 0)
ok "o foco entra na primeira linha" $([ -n "$(focus)" ] && echo 1 || echo 0) "$(focus)"
F0=$(focus)
tecla DPAD_DOWN DPAD_DOWN; snap 02-baixo
F2=$(focus); ok "baixo desce de linha" $([ "$F2" != "$F0" ] && [ -n "$F2" ] && echo 1 || echo 0) "$F0 -> $F2"
tecla DPAD_UP DPAD_UP DPAD_UP; snap 03-filtros
FC=$(focus); ok "cima na primeira linha leva aos filtros" $(echo "$FC" | grep -q "Tudo" && echo 1 || echo 0) "$FC"

# ---------- 2. filtros e ordens ----------
tecla DPAD_RIGHT DPAD_CENTER; sleep 1; snap 04-filmes
ok "filtro Filmes: 19 títulos" $(tem "19 títulos" && echo 1 || echo 0)
tecla DPAD_RIGHT DPAD_CENTER; sleep 1; snap 05-series
ok "filtro Séries (e Filmes sai): 9 títulos" $(tem "9 títulos" && echo 1 || echo 0)
tecla DPAD_RIGHT DPAD_CENTER; sleep 1; snap 06-az
ok "ordem A–Z" $(tem "A–Z" && echo 1 || echo 0)
tecla DPAD_CENTER; sleep 1; snap 07-ano
ok "ordem por ano" $(tem "Ordenar: Ano" && echo 1 || echo 0)
tecla DPAD_CENTER; sleep 1
ok "ordem volta a 'Adicionados há pouco'" $(tem "Adicionados há pouco" && echo 1 || echo 0)
# novo episódio: nas séries (a ficha é pedida uma vez por série)
NE=0; tecla DPAD_DOWN
for i in $(seq 1 12); do if tem "Novo episódio"; then NE=1; break; fi; tecla DPAD_DOWN; done
snap 08-novo-episodio
ok "etiqueta 'Novo episódio' numa série" $NE
FICHAS=$(curl -s "$H/_log" | python3 -c "
import sys,json,collections
L=json.load(sys.stdin); c=collections.Counter(e['p'] for e in L if '/cinemeta/meta/series/' in e['p'])
print(max(c.values()) if c else 0, len(c))")
ok "uma ficha por série, no máximo (máx por série / séries pedidas: $FICHAS)" $(echo "$FICHAS" | awk '{print ($1<=1 && $2>0)?1:0}')

# ---------- 3. OK longo: folha de opções ----------
tecla DPAD_UP DPAD_UP DPAD_UP DPAD_UP DPAD_UP DPAD_UP DPAD_UP DPAD_UP DPAD_UP DPAD_UP DPAD_UP DPAD_UP DPAD_UP DPAD_UP; tecla DPAD_LEFT DPAD_LEFT DPAD_LEFT DPAD_LEFT DPAD_LEFT DPAD_CENTER; sleep 1   # chips: volta a Tudo
tecla DPAD_DOWN; sleep 0.5
S0=$(nlib "sum(1 for i in d if i['state'].get('flaggedWatched',0)>0 and i.get('removed'))")
FIRST=$(focus | awk -F", " '{print $1}')   # o título do primeiro cartão (depende do índice do dia, por isso não vai fixo)
longo; snap 09-folha
T=$(texts)
ok "OK longo abre a folha com Abrir a ficha / Marcar como visto / Selecionar vários / Remover" $(echo "$T" | grep -q "Abrir a ficha" && echo "$T" | grep -q "Marcar como visto" && echo "$T" | grep -q "Selecionar vários" && echo "$T" | grep -q "Remover do Mais Tarde" && echo 1 || echo 0)
tecla DPAD_DOWN DPAD_CENTER; sleep 2; snap 10-visto
S1=$(nlib "sum(1 for i in d if i['state'].get('flaggedWatched',0)>0 and i.get('removed'))")
T=$(texts); tecla MENU; sleep 2; snap 10b-anulado
ok "Marcar como visto: sai da lista e fica gravado como visto + removido na conta ($S0 -> $S1)" $([ "$S1" -gt "$S0" ] && [ -n "$FIRST" ] && ! echo "$T" | grep -q "$FIRST" && echo 1 || echo 0)
ok "aviso 'Menu: Anular' depois de marcar como visto" $(echo "$T" | grep -q "Anular" && echo 1 || echo 0)
S2=$(nlib "sum(1 for i in d if i['state'].get('flaggedWatched',0)>0 and i.get('removed'))")
ok "Menu anula: o título volta à lista e à conta ($S1 -> $S2)" $([ "$S2" -lt "$S1" ] && tem "$FIRST" && echo 1 || echo 0)
tecla DPAD_CENTER; sleep 3
ok "OK curto abre a ficha" $(atual | grep -q TvDetailActivity && echo 1 || echo 0) "$(atual)"
tecla BACK; sleep 2
ok "Voltar da ficha regressa ao Mais Tarde" $(atual | grep -q TvLibraryActivity && echo 1 || echo 0) "$(atual)"
R0=$(nlib "sum(1 for i in d if i.get('removed'))")
longo; tecla DPAD_DOWN DPAD_DOWN DPAD_DOWN DPAD_CENTER; sleep 2; snap 11-removido
R1=$(nlib "sum(1 for i in d if i.get('removed'))")
ok "Remover do Mais Tarde: gravado na conta ($R0 -> $R1)" $([ "$R1" -gt "$R0" ] && echo 1 || echo 0)

# ---------- 4. selecionar vários e remover ----------
longo; tecla DPAD_DOWN DPAD_DOWN DPAD_CENTER; sleep 1; snap 12-selecionar
ok "Selecionar vários: '1 escolhido'" $(tem "1 escolhido" && echo 1 || echo 0)
tecla DPAD_DOWN DPAD_CENTER DPAD_DOWN DPAD_CENTER; sleep 1; snap 13-escolhidos
ok "OK escolhe: '3 escolhidos'" $(tem "3 escolhidos" && echo 1 || echo 0)
tecla BACK; sleep 1
ok "Voltar sai da seleção e fica no Mais Tarde" $(! tem "escolhidos" && atual | grep -q TvLibraryActivity && echo 1 || echo 0) "$(atual)"
longo; tecla DPAD_DOWN DPAD_DOWN DPAD_CENTER; sleep 1
tecla DPAD_RIGHT DPAD_CENTER; sleep 1; tecla DPAD_RIGHT DPAD_CENTER; sleep 1   # na grelha os vizinhos escolhem-se para o lado
longo; snap 14-acoes-escolhidos
ok "OK longo na seleção: ações dos escolhidos" $(tem "Remover do Mais Tarde" && tem "Escolher todos" && echo 1 || echo 0)
R2=$(nlib "sum(1 for i in d if i.get('removed'))")
P0=$(curl -s "$H/_log" | python3 -c "
import sys,json
print(sum(1 for e in json.load(sys.stdin) if e.get('api')=='datastorePut' and e.get('changes',0)==3))")
tecla DPAD_DOWN DPAD_CENTER; sleep 1; snap 15-confirmar
ok "confirmação antes de remover vários" $(tem "Remover 3 títulos" && echo 1 || echo 0)
tecla DPAD_DOWN DPAD_CENTER; sleep 3
R3=$(nlib "sum(1 for i in d if i.get('removed'))")
P1=$(curl -s "$H/_log" | python3 -c "
import sys,json
print(sum(1 for e in json.load(sys.stdin) if e.get('api')=='datastorePut' and e.get('changes',0)==3))")
ok "remover 3: gravados de uma vez ($R2 -> $R3, pedidos com 3 alterações: $P0 -> $P1)" $([ "$R3" -eq $((R2 + 3)) ] && [ "$P1" -gt "$P0" ] && echo 1 || echo 0)
snap 16-depois
tecla BACK; sleep 2
ok "Voltar leva ao Início" $(atual | grep -q TvHomeActivity && echo 1 || echo 0) "$(atual)"

# ---------- 5. rolagem (informação) ----------
limpa; curl -s "$H/_ctl?libreset=conta" >/dev/null; abre; sleep 14
adb shell dumpsys gfxinfo $PKG reset >/dev/null 2>&1
for i in $(seq 1 6); do for k in DPAD_DOWN DPAD_DOWN DPAD_DOWN DPAD_UP DPAD_UP DPAD_UP; do adb shell input keyevent $k; sleep 0.18; done; done; sleep 1
adb shell dumpsys gfxinfo $PKG | grep -E "Total frames rendered|Janky frames|50th|90th|95th" | tee -a "$RES"
snap 17-fundo

# ---------- 6. estado vazio ----------
limpa; curl -s "$H/_ctl?libreset=vazio" >/dev/null; abre; sleep 12; snap 18-vazio
ok "estado vazio explica como guardar um título" $(tem "O teu Mais Tarde está vazio" && tem "Mais Tarde" && echo 1 || echo 0)
curl -s "$H/_ctl?libreset=conta" >/dev/null
FAT=$(adb logcat -d | grep -cE "FATAL EXCEPTION")
ok "nenhum erro fatal no registo" $([ "$FAT" = 0 ] && echo 1 || echo 0) "$FAT"
adb logcat -d | grep -E "AndroidRuntime|TvLibrary" | head -20 >> "$RES"
exit 0
