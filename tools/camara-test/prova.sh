#!/bin/bash
# «Ler capa» no emulador (telemóvel): lê os cartazes inventados com o ML Kit de verdade; abre e fecha a câmara; recusa a permissão. APK de teste (x86_64).
# Uso: APK=app.apk CARTAZES=pasta bash prova.sh out
PKG=io.github.gabrielxyz404.gabiflix
OUT="$1"; mkdir -p "$OUT"; FAIL=0
res() { echo "$*" | tee -a "$OUT/resultado.txt"; }
ok() { if [ "$1" = 0 ]; then res "OK    $2"; else res "FALHA $2"; FAIL=1; fi; }
# só as linhas do processo aberto agora (o «logcat -c» do emulador nem sempre limpa a tempo)
log() { adb logcat -d --pid=$PID 2>/dev/null | grep -E "GFCover|AndroidRuntime"; }
waitlog() { for _ in $(seq 1 "$2"); do log | grep -q "$1" && return 0; sleep 1; done; return 1; }
open() { adb shell am force-stop $PKG; sleep 2; adb shell am start -n $PKG/.CoverActivity "$@" </dev/null >/dev/null 2>&1; sleep 1; PID=$(adb shell pidof -s $PKG </dev/null | tr -d '\r'); }

adb install -r "$APK" >/dev/null; ok $? instalou
DIR=/sdcard/Android/data/$PKG/files
adb shell mkdir -p $DIR
adb push "$CARTAZES"/*.png $DIR/ >/dev/null

for volta in 1 2 3; do   # três voltas: apanha falhas que só aparecem às vezes
while IFS='|' read -r -u 3 n title; do
  open --es gfFrame $DIR/$n.png
  if [ "$volta$n" = 11 ]; then waitlog "linhas=" 90; sleep 1; adb exec-out screencap -p </dev/null > "$OUT/a-ler.png"; fi
  waitlog "resultado " 100
  got=$(log | sed -n 's/.*resultado title=//p' | tr -d '\r' | head -1)
  [ "${got^^}" = "${title^^}" ]; r=$?; ok $r "volta $volta, cartaz $n: esperado «$title», lido «$got»"
  [ $r = 0 ] || log | grep GFCover | tail -6 | tee -a "$OUT/resultado.txt"
  sleep 1
done 3< "$CARTAZES/esperado.txt"
done

# com permissão: a câmara abre e fecha ao sair para o ecrã principal e ao bloquear
adb shell pm grant $PKG android.permission.CAMERA
adb shell dumpsys media.camera | head -25 > "$OUT/camaras.txt"
open; waitlog "câmara aberta" 30; r=$?; ok $r "a câmara abre"
[ $r = 0 ] || log | grep GFCover | tail -6 | tee -a "$OUT/resultado.txt"
sleep 2; adb exec-out screencap -p > "$OUT/camara.png"
adb shell input keyevent KEYCODE_HOME; waitlog "câmara fechada" 10; ok $? "segundo plano: a câmara fecha"
open; waitlog "câmara aberta" 30; adb shell input keyevent KEYCODE_SLEEP; waitlog "câmara fechada" 10; ok $? "ecrã bloqueado: a câmara fecha"
adb shell input keyevent KEYCODE_WAKEUP; adb shell wm dismiss-keyguard
adb logcat -d | grep -iE "camera ?service|cameraprovider|Camera[0-9]?-|connect.*camera|reject" | tail -30 > "$OUT/camera-log.txt"
# recusar a permissão: mensagem com saída para as Definições
adb shell pm revoke $PKG android.permission.CAMERA 2>/dev/null
open
sleep 4; adb exec-out screencap -p > "$OUT/permissao.png"
adb shell uiautomator dump /sdcard/ui.xml >/dev/null 2>&1; adb shell cat /sdcard/ui.xml > "$OUT/ui.xml"
xy=$(python3 - "$OUT/ui.xml" <<'PY'
import re, sys
s = open(sys.argv[1], encoding='utf-8', errors='replace').read()
m = re.search(r'resource-id="[^"]*permission_deny(?:_button)?"[^>]*bounds="\[(\d+),(\d+)\]\[(\d+),(\d+)\]"', s)
if m: print((int(m[1]) + int(m[3])) // 2, (int(m[2]) + int(m[4])) // 2)
PY
)
[ -n "$xy" ]; ok $? "a permissão é pedida só ao abrir a câmara"
adb shell input tap $xy
waitlog "sem permissão" 10; ok $? "permissão recusada: mostra a saída para as Definições"
sleep 1; adb exec-out screencap -p > "$OUT/recusada.png"

# sem texto nenhum: desiste sozinho (ecrã «Não reconheci a capa» na página)
adb shell pm grant $PKG android.permission.CAMERA
open; waitlog "resultado failed" 40; ok $? "sem título legível desiste sozinho"
! adb logcat -d | grep -E "FATAL EXCEPTION" -A8 | grep -q $PKG; ok $? "sem erro fatal"
adb logcat -d | grep -A30 "FATAL EXCEPTION" | head -60 >> "$OUT/resultado.txt"
adb logcat -d -b crash | tail -60 > "$OUT/crash.txt"
adb logcat -d | grep -E "FATAL|AndroidRuntime" -A14 | head -80 >> "$OUT/crash.txt"
adb logcat -d -s GFCover:* TransportRuntime:* MlKit:* | tail -40 > "$OUT/log.txt"
exit $FAIL
