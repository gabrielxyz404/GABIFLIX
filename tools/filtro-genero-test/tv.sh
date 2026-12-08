#!/bin/bash
# Filtro por género na TV (emulador Android TV 1080p): $1 apk antes (main), $2 apk depois, $3 endereço do site semeado (http://10.0.2.2:8099/).
# Depois: o botão aparece ao lado do título, abre a folha, escolher filtra, o comando vai e vem (abas, botão, grade), voltar de uma ficha mantém o género e entrar de novo abre em "Todos".
# Antes e depois: quadros lentos ao descer na grade com a tecla premida (a grade não pode ficar pior). Escreve shots/filtro-genero-tv.txt (linhas FALHA quando algo não bate) e as capturas.
PKG=io.github.gabrielxyz404.gabiflix
A=$1; D=$2; SITE=${3:-http://10.0.2.2:8099/}
OUT=shots; mkdir -p $OUT; R=$OUT/filtro-genero-tv.txt; : > $R
UI=tools/android-subs-test/ui.py
FAIL=0
adb shell settings put global hide_error_dialogs 1
adb shell settings put system screen_off_timeout 600000
say() { echo "$*" | tee -a $R; }
bad() { say "FALHA $*"; FAIL=1; }
dump() { adb shell uiautomator dump /sdcard/u.xml >/dev/null 2>&1; adb shell cat /sdcard/u.xml 2>/dev/null; }
texts() { dump | python3 $UI texts | tr '\n' '|'; }
focus() { dump | python3 $UI focus; }
snap() { sleep "${2:-1}"; adb exec-out screencap -p > "$OUT/$V-$1.png"; }
key() { for k in "$@"; do adb shell input keyevent $k; sleep 0.7; done; }
goto() {   # leva o foco até ao texto $1 (seguindo as setas que ui.py indica)
  for i in $(seq 1 14); do
    n=$(dump | python3 $UI nav "$1"); [ "$n" = HERE ] && return 0; [ "$n" = NONE ] && { sleep 1; continue; }
    adb shell input keyevent $n; sleep 0.8
  done; return 1
}
frames() { adb shell dumpsys gfxinfo $PKG | grep -E "Total frames rendered|Janky frames:|50th percentile|90th percentile|95th percentile|99th percentile" | head -6 | tr -s ' ' | tr '\n' ';'; }
abre() { adb shell am force-stop $PKG; sleep 1.5; adb shell am start -n $PKG/.tv.TvHomeActivity --es gfTestSite "$SITE" >/dev/null; sleep ${1:-14}; }
netflix_filmes() { abre; key DPAD_CENTER; sleep 12; adb shell input keyevent DPAD_UP; sleep 1; goto "Filmes" || bad "$V: não cheguei à aba Filmes ($(texts))"; key DPAD_CENTER; sleep 7; }

for V in antes depois; do
  APK=$A; [ $V = depois ] && APK=$D
  adb uninstall $PKG >/dev/null 2>&1; adb install -r -d "$APK" >/dev/null || { bad "$V: instalar"; continue; }
  adb shell am start -W -n $PKG/.tv.TvHomeActivity --es gfTestSite "$SITE" >/dev/null; sleep 12   # primeiro arranque (aquece)
  netflix_filmes
  T=$(texts); say "$V grade: $T"; snap 01-grade-todos 0.5
  if [ $V = depois ]; then
    echo "$T" | grep -q "Todos os filmes" || bad "depois: o título «Todos os filmes» não aparece"
    echo "$T" | grep -q "Género" || bad "depois: o botão «Género» não aparece"
    key DPAD_DOWN; F=$(focus); say "depois foco após baixo: $F"; echo "$F" | grep -q "Género" || bad "depois: de cima para baixo o foco devia ir ao botão (foi: $F)"; snap 02-botao-focado 0.3
    key DPAD_CENTER; sleep 1.5; T=$(texts); say "depois folha: $T"; snap 03-folha 0.5
    echo "$T" | grep -q "Ação e aventura\|Comédia" || bad "depois: a folha não mostra géneros"
    F=$(focus); echo "$F" | grep -q "Todos os filmes" || bad "depois: a folha devia abrir com «Todos os filmes» em foco (foi: $F)"
    key DPAD_DOWN DPAD_DOWN; PICK=$(focus | sed 's/ *[0-9]* *$//'); say "depois escolhe: $PICK"; key DPAD_CENTER; sleep 3
    T=$(texts); say "depois filtrada: $T"; snap 04-filtrada 0.5
    echo "$T" | grep -q "Todos os filmes › " || bad "depois: o título não acompanha a escolha"
    F=$(focus); echo "$F" | grep -q "›\|$PICK" && say "foco voltou ao botão: $F" || bad "depois: o foco devia voltar ao botão (foi: $F)"
    # comando: baixo vai à grade, cima volta ao botão, cima outra vez às abas
    key DPAD_DOWN; F=$(focus); echo "$F" | grep -q "Género\|$PICK" && bad "depois: baixo não saiu do botão (foi: $F)"; snap 05-na-grade 0.3
    key DPAD_UP; F=$(focus); echo "$F" | grep -q "$PICK" || bad "depois: cima da primeira linha devia ir ao botão (foi: $F)"
    key DPAD_UP; F=$(focus); [ "$F" = "Filmes" ] || bad "depois: cima do botão devia ir à aba Filmes (foi: $F)"
    # voltar de uma ficha mantém o género
    key DPAD_DOWN DPAD_DOWN; key DPAD_CENTER; sleep 8; snap 06-ficha 0.3; key BACK; sleep 4
    T=$(texts); echo "$T" | grep -q "Todos os filmes › " && say "voltar da ficha mantém o género" || bad "depois: ao voltar da ficha o género perdeu-se ($T)"; snap 07-voltou 0.3
    # entrar de novo no serviço abre em "Todos"
    netflix_filmes; T=$(texts); echo "$T" | grep -q "Todos os filmes › " && bad "depois: entrar de novo devia abrir em Todos ($T)"; snap 08-entrar-de-novo 0.3
    # Séries guarda a sua escolha à parte
    key DPAD_UP; goto "Séries" && { key DPAD_CENTER; sleep 6; T=$(texts); echo "$T" | grep -q "Todas as séries" || bad "depois: separador Séries sem «Todas as séries»"; snap 09-series 0.3; }
    netflix_filmes
  fi
  # quadros ao descer na grade (DOWN ×2 chega à grade nas duas versões; depois 40 toques com a grade a rolar)
  key DPAD_DOWN DPAD_DOWN; adb shell dumpsys gfxinfo $PKG reset >/dev/null
  for i in $(seq 1 40); do adb shell input keyevent DPAD_DOWN; sleep 0.25; done; sleep 1
  say "$V quadros: $(frames)"; snap 10-grade-fundo 0.3
done
say "FIM (falhas=$FAIL)"
exit $FAIL
