#!/bin/bash
# Telemóvel abre a UI própria (ui/) direto, sem passar pela raiz. Mede nos pedidos ao servidor de teste (a cópia da branch): primeiro pedido,
# pedidos e bytes à app antiga, quando chega o primeiro script da UI. O "antes" (APK da main, gfTestWeb = a raiz, como era em produção) e o "depois"
# (APK da branch, gfTestSite = o endereço do site, como em produção) correm as mesmas N aberturas a frio.
# uso: ui-direto.sh <apk> <rótulo> <gfTestWeb|gfTestSite> <porta> [aberturas]
set -x
PKG=io.github.gabrielxyz404.gabiflix
APK=$1; ROT=$2; EXTRA=$3; PORTA=${4:-8000}; N=${5:-3}
OUT=shots/ui-$ROT; mkdir -p $OUT
LOG=${LOG:-servidor.log}; [ "$PORTA" != 8000 ] && LOG=servidor-$PORTA.log
RES=$OUT/resultado.txt; : > $RES
adb uninstall $PKG >/dev/null 2>&1   # o teste de atualização deixou a versão 999: sem isto o -r daria "downgrade"
adb install -r "$APK" || { echo "instalar NAO" >> $RES; exit 0; }
adb shell wm size 1080x2400; adb shell wm density 420
adb shell settings put global hide_error_dialogs 1
adb shell pm disable-user --user 0 com.google.android.apps.nexuslauncher >/dev/null 2>&1
adb wait-for-device; for i in $(seq 1 30); do [ "$(adb shell getprop sys.boot_completed | tr -d '\r')" = 1 ] && break; sleep 2; done
sleep 10
for i in $(seq 1 $N); do
  adb shell am force-stop $PKG; adb shell pm clear $PKG >/dev/null 2>&1; sleep 1
  : > $LOG
  adb logcat -c
  adb shell am start -a android.intent.action.MAIN -c android.intent.category.LAUNCHER -n $PKG/.MainActivity --es $EXTRA http://10.0.2.2:$PORTA/ >/dev/null
  sleep 22
  cp $LOG $OUT/servidor-$i.log
  [ "$i" = 1 ] && { adb exec-out screencap -p > $OUT/abriu.png; adb logcat -d | grep -E "FATAL EXCEPTION" > $OUT/crash.txt; }
  python3 - "$OUT/servidor-$i.log" >> $RES <<'PY'
import sys
rows = [l.split() for l in open(sys.argv[1]) if l.strip()]
if not rows:
    print("abertura: SEM PEDIDOS"); sys.exit()
t0 = float(rows[0][0])
def old(p): return p.startswith("/gabiflix/") or p.startswith("/9f991f0e") or p in ("/", "/index.html") or p.startswith("/images/splash")
oldrows = [r for r in rows if old(r[2])]
first_ui = next((r for r in rows if r[2].startswith("/ui/")), None)
fp = next((r for r in rows if r[2].startswith("/ui/js/fp.js")), None)
byt = sum(int(r[4]) for r in oldrows if r[4].isdigit())
bad = [r[2] for r in rows if r[3] in ("404", "500")]
print("abertura: primeiro pedido=%s | pedidos à raiz e à app antiga=%d (%d kB) | 1.º pedido a /ui/ aos %d ms | 1.º script da UI (fp.js) aos %d ms | total pedidos=%d | 404/500=%s" % (
    rows[0][2], len(oldrows), byt // 1024, round((float(first_ui[0]) - t0) * 1000) if first_ui else -1, round((float(fp[0]) - t0) * 1000) if fp else -1, len(rows), bad[:5]))
PY
done
head -12 $OUT/servidor-1.log > $OUT/primeiros-pedidos.txt
cat $RES
exit 0
