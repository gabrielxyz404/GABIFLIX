// Cloudflare Worker "frameplay-relatorios": recebe os relatórios da app (erros e análises do acerto pelo áudio, só números e rótulos) e guarda-os
// na tabela `relatorios` da base D1 `frameplay`. Só escreve: não há maneira de ler pela Internet (lê-se pela conta Cloudflare do dono).
// Antes de guardar apaga tudo o que pareça endereço, email ou chave, corta o tamanho e limita a quantidade por hora (contra lixo).
// Ligação D1: DB. Opcional (Secret): WRITE_TOKEN — se existir, só aceita pedidos com "Authorization: Bearer <WRITE_TOKEN>".
const MAX_BODY = 4000, MAX_PER_HOUR = 600, KEEP_DAYS = 30;

export function sanitize(s) {
  return String(s || '')
    .replace(/[a-z][a-z0-9+.-]*:\/\/[^\s"'<>]+/gi, '[endereço]')
    .replace(/[A-Za-z0-9._%+-]+@[A-Za-z0-9.-]+\.[A-Za-z]{2,}/g, '[email]')
    .replace(/\b[A-Za-z0-9_\-]{28,}\b/g, '[chave]')
    .slice(0, MAX_BODY);
}

export default {
  async fetch(req, env) {
    if (req.method !== 'POST') return new Response('', { status: 405 });
    if (env.WRITE_TOKEN && req.headers.get('Authorization') !== 'Bearer ' + env.WRITE_TOKEN) return new Response('', { status: 401 });
    const corpo = sanitize(await req.text());
    if (!corpo.trim()) return new Response('', { status: 400 });
    const clean = (v, n) => (v || '').replace(/[^A-Za-z0-9_ ().\/,-]/g, '').slice(0, n);
    const now = Date.now();
    const { n } = await env.DB.prepare('SELECT COUNT(*) AS n FROM relatorios WHERE em > ?').bind(now - 3600_000).first();
    if (n >= MAX_PER_HOUR) return new Response('', { status: 429 });
    await env.DB.prepare('INSERT INTO relatorios (em, titulo, tags, corpo) VALUES (?, ?, ?, ?)')
      .bind(now, clean(req.headers.get('Title'), 80) || 'FramePlay', clean(req.headers.get('Tags'), 30), corpo).run();
    if (Math.random() < 0.02) await env.DB.prepare('DELETE FROM relatorios WHERE em < ?').bind(now - KEEP_DAYS * 86400_000).run();
    return new Response('', { status: 204 });
  },
};
