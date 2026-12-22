#!/bin/bash
# Diagnóstico temporário: abre o mesmo vídeo local muitas vezes no leitor (libVLC) e conta as quedas nativas por variante. $1 = apk de teste
PKG=io.github.gabrielxyz404.gabiflix; OUT=/tmp/out; mkdir -p $OUT
adb install -r "$1" || exit 1
adb root >/dev/null; sleep 4; adb wait-for-device
adb shell settings put global hide_error_dialogs 1
D=/data/data/$PKG/no_backup/transferencias/v
U=$(adb shell stat -c %u /data/data/$PKG | tr -d '\r')
python3 - > /tmp/pt.srt <<'PY'
f = ["Não percebes o que se passa, eu já te disse.", "Porque é que estás aqui? Tenho muito medo do que vão fazer.", "Obrigado, mas isto não é tudo, ela também tem uma filha."]
t = lambda s, ms: "%02d:%02d:%02d,%03d" % (s // 3600, s // 60 % 60, s % 60, ms)
print("".join("%d\n%s --> %s\n%s\n\n" % (n + 1, t(s, 0), t(s + 3, 500), f[n % 3]) for n, s in enumerate(range(1, 1790, 4))))
PY
adb shell "mkdir -p $D"; adb push /tmp/video.mp4 $D/aaaa >/dev/null; adb push /tmp/pt.srt $D/aaaa.sub0.srt >/dev/null
adb shell "cp $D/aaaa $D/bbbb.mp4; chown -R $U:$U /data/data/$PKG/no_backup; restorecon -R /data/data/$PKG/no_backup"
SUBS="[{\"path\":\"$D/aaaa.sub0.srt\",\"lang\":\"por\",\"name\":\"x\"}]"
declare -A N F
for i in $(seq 1 35); do
  for V in semext-legenda-retoma mp4-legenda-retoma semext-semlegenda-retoma semext-legenda-inicio; do
    FILE=aaaa; [[ $V == mp4* ]] && FILE=bbbb.mp4
    S="--es gfSubsLocais '$SUBS'"; [[ $V == *semlegenda* ]] && S=""
    START="--el start 36000"; [[ $V == *inicio ]] && START=""
    adb shell am force-stop $PKG; adb logcat -b all -c; adb shell "run-as $PKG true" >/dev/null 2>&1
    adb shell "rm -rf /data/data/$PKG/shared_prefs/gf-last-session.xml"
    adb shell "am start -n $PKG/.PlayerActivity --es type movie --es id tt0000001 --es title x --es url file://$D/$FILE --ei gfOffline 1 $S $START" >/dev/null
    sleep 8
    N[$V]=$(( ${N[$V]:-0} + 1 ))
    if adb logcat -b crash -d | grep -q "libvlc\|Fatal signal"; then
      F[$V]=$(( ${F[$V]:-0} + 1 )); echo "QUEDA $V volta $i"; adb logcat -b all -d > $OUT/queda-$V-$i.log
    fi
  done
done
for V in "${!N[@]}"; do echo "$V: ${F[$V]:-0} quedas em ${N[$V]}"; done | sort | tee $OUT/vlc.txt
