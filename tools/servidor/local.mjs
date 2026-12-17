// O mesmo worker.js, a correr no computador para os testes do emulador: node tools/servidor/local.mjs PORTA TOKEN [titulo=ficheiro.srt]
// Cria uma conta de mentira cuja sessão é TOKEN e regista os pedidos (sem o token).
import { readFileSync } from "node:fs";
import { createServer } from "node:http";
import { createHash } from "node:crypto";
import { DatabaseSync } from "node:sqlite";
const [port, token, seed] = process.argv.slice(2);
const f = (n) => readFileSync(new URL(n, import.meta.url), "utf8");
const w = (await import("data:text/javascript;base64," + Buffer.from(f("./worker.js")).toString("base64"))).default;
const s = new DatabaseSync(":memory:"); s.exec(f("./esquema.sql"));
s.prepare("INSERT INTO contas VALUES ('teste','x','x',1,0)").run();
s.prepare("INSERT INTO sessoes VALUES (?,'teste','emulador',0)").run(createHash("sha256").update(token).digest("hex"));
if (seed) { const i = seed.indexOf("="); s.prepare("INSERT INTO legendas VALUES (?,?,0)").run(seed.slice(0, i), readFileSync(seed.slice(i + 1), "utf8")); }
const DB = { prepare: (q) => ({ bind: (...v) => ({ first: async () => s.prepare(q).get(...v) ?? null, run: async () => ({ meta: { changes: Number(s.prepare(q).run(...v).changes) } }) }) }), batch: async (l) => { for (const x of l) await x.run(); } };
createServer(async (q, r) => {
  const parts = []; for await (const x of q) parts.push(x);
  const a = await w.fetch(new Request("http://x" + q.url, { method: q.method, headers: q.headers, body: parts.length ? Buffer.concat(parts) : undefined }), { DB });
  console.log(q.method, q.url, a.status, Buffer.concat(parts).length);
  r.writeHead(a.status, Object.fromEntries(a.headers)); r.end(Buffer.from(await a.arrayBuffer()));
}).listen(Number(port), "0.0.0.0");
