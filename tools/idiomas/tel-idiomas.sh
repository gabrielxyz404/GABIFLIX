#!/bin/bash
# Língua da interface no telemóvel (emulador API 34): a app abre o site de teste (servido pelo CI) já em alemão e inglês; Início, Definições > Interface, Mais Tarde, Addons.
# O site de teste: /set-<lang>.html grava a língua e uma conta de mentira e salta para a rota pedida. Capturas em shots-tel/. Uso: tel-idiomas.sh <apk>
set -x
APK=${1:-apks/novo.apk}; PKG=io.github.gabrielxyz404.gabiflix
rm -rf shots-tel site; mkdir -p shots-tel site; : > shots-tel/log.txt
# arranque do emulador e instalação como nas outras provas do telemóvel (pronto: espera o sistema assentar, adb root, sem launcher)
P=tel; L=idiomas; OUT=shots-tel; . tools/pacote-b-test/comum.sh
pronto
adb shell wm size 1080x2400; adb shell wm density 420
instala "$APK"
cp -r ui/. site/
# "login" é sem conta (ecrã leve): com conta, o Início carrega dezenas de cartazes e o emulador (swiftshader) já caiu a meio da primeira captura
for L in de en; do for R in login settings library addons; do
  case $R in login) H="#/login";; *) H="#/$R";; esac
  if [ $R = login ]; then AUTH=""; else AUTH='localStorage.setItem("fp.auth",JSON.stringify({key:"fake-auth-key",email:"tester@example.com"}));'; fi
  printf '<!doctype html><meta charset=utf-8><script>try{localStorage.setItem("fp.settings",JSON.stringify({lang:"%s"}));%s}catch(e){}location.replace("index.html%s")</script>' "$L" "$AUTH" "$H" > site/set-$L-$R.html
done; done
(cd site && nohup python3 -m http.server 8099 >/tmp/site.log 2>&1 </dev/null &)
sleep 2; curl -sI http://127.0.0.1:8099/index.html | head -1
n=0
shot() { sleep "${2:-3}"; n=$((n+1)); f=$(printf "%02d-%s" $n "$1"); timeout 60 adb exec-out screencap -p > "shots-tel/$f.png"; [ -s "shots-tel/$f.png" ] || { echo "captura vazia: $f (emulador caiu)"; exit 1; }; }
abre() { adb shell am force-stop $PKG; sleep 1; adb shell am start -n $PKG/.MainActivity --es gfTestWeb "http://10.0.2.2:8099/$1" >/dev/null; }
tocar() { adb shell uiautomator dump /sdcard/u.xml >/dev/null 2>&1; xy=$(adb shell cat /sdcard/u.xml | python3 tools/android-subs-test/ui.py xy "$1"); echo "tocar $1 -> $xy" >> shots-tel/log.txt; [ -n "$xy" ] && adb shell input tap $xy; }
for L in de en; do
  if [ $L = de ]; then TAB=Oberfläche; else TAB=Interface; fi
  abre set-$L-login.html;    shot "$L-login" 20
  abre set-$L-settings.html; shot "$L-definicoes-conta" 14
  tocar "$TAB"; shot "$L-definicoes-idioma" 3
  abre set-$L-library.html;  shot "$L-maistarde" 14
  abre set-$L-addons.html;   shot "$L-addons" 14
done
# escolher pelo toque: Definições > Interface > Français
abre set-en-settings.html; sleep 14; tocar Interface; sleep 2; tocar Français; shot escolher-frances 8
adb shell dumpsys activity activities | grep -m1 ResumedActivity >> shots-tel/log.txt
adb logcat -d | grep -E "FATAL EXCEPTION|ANR in" | head -5 > shots-tel/falhas.txt || true
# se o emulador caiu a meio (capturas vazias), falha para o CI tentar de novo
for f in shots-tel/*.png; do [ -s "$f" ] || { echo "captura vazia: $f"; exit 1; }; done
