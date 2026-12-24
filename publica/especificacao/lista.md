# Mais tarde (rota `library`)

Os títulos que a pessoa guardou e ainda não viu.

## Entradas

`FP.store.lib`, `FP.on('library')`, `libSetRemovedMany`, `libSeenOut`, `libRestoreMany`, `refreshLibrary`, `progressOf`; fichas por `FP.addons.meta`; nomes em português por `FP.data.index` / `indexMap` (na pública vêm vazios: usar o nome do item); `FP.nm`.

## Regras

- Mostra: na lista, filme ou série, não visto. Visto: série só se `flaggedWatched > 0`; filme se `flaggedWatched > 0`, ou `timesWatched > 0` sem tempo parado.
- Filtros com contagem: Tudo, Filmes, Séries (`mt-chip-all|movie|series`). Ordens (`mt-sort`): adicionados há pouco (`_ctime`, por omissão), A–Z (ordem portuguesa, ignorando pontuação inicial), ano (mais recentes; sem ano no fim). A ordem fica guardada (`fp.mt.o`); filtro e ordem ficam no endereço (`#/library?f=…&o=…`, sem encher o histórico).
- Cada título (`mt-row`, `data-id`): capa (sem imagem, iniciais), nome, tipo e ano; leva à ficha `#/detail/<tipo>/<id>`. Séries com progresso mostram temporada e vistos.
- Acções: abrir, marcar como visto, selecionar vários, remover. Telemóvel: botão visível em cada capa (`mt-more`, pelo menos 44 px) ou pressão longa abre uma folha; rato: clique direito e botões ao passar (`mt-q-seen`, `mt-q-del`). Entradas `mt-mi-open|seen|select|remove`.
- Selecionar (`mt-select`, `mt-select-all`, barra `mt-selbar` com contagem, `mt-sel-seen`, `mt-sel-del`); Escape sai.
- Depois de remover ou marcar visto: aviso com «Anular» (`mt-undo`, `mt-undo-btn`) durante 7 s. Se a gravação falha: avisa e relê.
- «Novo ep.» (`mt-tag-new`): só séries já começadas ou com vistos, com episódio estreado nos últimos 21 dias depois de onde a pessoa vai. Fichas pedidas 2 de cada vez, no máximo 40, guardadas um dia (`fp.newep`); falha volta a tentar passada uma hora.
- Vazio (`mt-empty`): explica como guardar e tem uma saída para a Pesquisa (`mt-cta`). Filtro sem resultados (`mt-empty-filter`) com «Limpar filtros» (`mt-clear`).
- Enquanto carrega, um esqueleto; nada muda de sítio depois de aparecer. Ao actualizar, não recarregar as capas que não mudaram nem perder a selecção e o foco.

## Provas

`tools/ui-propria-test/maistarde_nova.py`, `maistarde_v2.py`; `provar_web.py`.
