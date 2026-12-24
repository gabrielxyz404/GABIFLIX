# Conta (`js/api.js`: `FP.api`)

Os pedidos exactos (método, corpo, fim de cada caso, frases de erro por código) estão gravados em `contrato.json` (`api`); `node tools/publica/provar_contrato.js api` tem de dar «TUDO CERTO».

- Sessão em `fp.auth2` `{ key, email }`; só vale com `key`. Ao arrancar apaga `fp.auth` e `fp.noLegacy` (sessões antigas).
- Pedido: `POST FP.API_BASE + método`, `Content-Type: application/json`, por `FP.fetchJSON` com `strict: false` (o erro vem dentro de um 200: `{ error }`; o êxito é `{ result }`). Limite 12 s (corpo 45 s). Só `getUser`, `addonCollectionGet`, `datastoreGet` e `datastoreMeta` se repetem uma vez; entradas e gravações nunca. O erro leva `.api` = o `error` recebido.
- Com sessão, o corpo leva `authKey`. Sem sessão rejeita `sem sessão` sem pedir nada. Erro com código 1: `logout()` e `FP.emit('signedout')`, e o erro segue.
- `login`/`register`: guardam a sessão com o e-mail; sem `authKey` na resposta é erro. O erro rejeitado tem a mensagem `errText` e `.api`.
- `errText(e)`: código 2 «E-mail ou palavra-passe errados.», 3 «Esta conta não está autorizada no FramePlay.», 4 «A palavra-passe tem de ter entre 8 e 200 caracteres.», 5 «Já existe uma conta com este e-mail. Usa «Entrar».», 429 (código ou HTTP) «Demasiadas tentativas. Tenta daqui a 15 minutos.», resto «Sem ligação. Tenta outra vez.» (tudo por `FP.t`).
- A biblioteca é do perfil em uso (`FP.profiles.id()`); sem perfil rejeita `sem perfil` sem pedir nada. `library()` dá sempre uma lista; `libraryItem(id)` dá o item só se o primeiro devolvido tiver esse `_id`, senão `null`.
- `addonCollection()` dá `result.addons` ou `[]`.
- Métodos (todos têm de existir: `local.js` envolve-os para o uso sem conta): `call, signedIn, authKey, email, errText, login, register, logout, getUser, addonCollection, addonCollectionSet, library, libraryItem, libraryPut, libPutMany, libraryPutMany, profiles, profileCreate, profileUpdate, profileDelete`.
- `logout()`: `FP.emUso.stop()` se existir; esquece a sessão; apaga `fp.auth2, fp.lib, fp.addons, gf-vlc-session`, todas as chaves `fp.lib.*` e `sessionStorage fp.perfil`; `FP.profiles.reset()`.

## O que chega com o ramo `convites` (ainda não junto; incluir já)

- Erro 13: «Esse código não serve. Confirma-o ou pede um novo.»
- `cleanCode(v)`: maiúsculas, sem espaços nem hífenes (também os tipográficos).
- `codeLogin(código)`: método `codeLogin`, corpo `{ type: 'CodeLogin', code }` (limpo). Sessão: `{ key, email: '', id, name, guest: true, code (XXXX-XXXX-XXXX, só neste aparelho), ver }` com `id, name, ver` de `result.user` (`_id, name, codeVer`).
- `isGuest()`, `myCode()`, `label()` (e-mail, senão nome, senão `FP.t('Convidado')`; `''` sem sessão), `owner()` (e-mail ou id; nunca se mostra), `isAdmin()`.
- `refreshUser()`: `getUser`; se a sessão ainda é a mesma e há utilizador: guarda `admin` quando muda; numa conta por código actualiza `id, name` e esquece o código guardado se `codeVer` mudou. Grava só se mudou.
- `inviteCreate(note)`, `inviteList()`, `inviteCancel(id)`, `inviteRename(id, note)`, `inviteRenew(id, endSessions)`, `inviteBlock(id)`: método com o mesmo nome, corpo `{ type: 'Invite…', … }` com esses campos.
