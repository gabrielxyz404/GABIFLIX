#!/bin/bash
# Capturas de TODOS os ecrãs da TV (auditoria visual). Só para builds de teste (extras gf*, dados de mentira). Corre depois do rodar.sh, no mesmo emulador.
# Usa as funções do rodar.sh (shot, key, espera, foco, res) e as variáveis OUT, ROT, PKG. Nunca abre o leitor.
# Nomes das capturas: $ROT-t-<ecrã>[-<passo>].png
tela_abre() {   # $1 = lista de extras para a Início (ex.: --es gfTestScreen login); começa de novo, em modo de comando
  adb shell am force-stop $PKG; sleep 2
  adb shell input keyevent DPAD_RIGHT
  adb shell am start -n $PKG/.tv.TvHomeActivity "$@" >/dev/null 2>&1
}
tela_meta() {   # $1 = json do título, $2 = serviço (opcional)
  printf "am start -n $PKG/.tv.TvHomeActivity --es gfTestMeta '%s' %s\n" "$1" "${2:+--es gfTestService $2}" > "$OUT/gm.sh"
  adb push "$OUT/gm.sh" /data/local/tmp/gm.sh >/dev/null 2>&1
  adb shell am force-stop $PKG; sleep 2
  adb shell input keyevent DPAD_RIGHT
  adb shell sh /data/local/tmp/gm.sh >/dev/null 2>&1
}

res "--- capturas de ecrãs (telas.sh) ---"
adb shell pm clear $PKG >/dev/null 2>&1; sleep 2

# sem conta: ecrã de entrar, Mais Tarde a pedir entrada, Perfil a levar a entrar
# (entrar em português nas capturas, onde o Android deixa escolher a língua só desta app: API 33+)
adb shell cmd locale set-app-locales $PKG --locales pt-PT >/dev/null 2>&1
# o que está selecionado (textos da vista com o foco), para provar os caminhos do comando
focado() {
  dump_ui
  adb shell cat $UI 2>/dev/null | python3 -I -c 'import sys, xml.etree.ElementTree as E
for n in E.fromstring(sys.stdin.read().encode()).iter("node"):
    if n.get("focused") == "true":
        print("|".join(x for m in n.iter("node") for x in (m.get("text"), m.get("content-desc")) if x)); break'
}
# os textos das provas são os portugueses: só onde o Android deixa pôr a app em português (API 33+)
PT=0; [ "$(adb shell getprop ro.build.version.sdk | tr -d '\r')" -ge 33 ] && PT=1
prova() {   # $1 = texto que o foco tem de ter, $2 = o que se está a provar
  [ "$PT" = 1 ] || return 0
  local f; f=$(focado)
  case "$f" in *"$1"*) ok "$2";; *) mau "$2 (foco em: $f)";; esac
}
fecha_teclado() { if adb shell dumpsys input_method 2>/dev/null | tr -d '\r' | grep -q "mInputShown=true"; then key BACK; sleep 1; fi; }

tela_abre --es gfTestScreen login; espera TvLoginActivity 30; shot t-entrar 4
prova "Entrar|" "entrada: o foco começa em «Entrar»"
key DPAD_UP DPAD_LEFT DPAD_RIGHT; prova "Entrar|" "entrada: cima e lados não saem do 1.º caminho"
key DPAD_DOWN; prova "Criar conta" "entrada: baixo vai a «Criar conta»"; shot t-entrar-foco2 1
key DPAD_DOWN DPAD_DOWN; prova "Código de convite" "entrada: baixo pára no código de convite"; shot t-entrar-foco3 1
key DPAD_UP DPAD_UP DPAD_CENTER; sleep 2; shot t-entrar-email 1
prova "E-mail" "entrar: o foco começa no e-mail"
# o teclado é o da app (o do sistema não se usa): o foco no campo não o abre, o OK abre-o, escreve-se e o Voltar fecha-o sem sair do ecrã
teclado_sistema() { adb shell dumpsys input_method 2>/dev/null | tr -d '\r' | grep -q "mInputShown=true"; }
key DPAD_CENTER; sleep 2; prova "a" "entrar: o OK no e-mail abre o teclado da app, em «a»"
if teclado_sistema; then mau "entrar: abriu o teclado do sistema"; else ok "entrar: o teclado do sistema não abre"; fi
key DPAD_CENTER; shot t-entrar-email-teclado 1
key BACK; sleep 1; prova "E-mail" "entrar: o Voltar fecha o teclado e fica no e-mail"
key DPAD_DOWN; fecha_teclado; prova "Palavra-passe" "entrar: baixo vai à palavra-passe"
key DPAD_DOWN; fecha_teclado; prova "Entrar" "entrar: baixo vai ao botão"; key DPAD_CENTER; sleep 1; shot t-entrar-email-vazio 1
key DPAD_UP; fecha_teclado; prova "Palavra-passe" "entrar: do botão volta à palavra-passe"
key BACK; sleep 1; prova "Entrar|" "entrar: Voltar leva aos três caminhos, em «Entrar»"
key DPAD_DOWN DPAD_CENTER; sleep 2; shot t-criar-conta 1
prova "E-mail" "criar conta: o foco começa no e-mail"; fecha_teclado
key DPAD_DOWN DPAD_DOWN; fecha_teclado; prova "Confirmar" "criar conta: os três campos para baixo"
key DPAD_DOWN; fecha_teclado; prova "Criar conta" "criar conta: baixo vai ao botão"; shot t-criar-conta-botao 1
key DPAD_LEFT; fecha_teclado; prova "Confirmar" "criar conta: esquerda volta ao último campo"
key BACK; sleep 1; prova "Criar conta" "criar conta: Voltar leva aos três caminhos, em «Criar conta»"
key DPAD_DOWN DPAD_CENTER; sleep 2; prova "2" "código: o foco começa na tecla 2"
key DPAD_LEFT DPAD_UP; prova "2" "código: esquerda e cima não saem da grelha"
key DPAD_RIGHT DPAD_RIGHT DPAD_RIGHT DPAD_RIGHT DPAD_RIGHT DPAD_RIGHT DPAD_RIGHT DPAD_RIGHT; prova "9" "código: a direita pára no fim da fila"
key DPAD_DOWN DPAD_DOWN DPAD_DOWN DPAD_DOWN; prova "Entrar" "código: baixo à direita vai a «Entrar»"; shot t-entrar-codigo-botoes 1
key DPAD_LEFT DPAD_LEFT; prova "Apagar" "código: esquerda vai a «Apagar» e fica"
key DPAD_UP; prova "T" "código: de «Apagar» volta à grelha"
key BACK; sleep 1; prova "Código de convite" "código: Voltar leva aos três caminhos, no código"
# conta por código (só com o comando), contra a API de mentira desta máquina e um código inventado: as teclas, um código que não serve e um que entra
: > "$OUT/codigo.log"
python3 -I "$(dirname "$0")/emuso_mock.py" 8002 "$OUT/codigo.log" & CPID=$!
codigo_abre() { tela_abre --es gfTestApi http://10.0.2.2:8002/ --es gfTestScreen codigo; espera TvLoginActivity 30; sleep 4; }
codigo_abre; shot t-entrar-codigo 1
key DPAD_CENTER DPAD_RIGHT DPAD_CENTER DPAD_DOWN DPAD_CENTER; shot t-entrar-codigo-teclas 1   # escreve 2, 3 e a tecla por baixo do 3 (B)
adb shell input text "ZZZZZZZZZ"; sleep 1; key DPAD_CENTER; sleep 3; shot t-entrar-codigo-errado 1
if grep -q '^codeLogin 23BZZZZZZZZZ$' "$OUT/codigo.log"; then ok "código: as teclas do comando escrevem e o OK envia"; else mau "código: pedido errado ou em falta ($(tr '\n' ' ' < "$OUT/codigo.log"))"; fi
if foco | grep -q TvLoginActivity; then ok "código: o que não serve deixa o ecrã aberto"; else mau "código: o ecrã fechou com um código errado ($(foco))"; fi
key BACK; sleep 2; shot t-entrar-voltou 1
if foco | grep -q TvLoginActivity; then ok "código: o Voltar volta aos três caminhos"; else mau "código: o Voltar fechou o ecrã ($(foco))"; fi
codigo_abre; adb shell input text "DEMA2345ABCD"; sleep 1; key DPAD_CENTER; sleep 5
if grep -q '^codeLogin DEMA2345ABCD' "$OUT/codigo.log" && ! foco | grep -q TvLoginActivity && viva; then ok "código: entra e fecha o ecrã de entrar"; else mau "código: não entrou ($(foco) $(tr '\n' ' ' < "$OUT/codigo.log"))"; fi
shot t-entrar-codigo-entrou 3
# o ecrã do código nas 5 línguas (API 33+): o título tem de sair na língua escolhida
if [ "$(adb shell getprop ro.build.version.sdk | tr -d '\r')" -ge 33 ]; then
  adb shell pm clear $PKG >/dev/null 2>&1; sleep 2
  for par in "pt-PT|Código de convite" "en-US|Invite code" "es-ES|Código de invitación" "fr-FR|Code d'invitation" "de-DE|Einladungscode"; do
    l=${par%%|*}; titulo=${par#*|}
    adb shell cmd locale set-app-locales $PKG --locales $l >/dev/null 2>&1
    codigo_abre; shot t-entrar-codigo-lingua-$l 1
    dump_ui
    if adb shell cat $UI | grep -qF "text=\"$titulo\""; then ok "código: ecrã em $l"; else mau "código: título em falta em $l (esperado: $titulo)"; fi
  done
fi
kill $CPID 2>/dev/null
adb shell pm clear $PKG >/dev/null 2>&1; sleep 2
adb shell cmd locale set-app-locales $PKG --locales "" >/dev/null 2>&1
tela_abre --ez gfTestLibrary true; espera TvSearchActivity 30; shot t-maistarde-semconta 5

# perfis (sem rede, perfis de mentira): «Quem está a ver?» (3 perfis, foco no 1.º e depois no 2.º), «Cria o primeiro perfil», Definições > Perfis (N de 5), editar, folha dos avatares e a confirmação de apagar
tela_abre --es gfTestScreen perfis; espera TvProfilesActivity 30; shot t-perfis-quem 3
key DPAD_RIGHT; shot t-perfis-quem-foco2 1
tela_abre --es gfTestScreen perfis-criar; espera TvProfilesActivity 30; shot t-perfis-primeiro 3
key DPAD_CENTER; shot t-perfis-primeiro-avatares 2
# teclado da app no nome, COM O TECLADO DO SISTEMA DESLIGADO: criar um perfil só com o comando (contra a API de mentira), convidado com o nome já preenchido
IMES=$(adb shell ime list -s | tr -d '\r'); IME_ANTES=$(adb shell settings get secure default_input_method | tr -d '\r')
for i in $IMES; do adb shell ime disable "$i" >/dev/null 2>&1; done
if [ -z "$(adb shell ime list -s | tr -d '\r')" ]; then ok "teclado: o do sistema está desligado"; else res "AVISO teclado: o sistema não deixou desligar $(adb shell ime list -s | tr '\r\n' '  ')"; fi
: > "$OUT/perfil.log"
python3 -I "$(dirname "$0")/emuso_mock.py" 8004 "$OUT/perfil.log" & PPID_MOCK=$!
criar_abre() { adb shell pm clear $PKG >/dev/null 2>&1; sleep 2; adb shell cmd locale set-app-locales $PKG --locales "${LOC:-pt-PT}" >/dev/null 2>&1; tela_abre --es gfTestApi http://10.0.2.2:8004/ --ez gfTestPerfis true --es gfTestScreen perfis-criar "$@"; espera TvProfilesActivity 30; sleep 4; }
criar_abre; shot t-teclado-perfil-vazio 1
key DPAD_DOWN DPAD_CENTER; sleep 2; prova "A" "teclado: abre em «A» (primeira letra maiúscula sozinha)"; shot t-teclado-nome 1
key DPAD_CENTER DPAD_DOWN DPAD_CENTER DPAD_UP DPAD_CENTER; shot t-teclado-nome-escrito 1
key BACK; sleep 1
if foco | grep -q TvProfilesActivity; then ok "teclado: o Voltar não sai do ecrã"; else mau "teclado: o Voltar saiu do ecrã ($(foco))"; fi
prova "Ana" "teclado: o Voltar fica no campo, com o que se escreveu"; shot t-teclado-perfil-escrito 1
key DPAD_CENTER; sleep 2; key DPAD_DOWN DPAD_DOWN DPAD_DOWN DPAD_RIGHT DPAD_RIGHT DPAD_RIGHT DPAD_RIGHT DPAD_RIGHT DPAD_RIGHT; prova "Concluir" "teclado: em baixo à direita está «Concluir»"
key DPAD_CENTER; sleep 2; prova "Criar perfil" "teclado: «Concluir» leva o foco a «Criar perfil»"; shot t-teclado-perfil-botao 1
key DPAD_CENTER; sleep 4
if grep -q '^profileCreate Ana$' "$OUT/perfil.log" && ! foco | grep -q TvProfilesActivity && viva; then ok "teclado: perfil criado só com o comando, sem teclado do sistema"; else mau "teclado: o perfil não se criou ($(foco) $(tr '\n' ' ' < "$OUT/perfil.log"))"; fi
# página dos acentos (e o ecrã nas 5 línguas e a 720p)
acentos_provas() {   # $1 = nome das capturas
  criar_abre; key DPAD_DOWN DPAD_CENTER; sleep 2; shot "$1-nome" 1
  key DPAD_DOWN DPAD_DOWN DPAD_DOWN DPAD_RIGHT DPAD_CENTER; sleep 1; shot "$1-acentos" 1
  key DPAD_UP DPAD_UP DPAD_UP DPAD_CENTER; shot "$1-acentos-escrito" 1
}
acentos_provas t-teclado
if [ "$PT" = 1 ]; then
  for l in en-US es-ES fr-FR de-DE; do LOC=$l; acentos_provas "t-teclado-$l"; done; LOC=pt-PT
  adb shell wm size 1280x720; adb shell wm density 213; sleep 3
  acentos_provas t-teclado-720p
  criar_abre; shot t-teclado-720p-perfil 1
  adb shell wm size reset; adb shell wm density reset; sleep 3
fi
criar_abre --ez gfTestGuest true; shot t-teclado-convidado 1
prova "Criar perfil" "convidado: o nome já vem preenchido e o foco está em «Criar perfil»"
key DPAD_CENTER; sleep 4
if grep -q '^profileCreate Marta$' "$OUT/perfil.log"; then ok "convidado: basta OK para criar o perfil com o nome do convite"; else mau "convidado: não criou com o nome do convite ($(tr '\n' ' ' < "$OUT/perfil.log"))"; fi
# e-mail e palavra-passe, também sem o teclado do sistema
adb shell pm clear $PKG >/dev/null 2>&1; sleep 2; adb shell cmd locale set-app-locales $PKG --locales pt-PT >/dev/null 2>&1
tela_abre --es gfTestScreen login; espera TvLoginActivity 30; sleep 3; key DPAD_CENTER; sleep 2; key DPAD_CENTER; sleep 2
key DPAD_CENTER DPAD_DOWN DPAD_DOWN DPAD_DOWN DPAD_DOWN; shot t-teclado-email 1
key BACK; sleep 1; key DPAD_DOWN DPAD_CENTER; sleep 2; key DPAD_CENTER DPAD_RIGHT DPAD_CENTER; shot t-teclado-passe 1
key BACK; sleep 1; prova "Palavra-passe" "teclado: na palavra-passe o Voltar fica no campo"
# em todos os Android (no 9 o campo com texto ficava com a seta): baixo saiu do e-mail e o que se escreveu foi para a palavra-passe
dump_ui; if adb shell cat $UI | grep -q '••'; then ok "teclado: baixo sai do e-mail com texto e escreve-se a palavra-passe"; else mau "teclado: baixo não saiu do campo do e-mail"; fi
kill $PPID_MOCK 2>/dev/null
for i in $IMES; do adb shell ime enable "$i" >/dev/null 2>&1; done
adb shell ime set "$IME_ANTES" >/dev/null 2>&1
# editar um perfil e a folha dos avatares, a apagar
tela_abre --es gfTestScreen perfis-definicoes; espera TvProfilesActivity 30; shot t-perfis-definicoes 3
key DPAD_CENTER; sleep 1; shot t-perfis-editar 2
key DPAD_CENTER; shot t-perfis-editar-avatares 2
key BACK; sleep 1
key DPAD_DOWN DPAD_CENTER; sleep 2; prova "a" "editar: o OK no nome abre o teclado da app"; shot t-perfis-editar-teclado 1; key BACK; sleep 1
key DPAD_DOWN DPAD_CENTER; shot t-perfis-editar-lingua-app 2
dump_ui; if adb shell cat $UI | grep -q 'text="7/20"'; then mau "editar: baixo não saiu do campo do nome"; else ok "editar: baixo sai do nome para a língua da app"; fi
key BACK; sleep 1
key DPAD_DOWN DPAD_DOWN DPAD_DOWN DPAD_RIGHT DPAD_RIGHT; shot t-perfis-editar-botoes 1
key DPAD_CENTER; shot t-perfis-apagar-confirmar 2
tela_abre --es gfTestScreen perfis-conta; sleep 5; shot t-perfis-conta 1
key DPAD_DOWN; shot t-perfis-conta-foco-trocar 1

# Início
tela_abre; espera TvHomeActivity 45; shot t-inicio-topo 10
key DPAD_DOWN; shot t-inicio-foco-1 2
key DPAD_DOWN; shot t-inicio-foco-2 2
key DPAD_DOWN; shot t-inicio-foco-3 2
key DPAD_RIGHT DPAD_RIGHT; shot t-inicio-foco-3b 1
tela_abre; espera TvHomeActivity 45; sleep 8; key DPAD_UP; shot t-inicio-barra-topo 1; key DPAD_RIGHT; shot t-inicio-barra-topo2 1
# «Surpresa»; o resultado, sem conta, sai dos populares (nunca carrega em «Ver»)
tela_abre; espera TvHomeActivity 45; sleep 8; key DPAD_UP DPAD_RIGHT DPAD_RIGHT; shot t-surpresa-botao 1; key DPAD_CENTER   # o 3.º botão do topo
if espera TvSurpresaActivity 30; then ok "surpresa: o botão do topo abre o ecrã"; else mau "surpresa: o ecrã não abriu ($(foco))"; fi
shot t-surpresa-resultado 20; key DPAD_RIGHT; shot t-surpresa-resultado-foco 1
key BACK; sleep 2; if viva && foco | grep -q TvHomeActivity; then ok "surpresa: o Voltar volta à Início"; else mau "surpresa: o Voltar não voltou à Início ($(foco))"; fi
tela_abre --ez gfTestHomeContinue true; espera TvHomeActivity 45; sleep 8; key DPAD_DOWN DPAD_DOWN; shot t-inicio-continuar-foco 2
key DPAD_DOWN; shot t-inicio-continuar-foco-b 2
# título comprido no destaque e o Início nas outras línguas
cat > "$OUT/titulo.sh" <<'T'
am start -n io.github.gabrielxyz404.gabiflix/.tv.TvHomeActivity --es gfTestHeroTitle 'O Extraordinario e Interminavel Regresso do Guardiao das Sete Mares ao Vale Esquecido' --ez gfTestHomeContinue true
T
adb push "$OUT/titulo.sh" /data/local/tmp/titulo.sh >/dev/null 2>&1
adb shell am force-stop $PKG; sleep 2; adb shell input keyevent DPAD_RIGHT; adb shell sh /data/local/tmp/titulo.sh >/dev/null 2>&1
espera TvHomeActivity 45; shot t-inicio-titulo-comprido 14
if [ "$PT" = 1 ]; then
  for l in pt-PT en-US es-ES fr-FR de-DE; do
    adb shell cmd locale set-app-locales $PKG --locales $l >/dev/null 2>&1
    tela_abre --ez gfTestHomeContinue true; espera TvHomeActivity 45; shot t-inicio-lingua-$l 12
  done
  adb shell cmd locale set-app-locales $PKG --locales "" >/dev/null 2>&1
fi

# páginas de serviço: índice da aba = posição em Services.tabs (Netflix 0 Início 1 Filmes 2 Séries; Disney 3 Disney 4 Pixar 5 Marvel 6 Star Wars 7 NatGeo)
cat_tela() {   # $1 serviço  $2 aba  $3 nome  [$4 = teclas depois]
  tela_abre --es gfTestScreen "catalog:$1:$2"; espera TvCatalogActivity 30; shot "t-$3" 12
  [ -n "$4" ] && { key $4; shot "t-$3-foco" 2; }
}
cat_tela netflix 0 netflix-inicio "DPAD_DOWN"
cat_tela netflix 0 netflix-inicio-fundo "DPAD_DOWN DPAD_DOWN DPAD_DOWN DPAD_DOWN"
cat_tela netflix 1 netflix-filmes "DPAD_DOWN"
cat_tela netflix 1 netflix-filmes-grelha "DPAD_DOWN DPAD_DOWN DPAD_DOWN DPAD_RIGHT"
cat_tela netflix 2 netflix-series "DPAD_DOWN"
cat_tela disney 0 disney-inicio "DPAD_DOWN"
cat_tela disney 1 disney-filmes "DPAD_DOWN"
cat_tela disney 2 disney-series
cat_tela disney 3 disney-marca-disney
cat_tela disney 4 disney-marca-pixar
cat_tela disney 5 disney-marvel "DPAD_DOWN DPAD_DOWN"
cat_tela disney 5 disney-marvel-grelha "DPAD_DOWN DPAD_DOWN DPAD_DOWN DPAD_DOWN"
cat_tela disney 6 disney-marca-starwars
cat_tela disney 7 disney-marca-natgeo
cat_tela prime 0 prime-inicio "DPAD_DOWN"
cat_tela hbo 0 hbo-inicio
cat_tela appletv 0 appletv-inicio
cat_tela paramount 0 paramount-inicio
cat_tela globoplay 0 globoplay-inicio
cat_tela clarovideo 0 clarovideo-inicio
cat_tela cinemateca 1 cinetime-cinemas
cat_tela cinemateca 0 cinetime-inicio "DPAD_DOWN"

# fichas
tela_meta '{"id":"tt0133093","type":"movie","name":"The Matrix"}' netflix; espera TvDetailActivity 30; shot t-ficha-filme 12
key DPAD_DOWN; shot t-ficha-filme-baixo 2; key DPAD_DOWN; shot t-ficha-filme-baixo2 2; key DPAD_DOWN; shot t-ficha-filme-baixo3 2
tela_meta '{"id":"tt0903747","type":"series","name":"Breaking Bad"}' netflix; espera TvDetailActivity 30; shot t-ficha-serie 14
key DPAD_DOWN; shot t-ficha-serie-baixo 2; key DPAD_DOWN; shot t-ficha-serie-baixo2 2; key DPAD_DOWN; shot t-ficha-serie-baixo3 2
key DPAD_RIGHT DPAD_RIGHT; shot t-ficha-serie-baixo3b 1
tela_meta '{"id":"tt0168366","type":"series","name":"Pokémon","poster":""}'; espera TvDetailActivity 30; shot t-ficha-serie-muitas-temporadas 14
key DPAD_DOWN DPAD_DOWN; shot t-ficha-serie-muitas-temporadas-baixo 2
# foco nas abas das temporadas (sobe das «Semelhantes»), depois até à última aba: tem de ficar dentro do ecrã e, se comprida, com reticências
key DPAD_UP; shot t-ficha-serie-temporadas-sobe1 1
key DPAD_UP; shot t-ficha-serie-temporadas-sobe2 1
key DPAD_UP; shot t-ficha-serie-temporadas-sobe3 1   # com o botão «Marcar temporada como vista» há um passo a mais até às abas
key DPAD_RIGHT DPAD_RIGHT DPAD_RIGHT DPAD_RIGHT DPAD_RIGHT DPAD_RIGHT DPAD_RIGHT DPAD_RIGHT; shot t-ficha-serie-temporadas-meio 2
key DPAD_RIGHT DPAD_RIGHT DPAD_RIGHT DPAD_RIGHT DPAD_RIGHT DPAD_RIGHT DPAD_RIGHT DPAD_RIGHT DPAD_RIGHT DPAD_RIGHT DPAD_RIGHT DPAD_RIGHT DPAD_RIGHT DPAD_RIGHT DPAD_RIGHT DPAD_RIGHT DPAD_RIGHT DPAD_RIGHT DPAD_RIGHT DPAD_RIGHT DPAD_RIGHT DPAD_RIGHT DPAD_RIGHT DPAD_RIGHT DPAD_RIGHT DPAD_RIGHT DPAD_RIGHT DPAD_RIGHT DPAD_RIGHT DPAD_RIGHT DPAD_RIGHT DPAD_RIGHT DPAD_RIGHT DPAD_RIGHT DPAD_RIGHT DPAD_RIGHT DPAD_RIGHT DPAD_RIGHT DPAD_RIGHT DPAD_RIGHT; shot t-ficha-serie-temporadas-ultima 2
tela_meta '{"id":"tt0000000","type":"movie","name":"Título que não existe"}'; espera TvDetailActivity 30; shot t-ficha-erro-semdados 10

# «Marcar temporada como vista» (conta e biblioteca de mentira): o botão por baixo das temporadas, a janela com «Anular», os vistos nos episódios e «Desmarcar»
printf "am start -n $PKG/.tv.TvHomeActivity --es gfTestApi http://127.0.0.1:9 --ez gfTestLogin true --es gfTestMeta '%s'\n" '{"id":"tt0903747","type":"series","name":"Breaking Bad"}' > "$OUT/gm.sh"
adb push "$OUT/gm.sh" /data/local/tmp/gm.sh >/dev/null 2>&1
adb shell am force-stop $PKG; sleep 2; adb shell input keyevent DPAD_RIGHT; adb shell sh /data/local/tmp/gm.sh >/dev/null 2>&1
espera TvDetailActivity 30; sleep 14
key DPAD_DOWN; key DPAD_UP; shot t-temporada-botao 2
key DPAD_CENTER; sleep 3; shot t-temporada-marcada-janela 1
key DPAD_CENTER; sleep 1; shot t-temporada-marcada 2
key DPAD_CENTER; sleep 3; key DPAD_DOWN; key DPAD_CENTER; sleep 3; shot t-temporada-anulada 2
# pesquisa por ator: a secção «Com …» (4.º botão) e, pelo apelido, os títulos primeiro
tela_abre --es gfTestQuery "'pedro pascal'"; espera TvSearchActivity 30; sleep 28; key BACK; shot t-pesquisa-ator 2
tela_abre --es gfTestQuery pascal; espera TvSearchActivity 30; sleep 28; key BACK; shot t-pesquisa-ator-apelido 2
adb shell pm clear $PKG >/dev/null 2>&1; sleep 2

# selo de progresso nas capas: três títulos de mentira (episódios a sério do Cinemeta): a meio, série toda vista e um filme (sem selo)
tela_lib() {   # $1 = extras a mais
  cat > "$OUT/lib.sh" <<'LIB'
am start -n io.github.gabrielxyz404.gabiflix/.tv.TvHomeActivity --es gfTestApi http://127.0.0.1:9 --ez gfTestLogin true --es gfTestLib '{"tt0903747":{"type":"series","name":"Breaking Bad","poster":"https://images.metahub.space/poster/medium/tt0903747/img","removed":false,"temp":false,"state":{"lastWatched":"2026-12-20T10:00:00.000Z","timeOffset":900000,"duration":2800000,"timesWatched":0,"flaggedWatched":0,"video_id":"tt0903747:1:4","watched":"tt0903747:1:3:3:eJxjBwAACAAI"}},"tt7366338":{"type":"series","name":"Chernobyl","poster":"https://images.metahub.space/poster/medium/tt7366338/img","removed":false,"temp":false,"state":{"lastWatched":"2026-12-19T10:00:00.000Z","timeOffset":0,"duration":0,"timesWatched":1,"flaggedWatched":0,"video_id":"tt7366338:1:5","watched":"tt7366338:1:5:5:eJyTBwAAIAAg"}},"tt0133093":{"type":"movie","name":"The Matrix","poster":"https://images.metahub.space/poster/medium/tt0133093/img","removed":false,"temp":false,"state":{"lastWatched":"2026-12-18T10:00:00.000Z","timeOffset":1200000,"duration":8100000,"timesWatched":0,"flaggedWatched":0,"video_id":"tt0133093"}}}' $EXTRA
LIB
  sed -i "s/\$EXTRA/$1/" "$OUT/lib.sh"
  adb push "$OUT/lib.sh" /data/local/tmp/lib.sh >/dev/null 2>&1
  adb shell am force-stop $PKG; sleep 2
  adb shell input keyevent DPAD_RIGHT
  adb shell sh /data/local/tmp/lib.sh >/dev/null 2>&1
}
tela_lib ""; espera TvHomeActivity 45; sleep 10; key DPAD_DOWN; shot t-progresso-continuar 6
key DPAD_DOWN; shot t-progresso-continuar-b 4
tela_lib "--ez gfTestLibrary true"; espera TvLibraryActivity 30; shot t-progresso-maistarde 14
adb shell pm clear $PKG >/dev/null 2>&1; sleep 2

# escolha de fonte (lista de fontes de mentira; não abre o leitor)
tela_abre --ez gfTestPicker true; sleep 6; shot t-fontes 3
key DPAD_DOWN DPAD_DOWN; shot t-fontes-foco 1
tela_abre --ez gfTestPicker true --ez gfTestPickerEmpty true; sleep 6; shot t-fontes-vazio 3
tela_abre --ez gfTestPicker true --ez gfTestPickerRich true; sleep 6; shot t-fontes-cartoes 3
key DPAD_RIGHT DPAD_RIGHT; shot t-fontes-cartoes-foco 1
key DPAD_DOWN; shot t-fontes-cartoes-baixo 1
tela_abre --ez gfTestPicker true --ez gfTest4k true; sleep 6; shot t-fontes-4k 3
tela_abre --ez gfTestPicker true --ez gfTestPickerAudio true; sleep 6; shot t-fontes-audio 3
key DPAD_UP DPAD_RIGHT; shot t-fontes-filtro-foco 1   # as línguas do áudio, por cima das fontes
key DPAD_CENTER; sleep 1; shot t-fontes-filtro 1
key DPAD_DOWN; shot t-fontes-filtro-baixo 1
key DPAD_UP DPAD_CENTER; sleep 1; shot t-fontes-filtro-todos 1   # carregar outra vez volta a «Todos» (a escolha fica guardada: as capturas a seguir são com todas)
tela_abre --ez gfTestPicker true --ez gfTestPickerAudio true --es gfTestAudioPref de; sleep 6; shot t-fontes-audio-alemao 3
# 185 fontes como num filme popular: 4K e 1080p (5 melhores de cada), foco na «★ MELHOR» e depois na 1.ª do 1080p
tela_abre --ez gfTestPicker true --ez gfTestPickerMany true --es gfTestAudioPref none; sleep 7; shot t-fontes-muitas 3
key DPAD_DOWN DPAD_DOWN; shot t-fontes-muitas-1080p 2
key DPAD_DOWN DPAD_DOWN; shot t-fontes-muitas-1080p-baixo 2

# «em uso» noutro aparelho: aviso, RD marcados, TorBox primeiro (foco na melhor TorBox); à direita está a RD: OK mostra só a mensagem
# (em português nas capturas, onde o Android deixa escolher a língua só desta app: API 33+)
adb shell cmd locale set-app-locales $PKG --locales pt-PT >/dev/null 2>&1
tela_abre --ez gfTestPicker true --ez gfTestPickerRich true --es gfTestEmUso none; sleep 6; shot t-emuso-normal 3
tela_abre --ez gfTestPicker true --ez gfTestPickerRich true --es gfTestEmUso rd; sleep 6; shot t-emuso-rd 3
key DPAD_RIGHT; shot t-emuso-rd-foco-rd 1
key DPAD_CENTER; sleep 1; shot t-emuso-mensagem 2
key DPAD_CENTER; shot t-emuso-mensagem-fechada 2
tela_abre --ez gfTestPicker true --ez gfTestPickerRich true --es gfTestEmUso tb; sleep 6; shot t-emuso-tb-cheio 3
adb shell cmd locale set-app-locales $PKG --locales "" >/dev/null 2>&1

# pesquisa
tela_abre --es gfTestScreen search; espera TvSearchActivity 30; shot t-pesquisa-teclado 5
adb shell input text "matrix"; sleep 1; shot t-pesquisa-digitado 1
key ENTER; sleep 12; shot t-pesquisa-resultados 1
tela_abre --es gfTestQuery pokemon --ez gfTestQueryGrid true; espera TvSearchActivity 30; sleep 18; shot t-pesquisa-resultados-foco 1
key DPAD_UP; shot t-pesquisa-filtro-foco 1; key DPAD_RIGHT; shot t-pesquisa-filtro-foco2 1; key DPAD_CENTER; sleep 4; shot t-pesquisa-filtro-aplicado 1
tela_abre --es gfTestQuery zzqxjkw; espera TvSearchActivity 30; sleep 15; shot t-pesquisa-semresultados 1

# Mais tarde (com 9 títulos de mentira, vazio)
tela_abre --es gfTestScreen library; espera TvSearchActivity 30; espera TvLibraryActivity 10; sleep 14; shot t-maistarde 1
key DPAD_DOWN; shot t-maistarde-foco 1; key DPAD_UP DPAD_UP; shot t-maistarde-filtros 1; key DPAD_CENTER; sleep 1; shot t-maistarde-filtro-aberto 1
tela_abre --es gfTestScreen libraryempty; espera TvLibraryActivity 20; sleep 6; shot t-maistarde-vazio 1

# Definições (ecrã inteiro), com conta, perfis e addons de mentira na API desta máquina: cada página, os caminhos do comando e o que fica guardado
python3 -I "$(dirname "$0")/emuso_mock.py" 8002 "$OUT/codigo.log" & CPID=$!
adb shell cmd locale set-app-locales $PKG --locales pt-PT >/dev/null 2>&1
defs_abre() { tela_abre --es gfTestApi http://10.0.2.2:8002/ --es gfTestScreen perfis-conta "$@"; espera TvSettingsActivity 45; sleep 3; }
defs_abre; shot t-definicoes 2
prova "Conta e perfis" "definições: o foco começa em «Conta e perfis»"
key DPAD_UP DPAD_LEFT DPAD_RIGHT; prova "Conta e perfis" "definições: cima e lados não saem da 1.ª linha"
key DPAD_CENTER; sleep 1; prova "Trocar de perfil" "conta: o foco começa em «Trocar de perfil»"; shot t-definicoes-conta 1
key DPAD_DOWN; prova "Perfis (" "conta: baixo vai aos perfis"
key DPAD_CENTER; sleep 3; shot t-definicoes-conta-perfis 1
key BACK; sleep 2; prova "Perfis (" "conta: ao voltar dos perfis o foco fica onde estava"
key BACK; sleep 1; prova "Conta e perfis" "conta: Voltar leva à linha de onde se veio"
key DPAD_DOWN DPAD_CENTER; sleep 1; prova "Língua do áudio" "ver: o foco começa no áudio"; shot t-definicoes-ver 1
key DPAD_CENTER; sleep 1; shot t-definicoes-ver-audio 1; key BACK; sleep 1; prova "Língua do áudio" "ver: Voltar fecha a escolha do áudio"
key DPAD_DOWN DPAD_CENTER; sleep 1; shot t-definicoes-ver-legendas 1; key DPAD_DOWN DPAD_CENTER; sleep 2; prova "Língua das legendas" "ver: escolher a língua das legendas"
key DPAD_DOWN DPAD_CENTER; sleep 1; prova "Combinar" "ver: o interruptor da cadência troca e fica com o foco"; shot t-definicoes-ver-cadencia 1; key DPAD_CENTER
key DPAD_DOWN; prova "Combinar" "ver: a cadência é a última linha"
key BACK; sleep 1; prova "Ver" "ver: Voltar leva à linha «Ver»"
key DPAD_DOWN DPAD_CENTER; sleep 1; shot t-definicoes-lingua-app 1; key BACK; sleep 1; prova "Língua da app" "língua da app: Voltar fecha a escolha"
key DPAD_DOWN DPAD_CENTER; sleep 1; prova "Netflix" "serviços: o foco começa no 1.º"; shot t-definicoes-servicos 1
key DPAD_CENTER; sleep 1; prova "Desligado" "serviços: OK esconde e o foco fica"; shot t-definicoes-servicos-escondido 1
key DPAD_DOWN DPAD_RIGHT DPAD_RIGHT; prova "Descer" "serviços: direita chega à seta de descer"
key DPAD_CENTER; sleep 1; prova "Descer Disney" "serviços: a seta move e o foco segue o serviço"; shot t-definicoes-servicos-ordem 1
key BACK; sleep 1; prova "Serviços do Início" "serviços: Voltar leva à linha"
key DPAD_DOWN DPAD_CENTER; sleep 3; shot t-definicoes-addons 1; prova "Fontes de teste" "addons: lista (só leitura)"
key BACK; sleep 1; key DPAD_DOWN DPAD_CENTER; sleep 1; prova "Reportar um problema" "ajuda: o foco no botão"; shot t-definicoes-ajuda 1
key BACK; sleep 1; key DPAD_DOWN DPAD_CENTER; sleep 1; prova "Procurar atualização" "sobre: o foco em «Procurar atualização»"; shot t-definicoes-sobre 1
key BACK; sleep 1; key DPAD_DOWN; prova "Terminar sessão" "definições: a última linha é «Terminar sessão»"
key DPAD_DOWN; prova "Terminar sessão" "definições: baixo pára no fim"
key DPAD_CENTER; sleep 1; prova "Cancelar" "terminar sessão: pede confirmação com o foco em «Cancelar»"; shot t-definicoes-sair-confirmar 1
key DPAD_CENTER; sleep 1; prova "Terminar sessão" "terminar sessão: cancelar não sai"
key BACK; sleep 3; if foco | grep -q TvHomeActivity; then ok "definições: Voltar fecha e volta ao Início"; else mau "definições: não voltou ao Início ($(foco))"; fi
shot t-definicoes-inicio-depois 8
defs_abre; key DPAD_DOWN DPAD_DOWN DPAD_DOWN DPAD_CENTER; sleep 1; prova "Desligado" "serviços: o escondido ficou guardado"; key DPAD_DOWN DPAD_DOWN; prova "Disney" "serviços: a ordem ficou guardada"; shot t-definicoes-servicos-guardado 1
# desligar tudo: o último fica ligado (e o interruptor dele aparece apagado)
if [ "$PT" = 1 ]; then
  for i in 1 2 3 4 5 6 7 8; do key DPAD_UP; done
  for i in 1 2 3 4 5 6 7 8 9; do case "$(focado)" in *Ligado*) key DPAD_CENTER; sleep 1;; esac; [ $i = 9 ] || key DPAD_DOWN; done
  prova "Ligado" "serviços: o único ligado não se desliga"; shot t-definicoes-servicos-um 2
fi
# convidado (entrou por código): a confirmação de sair fala do código, não do e-mail
tem() {   # $1 = texto que tem de estar no ecrã, $2 = o que se prova
  [ "$PT" = 1 ] || return 0
  dump_ui
  if adb shell cat $UI | grep -q "$1"; then ok "$2"; else mau "$2"; fi
}
adb shell pm clear $PKG >/dev/null 2>&1; sleep 2; adb shell cmd locale set-app-locales $PKG --locales pt-PT >/dev/null 2>&1
defs_abre --ez gfTestGuest true; shot t-definicoes-convidado 1
for i in 1 2 3 4 5 6 7 8; do key DPAD_DOWN; done; key DPAD_CENTER; sleep 1
tem "código de convite para voltar" "convidado: sair diz que vai ser preciso o código"; shot t-definicoes-sair-convidado 1
kill $CPID 2>/dev/null
adb shell pm clear $PKG >/dev/null 2>&1; sleep 2
adb shell cmd locale set-app-locales $PKG --locales "" >/dev/null 2>&1

# aviso de versão nova, com uma publicação de mentira: nova, igual, sem rede, cortada, ficheiro errado, cancelar, permissão, instalador e «Mais tarde»
REL="$OUT/rel"; mkdir -p "$REL"
python3 -I "$(dirname "$0")/aviso_mock.py" 8003 "$REL" "$APK" & APID=$!
TAM=$(stat -c %s "$APK"); SOMA=$(sha256sum "$APK" | cut -d' ' -f1)
publica() {   # $1 = build  $2 = ficheiro
  printf '{"body":"Versão 2.6\\n<!-- build 1.0.%s -->\\n<!-- novidades\\npt: Entrada nova: entrar, criar conta ou código de convite.\\npt: Definições num ecrã inteiro.\\n-->","assets":[{"name":"FramePlay.apk","browser_download_url":"http://10.0.2.2:8003/%s","size":%s,"digest":"sha256:%s"}]}' "$1" "$2" "$TAM" "$SOMA" > "$REL/tv.json"
}
aviso_abre() {   # começa de app limpa
  adb shell pm clear $PKG >/dev/null 2>&1; sleep 2
  adb shell cmd locale set-app-locales $PKG --locales pt-PT >/dev/null 2>&1
  tela_abre --es gfTestRelease "${1:-http://10.0.2.2:8003/}"
}
aviso_vem() { if espera TvUpdateActivity 60; then ok "aviso: aparece $1"; sleep 2; else mau "aviso: não apareceu $1 ($(foco))"; fi; }
sem_aviso() { espera TvHomeActivity 45; sleep 12; if foco | grep -q TvUpdateActivity; then mau "aviso: apareceu $1"; else ok "aviso: calado $1"; fi; }
publica 999 app.apk; aviso_abre; aviso_vem "com uma versão nova"
shot t-aviso 3; prova "Atualizar agora" "aviso: o foco começa em «Atualizar agora»"
key DPAD_RIGHT; prova "Mais tarde" "aviso: direita vai a «Mais tarde»"; key DPAD_RIGHT DPAD_DOWN DPAD_UP; prova "Mais tarde" "aviso: o foco não sai dos botões"
key BACK; sleep 2; if foco | grep -q TvHomeActivity; then ok "aviso: Voltar é «Mais tarde»"; else mau "aviso: Voltar não voltou ao Início ($(foco))"; fi
tela_abre --es gfTestRelease http://10.0.2.2:8003/; sem_aviso "depois de «Mais tarde»"
publica 1000 app.apk; tela_abre --es gfTestRelease http://10.0.2.2:8003/; aviso_vem "com uma versão ainda mais nova"
publica 1 app.apk; aviso_abre; sem_aviso "com a mesma versão"
# a app fica viva em segundo plano (botão Home), sai uma versão, passa o intervalo (encurtado para 20 s em vez de 30 min) e volta-se pelo ícone
adb shell pm clear $PKG >/dev/null 2>&1; sleep 2; adb shell cmd locale set-app-locales $PKG --locales pt-PT >/dev/null 2>&1
: > "$REL/pedidos.log"
tela_abre --es gfTestRelease http://10.0.2.2:8003/ --ei gfTestAvisoCada 20000; sem_aviso "com a app aberta e nada de novo"
PID_ANTES=$(adb shell pidof $PKG | tr -d '\r')
# primeiro volta-se sem nada de novo: procura outra vez, com pedido condicional
key HOME; sleep 25
adb shell monkey -p $PKG -c android.intent.category.LEANBACK_LAUNCHER 1 >/dev/null 2>&1
sem_aviso "ao voltar sem nada de novo"
key HOME; sleep 25
publica 999 app.apk
adb shell monkey -p $PKG -c android.intent.category.LEANBACK_LAUNCHER 1 >/dev/null 2>&1
aviso_vem "ao voltar à app vinda de segundo plano"; shot t-aviso-voltar 2
if [ -n "$PID_ANTES" ] && [ "$PID_ANTES" = "$(adb shell pidof $PKG | tr -d '\r')" ]; then ok "aviso: era a mesma app, que ficou viva"; else res "AVISO aviso: o sistema fechou a app em segundo plano"; fi
if grep -q 304 "$REL/pedidos.log"; then ok "aviso: sem mudanças o pedido é condicional (304)"; else mau "aviso: nenhum pedido condicional ($(tr '\n' ' ' < "$REL/pedidos.log"))"; fi
aviso_abre http://10.0.2.2:9/; sem_aviso "sem rede"
publica 999 cortado.apk; aviso_abre; aviso_vem "(cortado.apk)"; key DPAD_CENTER; sleep 8; shot t-aviso-cortada 1
prova "Tentar de novo" "aviso: transferência cortada deixa tentar de novo"
publica 999 errado.apk; aviso_abre; aviso_vem "(errado.apk)"; key DPAD_CENTER; sleep 10; shot t-aviso-errado 1
prova "Tentar de novo" "aviso: ficheiro errado é recusado"
publica 999 lento.apk; aviso_abre; aviso_vem "(lento.apk)"; key DPAD_CENTER; sleep 6; shot t-aviso-transferir 0
# com a percentagem sempre a mudar o uiautomator não consegue ler o ecrã: prova-se pelo efeito (o OK só volta à oferta se o foco estiver em «Cancelar»)
key DPAD_CENTER; sleep 2; prova "Atualizar agora" "aviso: durante a transferência o OK (em «Cancelar») volta à oferta"
publica 999 app.apk; aviso_abre; aviso_vem "(app.apk)"; key DPAD_CENTER; sleep 10; shot t-aviso-permissao 1
prova "Abrir a definição" "aviso: sem permissão diz o que fazer"
adb shell pm clear $PKG >/dev/null 2>&1; sleep 2
adb shell appops set $PKG REQUEST_INSTALL_PACKAGES allow >/dev/null 2>&1
adb shell cmd locale set-app-locales $PKG --locales pt-PT >/dev/null 2>&1
tela_abre --es gfTestRelease http://10.0.2.2:8003/; aviso_vem "já com a permissão"; key DPAD_CENTER; sleep 12; shot t-aviso-instalador 1
if foco | grep -qi packageinstaller; then ok "aviso: abre o instalador do Android"; else mau "aviso: o instalador não abriu ($(foco))"; fi
key BACK; sleep 3; shot t-aviso-por-instalar 1; prova "Instalar" "aviso: recusada a instalação, fica o aviso calmo"
key BACK; sleep 2; tela_abre --es gfTestRelease http://10.0.2.2:8003/; sem_aviso "depois de recusar instalar"
# atualizar até ao fim: «Atualizar» e depois «Abrir» no instalador do Android têm de deixar a app à frente (já aconteceu ir parar ao ecrã inicial do aparelho)
toca() {   # $1 = textos aceites (regex), $2 = segundos: carrega no botão com esse texto, pela posição
  for i in $(seq 1 "$2"); do
    dump_ui; p=$(adb shell cat $UI 2>/dev/null | tr -d '\r' | python3 -I -c "
import re,sys
for n in re.findall(r'<node [^>]*>', sys.stdin.read()):
    t=re.search(r' text=\"([^\"]*)\"',n); b=re.search(r'bounds=\"\[(\d+),(\d+)\]\[(\d+),(\d+)\]',n)
    if t and b and re.fullmatch(sys.argv[1],t.group(1).strip(),re.I):
        x=list(map(int,b.groups())); print((x[0]+x[2])//2,(x[1]+x[3])//2); break" "$1")
    [ -n "$p" ] && { adb shell input tap $p; return 0; }; sleep 1
  done; return 1; }
adb shell pm clear $PKG >/dev/null 2>&1; sleep 2; adb shell cmd locale set-app-locales $PKG --locales pt-PT >/dev/null 2>&1
publica 999 app.apk; tela_abre --es gfTestRelease http://10.0.2.2:8003/; aviso_vem "para instalar mesmo"; key DPAD_CENTER; sleep 12
if toca 'install|update|instalar|atualizar|actualizar' 20; then
  if toca 'open|abrir' 90; then
    ab=1; for i in 1 2 3 4 5 6; do sleep 3; foco | grep -q "$PKG/" || ab=0; [ $i = 1 ] && ab=1; done; shot t-aviso-abrir 1
    if [ $ab = 1 ]; then ok "aviso: depois de instalar, «Abrir» abre a app e ela fica à frente"; else mau "aviso: depois de instalar, «Abrir» não deixou a app à frente ($(foco))"; fi
  else shot t-aviso-abrir 1; res "AVISO aviso: o instalador deste emulador não mostrou «Abrir» ($(foco))"; fi
else shot t-aviso-abrir 1; res "AVISO aviso: não encontrei o botão de instalar deste emulador ($(foco))"; fi
adb shell appops set $PKG REQUEST_INSTALL_PACKAGES default >/dev/null 2>&1
kill $APID 2>/dev/null
adb shell pm clear $PKG >/dev/null 2>&1; sleep 2
adb shell cmd locale set-app-locales $PKG --locales "" >/dev/null 2>&1

# páginas dos serviços em português (API 33+): o género na língua da app, a sinopse em 2 linhas e a letra dos botões claros
if [ "$PT" = 1 ]; then
  adb shell cmd locale set-app-locales $PKG --locales pt-PT >/dev/null 2>&1
  for s in netflix disney prime hbo; do tela_abre --es gfTestScreen catalog:$s:0; espera TvCatalogActivity 30; shot t-servico-pt-$s 14; done
  tela_abre; espera TvHomeActivity 45; shot t-inicio-pt 12
  adb shell cmd locale set-app-locales $PKG --locales "" >/dev/null 2>&1
fi

# erros: sem rede (o site de teste aponta para uma porta fechada da máquina do emulador)
SEMREDE="--es gfTestSite http://10.0.2.2:9/"
tela_abre $SEMREDE; espera TvHomeActivity 45; shot t-erro-inicio-semrede 14
tela_abre $SEMREDE --es gfTestScreen catalog:netflix:1; espera TvCatalogActivity 30; shot t-erro-catalogo-semrede 14
tela_abre $SEMREDE --es gfTestQuery matrix; espera TvSearchActivity 30; sleep 12; shot t-erro-pesquisa-semrede 1

# esqueletos (ficam no ecrã: sem rede e com o gancho gfTestSkeleton) e a ficha logo após o OK (pré-carga: o foco pára, 2 s depois carrega-se OK)
tela_abre $SEMREDE --es gfTestScreen catalog:netflix:0 --ez gfTestSkeleton true; espera TvCatalogActivity 30; shot t-esqueletos-catalogo 3
sleep 1; shot t-esqueletos-catalogo-b 0.5
tela_abre --es gfTestScreen catalog:netflix:0; espera TvCatalogActivity 30; sleep 12; key DPAD_DOWN; sleep 2
adb shell input keyevent DPAD_CENTER; shot t-ficha-logo-apos-ok 1.2
espera TvDetailActivity 10; shot t-ficha-logo-apos-ok-2s 2

# pesquisa «a besta» com a TV em português (API 33+: língua só deste app; nas outras o comando não existe e fica a língua do emulador)
adb shell cmd locale set-app-locales $PKG --locales pt-PT >/dev/null 2>&1
tela_abre --es gfTestQuery beast; espera TvSearchActivity 30; sleep 28; shot t-pesquisa-beast 1   # «Beast» (2022, Idris Elba) tem de aparecer
tela_abre --es gfTestQuery "'a besta'"; espera TvSearchActivity 30; sleep 28; shot t-pesquisa-a-besta 1   # nomes em português (addon TMDB): a Besta de 2022 ao lado da de 2024
tela_abre --es gfTestQuery "'a besta 2022'"; espera TvSearchActivity 30; sleep 28; shot t-pesquisa-a-besta-2022 1

res "capturas de ecrãs: feitas ($(ls "$OUT"/$ROT-t-*.png 2>/dev/null | wc -l))"
adb shell am force-stop $PKG
