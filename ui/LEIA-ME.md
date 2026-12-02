# FramePlay: UI própria (etapa 1)

Interface própria, em paralelo com a atual (Stremio Web + camada `gabiflix/`). JS e CSS simples, sem build, servidos tal como estão. A app atual não é tocada.

## Como abrir a UI nova
- Navegador / qualquer app que abra a raiz do site: `…/index.html?ui=nova` liga e fica guardado (`localStorage fp-ui=nova`); `?ui=off` desliga. Sem o sinal, tudo abre como hoje.
- Ligar sem URL (apps Mac e celular, sem atualização): na consola da página `localStorage.setItem('fp-ui','nova')` e recarregar. Falta um interruptor nas Definições (proposto para a etapa seguinte).
- Testes: Android `--es gfTestWeb "http://10.0.2.2:8099/index.html?ui=nova&fpt=http://10.0.2.2:8097"`; Mac `--gf-test-url`.
- Pesquisar, Mais Tarde, Definições e Addons já são da UI nova. Ainda sem vista própria (caem na Início): Descobrir, Calendário, Continuar a ver, intro/registo e o leitor web (etapa à parte).

## Módulos
`api.js` (conta api.strem.io), `addons.js` (manifestos, fontes, Cinemeta), `sources.js` (filtros e ordem iguais à app atual e à TV), `store.js` (biblioteca e progresso), `player.js` (ponte nativa com a mesma carga da app atual), `router.js`, `shell.js`, vistas `v-*.js` (`v-search.js` e `v-library.js`: Pesquisar e Mais Tarde, com as mesmas fontes, ordem e gravação da app atual).
