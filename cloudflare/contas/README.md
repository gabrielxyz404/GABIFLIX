# FramePlay contas (Worker + D1)

Conta própria do FramePlay, sem o Stremio. O Worker imita o subconjunto da API `api.strem.io` que a app usa
(`POST /api/<método>`, corpo `{type, authKey, ...}`, resposta `{result}` ou `{error:{message,code}}`), por isso os clientes só trocam o endereço base.

Métodos: `login`, `register` (só e-mails de ALLOWED_EMAILS; sem verificação externa), `logout`, `getUser`, `addonCollectionGet/Set`, `datastoreGet/Put/Meta` (coleção `libraryItem`).

## Criar (uma vez)
1. `wrangler d1 create frameplay-contas`; pôr o `database_id` em `wrangler.jsonc`.
2. `wrangler d1 execute frameplay-contas --remote --file=schema.sql`
3. Segredo: `wrangler secret put ALLOWED_EMAILS` (os 2 emails, separados por vírgulas; sem isto ninguém se regista).
4. `wrangler deploy`. Opcional: variável `EXTRA_ORIGINS` (origens extra de CORS, p. ex. testes locais).
5. Cada pessoa cria a conta no ecrã «Criar conta» da app (e-mail autorizado + palavra-passe de 8+ caracteres).

## Segurança
Palavra-passe PBKDF2-SHA256 (100 000 iterações, sal aleatório). authKey de 32 bytes aleatórios, só o SHA-256 fica na base.
Login/registo limitados (5 falhas por email, 20 por IP, em 15 min). CORS só para `gabrielxyz404.github.io`; apps nativas não mandam Origin.
Nada de emails, palavras-passe, authKeys ou addons em logs. A tabela `addons` tem as chaves RD/TorBox: tratar a base como segredo.

## Testes
`node --no-warnings --test cloudflare/contas/test.mjs` (Node 22+, D1 falso com `node:sqlite`).
