// O mesmo worker.js, a correr no computador para os testes do emulador: node cloudflare/contas/local.mjs PORTA CHAVE [titulo=ficheiro.srt]
// Cria uma conta de mentira cuja sessão é CHAVE e escreve cada pedido (método, título e resposta; nunca a chave).
import { readFileSync } from 'node:fs';
import { createServer } from 'node:http';
import { createHash } from 'node:crypto';
import { DatabaseSync } from 'node:sqlite';
import worker from './worker.js';
const [port, key, seed] = process.argv.slice(2);
const db = new DatabaseSync(':memory:');
db.exec(readFileSync(new URL('./schema.sql', import.meta.url), 'utf8'));
db.exec("INSERT INTO users VALUES ('u1','teste@exemplo.test','x','2026-01-01')");
db.prepare("INSERT INTO sessions VALUES (?,'u1','2026-01-01','2026-01-01')").run(createHash('sha256').update(key).digest('hex'));
if (seed) { const i = seed.indexOf('='); db.prepare("INSERT INTO subtitles VALUES ('u1',?,'pt','',?,0)").run(seed.slice(0, i), readFileSync(seed.slice(i + 1), 'utf8')); }
const stmt = (sql, a = []) => ({ bind: (...v) => stmt(sql, v), first: async () => db.prepare(sql).get(...a) ?? null, all: async () => ({ results: db.prepare(sql).all(...a) }), run: async () => ({ meta: { changes: Number(db.prepare(sql).run(...a).changes) } }) });
const DB = { prepare: (sql) => stmt(sql), batch: async (l) => { const r = []; for (const x of l) r.push(await x.run()); return r; } };
createServer(async (q, r) => {
  const parts = []; for await (const x of q) parts.push(x);
  const raw = Buffer.concat(parts), a = await worker.fetch(new Request('http://x' + q.url, { method: q.method, headers: { 'Content-Type': 'application/json' }, body: raw.length ? raw : undefined }), { DB });
  const out = await a.text(); let t = ''; try { t = JSON.parse(raw).title || ''; } catch (e) { /* sem corpo */ }
  console.log(q.url.split('/').pop(), t, out.slice(0, 40).replace(/\n/g, ' '));
  r.writeHead(a.status, Object.fromEntries(a.headers)); r.end(out);
}).listen(Number(port), '0.0.0.0');
