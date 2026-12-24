# Armazenamento (`FP.store`)

Guarda em memória os addons e a biblioteca do perfil, com cópia no aparelho para o ecrã abrir logo, e grava as alterações pela `FP.api` (que sem conta escreve no aparelho: `local.js`).

## Dados

- `FP.store.addons`: lista ordenada de `{ manifest, transportUrl, flags: { official, protected } }`, ou `null` enquanto não se sabe. A ordem é escolha da pessoa e tem de se manter.
- `FP.store.lib`: mapa `id -> item`, ou `null`. `addonsReady` e `libReady` dizem se já houve resposta.
- Item (formato de compatibilidade, não mudar): `_id`, `name`, `type` (`movie`, `series`, outros), `poster`, `posterShape: 'poster'`, `removed`, `temp`, `_ctime`, `_mtime` (ISO), `behaviorHints { defaultVideoId, featuredVideoId, hasScheduledVideos }`, `state { lastWatched, timeWatched, timeOffset, overallTimeWatched, timesWatched, flaggedWatched, duration, video_id, watched, noNotif, credits? }`. Tempos em milissegundos.
  - «Na lista (Mais tarde)»: `removed=false` e `temp=false`. «Só a ver»: `removed=true` e `temp=true`. «Fora»: `removed=true` e `temp=false`.
  - Item novo: fora da lista e temporário, contadores a zero; `defaultVideoId` é o próprio id num filme (nulo se os dados vieram só de um catálogo).
- `watched` (compatibilidade): `"<id do último episódio>:<quantos episódios>:<mapa de bits comprimido com deflate, em base64>"`; bit `i` = episódio `i` pela ordem (temporada, episódio), do bit menos significativo de cada byte. Se o texto não se lê sem dúvida, ou se o último id já não está na posição indicada, fica exactamente como estava.

## Cópias no aparelho (chaves)

- `fp.addons`: a lista.
- `fp.lib.<perfil>`: só os itens que estão na lista ou têm tempo parado, no máximo 300.
- `fp.lib.pend.<perfil>`: gravações que falharam por falta de rede (não por recusa do servidor). Reenviam-se quando voltar; se o que está no servidor tiver `lastWatched` mais recente, a pendente é descartada. Ao ler a biblioteca, a pendente mais recente ganha.
- `fp.src`: a fonte escolhida por vídeo (`url`, nome, descrição, `behaviorHints`, addon, hora), no máximo 80; sai a mais antiga.
- Sem perfil escolhido não há cópia nem gravação da biblioteca.

## Operações (assinaturas e regras)

- `loadCache()`; `start()`: carrega a cópia e, com sessão, atualiza addons e biblioteca; ao voltar a ficar visível volta a atualizar, no máximo de 5 em 5 minutos.
- `refreshAddons()`, `refreshLibrary()`, `addonsNow()` (devolve já o que há; só pede se não houver), `switchProfile()` (larga a biblioteca anterior, mostra a cópia do novo, atualiza), `libKey()`, `flushPending()`.
- Sempre que os addons mudam: `FP.emit('addons')`; a biblioteca (ou uma lista de episódios ou de vistos chega): `FP.emit('library')`.
- `addonInstalled(url)`, `addonInstall(desc)` (substitui no mesmo lugar se o endereço já existe, senão acrescenta ao fim), `addonUninstall(url)` (devolve `false` para um protegido). Grava normalizado com `FP.normManifest`; se a gravação falha, volta a ler do servidor.
- `item(id)`, `inLibrary(id)`, `setInLibrary(meta, sim)`.
- `continueItems()`: itens com `timeOffset > 0`, visíveis (na lista ou só a ver), de tipo que não seja `other`, do mais recente para o mais antigo. Um filme que já cumpre a regra de acabado não aparece e é marcado como visto. Numa série, o episódio a mostrar vem de `FP.continuar.plan`; se o guardado já acabou, passa ao seguinte (e a conta é posta em dia); sem seguinte, a série sai. Listas de episódios em falta pedem-se em segundo plano (até 24).
- `videosOf(id)`, `loadVideos(id, tipo)` (um pedido por série de cada vez; guardar no máximo 40), `wantVideos(id)` (para os selos; 2 pedidos em paralelo), `plan(item, videos)`, `card(item)`, `progressOf(item)` (`{ season, seen, total }` ou `null`; nunca `0/0`), `progressPct(item)`.
- `resumeFor(id, videoId)`: onde retomar, ou 0 (menos de `FP.continuar.MIN_RESUME_MS`, outro vídeo, ou já acabado). `resumeVideo(id)`. `rewind(id)`: tempo a zero (tira do «Continuar a ver»).
- `rememberSource(videoId, fonte)`, `savedSource(videoId)`, `latestSourceOfSeries(serieId, exceptoVideoId)`.
- «A mesma fonte» decide-se com `FP.continuar.srcOf` e `matchNext` (addon, qualidade, grupo, tamanho).
- `resumeDirect(meta, videoId, recurso)`: toca sem abrir a janela de fontes. Fonte guardada há menos de 2 h (`SRC_FRESH_MS`) toca logo; senão pergunta aos addons e toca a que for a mesma, desistindo aos 8 s. Se o serviço da fonte estiver em uso noutro aparelho (`FP.emUso`), ou não houver igual, ou o leitor recusar, chama `recurso()`.
- `warmContinue(meta, videoId, lista)`: na app, avisa o leitor nativo (`warm(url)`) do endereço que o botão «Continuar» vai abrir; devolve se o fez.
- `setWatched(meta, videoId, sim, videos)`: sem `videoId` mexe nos contadores do filme (marcar visto põe o tempo a zero); com ele, mexe no mapa de vistos.
- `airedOfSeason(videos, temporada)`: ids já estreados (sem data conta como estreado).
- `setSeasonWatched(meta, ids, sim, videos)`: uma só gravação, relendo o servidor antes. Ao marcar, o «Continuar a ver» avança para o primeiro por ver a seguir, excepto se houver um episódio a meio fora do conjunto marcado; sem seguinte, sai. Ao desmarcar, sem nada visto sai do «Continuar a ver». Devolve uma função «anular» que só desfaz o que esta operação mudou.
- `saveProgress(meta, videoId, tempo, duracao, acabou, { at, credits })`: relê o servidor antes. Se outro aparelho gravou depois de `at`, o ponto dele fica (um episódio acabado aqui continua a contar como visto). `applyProgress(item, meta, videos, videoId, tempo, duracao, acabou, agora, hoje, creditos)`: soma o tempo visto; acabado = o leitor disse, ou `FP.continuar.isDone`. Filme acabado: visto, tempo 0, sai da lista. Episódio acabado: entra nos vistos e o item passa ao seguinte já estreado (com 1 ms de tempo, para continuar no «Continuar a ver»); especiais só seguem especiais; sem seguinte sai; sem lista de episódios fica com tempo = duração até ela chegar.
- Em lote (uma só gravação): `libSetRemovedMany(ids, removido)` (ao tirar, quem tem tempo parado passa a «só a ver»), `libSeenOut(ids)` (vistos e fora; devolve `{ snaps, done }`), `libRestoreMany(snaps)`.
- Nunca perder progresso mais recente de outro aparelho; antes de gravar um título, reler o item.

## Provas que o cobrem

`node tools/continuar-netflix-test/progresso.test.js` (corre o `store.js` com conta de mentira: apontar também para o novo), `selo.test.js`, `continuar.test.js`; na web `tools/ui-propria-test/progresso.py`; na pública `provar_web.py` (guardar, sobrevive a recarregar, sobe para a conta).
