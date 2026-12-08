# Sonda ao addon público de legendas (M3) — 08/12/2026

`sonda.py` corre no CI (runner GitHub, sem chaves, sem addons do utilizador) e faz **os mesmos pedidos que a app** (`SubtitleSync.search`/`extras`):
`GET https://opensubtitles-v3.strem.io/subtitles/<tipo>/<id>[/videoHash=<16 hex>&videoSize=<bytes>&filename=<nome>].json`.
Os hashes são **reais**: primeiros e últimos 64 KiB de ficheiros públicos (archive.org, Blender) lidos por Range e somados como o app faz.
Respostas brutas em `fixtures/` (o único campo alterado é `url`: dígitos trocados por `N`; não há chaves, os endereços do addon de legendas são públicos).
Corridas: `legendas-v4-p1-run-1` (32 ficheiros, 17 títulos populares) e `-run-2` (≈70 ficheiros). Total: 9 554 itens de legenda vistos.

## O que se descobriu

1. **A marca de "casa com o hash" é `m: "h"`, não `m: "f"`.** O addon só manda dois valores em `m`: `"i"` (casou pelo id do título, 9 544 itens) e `"h"` (casou pelo moviehash, 10 itens).
   O código da app (Android e Mac) só aceitava `"f"`, valor que nunca apareceu: por isso o teste de 08/12 deu **0/78** de casamentos (confirma a hipótese H1 do plano).
   `"f"` não existe nas respostas; no OpenSubtitles é "texto livre" — decidiu-se **não** o aceitar como hash.
2. O campo `m` vem sempre (nunca ausente), em todos os itens. Logo `sawMatchField` é sempre verdadeiro e o ramo de "referência de palpite" nunca dispara com o addon real.
3. **O addon respeita o hash**: em 3 dos ~30 ficheiros públicos a resposta com `videoHash` marca itens `h` (His Girl Friday: 3 itens spa/srp/ron; Meet John Doe: 1 eng; White Zombie: 1 **pob**). Sem hash nunca há `h`.
   Com hash a lista também muda de ordem/tamanho (95 → 92 itens em His Girl Friday: as respostas por hash e por id não são a mesma lista). `filename` sozinho não produz `h`.
   A cobertura é baixa em ficheiros "soltos" da internet (≈10 %) — não se pode extrapolar para as releases RD/TB do teste real; só o `.json` do dono (`pt_do_hash`, `ref_do_hash`, `addon_campo_m`) o dirá depois do próximo teste.
4. Um hash que não existe na base (ou o `videoHash` inventado) devolve praticamente a mesma lista que o pedido simples (às vezes com a ordem ou 1-3 itens diferentes), só com `m:"i"`: não há erro nem campo a dizer "hash desconhecido".
5. Forma de cada item: `id`, `url`, `SubEncoding` (ex. CP1252, UTF-8), `lang` (códigos de 3 letras: `eng`, `spa`, `pob`, `por`, …), `m`, `g` (string numérica: grupo de legendas, `""` em alguns), `subtitleFileName`,
   `season`, `episode` (0 nos filmes), e opcionais `movieReleaseName`, `fpsMilli` (número, ex. 23976/25000), `releaseGroup`, `releaseFormat`, `releaseOther`. A raiz traz também `cacheMaxAge`, `staleError`, `staleRevalidate`.
   Idiomas PT vistos: `pob` (660) e `por` (208) em ~9 500 itens.
6. `manifest.json` do addon: `resources:["subtitles"]`, `types:["movie","series"]`, `idPrefixes:["tt"]`.

## Consequências no código

- `SubtitleSync.isHashMark` / `SubSync.isHashMark`: `h`, `hash`, `moviehash` (qualquer caixa); tudo o resto (`i`, `f`, `t`, vazio, número, booleano) não é hash.
- Servidores falsos de todas as provas passam a emitir a forma real (`m:"h"` quando o `videoHash` bate, `m:"i"` nos outros, com `g`, `SubEncoding`, `fpsMilli`…).
- Paridade Java/Swift da leitura: `ParseParity.java` / `ParseParity.swift` sobre as respostas reais e 56 variações da marca (`expected-parse.txt`).
