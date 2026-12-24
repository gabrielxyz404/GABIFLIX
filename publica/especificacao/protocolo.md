# Protocolo dos addons (`js/addons.js`: `FP.addons`)

Respostas gravadas em `contrato.json` (`addons`): `node tools/publica/provar_contrato.js addons`.

- `base(a)`: `a.transportUrl` sem o `/manifest.json` e o que vier depois; `''` sem addon. `nameOf(a)`: `manifest.name` ou `Addon`.
- `serves(a, recurso, tipo, id)`: percorre `manifest.resources`. Uma entrada é um nome ou `{ name, types?, idPrefixes? }` (estes substituem os do manifesto, só para essa entrada). Serve se o nome coincide, os tipos (se houver lista) incluem o tipo, e os prefixos (se houver e não vazios) incluem um início do id. Outras formas de entrada ignoram-se.
- `streamBases(addons, tipo, videoId)` e `subtitleBases(...)`: `[{ n: nome, b: base }]` dos addons com base `http(s)` que servem `stream` / `subtitles`. Legendas só para `movie` e `series`. Na pública não há nenhum addon excluído nem acrescentado. A base pode levar chaves pessoais: nunca vai para registos.
- `isWebLink(s)`: não há `s`, ou não tem `infoHash` e (tem `ytId` ou o `url` não é `http(s)`).
- `streams(addons, tipo, videoId, avisar)`: pede a todos os que servem `stream`, ao mesmo tempo, `base/stream/<tipo>/<videoId>.json` (partes codificadas), 20 s cada, sem repetir. `avisar(lista, acabou)` a cada resposta, com as respostas até agora **pela ordem dos addons**; um que falhe conta como vazio. Saem as ligações da internet. Cada fonte: `{ url|null, name, description (ou title), infoHash|null, ytId|null, externalUrl|null, behaviorHints: {}, addon: { name, base } }`. Sem addons: um aviso `([], true)` no ciclo seguinte. Devolve a função que cala os avisos.
- `prefetch(tipo, id)`: uma vez por título (esquece os mais antigos acima de 60; se falhar, pode voltar a tentar). Chama **`FP.addons.meta(tipo, id)` pelo objecto** (é a `publica.js` que a define); com a ficha, pede já a imagem `background` se houver. Também chama `FP.data.ptDesc(id)` com a língua `pt`, senão `FP.data.loc(tipo, id)`, e `FP.data.where(id)`.
- Não escrever `meta`: na pública é a de `publica.js`.
