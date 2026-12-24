# Rotas, arranque e página não encontrada (`js/router.js`, `js/app.js`, `js/v-misc.js`)

## `FP.router`

- Endereços `#/<nome>/<parte>/…?consulta`; cada parte vem descodificada (se falhar, como está). `add(nome, fábrica)`: a fábrica recebe as partes a seguir ao nome e devolve `{ el, destroy?, update?, shown?, route? }` (ou nada). Nome `''` = Início. Usar `FP.router.add` de modo que possa ser envolvido depois (`publica.js` substitui a função antes de as vistas se registarem).
- `start(el)` passa a ouvir `hashchange` e desenha. `go(hash)`: se já lá está, desenha de novo. `back()`: `history.back()` se há histórico e a página actual não é `/`; senão vai para `#/`. `refresh()` = desenhar.
- Ao desenhar, por ordem: (1) ligação para instalar um addon: `?addon=<endereço>` (no `#…?` ou na consulta da página) passa a `#/addons?addon=<endereço codificado>` por `history.replaceState` (e sai da consulta da página); se já está em `#/addons?addon=` não mexe. (2) Se o caminho é o mesmo e a vista tem `update()` que devolve verdadeiro, acabou. (3) Guarda a rolagem da página que sai; `destroy()` (erros ignorados). (4) `metadetails, intro, continuewatching, discover` = Início. (5) Guardas: `login` com sessão que não é local (`FP.api.local()` falso) -> `#/`; `perfis` sem sessão -> `#/login`; com sessão, sem perfil escolhido (`FP.profiles.id()`) e nome diferente de `perfis`/`login`: guarda `FP.profiles.after = hash` e vai a `#/perfis`. Todos com `location.replace`. (6) A fábrica do nome; sem ela (ou sem resultado), se o nome não é vazio usa `notfound`, se é vazio a Início. (7) Se entretanto houve outro desenho, desiste. (8) Põe `el` no contentor, chama `FP.shell(route || nome || 'home', sessão)`, repõe a rolagem dessa página (ou 0) e chama `shown()`.

## Arranque (`app.js`, o último script)

1. `FP.store.start()`. Com sessão e perfil já escolhido: `FP.profiles.load()` (erro ignorado).
2. `profile-gone` -> `#/perfis`; `signedout` -> `#/login`.
3. `window.gfBack()` (Voltar do Android, Esc e ⌘[ no Mac): fecha primeiro o menu (`FP.closeMenu()`) ou a janela de fontes (`FP.closeSheet()`) -> `true`; senão envia um `keydown` `Escape` ao documento: se alguém fez `preventDefault` -> `true`. Sem nada aberto: fora do Mac devolve `'none'`; no Mac, no Início devolve `true` sem fazer nada, noutra página faz `back()` e devolve `true`.
4. `window.gfMacReady()`: verdadeiro quando `#view` tem conteúdo e as letras não estão a carregar. `gfMacFullscreen(sim)`: atributo `data-fp-fs` em `<html>`. `gfUpdateApp()`: `FP.update()` se existir.
5. Antecipar: sobre um cartão com `data-id` + `data-type` ou uma ligação `#/detail/…`, chama `FP.addons.prefetch(tipo, id)`: ao pairar com rato após 140 ms; `pointerdown` 0 ms (rato) ou 60 ms; `focusin` 140 ms. `pointerout`, `pointercancel` (e `pointerup` do rato) cancelam o que está à espera. Com poupança de dados não antecipa.
6. Mac: clique direito numa capa (`.fp-poster[data-id][data-type]` ou um resultado da pesquisa que ligue a `#/detail/…`) abre um menu junto ao rato, dentro do ecrã: «Ver», «Mais tarde»/«Tirar de Mais tarde», «Marcar como visto» (marca o título inteiro). Nome = `aria-label` do cartão, capa = a imagem dele. Setas sobem e descem, Esc e clique fora fecham, o foco começa na primeira opção.
7. `FP.router.start(#view)`, remove `#boot` se existir, `performance.mark('fp-interactive')`.

## Não encontrada (rota `notfound`)

Imagem `../images/empty.png` e «Página não encontrada!»; `route: 'notfound'`.
