// Servidor do FramePlay (Cloudflare Worker + D1 «DB», tabelas em esquema.sql): contas próprias, dados da conta e legendas traduzidas.
// Fechado a estranhos: a 1.ª conta é a do dono; as outras só com um convite dele (uma vez, 7 dias).
// A palavra-passe nunca chega aqui: o aparelho deriva dela duas chaves e só envia a de entrar (64 hex). A outra cifra os «dados» (addons, lista) antes de saírem, e o servidor não os lê.
//   POST   /conta      {nome, chave, convite?, aparelho?} -> 201 {token, dono}
//   POST   /entrar     {nome, chave, aparelho?}           -> 200 {token, dono}
//   GET    /conta                                         -> 200 {nome, dono}
//   DELETE /conta      {chave}                            -> 204 (apaga a conta, sessões e dados)
//   POST   /sair                                          -> 204
//   POST   /convite    (só o dono)                        -> 201 {convite}
//   GET    /dados/<x>                                     -> 200 {versao, valor} | 404
//   PUT    /dados/<x>  {versao, valor}                    -> 200 {versao} | 409 {versao, valor} (outro aparelho gravou entretanto)
//   GET    /legenda/<titulo> -> 200 SRT | 404      PUT /legenda/<titulo> (SRT) -> 204      titulo: tt0111161 ou tt0903747:1:2
const MAX_SRT = 400_000, MAX_DADOS = 900_000;
const NOME = /^[a-z0-9._-]{3,24}$/, CHAVE = /^[0-9a-f]{64}$/, DADO = /^[a-z0-9-]{1,32}$/;
const TITULO = /^[A-Za-z0-9_-]{1,40}(:\d{1,4}){0,2}$/;
const JANELA = 15 * 60_000, MAX_IP = 20, MAX_NOME = 100;
const LETRAS = "ABCDEFGHJKLMNPQRSTUVWXYZ23456789";   // sem I, O, 0 e 1

const CORS = { "access-control-allow-origin": "*", "access-control-allow-methods": "GET,PUT,POST,DELETE", "access-control-allow-headers": "authorization,content-type", "access-control-max-age": "86400" };
const out = (status, body = null, type = "application/json; charset=utf-8") =>
  new Response(body === null || type[0] !== "a" || typeof body === "string" ? body : JSON.stringify(body), { status, headers: { "content-type": type, "cache-control": "no-store", ...CORS } });
const hex = (b) => [...b].map((x) => x.toString(16).padStart(2, "0")).join("");
const sha = async (s) => hex(new Uint8Array(await crypto.subtle.digest("SHA-256", new TextEncoder().encode(s))));
const rnd = (n) => hex(crypto.getRandomValues(new Uint8Array(n)));
const igual = (a, b) => { let d = a.length ^ b.length; for (let i = 0; i < a.length; i++) d |= a.charCodeAt(i) ^ b.charCodeAt(i % (b.length || 1)); return d === 0; };

async function corpo(req, max) {
  if (Number(req.headers.get("content-length") || 0) > max * 2) return null;
  const s = await req.text();
  return s.length > max ? null : s;
}
async function json(req, max = 4000) {
  const s = await corpo(req, max);
  if (s === null) return null;
  try { const o = JSON.parse(s); return o && typeof o === "object" ? o : null; } catch { return null; }
}

export default {
  async fetch(req, env) {
    try { return await rota(req, env.DB); } catch (e) { console.error(String(e && e.message)); return out(500, { erro: "servidor" }); }
  },
};

async function rota(req, db) {
  const m = req.method, p = new URL(req.url).pathname, agora = Date.now();
  const q = (sql, ...v) => db.prepare(sql).bind(...v);
  if (m === "OPTIONS") return out(204);

  // --- sem sessão: criar conta e entrar, com travão contra quem tenta adivinhar
  const ip = "ip:" + (await sha("ip:" + (req.headers.get("cf-connecting-ip") || "?"))).slice(0, 24);
  const travado = async (k, max) => { const r = await q("SELECT n FROM tentativas WHERE k=? AND ate>?", k, agora).first(); return !!r && r.n >= max; };
  const falhou = (k) => q("INSERT INTO tentativas (k,n,ate) VALUES (?1,1,?2) ON CONFLICT(k) DO UPDATE SET n=CASE WHEN ate>?3 THEN n+1 ELSE 1 END, ate=CASE WHEN ate>?3 THEN ate ELSE ?2 END", k, agora + JANELA, agora);
  const sessao = async (nome, aparelho) => {
    const token = rnd(32);
    await q("INSERT INTO sessoes (hash,nome,aparelho,criada) VALUES (?,?,?,?)", await sha(token), nome, String(aparelho || "").slice(0, 40), agora).run();
    return token;
  };

  if (m === "POST" && (p === "/conta" || p === "/entrar")) {
    const b = await json(req);
    const nome = String((b && b.nome) || "").trim().toLowerCase(), chave = String((b && b.chave) || "");
    if (!NOME.test(nome) || !CHAVE.test(chave)) return out(400, { erro: "nome ou chave inválidos" });
    if ((await travado(ip, MAX_IP)) || (await travado("n:" + nome, MAX_NOME))) return out(429, { erro: "demasiadas tentativas; espera 15 minutos" });

    if (p === "/entrar") {
      const c = await q("SELECT sal,hash,dono FROM contas WHERE nome=?", nome).first();
      const certo = igual(await sha((c ? c.sal : "x") + chave), c ? c.hash : "0".repeat(64));
      if (!c || !certo) { await db.batch([falhou(ip), falhou("n:" + nome)]); return out(401, { erro: "nome ou palavra-passe errados" }); }
      return out(200, { token: await sessao(nome, b.aparelho), dono: !!c.dono });
    }

    const sal = rnd(16), hash = await sha(sal + chave);
    // a 1.ª conta é a do dono (uma só instrução: duas ao mesmo tempo não passam as duas)
    let r = await q("INSERT INTO contas (nome,sal,hash,dono,criada) SELECT ?,?,?,1,? WHERE NOT EXISTS (SELECT 1 FROM contas)", nome, sal, hash, agora).run();
    if (r.meta.changes) return out(201, { token: await sessao(nome, b.aparelho), dono: true });
    const conv = await sha("convite:" + String(b.convite || "").toUpperCase().replace(/[^A-Z2-9]/g, ""));
    if (!(await q("SELECT 1 AS x FROM convites WHERE hash=? AND ate>?", conv, agora).first())) { await falhou(ip).run(); return out(403, { erro: "precisas de um convite válido" }); }
    if (await q("SELECT 1 AS x FROM contas WHERE nome=?", nome).first()) return out(409, { erro: "esse nome já existe" });
    r = await q("DELETE FROM convites WHERE hash=?", conv).run();   // gasta-se antes de criar: um convite, uma conta
    if (!r.meta.changes) return out(403, { erro: "precisas de um convite válido" });
    await q("INSERT INTO contas (nome,sal,hash,dono,criada) VALUES (?,?,?,0,?)", nome, sal, hash, agora).run();
    return out(201, { token: await sessao(nome, b.aparelho), dono: false });
  }

  // --- com sessão
  const tok = (req.headers.get("authorization") || "").replace(/^Bearer /, "");
  const th = CHAVE.test(tok) ? await sha(tok) : "";
  const eu = th && (await q("SELECT c.nome,c.dono,c.sal,c.hash FROM sessoes s JOIN contas c ON c.nome=s.nome WHERE s.hash=?", th).first());
  if (!eu) return out(401, { erro: "sem sessão" });

  if (p === "/conta" && m === "GET") return out(200, { nome: eu.nome, dono: !!eu.dono });
  if (p === "/conta" && m === "DELETE") {
    const b = await json(req);
    if (await travado("n:" + eu.nome, MAX_NOME)) return out(429, { erro: "demasiadas tentativas; espera 15 minutos" });
    if (!igual(await sha(eu.sal + String((b && b.chave) || "")), eu.hash)) { await falhou("n:" + eu.nome).run(); return out(401, { erro: "palavra-passe errada" }); }
    await db.batch(["dados", "sessoes", "contas"].map((t) => q("DELETE FROM " + t + " WHERE nome=?", eu.nome)));
    return out(204);
  }
  if (p === "/sair" && m === "POST") { await q("DELETE FROM sessoes WHERE hash=?", th).run(); return out(204); }
  if (p === "/convite" && m === "POST") {
    if (!eu.dono) return out(403, { erro: "só o dono convida" });
    const c = [...crypto.getRandomValues(new Uint8Array(10))].map((x) => LETRAS[x % 32]).join("");
    await db.batch([q("DELETE FROM convites WHERE ate<?", agora), q("INSERT INTO convites (hash,ate) VALUES (?,?)", await sha("convite:" + c), agora + 7 * 86_400_000)]);
    return out(201, { convite: c });
  }

  const [, tipo, resto, mais] = p.split("/");
  let id = "";
  try { id = decodeURIComponent(resto || ""); } catch { return out(400, { erro: "endereço" }); }
  if (mais !== undefined) return out(404, { erro: "não existe" });

  if (tipo === "dados") {
    if (!DADO.test(id)) return out(400, { erro: "nome do dado" });
    const ler = () => q("SELECT versao,valor FROM dados WHERE nome=? AND chave=?", eu.nome, id).first();
    if (m === "GET") { const d = await ler(); return d ? out(200, d) : out(404, { erro: "ainda não há" }); }
    if (m === "PUT") {
      const b = await json(req, MAX_DADOS + 100);
      if (!b || typeof b.valor !== "string" || !Number.isInteger(b.versao) || b.versao < 0) return out(400, { erro: "corpo" });
      const r = b.versao === 0
        ? await q("INSERT INTO dados (nome,chave,versao,valor) VALUES (?,?,1,?) ON CONFLICT DO NOTHING", eu.nome, id, b.valor).run()
        : await q("UPDATE dados SET versao=versao+1, valor=? WHERE nome=? AND chave=? AND versao=?", b.valor, eu.nome, id, b.versao).run();
      return r.meta.changes ? out(200, { versao: b.versao + 1 }) : out(409, (await ler()) || { versao: 0, valor: "" });
    }
    return out(405, { erro: "método" });
  }

  if (tipo === "legenda") {
    if (!TITULO.test(id)) return out(400, { erro: "título" });
    if (m === "GET") { const l = await q("SELECT srt FROM legendas WHERE titulo=?", id).first(); return l ? out(200, l.srt, "text/plain; charset=utf-8") : out(404, { erro: "ainda não há" }); }
    if (m === "PUT") {
      const s = await corpo(req, MAX_SRT);
      if (s === null) return out(413, { erro: "grande demais" });
      if (!/\d\d:\d\d:\d\d,\d{3} --> \d\d:\d\d:\d\d,\d{3}/.test(s)) return out(400, { erro: "não é uma legenda" });
      await q("INSERT INTO legendas (titulo,srt,quando) VALUES (?,?,?) ON CONFLICT(titulo) DO UPDATE SET srt=excluded.srt, quando=excluded.quando", id, s, agora).run();
      return out(204);
    }
    return out(405, { erro: "método" });
  }
  return out(404, { erro: "não existe" });
}
