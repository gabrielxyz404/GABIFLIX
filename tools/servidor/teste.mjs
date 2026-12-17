// Local: node tools/servidor/teste.mjs      (D1 imitado com o SQLite do Node)
import { readFileSync } from "node:fs";
import { DatabaseSync } from "node:sqlite";
const f = (n) => readFileSync(new URL(n, import.meta.url), "utf8");
const w = (await import("data:text/javascript;base64," + Buffer.from(f("./worker.js")).toString("base64"))).default;
const s = new DatabaseSync(":memory:"); s.exec(f("./esquema.sql"));
const prep = (sql) => ({ bind: (...v) => ({ first: async () => s.prepare(sql).get(...v) ?? null, run: async () => ({ meta: { changes: Number(s.prepare(sql).run(...v).changes) } }) }) });
const env = { DB: { prepare: prep, batch: async (l) => { const r = []; for (const x of l) r.push(await x.run()); return r; } } };
let bad = 0, ip = "1.1.1.1";
const go = async (m, p, { t, b, raw } = {}) => { const r = await w.fetch(new Request("https://x" + p, { method: m, body: raw ?? (b && JSON.stringify(b)), headers: { "cf-connecting-ip": ip, ...(t ? { authorization: "Bearer " + t } : {}) } }), env); const x = await r.text(); let j = null; try { j = JSON.parse(x); } catch {} return { s: r.status, x, j }; };
const is = (n, r, st, cond = true) => { const ok = r.s === st && cond; if (!ok) bad++; console.log(ok ? "ok   " : "FALHA", n, r.s, ok ? "" : r.x.slice(0, 200)); return r; };
const K = "a".repeat(64), K2 = "b".repeat(64), srt = "1\n00:00:01,000 --> 00:00:02,000\nOlá, você está bem?\n";

is("sem sessão não entra nada", await go("GET", "/legenda/tt1"), 401);
is("chave mal feita", await go("POST", "/conta", { b: { nome: "dono", chave: "1234" } }), 400);
const d = is("1.ª conta é a do dono", await go("POST", "/conta", { b: { nome: "Dono", chave: K } }), 201); is("marcada como dono", d, 201, d.j.dono === true);
is("2.ª sem convite recusada", await go("POST", "/conta", { b: { nome: "estranho", chave: K2 } }), 403);
const c = is("dono convida", await go("POST", "/convite", { t: d.j.token }), 201, true).j.convite;
is("nome repetido não gasta o convite", await go("POST", "/conta", { b: { nome: "dono", chave: K2, convite: c } }), 409);
const m = is("convidado entra (minúsculas e espaços)", await go("POST", "/conta", { b: { nome: "irmao", chave: K2, convite: c.toLowerCase().slice(0, 5) + " " + c.slice(5) } }), 201);
is("convidado não é dono", m, 201, m.j.dono === false);
is("convite só serve uma vez", await go("POST", "/conta", { b: { nome: "outro", chave: K2, convite: c } }), 403);
is("convidado não convida", await go("POST", "/convite", { t: m.j.token }), 403);
const tv = is("a TV entra na mesma conta", await go("POST", "/entrar", { b: { nome: "dono", chave: K, aparelho: "TV" } }), 200).j.token;
is("palavra-passe errada", await go("POST", "/entrar", { b: { nome: "dono", chave: K2 } }), 401);
is("nome que não existe: mesma resposta", await go("POST", "/entrar", { b: { nome: "ninguem", chave: K2 } }), 401);
is("telemóvel guarda a legenda", await go("PUT", "/legenda/tt1:1:2", { t: d.j.token, raw: srt }), 204);
{ const r = await go("GET", "/legenda/tt1%3A1%3A2", { t: tv }); is("a TV recebe-a igual", r, 200, r.x === srt); }
is("título sem legenda", await go("GET", "/legenda/tt9", { t: tv }), 404);
is("título estranho", await go("GET", "/legenda/..%2Fx", { t: tv }), 400);
is("lixo não é legenda", await go("PUT", "/legenda/tt1", { t: tv, raw: "<html>" }), 400);
is("legenda grande demais", await go("PUT", "/legenda/tt1", { t: tv, raw: srt + "x".repeat(400001) }), 413);
is("dados: ainda nada", await go("GET", "/dados/lista", { t: tv }), 404);
is("dados: 1.ª gravação", await go("PUT", "/dados/lista", { t: d.j.token, b: { versao: 0, valor: "cifra1" } }), 200);
{ const r = await go("PUT", "/dados/lista", { t: tv, b: { versao: 0, valor: "por-cima" } }); is("dados: a TV desatualizada não apaga", r, 409, r.j.valor === "cifra1" && r.j.versao === 1); }
is("dados: com a versão certa grava", await go("PUT", "/dados/lista", { t: tv, b: { versao: 1, valor: "cifra2" } }), 200);
is("dados: outra conta não os vê", await go("GET", "/dados/lista", { t: m.j.token }), 404);
is("sair", await go("POST", "/sair", { t: tv }), 204);
is("sessão fechada já não entra", await go("GET", "/conta", { t: tv }), 401);
is("apagar conta pede a palavra-passe", await go("DELETE", "/conta", { t: m.j.token, b: { chave: K } }), 401);
is("apagar conta", await go("DELETE", "/conta", { t: m.j.token, b: { chave: K2 } }), 204);
is("conta apagada já não entra", await go("GET", "/conta", { t: m.j.token }), 401);
ip = "6.6.6.6"; for (let i = 0; i < 20; i++) await go("POST", "/entrar", { b: { nome: "dono", chave: K2 } });
is("quem tenta adivinhar fica travado", await go("POST", "/entrar", { b: { nome: "dono", chave: K } }), 429);
ip = "1.1.1.1"; is("o dono, noutro sítio, continua a entrar", await go("POST", "/entrar", { b: { nome: "dono", chave: K } }), 200);
const tudo = JSON.stringify(["contas", "sessoes", "convites", "tentativas"].map((t) => s.prepare("SELECT * FROM " + t).all()));
if ([K, d.j.token, c, "6.6.6.6"].some((x) => tudo.includes(x))) { bad++; console.log("FALHA segredo guardado em claro"); } else console.log("ok    nenhum segredo em claro na base de dados");
console.log("falhas:", bad); process.exit(bad ? 1 : 0);
