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
