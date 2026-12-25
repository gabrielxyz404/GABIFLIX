# Provas do Início («Trilho»): foco inicial no «Ver», trilho à esquerda com memória, botões do topo, Continuar a ver. Corre em todos os emuladores (é lido pelo rodar.sh);
# os nomes dos serviços são iguais em todas as línguas, por isso as provas não dependem da língua do aparelho.
ini_foco() {   # textos e descrições do que tem o foco
  dump_ui
  adb shell cat $UI 2>/dev/null | python3 -I -c 'import sys, xml.etree.ElementTree as E
for n in E.fromstring(sys.stdin.read().encode()).iter("node"):
    if n.get("focused") == "true":
        print("|".join(x for m in n.iter("node") for x in (m.get("text"), m.get("content-desc")) if x)); break' 2>/dev/null
}
ini_prova() {   # $1 = texto exato que o foco tem de ter, $2 = o que se está a provar
  local f; f=$(ini_foco)
  [ -n "$1" ] || { mau "$2 (não se leu o que se esperava)"; return; }   # uma leitura vazia nunca conta como OK
  case "|$f|" in *"|$1|"*) ok "$2";; *) mau "$2 (foco em: $f)";; esac
}
ini_abre() { adb shell am force-stop $PKG; sleep 2; adb shell input keyevent DPAD_RIGHT; adb shell am start -n $PKG/.tv.TvHomeActivity "$@" >/dev/null 2>&1; espera TvHomeActivity 45; sleep 8; }
ini_key() { for k in "$@"; do adb shell input keyevent $k; sleep 1; done; }

ini_abre
VER=$(ini_foco); if [ -n "$VER" ] && [ "${VER#Netflix}" = "$VER" ]; then ok "início: o foco começa no destaque ($VER)"; else mau "início: foco inicial inesperado ($VER)"; fi
shot inicio2 1
ini_key DPAD_LEFT; ini_prova "Netflix" "início: esquerda no «Ver» vai ao trilho"
ini_key DPAD_DOWN; ini_prova "Disney+" "início: baixo anda pelo trilho"; shot inicio2-trilho 1
ini_key DPAD_LEFT; ini_prova "Disney+" "início: esquerda no trilho não sai"
ini_key DPAD_RIGHT; ini_prova "$VER" "início: direita volta ao «Ver»"
ini_key DPAD_LEFT; ini_prova "Disney+" "início: o trilho lembra-se do serviço"
ini_key DPAD_RIGHT DPAD_UP; TOPO=$(ini_foco); shot inicio2-topo 1
ini_key DPAD_LEFT; ini_prova "Disney+" "início: esquerda no 1.º botão do topo vai ao trilho"
ini_key DPAD_RIGHT; ini_prova "$TOPO" "início: direita volta ao botão do topo ($TOPO)"
ini_key DPAD_DOWN; ini_prova "$VER" "início: baixo no topo vai ao «Ver»"
ini_key DPAD_LEFT DPAD_UP DPAD_UP DPAD_UP; ini_prova "Netflix" "início: cima no 1.º serviço não sai do trilho"
ini_key DPAD_DOWN DPAD_DOWN DPAD_DOWN DPAD_DOWN DPAD_DOWN DPAD_DOWN DPAD_DOWN DPAD_DOWN DPAD_DOWN DPAD_DOWN; ini_prova "CineTime" "início: baixo pára no 9.º serviço"; shot inicio2-trilho-fim 1
ini_key BACK; ini_prova "$VER" "início: Voltar leva ao «Ver»"
ini_abre --ez gfTestHomeContinue true; sleep 6
ini_key DPAD_DOWN; CARTAO=$(ini_foco); shot inicio2-continuar 1
if [ -n "$CARTAO" ] && [ "$CARTAO" != "$VER" ]; then ok "início: baixo no «Ver» vai ao Continuar a ver ($CARTAO)"; else mau "início: não chegou ao Continuar a ver ($CARTAO)"; fi
ini_key DPAD_LEFT; ini_prova "Netflix" "início: esquerda no 1.º cartão vai ao trilho"
ini_key DPAD_RIGHT; ini_prova "$CARTAO" "início: direita volta ao cartão"
ini_key DPAD_UP; ini_prova "$VER" "início: cima no cartão volta ao «Ver»"
# «Ver» do destaque abre a ficha, sem pedir as fontes sozinho
ini_abre; sleep 6; F=$(ini_foco); ini_key DPAD_CENTER; espera TvDetailActivity 20; sleep 8; shot inicio2-ficha 1
if foco | grep -q TvDetailActivity; then ok "início: «Ver» abre a ficha"; G=$(ini_foco); case "$G" in Watch*) ok "início: a ficha abre no «Ver», sem a janela das fontes ($G)";; *) mau "início: a ficha não abriu no «Ver» (foco em: $G)";; esac; ini_key BACK; sleep 3; ini_prova "$F" "início: Voltar da ficha regressa ao destaque"
else mau "início: «Ver» não abriu a ficha ($(foco))"; fi
# sem rede: o Início abre, o trilho funciona
ini_abre --es gfTestSite http://10.0.2.2:9/; sleep 6; shot inicio2-semrede 1
ini_key DPAD_LEFT; ini_prova "Netflix" "início sem rede: o trilho funciona"
ini_key DPAD_DOWN DPAD_RIGHT DPAD_LEFT; ini_prova "Disney+" "início sem rede: ida e volta ao trilho"
