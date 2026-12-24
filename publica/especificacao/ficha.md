# Ficha do título (`js/v-detail.js`, `css/detail.css`): rota `detail/<tipo>/<id>[/<vídeo>]`

## Dados e ordem

- `dica = FP.hint[id]` (o cartão de onde se veio) mostra-se até a ficha chegar. Nome: em português o da dica antes do da ficha; fora, o da ficha (senão `FP.nm(dica)`).
- `FP.addons.meta(tipo, id)`. Se a ficha diz outro tipo (`movie`/`series`), passa a valer esse. Falhou: «Não foram encontrados metadados!» com `../images/empty.png`.
- Série: `type series`, ou mais de um vídeo, (ou, ainda sem ficha, o tipo do endereço). Episódios: os de temporada > 0 por (temporada, episódio); se não houver, todos.
- Também pede `FP.data.ptDesc(id)` (língua `pt`) ou `FP.data.loc(tipo, id)` (na pública dão `null`: fica a sinopse da ficha, que só aparece depois dessa resposta ou de 1,2 s) e `FP.data.where(id)`.
- Fontes (`FP.addons.streams` sobre `FP.store.addonsNow()`), uma vez por vídeo: logo que a ficha chega, do filme ou do episódio alvo. Quando se vai «Continuar» (filme com ponto para retomar, ou série) e o item está na biblioteca, avisa `FP.store.warmContinue({id,type}, vídeo)` e, se devolver falso, outra vez com a lista.
- Vários dados a chegar juntos = um só redesenho. Redesenha também no evento `library`, ao mudar de formato e ao chegarem fontes do vídeo principal.
- Com `/<vídeo>` no endereço de uma série: a ficha mostra esse episódio e abre logo a janela de fontes.

## Regras

- **Retomar:** `timeOffset > 5000`, `duration > 0`, (filme, ou `state.video_id` = esse vídeo) e não `FP.continuar.isDone(state, é filme)`.
- **Episódio alvo:** o do endereço; senão, com item: `FP.store.plan(item, vídeos)` (se não `NONE`), senão `state.video_id`; senão o primeiro.
- **Botão principal** (`data-fp=play`): «Ver» ou «Continuar»; em série acrescenta `· T<t>:E<e>`; barra de progresso quando é «Continuar»; no formato largo também «faltam {t}» (`1h 5min`, mínimo 1 min). Filme sem leitor nativo: desactivado sem fontes, com «A procurar fontes…» / «Nenhuma fonte encontrada»; tocar escolhe `FP.sources.ordered(lista)[0]`.
- **Abrir pelo botão principal** (com leitor nativo, ou série/episódio): se `FP.dl && FP.dl.playIfDownloaded(vídeo)`, acabou; com leitor nativo e («Continuar», ou série com item e `FP.store.latestSourceOfSeries`) -> `FP.store.resumeDirect(meta, vídeo, abrir a janela)`; senão abre a janela (sem leitor nativo abre em «toca sozinho»).
- **Escolher uma fonte:** `FP.player.play(meta (nome em português do cartão, se `pt`), vídeo, fonte)`; se abriu, fecha a janela. Senão, com ponte e fonte sem url http(s) mas com `FP.sources.external`, abre esse endereço e fecha. Senão fica a janela com o aviso: «Esta fonte não tem um link direto que o player consiga abrir.» (com ponte) ou «O leitor de vídeo no browser ainda não está disponível nesta versão. Usa a app FramePlay no Mac ou no telemóvel para ver.».
- **Mais tarde** (`later`): `FP.store.setInLibrary(meta, !inLibrary)`; rótulo «Mais tarde» / «Em Mais tarde».
- **Trailer** (`trailer`, só se houver): `trailerStreams[0].ytId|yt`, senão `trailers[0].source`. Mac com `playTrailer(id, nome)` na ponte; Android: `FP.trailer.open(id, nome)`; senão (ou se não abriu) o YouTube num separador novo.
- **Visto** (`seen`; filme ou episódio aberto, nunca a série inteira): filme visto = `flaggedWatched > 0` ou `timesWatched > 0`; episódio = `FP.store.episodeWatched`. Alterna com `FP.store.setWatched(meta, idDoEpisódio|null, !visto, vídeos)`.
- **Fonte** (`choose`): abre a janela do vídeo alvo; desactivado numa série sem alvo.
- **Qualidade** (só das fontes já carregadas do vídeo alvo, nada inventado): melhor qualidade >= 720p (`4K (ampliado)` se `res.state.s=1`, abaixo de 4K verdadeiro; `s=2` conta pela altura medida: >= 1000 1080p, >= 700 720p, senão SD), `HDR`, `Dolby Vision` (não contam nas ampliadas/não 4K), `Atmos` ou `5.1` (5.1/7.1), `Áudio PT` (bandeira PT), `Legendas PT` (texto). No largo mostra até 5; no telemóvel só 4K/4K ampliado, HDR (ou DV) e `PT` (legendas).
- **Linha de dados:** `releaseInfo`; filme: duração (`95 min` -> `1h 35min`); série: «N temporada(s)»; `IMDb x`; classificação etária só se vier (`certification|rated|contentRating|ageRating|app_extras.certification`, até 8 letras, nunca «N/A», «not rated», «unrated», «none»).
- **Géneros, elenco, realização:** `links` por categoria `Genres/Cast/Directors`, senão `genres/cast/director`. Géneros traduzidos (nomes ingleses comuns -> português -> `FP.t`; desconhecidos como vêm), até 3. Pessoas: até 8 actores + 2 realizadores («Realizador»), sem repetir; fotos só se vierem em `app_extras.cast/directors[].photo` (https), senão iniciais; `FP.people.resolve` é chamado para as que faltam (na pública não dá nada). Tocar numa pessoa: `FP.searchGo(nome)`.
- **Temporadas:** fichas «Temporada {n}» (`data-fp=season`), 0 = «Especiais» no fim; escolha lembrada por série na sessão; começa na do alvo; a escolhida rola para se ver. Na pública não há nomes de temporadas.
- **Episódios** (`data-fp=episode`, `data-vid`), por número: miniatura (se houver) com progresso se é o que está a meio; «Episódio {n}» / «Especial {n}»; nome (omitido se vazio, só números ou «Episode 3» e semelhantes); data (dia, mês curto, ano na língua); «✓ Visto»; o alvo marcado como «próximo». Tocar abre a janela (ou o descarregado). Sem episódios: «Nenhum episódio encontrado.».
- **Temporada inteira** (`season-mark`), se `FP.store.airedOfSeason` não é vazio: «Marcar temporada como vista» / «Desmarcar temporada». Sem sessão vai a `#/login`; `FP.store.setSeasonWatched`; depois um aviso com «Anular» por 7 s (`season-undo`, `season-undo-btn`); falha: `FP.toast('error', 'Não foi possível guardar', 'Verifica a ligação e tenta de novo.')`.

## Os dois formatos (desenho livre, mesma ordem)

Largo = janela >= 900×560 (× escala); muda ao redimensionar. `<html data-fp-dw="1">` no largo, `data-fp-dp="1"` no outro (tirar ao sair). `#fp-detail` é a raiz do conteúdo.

**Telemóvel:** imagem grande em cima (cartaz em retrato, imagem larga em paisagem; miniatura do episódio se o endereço tem um; trocar de imagem só por uma melhor, sem piscar); título (encolhe nos longos); dados e qualidade; linha do episódio aberto; botão principal; acções redondas Mais tarde, Trailer, Visto, Fonte; separadores `tab-eps` (só série sem episódio aberto), `tab-about` (sinopse com «… mais» quando passa 4 linhas, `data-fp=more`; Géneros, Realização, Onde), `tab-cast` (`data-fp=cast`), com painéis `panel-<chave>`; setas esquerda/direita mudam de separador. Esqueletos enquanto carrega; o que está por cima dos separadores não muda de sítio quando chegam dados; cada zona só se refaz quando os dados dela mudam.

**Largo:** imagem de fundo em ecrã inteiro e um bloco central (título, dados, episódio, qualidade, sinopse que expande ao tocar, «Com …» 3 nomes e «Realização» 2, botão principal, acções). «Fonte» chama-se «Outra fonte» na app e só aparece com «Continuar»; no navegador é «Escolher fonte» (· T:E). Por baixo, filas de Episódios e Elenco, e um convite no fundo do primeiro ecrã (`data-fp=cue`) que rola até à primeira fila (invisível mas a guardar o lugar se não houver). Só no Mac: logótipo do título (`meta.logo` https; espera 1,2 s, depois texto; troca sem mover nada; texto no maior corpo que caiba em 2 linhas), a imagem escurece ao rolar, e a fila de baixo chama-se «Elenco».

## Janela de fontes (`#fp-sheet`)

`FP.closeSheet()` fecha e devolve se havia uma (também no Esc). Com leitor nativo usa `FP.fontesView` (título = nome; subtítulo = `T:E · nome do episódio`, ou ano e duração; fundo `meta.background`; «Abrir Addons» vai a `#/addons`), criada uma vez e actualizada. Sem leitor nativo, ou em «toca sozinho», uma folha simples: «Escolher fonte» ou «Preparando…», fechar, lista por `ordered` (nome, descrição; «Torrent: sem ligação direta, não toca» ou «O áudio pode não tocar no telemóvel»), «A procurar (mais) fontes…», vazio «Nenhuma fonte encontrada.» + «As fontes vêm dos seus addons.» + «Abrir Addons», aviso da escolha falhada; clique fora fecha. «Toca sozinho»: toca a primeira de `ordered` quando a procura acaba ou passados 6 s com fontes.
Ao sair da ficha: cancela pedidos, fecha a janela, larga eventos.

`FP.trailer` (sobreposição, classes `fp-tr*`) já está estilizada em `publica.css`.
Na pública não existem «Semelhantes», serviço de origem, nomes de temporadas nem transferências: não os escrever (manter só as chamadas condicionais a `FP.dl` descritas acima).
