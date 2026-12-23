#!/bin/bash
# «Ler capa» aberta e fechada muitas vezes (a meio da leitura, permissão recusada, segundo plano, ecrã bloqueado, sempre no mesmo processo quando dá),
# e no fim o caminho completo botão -> câmara -> ficha. Guarda registo de falhas, dropbox, tombstones e exit-info. Uso: APK=app.apk CARTAZES=pasta bash stress.sh out
PKG=io.github.gabrielxyz404.gabiflix
OUT="$1"; mkdir -p "$OUT"; FAIL=0; RONDAS=${RONDAS:-6}
res() { echo "$*" | tee -a "$OUT/resultado.txt"; }
ok() { if [ "$1" = 0 ]; then res "OK    $2"; else res "FALHA $2"; FAIL=1; fi; }
pid() { adb shell pidof -s $PKG </dev/null | tr -d '\r'; }
start() { adb shell am start -W -n $PKG/.CoverActivity "$@" </dev/null >>"$OUT/am.txt" 2>&1; }
key() { adb shell input keyevent "$1" </dev/null; }
nap() { sleep "$(python3 -c "import random;print(round(random.uniform($1,$2),2))")"; }
# linhas de falha da app até agora (Java, nativa ou ANR)
mortes() { { adb logcat -d -b crash 2>/dev/null | grep -E "Process: $PKG|>>> $PKG|Cmdline: $PKG"; adb logcat -d -b system,main 2>/dev/null | grep -E "ANR in $PKG"; } | wc -l; }
lidas() { adb logcat -d -s GFCover:I | grep -c "resultado title"; }
conta=0; antes=0
passo() {   # $1 = nome do caso
  conta=$((conta + 1)); sleep 1
  local m=$(mortes)
  if [ "$m" -gt "$antes" ]; then ok 1 "abertura $conta ($1): a app morreu (pid $(pid))"; adb logcat -d -b crash | tail -60 >> "$OUT/resultado.txt"; antes=$m; else echo "abertura $conta ($1) ok pid=$(pid)" >> "$OUT/passos.txt"; fi
}

adb install -r "$APK" >/dev/null; ok $? instalou
adb root >/dev/null 2>&1; sleep 3; adb wait-for-device
# os cartazes vão para a pasta privada da app (no Android 11+ ela não lê o que o adb põe em /sdcard/Android/data)
DIR=/data/data/$PKG/files
adb shell mkdir -p $DIR; adb push "$CARTAZES"/*.png $DIR/ >/dev/null
adb shell "chown -R \$(stat -c %u:%g /data/data/$PKG) $DIR; restorecon -R $DIR"
adb logcat -G 16M; adb logcat -b all -c

for r in $(seq 1 $RONDAS); do
  adb shell pm grant $PKG android.permission.CAMERA
  # 1) imagem lida até ao fim
  n=$(lidas); start --es gfFrame $DIR/$((r % 4 + 1)).png; for _ in $(seq 90); do [ "$(lidas)" -gt "$n" ] && break; sleep 1; done; [ "$(lidas)" -gt "$n" ]; ok $? "ronda $r: cartaz lido até ao fim"; sleep 1; passo "lida até ao fim"
  adb logcat -d -s GFCover:I | grep -q "ilegível" && { ok 1 "o cartaz de teste não se lê"; break; }
  # 2) sair a meio da leitura (o leitor fecha com uma leitura em curso) e voltar logo a abrir, no mesmo processo
  start --es gfFrame $DIR/1.png; nap 0.2 7; key BACK; passo "sair a meio da leitura"
  start --es gfFrame $DIR/2.png; nap 0 1; key BACK; start --es gfFrame $DIR/3.png; nap 0 3; key BACK; passo "fechar e reabrir logo"
  # 3) câmara a sério: sair enquanto lê
  start; nap 0 4; key BACK; passo "câmara: sair"
  # 4) segundo plano e voltar
  start; nap 0.2 3; key HOME; nap 0 1; start; nap 0.5 3; key BACK; passo "câmara: segundo plano e voltar"
  # 5) ecrã bloqueado
  start; nap 0.5 3; key SLEEP; sleep 1; key WAKEUP; adb shell wm dismiss-keyguard; passo "câmara: ecrã bloqueado"
  # 6) permissão recusada (revogar mata o processo: arranque do zero)
  adb shell pm revoke $PKG android.permission.CAMERA; adb logcat -b crash -d >/dev/null
  start; sleep 2; key BACK; sleep 1; key BACK; passo "permissão recusada"
done
ok $([ "$(mortes)" = 0 ]; echo $?) "$conta aberturas sem a app morrer"

if [ "$(adb shell getprop ro.build.version.sdk | tr -d '\r')" -ge 30 ]; then   # o WebView do emulador 29 é velho demais para o site
# caminho completo: botão da Pesquisa -> câmara (com o cartaz) -> ficha do filme, com o site desta branch e a pesquisa de verdade
adb shell am force-stop $PKG; adb shell pm grant $PKG android.permission.CAMERA
adb shell am start -W -n $PKG/.MainActivity --es gfTestWeb "'http://10.0.2.2:8099/ui/index.html#/search'" --es gfFrame $DIR/real.png </dev/null >>"$OUT/am.txt" 2>&1
python3 tools/camara-test/caminho.py "$OUT" | tee -a "$OUT/resultado.txt"; ok ${PIPESTATUS[0]} "caminho completo botão -> câmara -> ficha"
ok $([ "$(mortes)" = 0 ]; echo $?) "sem a app morrer no fim"

fi
adb logcat -d -b crash > "$OUT/logcat-crash.txt"
adb logcat -d -b main,system | grep -E "FATAL|AndroidRuntime|ANR in|has died|GFCover|libc    |DEBUG   " | tail -1500 > "$OUT/logcat.txt"
for t in data_app_crash data_app_native_crash data_app_anr system_app_crash; do echo "=== $t"; adb shell dumpsys dropbox --print $t; done > "$OUT/dropbox.txt" 2>&1
adb shell ls -l /data/tombstones > "$OUT/tombstones.txt" 2>&1
for f in $(adb shell ls /data/tombstones 2>/dev/null | tr -d '\r'); do adb shell cat /data/tombstones/$f | grep -q "$PKG" && { echo "=== $f"; adb shell cat /data/tombstones/$f | head -80; }; done >> "$OUT/tombstones.txt"
adb shell dumpsys activity exit-info $PKG > "$OUT/exit-info.txt" 2>&1
exit $FAIL
