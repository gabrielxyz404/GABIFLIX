#!/bin/bash
# Prova no emulador a rotação de chave: o app instalado com o APK assinado pela chave ANTIGA atualiza no lugar para o APK da chave NOVA
# (adb install -r e o atualizador do próprio app), com os dados preservados; e as recusas que têm de existir (chave de um terceiro; chave antiga por cima da nova).
# uso: run.sh <pasta com antigo.apk novo.apk errado.apk antigo-por-cima.apk> <nome do perfil> [phone|tv]
set -x
PKG=io.github.gabrielxyz404.gabiflix
D="$1"; NOME="$2"; TIPO="${3:-phone}"
OUT=shots/$NOME; mkdir -p "$OUT"
RES=$OUT/resultado.txt; : > $RES
UI=tools/android-subs-test/ui.py
ok() { echo "$1: $2" | tee -a $RES; }
dump() { adb shell uiautomator dump /sdcard/u.xml >/dev/null 2>&1; adb shell cat /sdcard/u.xml 2>/dev/null; }
snap() { sleep "${2:-0.5}"; adb exec-out screencap -p > "$OUT/$1.png"; }
topact() { adb shell dumpsys activity activities 2>/dev/null | grep -E "topResumedActivity|mResumedActivity" | head -2 | tr -s ' '; }
tem() { dump | python3 $UI texts | grep -qi "$1"; }
esperar() { for i in $(seq 1 $2); do tem "$1" && return 0; sleep 2; done; return 1; }
tocar() { local xy; xy=$(dump | python3 $UI xy "$1"); [ -n "$xy" ] && adb shell input tap $xy && return 0; return 1; }
vcode() { adb shell dumpsys package $PKG | grep -m1 -o "versionCode=[0-9]*" | cut -d= -f2; }
info() { adb shell dumpsys package $PKG | grep -E "versionCode|versionName|apkSigningVersion|signatures=|pastSigning|Signing|flags=" | head -20; }
raiz=0; if adb root 2>&1 | tee -a $OUT/adb-root.txt | grep -qiE "restarting|already running as root"; then sleep 3; adb wait-for-device; raiz=1; fi
echo "raiz=$raiz sdk=$(adb shell getprop ro.build.version.sdk) release=$(adb shell getprop ro.build.version.release) fingerprint=$(adb shell getprop ro.build.fingerprint)" | tee $OUT/aparelho.txt
adb wait-for-device; for i in $(seq 1 60); do [ "$(adb shell getprop sys.boot_completed | tr -d '\r')" = 1 ] && break; sleep 2; done
sleep 15
adb shell settings put global hide_error_dialogs 1
adb uninstall $PKG >/dev/null 2>&1

# 1) o app instalado como hoje: assinado com a chave ANTIGA (build feito pelo Gradle com a chave do histórico)
adb install -r "$D/antigo.apk" 2>&1 | tee $OUT/1-instalar-antigo.txt
[ "$(vcode)" = 3 ] && ok 1-antigo-instalado SIM || ok 1-antigo-instalado "NAO ($(vcode))"
info > $OUT/1-info-antigo.txt
adb shell am start -n $PKG/.MainActivity >/dev/null 2>&1
sleep 25; snap 1-app-aberto-antigo
adb shell pidof $PKG > $OUT/1-pid.txt
if [ $raiz = 1 ]; then
  adb shell "echo marcador-dados-do-app-antigo > /data/data/$PKG/files/marcador.txt"
  adb shell "ls -la /data/data/$PKG/files /data/data/$PKG/shared_prefs 2>&1; cat /data/data/$PKG/files/crash/crumbs-main.txt 2>&1 | head -3" > $OUT/1-dados-antes.txt
fi

# 2) controlo: APK com a chave de um terceiro NÃO pode atualizar
adb install -r "$D/errado.apk" > $OUT/2-instalar-chave-de-terceiro.txt 2>&1; cat $OUT/2-instalar-chave-de-terceiro.txt
if grep -q "INSTALL_FAILED_UPDATE_INCOMPATIBLE" $OUT/2-instalar-chave-de-terceiro.txt; then ok 2-chave-de-terceiro-recusada SIM; else ok 2-chave-de-terceiro-recusada "NAO: $(tail -1 $OUT/2-instalar-chave-de-terceiro.txt)"; fi
[ "$(vcode)" = 3 ] && ok 2b-continua-na-versao-antiga SIM || ok 2b-continua-na-versao-antiga "NAO ($(vcode))"

# 3) a atualização no lugar: adb install -r do APK da chave NOVA (+ linhagem)
adb install -r "$D/novo.apk" > $OUT/3-instalar-novo.txt 2>&1; cat $OUT/3-instalar-novo.txt
if grep -q "^Success" $OUT/3-instalar-novo.txt; then ok 3-adb-install-r-novo SIM; else ok 3-adb-install-r-novo "NAO: $(tail -1 $OUT/3-instalar-novo.txt)"; fi
[ "$(vcode)" = 999 ] && ok 3b-versao-999 SIM || ok 3b-versao-999 "NAO ($(vcode))"
info > $OUT/3-info-novo.txt
if [ $raiz = 1 ]; then
  adb shell "cat /data/data/$PKG/files/marcador.txt 2>&1; ls -la /data/data/$PKG/files /data/data/$PKG/shared_prefs 2>&1" > $OUT/3-dados-depois.txt
  grep -q "marcador-dados-do-app-antigo" $OUT/3-dados-depois.txt && ok 3c-dados-preservados SIM || ok 3c-dados-preservados NAO
else ok 3c-dados-preservados "NAO VERIFICADO (sem root neste emulador)"; fi
# o app novo abre (o ecrã inicial do sistema pode ficar por cima logo a seguir à atualização: tenta até 3 vezes)
adb shell input keyevent KEYCODE_WAKEUP; adb shell wm dismiss-keyguard >/dev/null 2>&1
for t in 1 2 3; do
  adb shell am start -n $PKG/.MainActivity >/dev/null 2>&1; sleep 20
  topact | grep -q "gabiflix" && break
done
snap 3-app-aberto-novo; topact | tee $OUT/3-topact.txt
if adb shell "ps -A | grep -c $PKG" | grep -qv '^0'; then ok 3d-app-novo-corre SIM; else ok 3d-app-novo-corre NAO; fi
if [ $raiz = 1 ]; then
  adb shell "cat /data/data/$PKG/files/crash/crumbs-main.prev.txt 2>&1 | head -2" | tee $OUT/3-migalhas-do-processo-anterior.txt
  grep -q "1.0.3 (build 3)" $OUT/3-migalhas-do-processo-anterior.txt && ok 3e-novo-le-os-dados-do-antigo SIM || ok 3e-novo-le-os-dados-do-antigo "NAO"
fi
adb logcat -d | grep -A4 "FATAL EXCEPTION" | grep -B1 -A3 "Process: $PKG" | head -20 > $OUT/3-crash.txt   # só quedas do FramePlay (a TV tem quedas dos fornecedores do sistema); [ -s $OUT/3-crash.txt ] && ok 3f-sem-crash NAO || ok 3f-sem-crash SIM

# 4) controlo: com o app já na chave NOVA, o APK só com a chave ANTIGA (pública) tem de ser recusado
adb install -r "$D/antigo-por-cima.apk" > $OUT/4-instalar-antigo-por-cima.txt 2>&1; cat $OUT/4-instalar-antigo-por-cima.txt
if grep -q "^Success" $OUT/4-instalar-antigo-por-cima.txt; then ok 4-chave-antiga-por-cima-do-novo "ACEITE (mau)"; else ok 4-chave-antiga-por-cima-do-novo "RECUSADA ($(tail -1 $OUT/4-instalar-antigo-por-cima.txt | cut -c1-120))"; fi
adb install -r "$D/novo.apk" 2>&1 | tail -1 | tee $OUT/4b-reinstalar-novo.txt

if [ "$TIPO" = phone ]; then
# 5) o atualizador DENTRO do app (AppUpdate: baixa o APK da release, abre o instalador do sistema, o utilizador toca em Atualizar)
adb uninstall $PKG >/dev/null 2>&1
adb install -r "$D/antigo.apk" > /dev/null 2>&1; [ "$(vcode)" = 3 ] && ok 5-antigo-reinstalado SIM || ok 5-antigo-reinstalado NAO
adb shell wm size 1080x2400; adb shell wm density 420
adb shell pm disable-user --user 0 com.google.android.apps.nexuslauncher >/dev/null 2>&1
adb shell pm clear $PKG >/dev/null 2>&1
adb shell appops set $PKG REQUEST_INSTALL_PACKAGES deny >/dev/null 2>&1
mkdir -p test-release; cp "$D/novo.apk" test-release/FramePlay.apk
printf '{"name":"FramePlay para Android","body":"Versão 1.0.999 teste","assets":[{"name":"FramePlay.apk","browser_download_url":"http://10.0.2.2:8000/test-release/FramePlay.apk"}]}' > test-release/android.json
(nohup python3 -m http.server 8000 --bind 0.0.0.0 >/dev/null 2>&1 &); sleep 3
abrir() { adb shell am force-stop $PKG; sleep 1; adb shell am start -a android.intent.action.MAIN -c android.intent.category.LAUNCHER -n $PKG/.MainActivity --es gfTestRelease http://10.0.2.2:8000/test-release/ >/dev/null; }
for tentativa in 1 2 3; do
  adb shell pm clear $PKG >/dev/null 2>&1; adb shell appops set $PKG REQUEST_INSTALL_PACKAGES deny >/dev/null 2>&1
  abrir; sleep 6
  esperar "Nova versão do FramePlay" 14 && break
done
snap 5a-dialogo
if tem "Nova versão do FramePlay"; then ok 5a-dialogo-de-atualizacao SIM; else ok 5a-dialogo-de-atualizacao NAO; fi
tocar "Instalar"; snap 5b-a-transferir 0.4
if esperar "Allow from this source" 60; then ok 5b-pede-permissao SIM; else ok 5b-pede-permissao NAO; fi
adb shell appops set $PKG REQUEST_INSTALL_PACKAGES allow
adb shell input keyevent KEYCODE_BACK
for i in $(seq 1 15); do topact | grep -qi "packageinstaller" && break; sleep 2; done
snap 5c-instalador-do-sistema 1.5; topact | tee $OUT/5c-topact.txt
dump | python3 $UI texts > $OUT/5c-instalador-textos.txt
topact | grep -qi "packageinstaller" && ok 5c-instalador-do-sistema SIM || ok 5c-instalador-do-sistema NAO
# o instalador pergunta se quer atualizar: toca no botão (Update / Install / Atualizar / Instalar)
for i in $(seq 1 6); do
  [ "$(vcode)" = 999 ] && break
  for b in "Install" "Update" "Atualizar" "Instalar"; do tocar "$b" && break; done
  sleep 8
done
for i in $(seq 1 20); do [ "$(vcode)" = 999 ] && break; sleep 3; done
snap 5d-depois-de-atualizar 1
[ "$(vcode)" = 999 ] && ok 5d-atualizador-do-app-chegou-a-999 SIM || ok 5d-atualizador-do-app-chegou-a-999 "NAO ($(vcode))"
info > $OUT/5d-info.txt
fi
adb logcat -d | grep -E "FATAL EXCEPTION|GFUpdate" | head -60 > $OUT/logcat-resumo.txt
cat $RES
! grep -E ": (NAO|ACEITE)" $RES | grep -v "NAO VERIFICADO" | grep -q .
