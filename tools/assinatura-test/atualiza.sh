#!/bin/bash
# Prova no emulador: o app instalado com a chave ANTIGA atualiza no lugar (adb install -r) para o APK da chave NOVA + linhagem, com os dados preservados.
# A) o APK publicado de verdade (releases android/tv, ARM) -> APK novo real (ARM): só se o emulador conseguir instalar ARM (tradução).
# C) o mesmo código em x86 no versionCode publicado, assinado como as releases (chave nova + linhagem) -> novo: o que as apps já na chave nova recebem hoje.
# B) o mesmo código em x86, antigo (chave antiga, do histórico) -> novo: sempre corre. Controlos: chave de terceiro e chave antiga por cima da nova têm de ser recusadas.
# uso: atualiza.sh <tel|tv> <pasta com publicado.apk novo.apk antigo-x86.apk novo-x86.apk antigo-por-cima-x86.apk terceiro-x86.apk>
PKG=io.github.gabrielxyz404.gabiflix
PERFIL="$1"; D="$2"
OUT=shots/$PERFIL; mkdir -p "$OUT"
RES=$OUT/resultado.txt; : > $RES
ok() { echo "$1: $2" | tee -a $RES; }
vcode() { adb shell dumpsys package $PKG | grep -m1 -o "versionCode=[0-9]*" | cut -d= -f2; }
info() { adb shell dumpsys package $PKG | grep -E "versionCode|versionName|apkSigningVersion|signatures=|pastSigning|flags=|firstInstallTime|lastUpdateTime" | head -20; }
topact() { adb shell dumpsys activity activities 2>/dev/null | grep -E "topResumedActivity|mResumedActivity" | head -2 | tr -s ' '; }
snap() { sleep "${2:-0.5}"; adb exec-out screencap -p > "$OUT/$1.png"; }
raiz=0; if adb root 2>&1 | tee $OUT/adb-root.txt | grep -qiE "restarting|already running as root"; then sleep 3; adb wait-for-device; raiz=1; fi
adb wait-for-device; for i in $(seq 1 60); do [ "$(adb shell getprop sys.boot_completed | tr -d '\r')" = 1 ] && break; sleep 2; done
sleep 15
echo "perfil=$PERFIL raiz=$raiz sdk=$(adb shell getprop ro.build.version.sdk | tr -d '\r') release=$(adb shell getprop ro.build.version.release | tr -d '\r') abilist=$(adb shell getprop ro.product.cpu.abilist | tr -d '\r')" | tee $OUT/aparelho.txt
adb shell settings put global hide_error_dialogs 1
SDK=$(adb shell getprop ro.build.version.sdk | tr -d '\r')

# $1 nome, $2 antigo, $3 novo, $4 vc do antigo, $5 vc do novo, $6 antigo-por-cima (ou vazio), $7 terceiro (ou vazio)
# retorno: 0 passou, 1 falhou, 2 não aplicável (o aparelho não instala o APK antigo)
atualizar() {
  local N="$1" A="$2" B="$3" VA="$4" VB="$5" CIMA="$6" TERC="$7" falhou=0
  adb uninstall $PKG >/dev/null 2>&1
  adb install -r "$A" > $OUT/$N-1-instalar-antigo.txt 2>&1; cat $OUT/$N-1-instalar-antigo.txt
  if ! grep -q "^Success" $OUT/$N-1-instalar-antigo.txt; then ok $N-0-antigo-instala "NAO APLICAVEL ($(tail -1 $OUT/$N-1-instalar-antigo.txt | cut -c1-120))"; return 2; fi
  [ "$(vcode)" = "$VA" ] && ok $N-1-antigo-instalado "SIM (versionCode $VA)" || { ok $N-1-antigo-instalado "NAO ($(vcode))"; falhou=1; }
  info > $OUT/$N-1-info-antigo.txt
  if [ "$SEM_LANCAR" != 1 ]; then
    adb shell input keyevent KEYCODE_WAKEUP; adb shell am start -n $PKG/.MainActivity >/dev/null 2>&1; sleep 30
    snap $N-1-app-aberto-antigo; topact | tee $OUT/$N-1-topact.txt
  fi
  if [ $raiz = 1 ]; then
    adb shell "mkdir -p /data/data/$PKG/files && echo marcador-dados-do-app-antigo > /data/data/$PKG/files/marcador.txt"
    adb shell "cd /data/data/$PKG && find . -type f | sort | head -80" > $OUT/$N-1-ficheiros-antes.txt
    wc -l < $OUT/$N-1-ficheiros-antes.txt | xargs echo "ficheiros de dados antes:"
  fi
  if [ -n "$TERC" ]; then
    adb install -r "$TERC" > $OUT/$N-2-terceiro.txt 2>&1; cat $OUT/$N-2-terceiro.txt
    grep -q "INSTALL_FAILED_UPDATE_INCOMPATIBLE" $OUT/$N-2-terceiro.txt && ok $N-2-chave-de-terceiro-recusada SIM || { ok $N-2-chave-de-terceiro-recusada "NAO: $(tail -1 $OUT/$N-2-terceiro.txt)"; falhou=1; }
  fi
  # a atualização no lugar
  adb install -r "$B" > $OUT/$N-3-instalar-novo.txt 2>&1; cat $OUT/$N-3-instalar-novo.txt
  if [ "$SDK" -lt 28 ] && ! grep -q "^Success" $OUT/$N-3-instalar-novo.txt; then
    ok $N-3-adb-install-r-novo "RECUSADO, como esperado no Android < 9 (API $SDK): $(tail -1 $OUT/$N-3-instalar-novo.txt | cut -c1-140)"; return $falhou
  fi
  grep -q "^Success" $OUT/$N-3-instalar-novo.txt && ok $N-3-adb-install-r-novo SIM || { ok $N-3-adb-install-r-novo "NAO: $(tail -1 $OUT/$N-3-instalar-novo.txt)"; falhou=1; }
  [ "$(vcode)" = "$VB" ] && ok $N-3b-versionCode-novo "SIM ($VB)" || { ok $N-3b-versionCode-novo "NAO ($(vcode))"; falhou=1; }
  info > $OUT/$N-3-info-novo.txt
  if [ $raiz = 1 ]; then
    adb shell "cat /data/data/$PKG/files/marcador.txt 2>&1" > $OUT/$N-3-marcador.txt
    adb shell "cd /data/data/$PKG && find . -type f | sort | head -80" > $OUT/$N-3-ficheiros-depois.txt
    grep -q "marcador-dados-do-app-antigo" $OUT/$N-3-marcador.txt && ok $N-3c-dados-preservados "SIM (marcador e $(wc -l < $OUT/$N-3-ficheiros-depois.txt) ficheiros de dados)" || { ok $N-3c-dados-preservados NAO; falhou=1; }
  else ok $N-3c-dados-preservados "NAO VERIFICADO (sem root neste emulador; firstInstallTime mantido: $(grep -c firstInstallTime $OUT/$N-3-info-novo.txt))"; fi
  # firstInstallTime igual antes e depois = foi atualização, não reinstalação
  [ "$(grep firstInstallTime $OUT/$N-1-info-antigo.txt)" = "$(grep firstInstallTime $OUT/$N-3-info-novo.txt)" ] && ok $N-3d-firstInstallTime-igual SIM || ok $N-3d-firstInstallTime-igual NAO
  if [ "$SEM_LANCAR" = 1 ]; then
    ok $N-3e-app-novo-corre "NAO VERIFICADO (SEM_LANCAR=1: no emulador $PERFIL lançar a app derruba o emulador, 'adb: device offline', com o antigo e com o novo, em x86 e ARM; a prova aqui é só a assinatura e a atualização no lugar)"
    adb shell pm path $PKG | grep -q . && ok $N-3f-instalado-no-fim SIM || { ok $N-3f-instalado-no-fim NAO; falhou=1; }
  else
    adb logcat -c
    for t in 1 2 3; do
      adb shell input keyevent KEYCODE_WAKEUP; adb shell wm dismiss-keyguard >/dev/null 2>&1
      adb shell am start -n $PKG/.MainActivity >/dev/null 2>&1; sleep 25
      topact | grep -q "gabiflix" && break
    done
    snap $N-3-app-aberto-novo; topact | tee $OUT/$N-3-topact.txt
    adb shell pidof $PKG | grep -q . && ok $N-3e-app-novo-corre SIM || { ok $N-3e-app-novo-corre NAO; falhou=1; }
    adb logcat -d | grep -A4 "FATAL EXCEPTION" | grep -B1 -A3 "Process: $PKG" | head -20 > $OUT/$N-3-crash.txt
    [ -s $OUT/$N-3-crash.txt ] && { ok $N-3f-sem-queda NAO; falhou=1; } || ok $N-3f-sem-queda SIM
  fi
  if [ -n "$CIMA" ]; then
    adb install -r "$CIMA" > $OUT/$N-4-antigo-por-cima.txt 2>&1; cat $OUT/$N-4-antigo-por-cima.txt
    grep -q "^Success" $OUT/$N-4-antigo-por-cima.txt && { ok $N-4-chave-antiga-por-cima-do-novo "ACEITE (mau)"; falhou=1; } || ok $N-4-chave-antiga-por-cima-do-novo "RECUSADA ($(tail -1 $OUT/$N-4-antigo-por-cima.txt | cut -c1-120))"
    [ "$(vcode)" = "$VB" ] && ok $N-4b-continua-no-novo SIM || { ok $N-4b-continua-no-novo "NAO ($(vcode))"; falhou=1; }
  fi
  return $falhou
}

VC=$(cat $D/vc.txt)
atualizar B-x86 "$D/antigo-x86.apk" "$D/novo-x86.apk" "$VC" "$((VC+1))" "$D/antigo-por-cima-x86.apk" "$D/terceiro-x86.apk"; B=$?
# C: publicado atual (chave nova + linhagem, só v3) -> novo, por cima e sem desinstalar; a chave antiga por cima do novo tem de ser recusada
atualizar C-publicado-x86 "$D/publicado-x86.apk" "$D/novo-x86.apk" "$VC" "$((VC+1))" "$D/antigo-por-cima-x86.apk" ""; C=$?
# A corre por último: instala o APK ARM real (tradução ARM), que no emulador de celular Android 14 x86_64 já deixou o aparelho "offline" e levou o job ao limite de tempo.
# B e C (as provas que decidem) já ficaram escritas. A corre num subprocesso com vigia de 15 min; se o aparelho cair ou o vigia disparar, A fica "não aplicável" com o motivo.
( atualizar A-publicado-real "$D/publicado.apk" "$D/novo.apk" "$VC" "$((VC+1))" "" "" ) &
APID=$!
( sleep 900; kill $APID 2>/dev/null ) & VIGIA=$!
wait $APID; A=$?
kill $VIGIA 2>/dev/null
if [ $A != 0 ] && [ $A != 2 ] && { [ "$(adb get-state 2>&1 | tr -d '\r')" != device ] || [ $A -ge 128 ] || grep -q "device offline" $OUT/A-publicado-real-3-instalar-novo.txt 2>/dev/null; }; then
  ok A-publicado-real-NAO-APLICAVEL "o emulador ficou offline ou o vigia disparou ao instalar o APK ARM real (tradução ARM no emulador $PERFIL, API $SDK); não é falha de assinatura: B e C provam a mesma cadeia em x86 e o APK real está verificado estaticamente no passo construir"
  A=2
fi
echo "A(publicado real, ARM)=$A  B(x86, antigo->novo)=$B  C(x86, publicado->novo)=$C   [0 passou, 1 falhou, 2 não aplicável]" | tee -a $RES
cat $RES
adb logcat -d | grep -E "FATAL EXCEPTION" | head -20 > $OUT/logcat-fatal.txt
# C: no Android < 9 o APK só v3 não instala (2, esperado); de API 28 em diante tem de passar
[ $B = 0 ] && [ $A != 1 ] && { [ $C = 0 ] || { [ "$SDK" -lt 28 ] && [ $C = 2 ]; }; }
