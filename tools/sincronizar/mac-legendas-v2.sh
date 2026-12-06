#!/bin/bash
# Bancada do motor de legendas v2 no Mac (macOS, VLCKit real; o vídeo sai preto sem placa gráfica, mas a legenda do app, o indicador e os painéis aparecem).
# Uso: mac-legendas-v2.sh <FramePlay.app> <pasta dos media> <pasta de saída> <cenário>
# Cada cenário corre COM A ESPERA DE PRODUÇÃO (nenhuma variável FP_AUDIO_START_SEC) e mede, a partir do registro do player e da legenda certa (alass):
#   t_certa_s (do primeiro quadro até a legenda ficar certa a ±150 ms e assim ficar), erro final, arranque do filme, paradas reais do filme.
# Cenários: desloc (+3 s) | certa (já certa: não pode mexer) | errada (1ª errada + a certa 2ª) | fps (25 fps + 4 s) | hash (hash coincide, certa) |
#           hash-desloc (hash coincide mas a legenda está +3 s) | lento (servidor a imitar debrid, filme grande) | rebuffer-falso (VLCKit diz "a carregar" com o tempo a andar) |
#           rebuffer-real (o servidor pára 14 s duas vezes) | recusa (só legendas erradas) | saltos (o usuário salta no filme durante a análise) |
#           cliques (guarda de comprimento: arquivos com um clique em cada segundo inteiro; mede onde cai o 1.º clique de cada janela, em série e em paralelo)
set -u
APP="$1"; MEDIA="$2"; OUT="$3"; CEN="$4"
mkdir -p "$OUT"
BIN="$APP/Contents/MacOS/FramePlay"
LOG=/tmp/frameplay-player.log
BASE=http://127.0.0.1:11470
HERE="$(cd "$(dirname "$0")" && pwd)"
CERTA="$MEDIA/certa.srt"
FAIL=0
PID=""
note() { echo "$(date +%s) $*" | tee -a "$OUT/passos.txt"; }
shot() { sleep "${2:-0.5}"; screencapture -x "$OUT/$1.png" || true; note "foto $1"; }
# foto só da janela do FramePlay (sem diálogos do sistema por cima, como o "Allow Python…" do runner); se não achar a janela, cai na tela inteira
winid() { swift -e 'import CoreGraphics
let l = CGWindowListCopyWindowInfo([.optionOnScreenOnly], kCGNullWindowID) as? [[String: Any]] ?? []
for w in l { if (w["kCGWindowOwnerName"] as? String) == "FramePlay", (w["kCGWindowLayer"] as? Int) == 0, ((w["kCGWindowBounds"] as? [String: Any])?["Width"] as? Double ?? 0) > 300 { print(w["kCGWindowNumber"] as? Int ?? 0); break } }' 2>/dev/null | head -1; }
shotwin() { sleep "${2:-0.5}"; local W="${WID:-}"; [ -n "$W" ] || W=$(winid); if [ -n "$W" ] && [ "$W" != 0 ]; then screencapture -x -o -l "$W" "$OUT/$1.png" || screencapture -x "$OUT/$1.png"; else screencapture -x "$OUT/$1.png"; fi; note "foto $1 (janela $W)"; }
cmd() { echo "$1" > /tmp/gf-cmd; sleep "${2:-1.5}"; }
waitlog() {  # $1 = padrão (egrep), $2 = segundos
  local n=$(( $2 * 2 ))
  for i in $(seq 1 $n); do grep -q -E "$1" "$LOG" 2>/dev/null && return 0; sleep 0.5; done
  note "TEMPO ESGOTADO esperando: $1"; return 1
}
: > "$OUT/passos.txt"
sw_vers > "$OUT/aparelho.txt"; sysctl -n machdep.cpu.brand_string hw.ncpu hw.memsize >> "$OUT/aparelho.txt" 2>&1
rm -f ~/Library/Logs/DiagnosticReports/FramePlay* 2>/dev/null

# tira o diálogo "Allow Python to find devices on local networks" do runner (se existir e se o runner deixar), para não aparecer nas fotos
dismiss_dialog() { osascript -e 'tell application "System Events" to tell process "UserNotificationCenter" to click button "Allow" of window 1' >/dev/null 2>&1 || osascript -e 'tell application "System Events" to tell process "UserNotificationCenter" to key code 36' >/dev/null 2>&1 || true; }

launch() {  # $1 = vídeo (nome no servidor), $2 = id (- = sem addon), $3 = lista de legendas separadas por vírgula ("" = nenhuma), resto = variáveis de ambiente
  local video=$1 id=$2 list=$3; shift 3
  pkill -x FramePlay 2>/dev/null; sleep 2
  rm -f "$LOG" /tmp/gf-cmd
  defaults delete io.github.gabrielxyz404.gabiflix 2>/dev/null; defaults delete FramePlay 2>/dev/null
  local args=(); for f in ${list//,/ }; do args+=(--gf-test-sub "$BASE/$f"); done
  note "=== $CEN: $video id=$id legendas=$list ($*)"
  env FP_NO_REPORT=1 "$@" "$BIN" --gf-test-play "$BASE/$video" "$id" ${args[@]+"${args[@]}"} > "$OUT/app-$CEN.log" 2>&1 &
  PID=$!
}

if [ "$CEN" = "cliques" ]; then
  : > "$OUT/captura.txt"
  for f in cliques-aac.mkv cliques-ac3.mkv cliques-aac.mp4; do
    launch "$f" - "" FP_X=1
    waitlog "primeiro quadro:" 150 || FAIL=1
    sleep 3
    note "cliques em $f: capturas em série"
    for sl in "61234 60000" "300500 90000" "123456 90000" "400020 60000"; do cmd "captura $sl" 1; sleep 30; done
    note "cliques em $f: 3 capturas ao mesmo tempo"
    printf 'captura 100000 60000\ncaptura 200000 60000\ncaptura 330000 90000\n' > /tmp/gf-cmd
    sleep 40
    echo "== $f" >> "$OUT/captura.txt"
    grep -E "CAPTURA_TESTE|guarda de comprimento" "$LOG" | cut -c1-260 >> "$OUT/captura.txt"
    cp "$LOG" "$OUT/log-cliques-$f.txt"
    pkill -x FramePlay 2>/dev/null; sleep 2
  done
  cat "$OUT/captura.txt"
  echo "falha=$FAIL" > "$OUT/fim.txt"
  exit 0
fi
OBS=150      # segundos observados depois do primeiro quadro
VIDEO=film.mkv; ID=-; SUBS=""; ENVV=(FP_TEST_START_SEC=900)
case "$CEN" in
  desloc)         SUBS="sub3.srt"; OBS=120 ;;
  certa)          SUBS="certa.srt"; OBS=100 ;;
  errada)         SUBS="wrong1.srt,certa.srt"; OBS=150 ;;
  fps)            SUBS="sub25.srt"; OBS=150 ;;
  hash)           ID=tt0000001; SUBS=""; OBS=90 ;;
  hash-desloc)    ID=tt0000001; SUBS=""; OBS=120 ;;
  lento)          VIDEO=film-grande.mkv; SUBS="sub25.srt"; OBS=420 ;;
  rebuffer-falso) SUBS="sub3.srt"; OBS=150; ENVV=(FP_TEST_START_SEC=900 FP_TEST_FAKE_BUFFER=8:2,20:2,32:2,44:2) ;;
  rebuffer-real)  SUBS="sub3.srt"; OBS=180 ;;
  cliques)        ;;
  recusa)         SUBS="wrong1.srt,wrong2.srt"; OBS=140 ;;
  saltos)         SUBS="sub3.srt"; OBS=150 ;;
  *) echo "cenário desconhecido: $CEN"; exit 2 ;;
esac
case "$CEN" in
  hash|hash-desloc) ENVV=(FP_TEST_START_SEC=900 FP_TEST_ADDON_BASE=http://127.0.0.1:11490) ;;
esac

launch "$VIDEO" "$ID" "$SUBS" "${ENVV[@]}"
waitlog "primeiro quadro:" 150 || FAIL=1
T0=$(date +%s)
rm -f /tmp/gf-wid; ( sleep 3; dismiss_dialog; winid > /tmp/gf-wid ) >/dev/null 2>&1 &
note "primeiro quadro (epoch $T0); observando $OBS s"
case "$CEN" in
  saltos)   sleep 15; cmd "seek 600000" 1; sleep 12; cmd "seek 1200000" 1 ;;
esac
# a nota breve "Legendas acertadas" (foto logo que aparece; dura ~2,5 s) e o ajuste manual: nunca há indicador durante a análise
if [ "$CEN" = "desloc" ] || [ "$CEN" = "fps" ]; then
  WID=$(cat /tmp/gf-wid 2>/dev/null)   # preparado em segundo plano logo depois do 1.º quadro (o swift demora ~20 s; a nota só dura ~2,5 s)
  if waitlog "nota Legendas acertadas: visível" $OBS; then
    shot "$CEN-1-nota-legendas-acertadas" 0.02; shot "$CEN-1c-nota-legendas-acertadas" 0.1; shot "$CEN-1d-nota-legendas-acertadas" 0.1; shotwin "$CEN-1b-nota-legendas-acertadas-janela" 0.05
  else
    shot "$CEN-1-sem-nota" 0.3
  fi
fi
ELAPSED=$(( $(date +%s) - T0 ))
[ $ELAPSED -lt $OBS ] && sleep $(( OBS - ELAPSED ))
cmd "state" 0.5
TFIM=$(date +%s)   # a medição acaba aqui: o ajuste manual de teste a seguir (delay 100 / delay 0) mexe no atraso de propósito
if [ "$CEN" = "desloc" ]; then
  shot "$CEN-3-depois" 0.3
  cmd "sync" 1.5; shot "$CEN-4-ajuste-manual" 0.5
  cmd "delay 100" 1.0; cmd "delay 0" 1.0
fi
cp "$LOG" "$OUT/log-$CEN.txt" 2>/dev/null
case "$CEN" in   # a nota: nunca numa legenda já certa; uma só vez, <= 3 s depois da correção, numa deslocada
  certa|hash) MODO=certa ;;
  desloc|hash-desloc) MODO=desloc ;;
  *) MODO=info ;;
esac
python3 "$HERE/nota-indicador.py" "$LOG" $MODO --nome "$CEN" | tee -a "$OUT/conferencia.txt" "$OUT/nota.txt" || { note "FALHA: nota 'Legendas acertadas' em $CEN"; FAIL=1; }
cp "$CERTA" "$OUT/certa.srt" 2>/dev/null   # a verdade-de-campo fica junto do registo: dá para refazer a medição sem refazer o teste
grep -E "AUDIOSYNC|AVISO na tela|primeiro quadro|arranque|hash" "$LOG" | cut -c1-260 > "$OUT/motor-$CEN.txt" 2>/dev/null
python3 "$HERE/precisao.py" "$LOG" "$CERTA" --nome "$CEN" --so-ate "$TFIM" --json "$OUT/medida-$CEN.json" | tee -a "$OUT/conferencia.txt"
if kill -0 "$PID" 2>/dev/null; then note "app vivo"; else note "FALHA: o app morreu"; FAIL=1; fi
pkill -x FramePlay 2>/dev/null; sleep 2
NC=$(ls ~/Library/Logs/DiagnosticReports/FramePlay* 2>/dev/null | wc -l | tr -d ' ')
echo "quedas=$NC" >> "$OUT/conferencia.txt"
[ "$NC" = "0" ] || { FAIL=1; cp ~/Library/Logs/DiagnosticReports/FramePlay* "$OUT/" 2>/dev/null; }
echo "falha=$FAIL" > "$OUT/fim.txt"
exit 0
