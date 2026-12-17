// Servidor das legendas traduzidas (Cloudflare Worker + KV «DADOS»): o telemóvel guarda, a TV e o Mac vão buscar.
// Privado: o 1.º aparelho cria o código (só se pode criar uma vez); os outros escrevem-no. O servidor só guarda o hash. Sem endereços de vídeos, emails ou chaves.
//   POST /codigo            {codigo}  -> 201 criado | 409 já existe
//   GET  /codigo            (Bearer)  -> 204 certo | 401
//   PUT  /legenda/<titulo>  (Bearer, corpo = SRT) -> 204      titulo: tt0111161 ou tt0903747:1:2
//   GET  /legenda/<titulo>  (Bearer)  -> 200 SRT | 404
const MAX = 400_000;
const CODE = /^[A-HJ-NP-Z2-9]{10}$/;             // sem I, O, 0 e 1: escreve-se com o comando da TV
const TITLE = /^[A-Za-z0-9_-]{1,40}(:\d{1,4}){0,2}$/;

async function sha(s) {
  const h = await crypto.subtle.digest("SHA-256", new TextEncoder().encode("frameplay:" + s));
  return [...new Uint8Array(h)].map((b) => b.toString(16).padStart(2, "0")).join("");
}
const out = (status, body = null, type = "text/plain; charset=utf-8") =>
  new Response(body, { status, headers: { "content-type": type, "cache-control": "no-store" } });

export default {
  async fetch(req, env) {
    const path = new URL(req.url).pathname;
    if (path === "/codigo" && req.method === "POST") {
      if (await env.DADOS.get("codigo")) return out(409, "já existe");
      let c = "";
      try { c = String((await req.json()).codigo || ""); } catch { return out(400); }
      if (!CODE.test(c)) return out(400, "código inválido");
      await env.DADOS.put("codigo", await sha(c));
      return out(201);
    }
    const code = (req.headers.get("authorization") || "").replace(/^Bearer /, "");
    if (!CODE.test(code)) return out(401);
    const saved = await env.DADOS.get("codigo");
    if (!saved || saved !== (await sha(code))) return out(401);
    if (path === "/codigo" && req.method === "GET") return out(204);

    if (!path.startsWith("/legenda/")) return out(404);
    let title = "";
    try { title = decodeURIComponent(path.slice(9)); } catch { return out(400); }
    if (!TITLE.test(title)) return out(400);
    if (req.method === "GET") {
      const s = await env.DADOS.get("leg:" + title);
      return s === null ? out(404) : out(200, s, "application/x-subrip; charset=utf-8");
    }
    if (req.method === "PUT") {
      if (Number(req.headers.get("content-length") || 0) > MAX) return out(413);
      const s = await req.text();
      if (s.length > MAX) return out(413);
      if (!/\d\d:\d\d:\d\d,\d{3} --> \d\d:\d\d:\d\d,\d{3}/.test(s)) return out(400, "não é uma legenda");
      await env.DADOS.put("leg:" + title, s);
      return out(204);
    }
    return out(405);
  },
};
