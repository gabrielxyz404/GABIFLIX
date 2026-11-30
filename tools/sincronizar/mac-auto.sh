#!/bin/bash
# Prova do MOTOR AUTOMÁTICO (zero toques) no FramePlay para Mac (derivada de prova.sh) (runner macOS, VLCKit real, sem placa gráfica: o vídeo sai preto, a legenda do app e os avisos aparecem).
# Uso: prova.sh <FramePlay.app> <pasta com film.mkv film-emb.mkv musica.mkv sub25.srt certa.srt> <pasta de saída> <comando de toque: pill|autosync>
#   pill     = toque no botão Sincronizar da barra do player (a mesma ação do mouse) [versão nova]
#   autosync = a mesma função, chamada pelo comando de teste [versão antiga, que não tem o comando "pill"]
# Material: ~90 min de um filme de domínio público a 23,976 fps, servido por HTTP com Range (porta 11470, como o servidor de streaming do Stremio);
# a legenda PT certa deformada para 25 fps + 4 s (sub25.srt) como legenda externa, a MESMA legenda embutida como faixa do MKV (film-emb.mkv),
# um vídeo só com música (sem fala) e um servidor que trava as leituras longe do começo (sincronização que não termina).
# Cenários: 1 externa (antes/depois/segundo toque/toque durante a análise), 2 externa com a análise automática a correr quando se toca, 3 embutida,
# 4 sem fala (mensagem clara + ajuste manual), 5 rede travada (tempo limite).
set -u
APP="$1"; MEDIA="$2"; OUT="$3"; TAP="${4:-pill}"
mkdir -p "$OUT"
BIN="$APP/Contents/MacOS/FramePlay"
LOG=/tmp/frameplay-player.log
BASE=http://127.0.0.1:11470
SLOW=http://127.0.0.1:11471
PID=""
HERE="$(cd "$(dirname "$0")" && pwd)"
CERTA="$MEDIA/certa.srt"
FAIL=0
note() { echo "$(date +%s) $*" | tee -a "$OUT/passos.txt"; }
shot() { sleep "${2:-0.5}"; screencapture -x "$OUT/$1.png" || true; note "foto $1"; }
cmd() { echo "$1" > /tmp/gf-cmd; sleep "${2:-1.5}"; }
waitlog() {  # $1 = padrão (egrep), $2 = segundos
  local n=$(( $2 * 2 ))
  for i in $(seq 1 $n); do grep -q -E "$1" "$LOG" 2>/dev/null && return 0; sleep 0.5; done
  note "TEMPO ESGOTADO esperando: $1"; return 1
}
lastep() { grep -E "$1" "$LOG" | tail -1 | cut -d' ' -f1; }
launch() {  # $1 = nome, $2 = vídeo, $3 = legenda externa ("-" = nenhuma), $4 = base, resto = variáveis de ambiente VAR=valor
  local name=$1 video=$2 sub=$3 base=$4; shift 4
  pkill -x FramePlay 2>/dev/null; sleep 2
  rm -f "$LOG" /tmp/gf-cmd
  defaults delete io.github.gabrielxyz404.gabiflix 2>/dev/null; defaults delete FramePlay 2>/dev/null
  note "=== $name: $video legenda=$sub base=$base ($*)"
  if [ "$sub" = "-" ]; then
    env "$@" "$BIN" --gf-test-play "$base/$video" - > "$OUT/app-$name.log" 2>&1 &
  else
    env "$@" "$BIN" --gf-test-play "$base/$video" - --gf-test-sub "$base/$sub" > "$OUT/app-$name.log" 2>&1 &
  fi
  PID=$!
}
alive() { if kill -0 "$PID" 2>/dev/null; then note "app vivo ($1)"; else note "FALHA: o app morreu ($1)"; FAIL=1; fi; }
save() { cp "$LOG" "$OUT/log-$1.txt" 2>/dev/null; }
finish() { alive "$1"; pkill -x FramePlay 2>/dev/null; sleep 2; }
RESULT_RE='AVISO na tela: (Legenda sincronizada|Legenda acertada|Legenda já estava certa|Já estava certa|Não consegui|Ajuste manual feito|Escolha uma legenda|A legenda mudou)'
nres() { grep -c -E "$RESULT_RE" "$LOG" 2>/dev/null || true; }
markres() { RESBASE=$(nres); }
waitres() {  # espera uma resposta NOVA ao toque (depois da marca de markres), $1 = segundos
  local n=$(( $1 * 2 ))
  for i in $(seq 1 $n); do [ "$(nres)" -gt "$RESBASE" ] && return 0; sleep 0.5; done
  note "TEMPO ESGOTADO esperando a resposta ao toque"; return 1
}
# espera a legenda externa ficar ativa (o motor de áudio loga) e o filme tocar
wait_ext() { waitlog "AUDIOSYNC legenda ativa:" 180 && waitlog "estado=5 tempo=[0-9]{5,}" 60; }
check() {  # $1 = nome, $2 = log, $3 = depois (epoch), resto = opções do check.py
  local nome=$1 lg=$2 dep=$3; shift 3
  python3 "$HERE/check.py" "$lg" "$CERTA" --depois "$dep" --nome "$nome" "$@" | tee -a "$OUT/conferencia.txt"
  return ${PIPESTATUS[0]}
}
seeks() {  # $1 = prefixo das fotos, resto = posições em ms
  local pre=$1; shift
  for pos in "$@"; do cmd "seek $pos" 3; sleep 13; cmd "state" 0.5; shot "$pre-$((pos / 60000))min" 0.3; done
}

: > "$OUT/passos.txt"; : > "$OUT/conferencia.txt"
sw_vers > "$OUT/aparelho.txt"; sysctl -n machdep.cpu.brand_string hw.ncpu hw.memsize >> "$OUT/aparelho.txt" 2>&1
ls -la "$MEDIA" > "$OUT/media.txt"
rm -f ~/Library/Logs/DiagnosticReports/FramePlay* 2>/dev/null


launchN() {  # $1 = nome, $2 = lista de legendas (arquivos separados por vírgula), resto = variáveis de ambiente
  local name=$1 list=$2; shift 2
  pkill -x FramePlay 2>/dev/null; sleep 2
  rm -f "$LOG" /tmp/gf-cmd
  defaults delete io.github.gabrielxyz404.gabiflix 2>/dev/null; defaults delete FramePlay 2>/dev/null
  local args=(); for f in ${list//,/ }; do args+=(--gf-test-sub "$BASE/$f"); done
  note "=== $name: film.mkv legendas=$list ($*)"
  T_LAUNCH=$(python3 -c 'import time;print(time.time())')
  env "$@" "$BIN" --gf-test-play "$BASE/film.mkv" - "${args[@]}" > "$OUT/app-$name.log" 2>&1 &
  PID=$!
}
ttffm() {  # tempo até o relógio do filme sair de 0 (primeira linha "estado=5 tempo=<5+ dígitos>"), em s
  for i in $(seq 1 120); do
    L=$(grep -m1 -E "estado=5 tempo=[0-9]{5,}" "$LOG" 2>/dev/null)
    [ -n "$L" ] && { python3 - "$L" "$T_LAUNCH" <<'PY'
import sys
e = float(sys.argv[1].split()[0]); print("%.1f" % (e - float(sys.argv[2])))
PY
      return; }
    sleep 0.5
  done
  echo nan
}
APPLIED_RE='AUDIOSYNC aplicado|AVISO na tela: (Mudei para|Legenda ajustada|Legenda sincronizada|Legenda a desviar)'
swep() { grep -E "$APPLIED_RE" "$LOG" 2>/dev/null | head -1 | cut -d' ' -f1 | awk '{print int($1)+4}'; }
notices() { grep -E "AVISO na tela|AUDIOSYNC (GATILHO|resultado|aplicado|troca|alternativa|marcas|legenda:)|ranking das legendas|#[0-9]+ fim=|escolhida|candidata|segunda tentativa|referência de tempo|sem referência" "$LOG" 2>/dev/null | cut -c1-300; }
cpu_mem() {  # $1 = rótulo
  local pid; pid=$(pgrep -x FramePlay | head -1); [ -z "$pid" ] && return
  local a b
  a=$(ps -o cputime= -p $pid | tr -d ' '); sleep 20; b=$(ps -o cputime= -p $pid | tr -d ' ')
  echo "perf_$1 cputime_antes=$a depois_de_20s=$b rss_kb=$(ps -o rss= -p $pid | tr -d ' ') threads=$(ps -M -p $pid | tail -n +2 | wc -l | tr -d ' ')" | tee -a "$OUT/conferencia.txt"
}

# --- A) 1ª e 2ª de outro filme, 3ª certa (25 fps + 4 s): tem de acabar sincronizada, SEM nenhum toque
launchN A-errada-primeiro "wrong1.srt,wrong2.srt,sub25.srt" FP_AUDIO_START_SEC=3 FP_NO_REPORT=1
TT=$(ttffm); note "ttff A: $TT s"; echo "ttff_A=$TT" >> "$OUT/conferencia.txt"
waitlog "AUDIOSYNC legenda ativa:" 180 || FAIL=1
cmd "seek 300000" 7
shot A-1-no-inicio 0.5
cpu_mem A-analise
waitlog "$APPLIED_RE" 420 && note "ok: o motor trocou/ajustou sozinho" || { note "FALHA: o motor não trocou nem ajustou sozinho"; FAIL=1; }
sleep 4; shot A-2-aviso-discreto 0.2
sleep 12; shot A-3-depois 0.5
seeks A-4 1800000 3600000 5100000
save A; notices > "$OUT/avisos-A.txt"
check "A (zero toques, 1ª e 2ª erradas)" "$LOG" "$(swep || echo 0)" --apos-salto 6 || { note "FALHA: as linhas não batem com a fala (A)"; FAIL=1; }
finish A

# --- B) a 1ª é a certa deslocada (+3 s), a 2ª errada
launchN B-deslocada "sub3.srt,wrong1.srt" FP_AUDIO_START_SEC=3 FP_NO_REPORT=1
TT=$(ttffm); echo "ttff_B=$TT" >> "$OUT/conferencia.txt"
waitlog "AUDIOSYNC legenda ativa:" 180 || FAIL=1
cmd "seek 300000" 7
waitlog "$APPLIED_RE" 420 || { note "FALHA: B não acertou sozinho"; FAIL=1; }
sleep 10; shot B-1-depois 0.5
seeks B-2 1800000 3600000
save B; notices > "$OUT/avisos-B.txt"
check "B (zero toques, +3 s)" "$LOG" "$(swep || echo 0)" --apos-salto 6 || { note "FALHA: as linhas não batem (B)"; FAIL=1; }
finish B

# --- C) só legendas de outro filme: nenhum aceite falso
launchN C-so-erradas "wrong1.srt,wrong2.srt" FP_AUDIO_START_SEC=3 FP_NO_REPORT=1
TT=$(ttffm); echo "ttff_C=$TT" >> "$OUT/conferencia.txt"
waitlog "AUDIOSYNC legenda ativa:" 180 || FAIL=1
cmd "seek 300000" 7
sleep 150
shot C-1-sem-troca 0.5
save C; notices > "$OUT/avisos-C.txt"
if grep -q -E "$APPLIED_RE" "$OUT/avisos-C.txt"; then note "FALHA GRAVE: aceite falso em C"; FAIL=1; echo "aceite_falso_C=1" >> "$OUT/conferencia.txt"; else note "ok: C não aplicou nada"; echo "aceite_falso_C=0" >> "$OUT/conferencia.txt"; fi
finish C

# --- D) a única legenda já está certa: nunca mexer
launchN D-ja-certa "certa.srt" FP_AUDIO_START_SEC=3 FP_NO_REPORT=1
TT=$(ttffm); echo "ttff_D=$TT" >> "$OUT/conferencia.txt"
waitlog "AUDIOSYNC legenda ativa:" 180 || FAIL=1
cmd "seek 300000" 7
sleep 150
shot D-1-certa 0.5
save D; notices > "$OUT/avisos-D.txt"
if grep -q -E "$APPLIED_RE" "$OUT/avisos-D.txt"; then note "FALHA: D mexeu numa legenda certa"; FAIL=1; echo "certa_mexida_D=1" >> "$OUT/conferencia.txt"; else echo "certa_mexida_D=0" >> "$OUT/conferencia.txt"; fi
check "D (já certa)" "$LOG" "$(( $(date +%s) - 140 ))" --apos-salto 6 --min 0.9 || { note "FALHA: D"; FAIL=1; }
finish D

ls ~/Library/Logs/DiagnosticReports/FramePlay* 2>/dev/null > "$OUT/crash.txt"; NC=$(wc -l < "$OUT/crash.txt" | tr -d ' ')
echo "quedas=$NC" >> "$OUT/conferencia.txt"
[ "$NC" = "0" ] || FAIL=1
echo "falha=$FAIL" > "$OUT/fim.txt"
cat "$OUT/conferencia.txt" "$OUT/fim.txt"
exit 0
