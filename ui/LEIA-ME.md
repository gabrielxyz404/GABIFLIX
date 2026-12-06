# FramePlay: UI própria (etapa 1)

Interface própria, em paralelo com a atual (Stremio Web + camada `gabiflix/`). JS e CSS simples, sem build, servidos tal como estão. A app atual não é tocada.

## Como abre
- A UI própria é a normal: abrir a raiz do site (`index.html`) leva a `ui/` com o mesmo `#/...` e a sessão que já existe (lê a do Stremio Web em `profile`, sem novo login).
- Interruptor de emergência: `…/index.html?ui=off` volta à app anterior e fica guardado (`localStorage fp-ui=off`); `?ui=nova` volta a ligar. Dentro de `ui/`, `?ui=off` faz o mesmo.
- Ecrãs que ainda passam à app atual (só nessa sessão, `sessionStorage fp-ui-skip`): Calendário (`#/calendar`, também usado pelo menu nativo do Mac) e o leitor da web (`#/player`, etapa à parte).
- Rotas: `#/continuewatching` vai para o Início (sem entrada visível); `#/intro` é o login da UI nova (com sessão vai para `#/`); `#/metadetails/...` abre a ficha; qualquer outro endereço mostra "Página não encontrada!" como a app atual.
- Testes: Android `--es gfTestWeb "http://10.0.2.2:8099/index.html?fpt=http://10.0.2.2:8097"`; Mac `--gf-test-url`. As provas da app atual abrem-na com `index.html?ui=off`.

- Ecrãs da UI nova: Início, ficha, Pesquisar, Mais Tarde, Definições, Addons, Descobrir (`#/discover/<addon>/<tipo>/<catálogo>?filtro=…`), login/intro e Página não encontrada.

## Módulos
`api.js` (conta api.strem.io), `addons.js` (manifestos, fontes, Cinemeta), `sources.js` (filtros e ordem iguais à app atual e à TV), `store.js` (biblioteca e progresso), `player.js` (ponte nativa com a mesma carga da app atual), `router.js`, `shell.js`, vistas `v-*.js` (`v-search.js` e `v-library.js`: Pesquisar e Mais Tarde, com as mesmas fontes, ordem e gravação da app atual).

## Janela de fontes (telemóvel e Mac)
`fontes.js` interpreta cada fonte (serviço Real-Debrid/TorBox, pronta ou a preparar, qualidade, HDR, áudio, legendas PT, origem e tamanho), agrupa em 4K, 1080p, 720p e Outras e escolhe a melhor: são as mesmas regras de `SourceItem.java` (TV) e os dois lados leem os mesmos casos em `tools/fontes-fixtures/fixtures.json` (`node --test tools/fontes-fixtures/fontes.test.js` e `SourceItemFixturesTest`). `v-fontes.js` + `css/fontes.css` desenham "Cartões por qualidade": no telemóvel cabeçalho fixo com "Tocar a melhor" em toda a largura e cartões 260x124 que se arrastam; no Mac cartões 300x140 com rato, teclado (setas, Home/End, Tab, Esc) e setas nas filas. As fontes chegam aos poucos: entram no fim da fila (nada do que se vê muda de sítio, CLS 0) e, quando a procura acaba, a fila é arrumada por qualidade tapada (esmorece e volta), uma fila por quadro; o cartão em foco, com o rato por cima ou sob o dedo fica sempre no mesmo sítio. Provas: `tools/ui-propria-test/fontes_web.py` (e `fontes_medir.py` para a fluidez), workflow `fontes-web-teste.yml`.
