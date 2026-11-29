// Cloudflare Worker mínimo: recebe o relatório do app e reencaminha-o para um tópico ntfy cujo nome NUNCA aparece no app nem no repositório.
// O app só conhece o endereço deste Worker (GABIFLIX_REPORT_URL). Quem lê o repositório ou o APK não descobre o tópico, por isso não lê os relatórios.
// Variáveis do Worker (Settings > Variables, as duas como "Secret"): NTFY_TOPIC (nome longo e aleatório, ex. 32 letras) e, opcional, WRITE_TOKEN
// (o mesmo valor do segredo GABIFLIX_REPORT_TOKEN do GitHub; sem ele qualquer um pode mandar lixo, com ele só quem tem o APK).
export default {
  async fetch(req, env) {
    if (req.method !== 'POST') return new Response('', { status: 405 });
    if (env.WRITE_TOKEN && req.headers.get('Authorization') !== 'Bearer ' + env.WRITE_TOKEN) return new Response('', { status: 401 });
    const body = (await req.text()).slice(0, 4000);               // o app já parte em pedaços de ~3,6 KB
    if (!body) return new Response('', { status: 400 });
    const clean = (v, n) => (v || '').replace(/[^A-Za-z0-9_ ().\/-]/g, '').slice(0, n);
    const r = await fetch('https://ntfy.sh/' + env.NTFY_TOPIC, {
      method: 'POST',
      body,
      headers: { 'Content-Type': 'text/plain; charset=utf-8', 'Title': clean(req.headers.get('Title'), 80) || 'FramePlay', 'Tags': clean(req.headers.get('Tags'), 30) || 'warning' },
    });
    return new Response('', { status: r.ok ? 204 : 502 });
  },
};
