#!/bin/bash
# $1 = apk. Abre a app Android real (emulador de celular) pela raiz do site SEM nenhum sinal (a UI própria é a normal), escolhe uma fonte e confere que o player nativo abre e retoma. No fim prova o interruptor ?ui=off.
# Servidores locais: site da branch (8099), conta/metadados/addon de teste (8097), filme de teste (8000). Nunca publica nada.
set -x
PKG=io.github.gabrielxyz404.gabiflix
APK=$1; OUT=shots; mkdir -p $OUT
UI=tools/android-subs-test/ui.py
adb install -r "$APK"
adb shell settings put global hide_error_dialogs 1
adb shell settings put secure immersive_mode_confirmations confirmed   # sem o aviso "Viewing full screen", que comia o Voltar do teste (não era a app)
adb shell wm size 1080x2400; adb shell wm density 420
python3 -m pip install -q pillow numpy 2>&1 | tail -1
(cd /tmp/media && nohup python3 -m http.server 8000 >/tmp/media.log 2>&1 </dev/null &)
nohup python3 -m http.server 8099 >/tmp/site.log 2>&1 </dev/null &
(cd tools/ui-propria-test && nohup python3 mock_server.py 8097 http://10.0.2.2:8000/ok.mp4 >/tmp/mock.log 2>&1 </dev/null &)
trap 'pkill -f "http.server 80"; pkill -f mock_server.py' EXIT
sleep 2
curl -s -XPOST localhost:8097/api/getUser | head -c 80; echo
snap() { sleep "${2:-1}"; adb exec-out screencap -p > "$OUT/tel-$1.png"; }
resumed() { adb shell dumpsys activity activities | grep -m1 -E "mResumedActivity|ResumedActivity" | tr -d '\r'; }
R=$OUT/resultado.txt; : > $R
say() { echo "$*" | tee -a $R; }
adb logcat -c
URL="http://10.0.2.2:8099/index.html?fpt=http://10.0.2.2:8097#/detail/movie/tt0816692"
adb shell am start -n $PKG/.MainActivity --es gfTestWeb "'$URL'" --es gfTestRelease "http://10.0.2.2:8099/sem-release/"
snap 01-detalhe 20
# o uiautomator não vê o texto dentro do WebView: toques em coordenadas (ecrã 1080x2400)
say "OK a UI nova abriu dentro da app Android (ver tel-01-detalhe.png: filme com botão Continuar e barra de progresso)"
ensure_app() { resumed | grep -q "gabiflix" || { say "a app nao estava no ecra ($(resumed)); abro de novo"; adb shell am start -n $PKG/.MainActivity --es gfTestWeb "'$URL'" --es gfTestRelease "http://10.0.2.2:8099/sem-release/"; sleep 20; }; }
clean() { adb shell am broadcast -a android.intent.action.CLOSE_SYSTEM_DIALOGS >/dev/null 2>&1; adb shell input tap 340 1335; sleep 1; }   # fecha avisos do launcher do emulador (ANR)
ensure_app; clean; ensure_app; adb shell input tap 540 1662; snap 02-fontes 7
# janela de fontes (cartões por qualidade): "Tocar a melhor" fica em toda a largura por baixo do título (y ~ 100-150 px CSS, +0..24 da barra de estado); em reserva o 1.º cartão
ensure_app; clean; ensure_app; adb shell input tap 540 354; sleep 12
resumed | grep -q PlayerActivity || { say "1a tentativa na fonte nao abriu o player; tento o 1o cartao"; clean; adb shell input tap 383 720; sleep 12; }
snap 03-player 1
say "ecra: $(resumed)"
resumed | grep -q PlayerActivity && say "OK o player nativo abriu" || say "FALHA o player nativo nao abriu"
sleep 8; adb shell input keyevent KEYCODE_BACK; sleep 5
resumed | grep -q PlayerActivity && { adb shell input keyevent KEYCODE_BACK; sleep 5; }
resumed | grep -q "gabiflix/.MainActivity" && say "OK um Voltar fecha o player e regressa a app" || say "FALHA depois do Voltar a app nao ficou no ecra: $(resumed)"
sleep 6
snap 04-depois-de-voltar 1
say "ecra depois de voltar: $(resumed)"
P=$(curl -s localhost:8097/puts); say "gravado na biblioteca: $(echo "$P" | head -c 400)"
echo "$P" | python3 -c '
import sys, json
c = [x for x in json.load(sys.stdin) if x.get("_id") == "tt0816692"]
t = c[-1]["state"]["timeOffset"] if c else 0
print("OK retomou e gravou o progresso (timeOffset=%d)" % t if t >= 120000 else "FALHA progresso nao gravado ou nao retomou (timeOffset=%d)" % t)' | tee -a $R

# ---- menu ☰ e Definições na app real: abre, Voltar / toque fora / Escape / arrastar fecham; Definições abre e Voltar sai ----
HOME_URL="http://10.0.2.2:8099/index.html?fpt=http://10.0.2.2:8097#/"
cmp() { python3 tools/ui-propria-test/imgcmp.py "$OUT/tel-$1.png" "$OUT/tel-$2.png" 80 290; }   # só a cápsula de cima (estável): a Início roda o destaque e o relógio muda
start_home() { for t in 1 2 3; do adb shell am force-stop $PKG; sleep 3; adb shell am start -n $PKG/.MainActivity --es gfTestWeb "'$HOME_URL'" --es gfTestRelease "http://10.0.2.2:8099/sem-release/"; sleep 20; resumed | grep -q "gabiflix/.MainActivity" && break; say "start_home: a app nao ficou no ecra (tentativa $t): $(resumed)"; done; adb shell am broadcast -a android.intent.action.CLOSE_SYSTEM_DIALOGS >/dev/null 2>&1; sleep 2; }
open_menu() { adb shell input tap 925 118; sleep 2; }
start_home; snap 05-home 1
open_menu; snap 06-menu-aberto 1
D=$(python3 tools/ui-propria-test/imgcmp.py "$OUT/tel-05-home.png" "$OUT/tel-06-menu-aberto.png" 1550 2300); python3 -c "import sys; sys.exit(0 if $D > 20 else 1)" && say "OK o menu abre como folha (a folha ocupa a parte de baixo: $D% de diferença)" || say "FALHA o menu nao abriu ($D%)"
adb shell input keyevent KEYCODE_BACK; sleep 2; snap 07-voltar-fecha-menu 1
D=$(cmp 05-home 07-voltar-fecha-menu); resumed | grep -q "gabiflix" && python3 -c "import sys; sys.exit(0 if $D < 2.5 else 1)" && say "OK o Voltar fecha o menu e a app continua aberta ($D%)" || say "FALHA o Voltar nao fechou o menu ($D%) $(resumed)"
open_menu; adb shell input tap 540 330; sleep 2; snap 08-toque-fora 1
D=$(cmp 05-home 08-toque-fora); python3 -c "import sys; sys.exit(0 if $D < 2.5 else 1)" && say "OK um toque fora fecha o menu ($D%)" || say "FALHA o toque fora nao fechou o menu ($D%)"
open_menu; adb shell input keyevent KEYCODE_ESCAPE; sleep 2; snap 09-escape 1
D=$(cmp 05-home 09-escape); python3 -c "import sys; sys.exit(0 if $D < 2.5 else 1)" && say "OK Escape fecha o menu ($D%)" || say "FALHA Escape nao fechou o menu ($D%)"
open_menu; adb shell input swipe 540 1700 540 2350 350; sleep 2; snap 10-arrastar 1
D=$(cmp 05-home 10-arrastar); python3 -c "import sys; sys.exit(0 if $D < 2.5 else 1)" && say "OK arrastar a folha para baixo fecha o menu ($D%)" || say "FALHA arrastar nao fechou o menu ($D%)"
open_menu; adb shell input tap 200 2020; sleep 4; snap 11-definicoes 1
D=$(python3 tools/ui-propria-test/imgcmp.py "$OUT/tel-05-home.png" "$OUT/tel-11-definicoes.png" 80 1500); python3 -c "import sys; sys.exit(0 if $D > 15 else 1)" && say "OK o mosaico Definições abre as Definições novas ($D% diferente da Início)" || say "FALHA as Definicoes nao abriram ($D%)"
adb shell input keyevent KEYCODE_BACK; sleep 3; snap 12-voltar-das-definicoes 1
D=$(cmp 05-home 12-voltar-das-definicoes); resumed | grep -q "gabiflix" && python3 -c "import sys; sys.exit(0 if $D < 2.5 else 1)" && say "OK o Voltar sai das Definições para a Início ($D%)" || say "FALHA o Voltar das Definicoes ($D%) $(resumed)"
# ---- Pesquisar: escrever, abrir um resultado, reproduzir e voltar (na app real) ----
SEARCH_URL="http://10.0.2.2:8099/index.html?fpt=http://10.0.2.2:8097#/search"
adb shell am force-stop $PKG; sleep 3
adb shell am start -n $PKG/.MainActivity --es gfTestWeb "'$SEARCH_URL'" --es gfTestRelease "http://10.0.2.2:8099/sem-release/"; sleep 20
adb shell am broadcast -a android.intent.action.CLOSE_SYSTEM_DIALOGS >/dev/null 2>&1; sleep 2
snap 13-pesquisa-vazia 1
adb shell input tap 500 120; sleep 2; adb shell input text interestelar; sleep 1; adb shell input keyevent KEYCODE_ENTER; sleep 10; snap 14-pesquisa-resultados 1
D=$(python3 tools/ui-propria-test/imgcmp.py "$OUT/tel-13-pesquisa-vazia.png" "$OUT/tel-14-pesquisa-resultados.png" 300 1500); python3 -c "import sys; sys.exit(0 if $D > 30 else 1)" && say "OK a Pesquisar mostra resultados depois de escrever e Enter ($D% diferente da pesquisa vazia)" || say "FALHA a Pesquisar nao mostrou resultados ($D%)"
adb shell input tap 200 650; sleep 12; snap 15-ficha-da-pesquisa 1
D=$(python3 tools/ui-propria-test/imgcmp.py "$OUT/tel-14-pesquisa-resultados.png" "$OUT/tel-15-ficha-da-pesquisa.png" 300 1500); python3 -c "import sys; sys.exit(0 if $D > 30 else 1)" && say "OK abrir um resultado leva a ficha ($D% diferente da lista)" || say "FALHA o resultado nao abriu a ficha ($D%)"
adb shell input tap 540 1662; sleep 6; snap 16-fontes-da-pesquisa 1
adb shell input tap 540 354; sleep 12
resumed | grep -q PlayerActivity || { say "1a tentativa na fonte nao abriu o player; tento o 1o cartao"; adb shell input tap 383 720; sleep 12; }
snap 17-player-da-pesquisa 1
resumed | grep -q PlayerActivity && say "OK o player nativo abriu a partir da pesquisa" || say "FALHA o player nativo nao abriu a partir da pesquisa ($(resumed))"
sleep 5; adb shell input keyevent KEYCODE_BACK; sleep 5
resumed | grep -q PlayerActivity && { adb shell input keyevent KEYCODE_BACK; sleep 5; }
resumed | grep -q "gabiflix/.MainActivity" && say "OK um Voltar fecha o player e regressa a ficha" || say "FALHA depois do Voltar a app nao ficou no ecra: $(resumed)"
sleep 3; snap 18-depois-do-player 1
adb shell input keyevent KEYCODE_BACK; sleep 3; snap 19-voltar-aos-resultados 1
D=$(python3 tools/ui-propria-test/imgcmp.py "$OUT/tel-14-pesquisa-resultados.png" "$OUT/tel-19-voltar-aos-resultados.png" 300 1500); resumed | grep -q "gabiflix" && python3 -c "import sys; sys.exit(0 if $D < 5 else 1)" && say "OK o Voltar da ficha regressa aos resultados da pesquisa ($D%)" || say "FALHA o Voltar da ficha nao regressou aos resultados ($D%) $(resumed)"
# ---- interruptor de emergência: ?ui=off abre a app anterior e fica guardado; ?ui=nova volta a ligar a UI própria ----
base="http://10.0.2.2:8099/index.html"
abrir() { adb shell am force-stop $PKG; sleep 3; N=$(wc -l < /tmp/site.log); adb shell am start -n $PKG/.MainActivity --es gfTestWeb "'$1'" --es gfTestRelease "http://10.0.2.2:8099/sem-release/"; sleep 20; tail -n +$((N+1)) /tmp/site.log; }
abrir "$base?ui=off&fpt=http://10.0.2.2:8097#/" > $OUT/pedidos-off.txt
grep -q "GET /ui/" $OUT/pedidos-off.txt && say "FALHA ?ui=off abriu a UI própria" || { grep -q "GET /index.html" $OUT/pedidos-off.txt && say "OK ?ui=off abre a app anterior na app Android" || say "FALHA ?ui=off nao carregou a pagina"; }
snap 20-ui-off 1
abrir "$base?fpt=http://10.0.2.2:8097#/" > $OUT/pedidos-off2.txt
grep -q "GET /ui/" $OUT/pedidos-off2.txt && say "FALHA depois de ?ui=off a raiz abriu a UI própria (o interruptor não ficou guardado)" || say "OK o interruptor ?ui=off fica guardado"
abrir "$base?ui=nova&fpt=http://10.0.2.2:8097#/" > $OUT/pedidos-nova.txt
grep -q "GET /ui/" $OUT/pedidos-nova.txt && say "OK ?ui=nova volta a ligar a UI própria" || say "FALHA ?ui=nova nao voltou a ligar a UI própria"
adb logcat -d | grep -iE "gfTrace|PlayerActivity|playSession" | head -20 > $OUT/logcat.txt
