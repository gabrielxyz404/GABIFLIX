# Utilitários e tema (`js/fp.js`, `css/base.css`)

## `fp.js`: o primeiro script; cria `window.FP`

**Aparelho.** `FP.app`: `'mac'` se o agente contém `GabiFlixApp/mac`; senão `'android'` se contém `GabiFlixApp/`; senão `''`. `<html data-fp-app>` = isso ou `web`. `FP.win`: o agente contém `GabiFlixWin` (desenho do Mac, outras teclas). `FP.kbd(t)` troca `⌘` por `Ctrl+` no Windows; `FP.aria(t)` troca `Meta` por `Control`.

**Valores da edição.**
- `FP.API_BASE` e `FP.TMDB_URL`: escrever exactamente `FP.API_BASE = '__FP_CONTAS_API__'; FP.TMDB_URL = '__FP_TMDB__';` (a montagem troca os dois textos; vazios = sem contas / desligado).
- `FP.CINEMETA` (nome de compatibilidade): propriedade com leitura e escrita. Sem valor escrito, lê `FP.metaBase()` se existir (dá o primeiro addon com fichas), senão `''`. Depois de escrita, devolve o escrito.
- `FP.DATA = '../data/'`; `FP.dataVer` = número de dias desde 1970.
- `FP.SERVICES = []`; `FP.service(id)` devolve a entrada com esse `id` ou `null`.
- `FP.backdrop()` devolve sempre `''`; `FP.bigPoster(u)` devolve `u`.
- Só para provas no emulador: `?fpt=http://10.0.2.2:<porta>` põe `API_BASE` = isso + `/api/`, `CINEMETA` = isso, guarda em `fp.auth2` `{key:'fake-auth-key',email:'tester@example.com'}` e em `sessionStorage` `fp.perfil='perfil-teste'` (cada um só se faltar).

**DOM.** `FP.el(tag, classe, texto)`. `FP.svg(caminho, tamanho, cheio, traço)`: `<svg viewBox="0 0 24 24" aria-hidden="true">` com um `path`; cheio = `fill: currentColor`; senão contorno `currentColor`, espessura `traço` (2.2 por omissão), pontas redondas. `FP.ICON`: caminhos (desenhar de novo) `play, info, back, plus, check, menu, close`.
`FP.img(src, ansiosa, alternativa)`: `<img alt="" decoding="async">`; ansiosa = `fetchpriority="high"`, senão `loading="lazy"`; ao carregar ganha a classe `is-ready`; ao falhar tenta a alternativa uma vez e depois remove-se (também se não houver `src`).
`FP.visWatcher()` -> `{ watch(n), unwatch(n), stop() }`: põe a classe `fp-vis` enquanto o nó está a menos de 120 px do ecrã (sem `IntersectionObserver`, põe logo). Serve para o brilho de carregamento só animar o que se vê.

**Guardar e eventos.** `FP.ls.get/set/del/getJSON(k, omissão)/setJSON`: nunca lançam; `getJSON` dá a omissão se faltar ou for inválido. `FP.lru(max, aoSair)` -> `get` (renova), `set` (devolve o valor), `has`, `del`; ao passar do limite sai a mais antiga (`aoSair(chave)`, erros ignorados). `FP.on(nome, f)` devolve a função que desliga; `FP.emit(nome, dado)` chama todos (sobre uma cópia; um erro vai para `console.warn` e não pára os outros).

**Pedidos.**
- `FP.fetch(url, opções)`: como `fetch`, com limite de `timeout` (7000 ms) até chegarem os cabeçalhos. Opções próprias, que não passam ao `fetch`: `timeout, bodyTimeout, retries, retryDelay, strict, signal`. O `signal` de fora cancela. Estourado o tempo, rejeita com erro `name='TimeoutError'`, `timeout=true`, mensagem `Failed to fetch`. A resposta tem `fpAbort()` para cortar o corpo.
- `FP.fetchJSON(url, opções)` (e `FP.json`): `strict` (por omissão) faz de HTTP não 2xx um erro `HTTP <n>` com `status`; o corpo tem o seu limite (`bodyTimeout`, 30000 ms, corta e dá o mesmo erro de tempo); repete `retries` vezes (1) após `retryDelay` (400 ms), só se não foi cancelado de fora e o erro não tem `status` ou é >= 500 ou 429.

**Ecrã.** `FP.phone()`: largura <= 700 × (`FP.scale` ou 1). `FP.form()`: `phone`; senão `desktop` no Mac; senão `tablet` na app Android ou com ponteiro grosso; senão `desktop`. `<html data-fp-form>` acompanha `resize` e `orientationchange`.
`FP.hasNative()`: `window.FramePlayNative` (ou `GabiFlixNative`) tem `playSession`. `FP.today()`: data ISO em UTC.

## `base.css`

Reposição e base de todo o site; o desenho é livre, mas tem de dar o que o resto usa:
- Letras: Inter, Poppins, Outfit e Plus Jakarta Sans de `../../fonts/` (`font-display: swap`; a família `PlusJakartaSans` é usada por nome) e `TwemojiFlags.woff2` para as bandeiras (só os códigos das bandeiras).
- Variáveis em `:root`, usadas pelo CSS que fica: `--fp-bg #0B0B0F`, `--fp-bg-rgb 11,11,15`, `--fp-s1 #121217`, `--fp-s2 #1A1A21`, `--fp-s3 #24242C`, `--fp-t1 #F4F4F6`, `--fp-t2 #A1A1AA`, `--fp-t3 #9a9aa6`, `--fp-red #E50914`, `--fp-line rgba(244,244,246,.08)`, `--fp-r-card 16px`, `--fp-r-ctl 12px`, `--fp-r-hero 20px`, `--fp-abertura`, `--interface-scale 1`, `--vw/--vh/--dvh` (1vw/1vh/1dvh divididos por `--interface-scale`), `--safe-area-inset-top/bottom` (`var(--gf-inset-*, env(safe-area-inset-*))` dividido pela escala), `--vertical-nav-bar-size`, `--horizontal-nav-bar-size`, `--ini-base`, `--ini-base-rgb`, `--ini-tint 0`, `--vd-base`.
- «Fundo preto puro» (`html[data-fp-amoled]`): `--fp-bg`, `--fp-bg-rgb`, `--ini-base`, `--vd-base`, `--fp-abertura` passam a preto, também no Início.
- `[hidden]` esconde sempre. `#view` é onde as vistas entram, com folga para a barra (ao lado em ecrã largo e tablet, em baixo no telemóvel); Início, ficha e entrada ocupam o ecrã inteiro.
- Selo das séries nas capas: `.fp-prog` (canto da capa, não apanha toques), com um `i` (anel; a percentagem vem em `--p`) e um `span`; `.fp-prog.is-done` = temporada vista (visto em vez do anel).
- Página não encontrada: `.fp-nf`, `.fp-nf-label`.
