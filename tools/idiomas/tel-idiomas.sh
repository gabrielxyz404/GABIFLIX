#!/bin/bash
# Língua da interface no telemóvel (emulador API 34): a app abre o site de teste (servido pelo CI) já em alemão e inglês; Início, Definições > Interface, Mais Tarde, Addons.
# O site de teste: /set-<lang>.html grava a língua e salta para a rota pedida. Capturas em shots-tel/. Uso: tel-idiomas.sh <apk>
set -x
APK=${1:-apks/novo.apk}; PKG=io.github.gabrielxyz404.gabiflix
rm -rf shots-tel site; mkdir -p shots-tel site; : > shots-tel/log.txt
# arranque do emulador e instalação como nas outras provas do telemóvel (pronto: espera o sistema assentar, adb root, sem launcher)
P=tel; L=idiomas; OUT=shots-tel; . tools/pacote-b-test/comum.sh
pronto
adb shell wm size 1080x2400; adb shell wm density 420
instala "$APK"
cp -r ui/. site/
# sem conta (uma chave de mentira faria a app sair da sessão ao falhar o pedido): o ecrã de entrada, as Definições e o resto abrem na mesma
page() { # $1 língua  $2 nome  $3 rota
  printf '<!doctype html><meta charset=utf-8><script>try{localStorage.setItem("fp.settings",JSON.stringify({lang:"%s"}))}catch(e){}location.replace("index.html%s")</script>' "$1" "$3" > "site/set-$1-$2.html"
}
for L in de en fr es; do
  page $L login "#/login"; page $L conta "#/settings"; page $L idioma "#/settings?sec=interface"; page $L maistarde "#/library"; page $L addons "#/addons"
done
(cd site && nohup python3 -m http.server 8099 >/tmp/site.log 2>&1 </dev/null &)
sleep 2; curl -sI http://127.0.0.1:8099/index.html | head -1
n=0
shot() { sleep "${2:-3}"; n=$((n+1)); f=$(printf "%02d-%s" $n "$1"); timeout 60 adb exec-out screencap -p > "shots-tel/$f.png"; [ -s "shots-tel/$f.png" ] || { echo "captura vazia: $f (emulador caiu)"; exit 1; }; }
abre() { adb shell am force-stop $PKG; sleep 1; adb shell am start -n $PKG/.MainActivity --es gfTestWeb "http://10.0.2.2:8099/$1" >/dev/null; }
for L in de en; do
  abre set-$L-login.html;    shot "$L-entrada" 35
  abre set-$L-conta.html;    shot "$L-definicoes-conta" 10
  abre set-$L-idioma.html;   shot "$L-definicoes-idioma" 10
  abre set-$L-maistarde.html; shot "$L-maistarde" 10
  abre set-$L-addons.html;   shot "$L-addons" 10
done
for L in fr es; do abre set-$L-idioma.html; shot "$L-definicoes-idioma" 10; done
adb shell dumpsys activity activities | grep -m1 ResumedActivity >> shots-tel/log.txt
adb logcat -d | grep -E "FATAL EXCEPTION|ANR in" | head -5 > shots-tel/falhas.txt || true
# se o emulador caiu a meio (capturas vazias), falha para o CI tentar de novo
for f in shots-tel/*.png; do [ -s "$f" ] || { echo "captura vazia: $f"; exit 1; }; done
