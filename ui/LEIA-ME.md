# FramePlay: UI própria

Interface própria do FramePlay: JS e CSS simples, sem build, servidos tal como estão. Da origem fica só a conta (entrar, sincronizar, addons, biblioteca e progresso) e o protocolo dos addons.

## Como abre
- A raiz do site (`index.html`) é só um desvio: leva a `ui/` com os mesmos parâmetros e o mesmo `#/...`, e a sessão que já existe (lê a que a app antiga guardou em `profile`, sem novo login). As apps instaladas que ainda abrem a raiz continuam a funcionar.
- Já não há interruptor `?ui=off`, Calendário (`#/calendar`) nem leitor da web (`#/player`): a reprodução é a das apps (Android, TV, Mac).
- Rotas: `?addon=<endereço>` abre o formulário dos Addons com o endereço preenchido; os endereços antigos (`#/continuewatching`, `#/intro`, `#/metadetails/...`, `#/discover...`) mostram o Início; qualquer outro endereço mostra "Página não encontrada!".
- Testes: Android `--es gfTestWeb "http://10.0.2.2:8099/index.html?fpt=http://10.0.2.2:8097"`; Mac `--gf-test-url`.

- Ecrãs da UI nova: Início, ficha, Pesquisar, Mais Tarde, Definições (conta, zoom da interface e, na app Android, o Teste de legendas), Addons, login/intro e Página não encontrada.

## Contas por código de convite
No ecrã de entrada, «Tenho um código»: um campo e «Entrar» (sem e-mail nem palavra-passe; colar com ou sem hífenes). O código fica guardado no aparelho junto da sessão: Definições > Conta > «O meu código» mostra-o e copia-o (para entrar na TV ou noutro aparelho); essas contas mostram o nome que o dono lhes deu. Em Definições > Conta, a linha «Convites» aparece só ao dono (`admin` em `getUser`): criar, ver o código uma única vez, mudar o nome, cancelar, «Novo código» e «Bloquear», sempre com confirmação. Servidor: `cloudflare/contas/README.md`. TV: `tv/TvLoginActivity` («Tenho um código», teclado próprio). Prova: `tools/ui-propria-test/convites.py`.

## Módulos
`api.js` (conta própria FramePlay, Cloudflare), `addons.js` (manifestos, fontes, Cinemeta), `sources.js` (filtros e ordem iguais aos da TV), `store.js` (biblioteca e progresso), `player.js` (ponte nativa), `scale.js` (zoom da interface e `FP.settings`), `router.js`, `shell.js`, vistas `v-*.js`. Os ícones são de traço próprio (`FP.line`, em `shell.js`).

## Imagens e ícones
Os ícones são desenhos de traço próprios (`FP.line`, em `shell.js`: 24x24, traço 1,75, pontas redondas). `images/empty.png`, `images/default_avatar.png` e `images/anonymous.png` são ilustrações nossas; os desenhos originais (SVG) estão em `tools/ilustracoes/` e geram-se com `rsvg-convert`.

## Janela de fontes (telemóvel e Mac)
`fontes.js` interpreta cada fonte (serviço Real-Debrid/TorBox, pronta ou a preparar, qualidade, HDR, áudio, legendas PT, origem e tamanho), agrupa em 4K, 1080p, 720p e Outras e escolhe a melhor: são as mesmas regras de `SourceItem.java` (TV) e os dois lados leem os mesmos casos em `tools/fontes-fixtures/fixtures.json` (`node --test tools/fontes-fixtures/fontes.test.js` e `SourceItemFixturesTest`). `v-fontes.js` + `css/fontes.css` desenham "Cartões por qualidade": no telemóvel cabeçalho fixo com "Tocar a melhor" em toda a largura e cartões 260x124 que se arrastam; no Mac cartões 300x140 com rato, teclado (setas, Home/End, Tab, Esc) e setas nas filas. As fontes chegam aos poucos: entram no fim da fila (nada do que se vê muda de sítio, CLS 0) e, quando a procura acaba, a fila é arrumada por qualidade tapada (esmorece e volta), uma fila por quadro; o cartão em foco, com o rato por cima ou sob o dedo fica sempre no mesmo sítio. Provas: `tools/ui-propria-test/fontes_web.py` (e `fontes_medir.py` para a fluidez), workflow `fontes-web-teste.yml`.

## Logótipos dos serviços (só versão privada)
`logos.js` lê `privado/servicos/mapa.json` (id -> ficheiro) e põe o logótipo em mosaico de vidro nos serviços do Início (telemóvel e Mac), no rótulo «EM ALTA NO ...» e no cabeçalho da página de serviço. Sem a pasta, ou sem um ficheiro, ficam a letra (telemóvel) ou o nome (Mac) de sempre. O CineTime tem logótipo próprio em `ui/img/cinetime.svg`. A TV nativa usa a mesma pasta (`ServiceLogos.java`). Origens e como retirar: `privado/servicos/LEIA-ME.md`. Provas: `tools/logos-servicos-test`.

## Filtro por género (Filmes e Séries de cada serviço)
Nas abas Filmes e Séries (e na CineTime) há, ao lado do título da grelha («Todos os filmes», «Todas as séries»), um botão «Género» que abre uma lista em vidro (no telemóvel, uma folha que sobe do fundo). A primeira opção é o título da grelha e vem por omissão; seguem-se só os géneros que existem nesse serviço e nesse tipo, por ordem alfabética e com o número de títulos. O título acompanha a escolha («Todos os filmes › Comédia»). Filtra-se na memória: cada título dos ficheiros `data/<serviço>-movie|series[-extra].json` e `cine-movie|series.json` traz `"g": [números]` (gerado por `tools/build-catalogs.mjs`, `GENRE_IDS`); os números são índices de `GENRE_NAMES` em `v-service.js` (a TV usa `TvGenres.NAMES`; `tools/filtro-genero-test/generos.json` fixa os três). Só se acrescenta ao FIM da lista. Sem `g` nos dados (antes da primeira corrida do `catalogos.yml` com o gerador novo) o botão não aparece. A escolha fica por ficheiro enquanto se navega (ao voltar de uma ficha mantém-se; ao entrar de novo no serviço abre em «Todos»), só na memória. Teclado: Seta para baixo abre, setas/Início/Fim/primeira letra navegam, Enter escolhe, Esc fecha e devolve o foco ao botão. Provas: `tools/filtro-genero-test` (workflow `filtro-genero-teste.yml`).

## Abertura animada «Montagem» (telemóvel e Mac)
Camada em `index.html` (`#abertura`) com `css/abertura.css` e `js/abertura.js`: o cubo do FramePlay monta-se (face de cima, depois a do F, depois a do P), aparece «FramePlay» e tudo esmorece em 1,8 s para a página principal, que carrega por baixo desde o primeiro instante (a abertura nunca a espera). Só `transform` e `opacity`, com CSS 3D (corre no compositor). Um clique, um toque ou qualquer tecla saltam-na (a tecla não chega à página); com `prefers-reduced-motion` fica um fade de 0,7 s. A letra é Poppins Bold só com as letras de «FramePlay» (`fonts/Poppins-Bold-abertura.woff`, licença em `FONT-LICENSE-Poppins.txt`).
- Só no arranque a frio: o script do `<head>` marca `sessionStorage['fp.ab']` (e `window.name`, se o armazenamento falhar), por isso navegar ou recarregar a UI não a repete e uma janela nova repete. O Android põe `GfSemAbertura` no agente quando já havia um `MainActivity` neste processo (e nos testes); o Mac, nos testes (`--gf-test-url`).
- As provas que não são desta marcam a janela como já aberta (`mocks.install`, `abertura=False`). Prova própria: `tools/ui-propria-test/abertura.py` (no `web-test.yml`). A TV nativa tem a sua (`tv/Abertura.java`, ~0,9 s, só no arranque a frio).
