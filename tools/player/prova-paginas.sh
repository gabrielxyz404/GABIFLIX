#!/bin/bash
# Prova no app real (macOS) das páginas de legendas e de áudio: o que mostram, o que cada escolha faz no leitor, as setas e as capturas.
# Uso: prova-paginas.sh <FramePlay.app> <pasta de saída>     (paginas.mkv e film.srt em /tmp/media, ver media-paginas.sh)
set -u
BIN="$1/Contents/MacOS/FramePlay"; OUT="$2"; mkdir -p "$OUT"
LOG=/tmp/frameplay-player.log; BASE=http://127.0.0.1:11491; FAIL=0
note() { echo "$*" | tee -a "$OUT/passos.txt"; }
shot() { screencapture -x "$OUT/$1.png" || true; }
cmd() { echo "$1" > /tmp/gf-cmd; sleep "${2:-1.5}"; }
ok() { if [ "$2" = 1 ]; then note "OK: $1"; else note "FALHA: $1"; FAIL=1; fi; }
allow() { for k in 1 2 3 4; do osascript -e 'tell application "System Events" to tell process "UserNotificationCenter" to click button "Allow" of window 1' >/dev/null 2>&1 && break; sleep 2; done; }
pagina() { cmd "$1" 1.5; cmd menudump 1; M=$(grep "menu: " "$LOG" | tail -1 | sed 's/.*menu: //'); note "   $M"; }
tem() { ok "$1" $(echo "$M" | grep -qE "$2" && echo 1 || echo 0); }
faixas() { cmd avstate 1; grep "avstate:" "$LOG" | tail -1 | grep -oE '(legenda|audio)=-?[0-9]+' | tr '\n' ' '; }
abre() {
  pkill -x FramePlay; sleep 2; rm -f "$LOG" /tmp/gf-cmd
  defaults delete io.github.gabrielxyz404.gabiflix 2>/dev/null; defaults delete FramePlay 2>/dev/null
  "$BIN" --gf-test-play $BASE/paginas.mkv - --gf-test-sub $BASE/film.srt --gf-test-lang $1 > "$OUT/app-$1.log" 2>&1 &
  allow &
  for i in $(seq 1 120); do grep -qE " estado=5 tempo=[1-9]" "$LOG" 2>/dev/null && break; sleep 0.5; done; sleep 12
}
nohup npx --yes http-server /tmp/media -a 127.0.0.1 -p 11491 -s >/tmp/hs.log 2>&1 &
sleep 12
abre pt
note "== legendas"; pagina "menu 0"; shot 1-legendas
tem "Desativado, Português, English" "Desativado.*Português.*English"; tem "versões com nomes simples" "Do vídeo \(Brasil\).*Do vídeo \(SDH\)"; tem "acertar, letra, tempo e fechar" "Acertar com o som.*0,0 s.*✕"
f0=$(faixas); cmd "menuclick Desativado"; ok "Desativado desliga ($f0-> $(faixas))" $(faixas | grep -q "legenda=-1" && echo 1 || echo 0); shot 2-desativado
cmd "menuclick Português"; ok "Português volta a ligar" $(faixas | grep -q "legenda=-1" && echo 0 || echo 1)
cmd "menuclick English" 4; pagina "state"; tem "English muda a língua" "\[x\] English"; shot 3-ingles
cmd "menuclick Português" 4; cmd "menuclick Do vídeo (SDH)" 2; pagina "state"; tem "escolheu a SDH" "\[x\] Do vídeo \(SDH\)"
cmd "menuclick d+"; pagina "state"; tem "+0,1 s" "\+0,1 s"
cmd "menukey 124"; cmd "menukey 125"; cmd "menukey 123"; grep "página: aberta" "$LOG" | tail -3 | sed 's/.*página/   página/' | tee -a "$OUT/passos.txt"; shot 4-setas
cmd "menuclick Acertar com o som" 3; shot 5-a-acertar; pagina "state"
cmd "menukey 53"; ok "Esc fecha a página e o filme continua" $(grep "página: aberta" "$LOG" | tail -1 | grep -q "aberta=false" && echo 1 || echo 0); shot 6-fechada
note "== áudio"; pagina "menuaudio 0"; shot 7-audio
tem "nomes simples, original primeiro" "Inglês.*Russo.*Ucraniano.*Cazaque.*Original.*Comentários"
a0=$(faixas); cmd "menuclick Russo" 3; pagina "state"; shot 8-russo; tem "Russo com duas versões" "\[x\] Russo.*Dobrado.*Versão 1"; ok "mudou a faixa ($a0-> $(faixas))" $([ "$a0" != "$(faixas)" ] && echo 1 || echo 0)
cmd "menuclick ✕"
abre de
pagina "menu 0"; shot 9-alemao; pagina "menuaudio 0"; shot 10-alemao-audio
n=$(grep -c "TEXTO SEM TRADU" "$OUT/app-de.log"); grep "TEXTO SEM TRADU" "$OUT/app-de.log" | sed 's/.*TEXTO/TEXTO/' | sort -u | tee -a "$OUT/passos.txt"; ok "alemão: nada por traduzir" $([ "$n" = 0 ] && echo 1 || echo 0)
pkill -x FramePlay
[ $FAIL = 0 ] && note "TUDO OK" || note "HOUVE FALHAS"
