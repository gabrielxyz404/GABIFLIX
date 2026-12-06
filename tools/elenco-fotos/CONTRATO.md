# Contrato das fotos do elenco (web, Mac e TV)

Quem implementa: `ui/js/pessoas.js` (web, Mac e telemóvel). A TV (Java nativo) deve seguir **o mesmo contrato** para dar as mesmas fotos.
Casos de prova partilhados: `tools/elenco-fotos/fixtures.json` (a TV deve dar os mesmos resultados no teste de unidade).

## 1. Não existe ficheiro de dados nem chave

O CI **não tem chave TMDB** (nenhum workflow usa segredos de metadados: o `catalogos.yml` só fala com o JustWatch e o Wikidata, sem chaves) e o Cinemeta
não traz fotos (`app_extras` vem ausente; medido para `tt0433035`). Por isso **não há `data/...` com fotos**: a resolução é feita no aparelho, por nome,
com a Wikipédia (pública, sem chave, com CORS) e guardada em cache. Se um dia houver uma chave nos segredos do CI, o ficheiro de dados passa a ser a
primeira fonte (por `id` IMDb) e este contrato continua a valer como alternativa para o que faltar.

## 2. Que nomes

O elenco e a realização da ficha, pela ordem de sempre: até **8 do elenco** + até **2 realizadores**, tirados do Cinemeta (`links` de categoria `Cast` e
`Directors`; se faltarem, `cast` / `director`). Nomes duplicados (sem distinguir maiúsculas) contam uma vez.
- Chave de cache = `nome.trim().toLowerCase()`.
- Só nomes em alfabeto latino (letras até U+024F e U+1E00-U+1EFF, mais `. ' ’ - espaço`). Os outros ficam sem foto, sem pedido.
- Se a ficha já traz foto (`app_extras.cast[].photo`, `app_extras.directors[].photo`, só `https://`), usa-se essa e não se pede à Wikipédia.

## 3. Pedido (um só, em lote)

```
GET https://en.wikipedia.org/w/api.php
    ?action=query&format=json&origin=*&redirects=1
    &prop=pageimages|description|pageprops&ppprop=disambiguation
    &piprop=thumbnail&pithumbsize=185
    &titles=<nome1>|<nome2>|...        (URL-encoded; no máximo 12 nomes por pedido)
```
Sem cabeçalhos especiais, sem cookies. Na TV/Java enviar `User-Agent: FramePlay/<versão>` (a Wikimedia pede um identificador) e ligar/ler com limite de 7 s.
`pithumbsize=185` = miniatura com 185 px de largura (w185, o mesmo tamanho dos outros metadados). O URL da miniatura devolvido (`thumb.wikimedia.org/...`) usa-se tal e qual.

Porque o lote e não `page/summary/<Nome>` (REST): é a mesma informação (miniatura e descrição curta vêm da mesma página), mas 1 pedido em vez de 10 por ficha
(menos tempo em 4G, menos carga na Wikipédia). Se um dia o lote falhar, `GET https://en.wikipedia.org/api/rest_v1/page/summary/<Nome_com_underscores>`
devolve `type`, `description` e `thumbnail.source`, com as mesmas regras de aceitação da secção 4 (`type` deve ser `standard`, não `disambiguation`).

## 4. Quando uma página vale como "esta pessoa"

Para cada nome pedido, resolve-se `normalized` e `redirects` da resposta até à página final e olha-se para essa página:
1. `missing` presente: **sem foto** (não há página; não se tenta mais nada).
2. `pageprops.disambiguation` presente, ou descrição que não é de uma pessoa: **segunda tentativa** (secção 5).
3. Descrição de pessoa e `thumbnail.source` `https://`: **foto = thumbnail.source**.
4. Descrição de pessoa mas sem `thumbnail`: **sem foto**.

Descrição de pessoa (`isPerson(description, disambiguation)`; casos em `fixtures.json`):
- `false` se `disambiguation`, se a descrição é vazia, se começa por 4 dígitos e espaço (`2011 film...`), ou se contém `film|movie|series|album|song|novel` seguido de `by|directed|from|starring`;
- `true` se a descrição contém, como palavra inteira (sem distinguir maiúsculas), um de: `actor, actress, actors, director, filmmaker, film maker, producer, screenwriter, writer, comedian, presenter, host, singer, musician, rapper, model, voice, stunt, stuntman, cinematographer, composer, personality, performer, dancer, athlete, boxer, martial artist, wrestler, footballer, player, born <4 dígitos>`, ou um intervalo de anos `(1950-2019)` / `(1950–)`;
- `true` ainda se contém a palavra `born` e **não** contém `film|movie|series|television series|tv series|album|song|novel|band|episode|disambiguation|topics referred` (palavra inteira; `filmmaker`, `film director` e `film producer` não contam como "film");
- caso contrário `false`.
A implementação de referência está em `ui/js/pessoas.js` (`PERSON`, `NOTPERSON`, `isPerson`).

## 5. Segunda tentativa (só para desambiguação / página de outra coisa)

Um segundo pedido, igual ao da secção 3, com `titles` = para cada nome `Nome (actor)|Nome (actress)|Nome (director)|Nome (filmmaker)` (no máximo 48 títulos).
Vale a primeira variante que seja pessoa **e** tenha miniatura. Sem nenhuma: sem foto.

## 6. Cache (por nome)

- Memória e armazenamento local, chave `fp.pp1` (web): `{ o: [nomes por ordem de uso], m: { nome: [url_ou_vazio, ms] } }`, **LRU de 240 nomes**.
- Acerto (`url` não vazio) vale **30 dias**; falha (`''`, sem foto) vale **3 dias**.
- Falha de rede, HTTP não 2xx, JSON inválido ou limite de tempo: **não se grava nada** (tenta de novo na próxima ficha).
- Nomes pedidos ao mesmo tempo por duas fichas partilham o pedido em curso.
- Na TV: o mesmo (ficheiro de preferências ou `LruCache` + disco), as mesmas validades.

## 7. Quando e como mostrar

- Pedir em **tempo livre** depois de a ficha estar desenhada (web: `requestIdleCallback`, 200 ms no máximo); nunca antes do primeiro desenho nem durante a abertura.
- Pré-carregar a imagem assim que o URL chega (a ficha só a pinta quando o separador/fila do Elenco aparece).
- O círculo com as **iniciais** fica sempre como espaço fixo (60 px no telemóvel, 88 px no ecrã largo); a foto entra por cima com esmaecer (0,3 s), sem mexer no tamanho: **CLS 0**.
- Falha a carregar a imagem: fica o círculo com iniciais.
- Nunca registar nomes nem URLs em logs de erro.
