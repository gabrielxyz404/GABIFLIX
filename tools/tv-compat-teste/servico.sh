# Provas da página de serviço («Palco»): foco inicial no «Ver», topo, filas e, na Disney+, as marcas em cartões. Corre em todos os emuladores (lido pelo rodar.sh, depois do inicio.sh).
# Os emuladores estão em inglês («Watch», «Home»); os nomes das marcas são iguais em todas as línguas.
sv_abre() { adb shell am force-stop $PKG; sleep 2; adb shell input keyevent DPAD_RIGHT; adb shell am start -n $PKG/.tv.TvHomeActivity --es gfTestScreen "catalog:$1:0" >/dev/null 2>&1; espera TvCatalogActivity 45; sleep 14; }

sv_abre netflix; shot servico-netflix 1
ini_prova "Watch" "serviço: o foco começa no «Ver»"
ini_key DPAD_UP; ini_prova "Home" "serviço: cima vai ao separador ativo"
ini_key DPAD_DOWN; ini_prova "Watch" "serviço: baixo volta ao «Ver»"
ini_key DPAD_DOWN; sleep 1; F=$(ini_foco); shot servico-netflix-fila 1
if [ -n "$F" ] && [ "${F#Watch}" = "$F" ]; then ok "serviço: baixo no «Ver» entra nas filas ($F)"; else mau "serviço: não entrou nas filas ($F)"; fi
ini_key DPAD_UP; sleep 1; ini_prova "Watch" "serviço: cima na 1.ª fila volta ao «Ver»"
# «Ver» abre a ficha, sem pedir as fontes sozinho: o foco fica no «Watch» da ficha; Voltar regressa à página
ini_key DPAD_CENTER; espera TvDetailActivity 20; sleep 8; shot servico-netflix-ficha 1
if foco | grep -q TvDetailActivity; then ok "serviço: «Ver» abre a ficha"; else mau "serviço: «Ver» não abriu a ficha ($(foco))"; fi
ini_prova "Watch" "serviço: a ficha abre no «Ver», sem a janela das fontes"
ini_key BACK; sleep 3; ini_prova "Watch" "serviço: Voltar da ficha regressa ao «Ver» da página"

sv_abre disney; shot servico-disney 1
ini_prova "Watch" "Disney+: o foco começa no «Ver»"
ini_key DPAD_DOWN; ini_prova "Disney" "Disney+: baixo no «Ver» vai às marcas"
ini_key DPAD_LEFT; ini_prova "Disney" "Disney+: esquerda na 1.ª marca não sai"
ini_key DPAD_RIGHT DPAD_RIGHT; ini_prova "Marvel" "Disney+: direita anda pelas marcas"; shot servico-disney-marcas 1
ini_key DPAD_DOWN; sleep 1; F=$(ini_foco)
if [ -n "$F" ] && [ "${F#Marvel}" = "$F" ]; then ok "Disney+: baixo nas marcas entra nas filas ($F)"; else mau "Disney+: não entrou nas filas ($F)"; fi
ini_key DPAD_UP; sleep 1; ini_prova "Marvel" "Disney+: cima na 1.ª fila volta à marca"
ini_key DPAD_UP; ini_prova "Watch" "Disney+: cima nas marcas volta ao «Ver»"
ini_key DPAD_DOWN DPAD_CENTER; sleep 6; shot servico-disney-marvel 1; ini_prova "Marvel" "Disney+: OK abre a marca e o foco fica nela"
ini_key BACK; sleep 3; ini_prova "Home" "Disney+: Voltar da marca leva ao Início do serviço"
for s in prime hbo appletv paramount globoplay clarovideo cinemateca; do sv_abre $s; shot servico-$s 1; ini_prova "Watch" "$s: a página abre com o foco no «Ver»"; done
