# Barra e navegação (`FP.shell`)

Moldura à volta das páginas: barra de cima, barra de baixo (telemóvel) e, no navegador largo, navegação lateral. O Início da pública desenha o seu próprio topo.

## Entradas

- `FP.shell(rota, comSessao)`: chamado pelas rotas em cada mudança. Rotas: `home`, `login`, `perfis`, `library`, `search`, `detail`, `settings`, `addons`, `trailers`, `sobre`, `notfound`.
- Ambiente: `FP.app` (`android`, `mac` ou vazio no navegador), `FP.phone()` (ecrã estreito).

## Regras

- `login` e `perfis`: sem barras. `notfound`: a barra diz «Página não encontrada!» e tem voltar.
- Título da página: Início, Definições, Mais tarde, Addons, Trailers, «Sobre e licenças», Pesquisar.
- Voltar (`FP.router.back()`): não aparece no Início. No telemóvel não aparece em Mais tarde, Pesquisar, Addons e Trailers (sai-se pela barra de baixo); no Mac e tablet aparece em todas as páginas interiores, junto do nome «FramePlay», que leva ao Início (no Início, volta ao topo).
- Barra de baixo (só telemóvel, em Início, Mais tarde, Pesquisar, Addons e Trailers): Início, Mais tarde, Pesquisar; `data-fp="tab-home|tab-clock|tab-search"`; a escolhida destaca-se (nenhuma em Addons e Trailers).
- Navegação lateral (só navegador largo): Início, Mais tarde, Pesquisar, Definições; `data-fp="side-*"`.
- Botão de menu em todas as páginas com barra (ver `menu.md`). Toque fora ou Escape fecham sem accionar o que está por baixo; mudar de página fecha; aberto por teclado, o foco vai para a primeira entrada; Escape devolve o foco ao botão. `FP.closeMenu()` devolve `true` se havia menu aberto (o «Voltar» do Android usa isto).
- Ecrã inteiro: botão no Mac (mensagem `fullscreen` para a app) e no navegador largo.
- Campo de pesquisa na barra (`data-fp="search-input"`, exposto em `FP.searchInput`); Enter chama `FP.searchGo(texto)`.
- Mac: o campo pesquisa enquanto se escreve (espera curta, sem encher o histórico); Escape, ou sair dele vazio, fecha a pesquisa e volta ao Início. A dica do atalho ⌘F usa `FP.kbd` e `FP.aria`. Arrastar a janela pela barra manda `drag` à app e duplo clique `zoom` (ponte `webkit.messageHandlers.gfmac`, mensagem `{cmd}`).
- Em Mais tarde, Pesquisar e Addons o Tab não passa pelos botões das barras.
- `FP.shellReset()`: deita fora tudo para se refazer noutra língua.
- `FP.line(nome, tamanho)`: devolve um ícone SVG de traço (desenhar de novo). Nomes em uso: home, search, check, fs, settings, addons, refresh, download, clock, logout, go, close, list, play, user, keyboard, globe, zoom, eye, gamepad, subs, size, palette, layers, outline, film, audio, waves, seek, seekshort, bg, next, timer, external.
- `FP.longPress(nó, fn)`: pressão de meio segundo (cancela se o dedo andar); sem menu do sistema.
- `FP.continueMenu(item, cartão)`: folha «Continuar a ver» com «Remover de Continuar a ver» (`data-fp="cw-remove"`, chama `FP.store.rewind`) e «Cancelar».
- Não existem na pública: «Atualizar», transferências, páginas de serviço.

## Provas

`tools/ui-propria-test/menu_test.py`, `tablet.py`, `teclado`/`mac_ajustes.py`; na pública `provar_web.py`.
