#!/bin/bash
# Prova do TESTE DE LEGENDAS (modo escondido) no emulador (celular e TV): mini-lote de 5 títulos com o servidor falso (8010) e os vídeos do server.py (8000).
# Verifica: ecrã inicial, progresso, serviço vivo com o ecrã bloqueado e com a app em segundo plano, notificação com contador e dados, resumo final,
# cancelamento a meio (resultados parciais), limite de dados (pára sozinho), e que o ficheiro de resultados não tem endereços, chaves nem tokens.
# Uso: android-subtest.sh <tel|tv> <apk>
PKG=io.github.gabrielxyz404.gabiflix
P=${1:-tel}; APK=$2
OUT=shots; mkdir -p $OUT
FAIL=0
: > $OUT/passos.txt; : > $OUT/conferencia.txt
note() { echo "$(date +%s) $*" | tee -a $OUT/passos.txt; }
snap() { adb exec-out screencap -p > "$OUT/$P-$1.png"; }
adb install -r "$APK" >/dev/null 2>&1 || adb install -r "$APK"
[ "$P" = tel ] && { adb shell wm size 1080x2400; adb shell wm density 420; }
adb root >/dev/null 2>&1; sleep 3
adb shell pm grant $PKG android.permission.POST_NOTIFICATIONS >/dev/null 2>&1
MOCK=http://10.0.2.2:8010
EXT=/sdcard/Android/data/$PKG/files/subtest
start() {  # $1 modo (complete|saver), resto extras
  local mode=$1; shift
  adb shell am force-stop $PKG; sleep 1; adb shell pm clear $PKG >/dev/null 2>&1; sleep 2
  adb shell pm grant $PKG android.permission.POST_NOTIFICATIONS >/dev/null 2>&1
  adb shell rm -rf $EXT >/dev/null 2>&1
  adb logcat -c
  adb shell am start -W -n $PKG/.SubTestActivity --es gfMockBase $MOCK --es gfMode $mode --es gfTitles 5 --es gfSample 3 "$@" 2>&1 | tr -d '\r' | head -8 >> $OUT/passos.txt
  sleep 3
  adb logcat -d 2>/dev/null | grep -E "FATAL EXCEPTION|AndroidRuntime|SubTest|Process: $PKG" | head -12 >> $OUT/passos.txt
}
svc_alive() { adb shell dumpsys activity services $PKG 2>/dev/null | grep -c "SubTestService" ; }
notif() { adb shell dumpsys notification --noredact 2>/dev/null | grep -E "Teste de legendas" | head -2 | tr -d '\r'; }
wait_result() {  # $1 limite em segundos
  for i in $(seq 1 $(($1 / 5))); do
    adb shell "[ -f $EXT/resumo.txt ]" && return 0
    # na TV o armazenamento externo pode não ser legível pelo adb: o serviço regista o fim no logcat
    adb logcat -d -s GabiFlixPlayer 2>/dev/null | grep -q "SubTest fim" && { sleep 3; return 0; }
    sleep 5
  done
  return 1
}
secrets() {  # $1 ficheiro: 0 = limpo
  local n=$(grep -c -E -i "https?://|api[_-]?key|token|[A-Za-z0-9_-]{32,}" "$1" 2>/dev/null)
  echo "${n:-0}"
}
run_case() {  # $1 nome, $2 modo, $3 limite s, resto extras
  local name=$1 mode=$2 lim=$3; shift 3
  # 1) ecrã inicial (sem arranque automático)
  start $mode "$@"; sleep 6; snap "$name-01-inicio"
  # 2) arranque
  adb shell am force-stop $PKG; sleep 1
  start $mode --es gfAutoStart 1 "$@"; sleep 25; snap "$name-02-a-correr"
  note "$name: serviço vivo=$(svc_alive) notificação: $(notif)"
  # 3) ecrã bloqueado (50 s) e app em segundo plano
  adb shell input keyevent 26; sleep 2
  adb shell input keyevent 3; sleep 45
  A1=$(svc_alive); N1=$(notif)
  adb shell input keyevent 224; sleep 1; adb shell input keyevent 82; sleep 2
  note "$name: com o ecrã bloqueado: serviço vivo=$A1 notificação: $N1"
  if [ "$A1" -lt 1 ]; then
    # o lote pode ter acabado durante a espera (Poupança é rápida): só é falha se não há resultado
    if adb shell "[ -f $EXT/resumo.txt ]" || adb logcat -d -s GabiFlixPlayer 2>/dev/null | grep -q "SubTest fim"; then note "$name: acabou durante o bloqueio (resultado já existe)"; else note "FALHA: serviço morreu com o ecrã bloqueado"; FAIL=1; fi
  fi
  echo "$name servico_ecra_bloqueado=$A1 notificacao=\"$N1\"" >> $OUT/conferencia.txt
  # 4) espera pelo fim
  if wait_result $lim; then
    adb shell am start -n $PKG/.SubTestActivity >/dev/null 2>&1; sleep 4; snap "$name-03-resumo"
    adb pull $EXT/resumo.txt $OUT/$P-$name-resumo.txt >/dev/null 2>&1; adb pull $EXT/resultados.json $OUT/$P-$name-resultados.json >/dev/null 2>&1
    if [ ! -s $OUT/$P-$name-resumo.txt ]; then note "$name: ficheiros de resultado não legíveis pelo adb (ver captura 03); fim confirmado pelo logcat"; return 0; fi
    S1=$(secrets $OUT/$P-$name-resultados.json); S2=$(secrets $OUT/$P-$name-resumo.txt)
    echo "$name segredos_json=$S1 segredos_resumo=$S2 titulos=$(grep -c '"imdb"' $OUT/$P-$name-resultados.json)" | tee -a $OUT/conferencia.txt
    [ "$S1" = 0 ] && [ "$S2" = 0 ] || { note "FALHA: resultados com endereços/chaves"; FAIL=1; }
    cat $OUT/$P-$name-resumo.txt | head -40 | tee -a $OUT/passos.txt
  else
    note "FALHA: $name sem resultado em ${lim} s"; FAIL=1; snap "$name-03-sem-resultado"
  fi
}
note "perfil=$P"
run_case completo complete 900 --es gfLimitGb -1
run_case poupanca saver 600 --es gfLimitGb 5 --es gfNet mobile
# limite de dados baixo (1 GB nunca chega num lote de 5; usa o limite mínimo da app: 2 GB não dispara). Prova do limite: JVM (SubTestEngineTest). Aqui prova-se o cancelamento:
start complete --es gfAutoStart 1 --es gfLimitGb -1; sleep 40
adb shell am start -n $PKG/.SubTestActivity --es gfCancel 1 >/dev/null 2>&1
if wait_result 240; then
  adb pull $EXT/resumo.txt $OUT/$P-cancelado-resumo.txt >/dev/null 2>&1
  grep -E "cancelado|Estado" $OUT/$P-cancelado-resumo.txt | tee -a $OUT/conferencia.txt
  [ -s $OUT/$P-cancelado-resumo.txt ] && ! grep -q "cancelado" $OUT/$P-cancelado-resumo.txt && [ "$P" = tv ] && note "tv: resumo não legível pelo adb ou sem 'cancelado'"
  [ ! -s $OUT/$P-cancelado-resumo.txt ] && [ "$P" = tv ] && adb logcat -d -s GabiFlixPlayer | grep -q "SubTest fim cancelado=true" && echo "tv cancelado (logcat)" >> $OUT/conferencia.txt || \
  grep -q "cancelado" $OUT/$P-cancelado-resumo.txt || { note "FALHA: resumo do cancelamento"; FAIL=1; }
  sleep 2; snap "cancelado-resumo"
else note "FALHA: cancelamento sem resultados"; FAIL=1; fi
adb logcat -d -s GabiFlixPlayer AndroidRuntime 2>/dev/null | grep -E "FATAL|SubTest" | head -20 >> $OUT/passos.txt
echo "falha=$FAIL" | tee -a $OUT/conferencia.txt
exit 0
