#!/bin/bash
# Prova do aviso de versão nova no telemóvel (emulador): app versionCode 100 (apks/app.apk) e uma publicação de mentira com o build 999/1000.
set -x
PKG=io.github.gabrielxyz404.gabiflix; OUT=shots; mkdir -p $OUT; RES=$OUT/resultado.txt; : > $RES; UI=tools/android-subs-test/ui.py
dump() { adb shell uiautomator dump /sdcard/u.xml >/dev/null 2>&1; adb shell cat /sdcard/u.xml 2>/dev/null; }
textos() { dump | python3 $UI texts 2>/dev/null; }
tem() { textos | grep -qi "$1"; }
esperar() { for i in $(seq 1 $2); do tem "$1" && return 0; sleep 2; done; return 1; }
tocar() { local xy; xy=$(dump | python3 $UI xy "$1"); [ -n "$xy" ] && adb shell input tap $xy && return 0; return 1; }
snap() { sleep "${2:-1}"; adb exec-out screencap -p > "$OUT/$1.png"; textos > "$OUT/$1.txt"; }
topact() { adb shell dumpsys activity activities 2>/dev/null | grep -E "topResumedActivity|mResumedActivity" | head -1 | tr -s ' '; }
ok() { echo "$1: $2" | tee -a $RES; }
sim() { if eval "$2"; then ok "$1" SIM; else ok "$1" NAO; fi; }
nao() { if eval "$2"; then ok "$1" NAO; else ok "$1" SIM; fi; }
log() { adb logcat -d | grep GFUpdate; }
abrir() { adb shell am force-stop $PKG; sleep 1; adb shell am start -a android.intent.action.MAIN -c android.intent.category.LAUNCHER -n $PKG/.MainActivity --es gfTestWeb http://10.0.2.2:8099/ui/$1.html --es gfTestRelease http://10.0.2.2:8000/rel/ >/dev/null; }
publica() { # $1 build  $2 certa|errada
  python3 - "$1" "$2" <<'PY'
import hashlib, json, os, subprocess, sys
build, soma = sys.argv[1], sys.argv[2]
f = 'rel/FramePlay.apk'
d = hashlib.sha256(open(f, 'rb').read()).hexdigest()
if soma == 'errada': d = '0' * 64
nov = subprocess.run(['python3', 'tools/publicar/novidades.py', 'android', '2.6'], capture_output=True, text=True).stdout
body = 'Versão 2.6\n<!-- build 1.0.%s -->\n%s' % (build, nov)
json.dump({'name': 'FramePlay para Android', 'body': body, 'assets': [{'name': 'FramePlay.apk', 'size': os.path.getsize(f), 'digest': 'sha256:' + d,
          'browser_download_url': 'http://10.0.2.2:8000/rel/FramePlay.apk'}]}, open('rel/android.json', 'w'))
PY
}
adb wait-for-device; for i in $(seq 1 60); do [ "$(adb shell getprop sys.boot_completed | tr -d '\r')" = 1 ] && break; sleep 2; done
sleep 20
adb shell wm size 1080x2400; adb shell wm density 420
adb shell settings put global hide_error_dialogs 1
adb shell settings put system screen_off_timeout 1800000
adb shell pm disable-user --user 0 com.google.android.apps.nexuslauncher >/dev/null 2>&1
adb uninstall $PKG >/dev/null 2>&1; adb install -r apks/app.apk
mkdir -p rel; cp apks/nova.apk rel/FramePlay.apk
python3 tools/aviso-test/site.py . site
(nohup python3 -m http.server 8099 -d site >site.log 2>&1 &); (nohup python3 -m http.server 8000 >rel.log 2>&1 &); sleep 3
limpa() { adb shell pm clear $PKG >/dev/null 2>&1; adb shell appops set $PKG REQUEST_INSTALL_PACKAGES deny >/dev/null 2>&1; adb logcat -c; }

# 1) a página nova mostra o aviso, sem o diálogo nativo; «Mais tarde» cala
publica 999 certa; limpa
for t in 1 2 3; do abrir novo; esperar "Mais tarde" 25 && break; done
snap 1-aviso 2
sim 1a-aviso-na-pagina 'grep -q "Mais tarde" $OUT/1-aviso.txt'
sim 1b-novidades-da-publicacao 'grep -qi "nove servi" $OUT/1-aviso.txt'
sleep 12
nao 1c-sem-dialogo-nativo 'tem "Nova versão do FramePlay"'
tocar "Mais tarde"; sleep 3; snap 2-depois-de-mais-tarde
nao 2a-mais-tarde-fecha 'grep -q "Mais tarde" $OUT/2-depois-de-mais-tarde.txt'
abrir novo; sleep 30; snap 2b-reaberta
nao 2b-continua-calado 'grep -q "Mais tarde" $OUT/2b-reaberta.txt'

# 2) sai uma versão mais nova com a app em segundo plano: ao voltar, procura e mostra
adb shell input keyevent HOME; sleep 75
publica 1000 certa; adb logcat -c
adb shell am start -a android.intent.action.MAIN -c android.intent.category.LAUNCHER -n $PKG/.MainActivity >/dev/null
sim 3a-ao-voltar-mostra 'esperar "Mais tarde" 20'
snap 3-ao-voltar
sim 3b-leu-o-build-novo 'log | grep -q "release=1000"'
nao 3c-sem-recriar 'adb logcat -d | grep -q "MainActivity.onCreate"'

# 3) soma errada: recusa, não abre o instalador
publica 1001 errada; limpa
for t in 1 2 3; do abrir novo; esperar "Mais tarde" 25 && break; done
tocar "Atualizar"; sleep 25; snap 4-soma-errada
sim 4a-diz-que-falhou 'grep -qi "poss.vel transferir" $OUT/4-soma-errada.txt'
sim 4b-soma-errada-no-registo 'log | grep -q "soma errada"'
nao 4c-sem-instalador 'topact | grep -qiE "packageinstaller|settings"'

# 4) soma certa: pede a permissão, e abre o instalador do sistema
publica 1002 certa; limpa
for t in 1 2 3; do abrir novo; esperar "Mais tarde" 25 && break; done
tocar "Atualizar"; sim 5a-pede-permissao 'esperar "Allow from this source" 40'
snap 5-permissao
adb shell appops set $PKG REQUEST_INSTALL_PACKAGES allow; adb shell input keyevent KEYCODE_BACK
for i in $(seq 1 15); do topact | grep -qi packageinstaller && break; sleep 2; done
snap 6-instalador 2; topact | tee $OUT/6-topact.txt
sim 5b-instalador-do-sistema 'grep -qi packageinstaller $OUT/6-topact.txt'
adb shell input keyevent KEYCODE_BACK; sleep 3; snap 6b-instalador-cancelado 1
nao 5c-o-aviso-fechou-e-nao-insiste 'grep -qiE "A transferir|Mais tarde\b.*Atualizar|Continuar em segundo plano" $OUT/6b-instalador-cancelado.txt'

# 5) página antiga (sem o aviso): o diálogo nativo continua a aparecer
publica 1003 certa; limpa
for t in 1 2 3; do abrir antigo; esperar "Nova versão do FramePlay" 25 && break; done
snap 7-pagina-antiga
sim 7a-dialogo-nativo-de-recurso 'grep -q "Nova versão do FramePlay" $OUT/7-pagina-antiga.txt'

# 6) sem sessão: o Voltar fecha a app à primeira
limpa; abrir semsessao; sleep 30; snap 8-entrada
sim 8a-na-app 'topact | grep -q gabiflix'
adb shell input keyevent KEYCODE_BACK; sleep 4; snap 8b-depois-do-voltar
nao 8b-voltar-fecha-a-primeira 'topact | grep -q gabiflix'

adb logcat -d | grep -E "FATAL EXCEPTION" | head -20 > $OUT/crash.txt
log | tail -60 > $OUT/gfupdate.txt
cp rel.log site.log $OUT/ 2>/dev/null
cat $RES
! grep -q ": NAO" $RES
