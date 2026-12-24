# Dados da pública (`publica/ui/js/data.js`) e abrir/retomar (`js/v-home.js`)

## `data.js` (a pública não tem catálogos próprios)

- `FP.nm(o)`: `''` sem `o`; fora do português `o.en` se existir; senão `o.name || ''`.
- `FP.data`: `index(cb)` chama `cb([])` e devolve promessa de `[]`; `indexNow()` -> `null`; `indexMap()` -> `{}`; `norm(t)`: minúsculas, sem acentos; `home()` -> promessa de `{ top10: [], movie: [], series: [], genres: [] }`; `homesNow()` -> `[]`; `trend()`, `ptDesc()`, `loc()` -> promessa de `null`; `where()` -> promessa de `[]`.

## `v-home.js`

- `FP.openTitle(m, origem)`: sem `id` ou `type` não faz nada; `FP.hint[id] = m`; `FP.origin = origem ? { id, svc } : null`; vai a `#/detail/<tipo>/<id>` (codificados).
- `FP.resume(item)` (item da biblioteca): sem leitor nativo abre a ficha. Filme: `FP.store.resumeDirect(meta, id, recurso)`. Série: `FP.store.plan(item)`; se `NEED_VIDEOS`, `loadVideos` e planeia outra vez (só vale o pedido mais recente; se continuar sem lista, abre a ficha); `NONE` ou sem vídeo abre a ficha; senão `resumeDirect(meta (com os vídeos), vídeo, recurso)`. `meta` = `{ id, type, name, poster }`. `recurso` abre `#/detail/<tipo>/<id>/<vídeo>` (a ficha abre aí a janela de fontes), com `FP.hint` posto e `FP.origin = null`.
- `FP.progressBadge(caixa, item)`: selo directo dentro da caixa, só em séries: `FP.store.progressOf`. Sem lista de episódios, pede-a (`FP.store.wantVideos`) só quando a caixa está a 120 px do ecrã e devolve `null`, mantendo o selo que já lá estava do mesmo item. Com progresso: texto `vistos/total` ou «Vista»; `span.fp-prog[data-fp=prog]` (`is-done` se vista) com `i` (`--p` = percentagem) e `span`; `aria-label` «Temporada {n} vista» ou «Temporada {n}: {a} de {b} episódios vistos». Se o conteúdo não mudou, não troca o nó. Devolve o progresso.
- `FP.continueCard(item)` -> botão; `FP.continueUpdate(botão, item)` põe-no em dia sem o recriar (o item actual fica em `botão._it`). Estrutura que o CSS que fica (`inicio.css`) veste, com estes nomes: `button.fp-nv-wide[data-fp=continue][data-id][data-type]` > imagem (`FP.backdrop(id,'small') || poster`), `span.fp-nv-wide-txt` > `.fp-nv-wide-name`, `.fp-nv-wide-sub`, `.fp-nv-wide-badge`; `span.fp-nv-bar` > `i`. Texto: `FP.store.card(item)` dá `line2`, `badge`, `pct` (barra escondida se < 0; largura mínima 3%). Linhas vazias escondem-se. `aria-label` = nome, linha 2 e selo, separados por vírgulas. Toque = `resume`; pressão longa (`FP.longPress`) = `FP.continueMenu(item, botão)` sem abrir. No fim, `FP.progressBadge(botão, item)`.
- Rota `''`: devolve `FP.inicio()`.
