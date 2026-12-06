// Pesos reais (bytes transferidos) do que a ficha pede: catálogos do Cinemeta e capas (JustWatch por tamanho, Metahub), miniaturas da Wikipédia. Só público, sem chaves.
const get = async (u) => { const r = await fetch(u, { headers: { 'accept-encoding': 'gzip, br' } }); const b = Buffer.from(await r.arrayBuffer()); return { st: r.status, enc: r.headers.get('content-encoding'), len: r.headers.get('content-length'), dec: b.length, ct: r.headers.get('content-type') }; };
const out = async (k, u) => { try { const r = await get(u); console.log(k.padEnd(34), JSON.stringify(r)); } catch (e) { console.log(k, 'ERRO', String(e).slice(0, 80)); } };
await out('cinemeta Action', 'https://v3-cinemeta.strem.io/catalog/movie/top/genre=Action.json');
for (const s of ['s166', 's276', 's332', 's592', 's718']) await out('justwatch poster ' + s, `https://images.justwatch.com/poster/164619329/${s}/img`);
for (const s of ['small', 'medium', 'large']) await out('metahub poster ' + s, `https://images.metahub.space/poster/${s}/tt0433035/img`);
await out('metahub bg small', 'https://images.metahub.space/background/small/tt0433035/img');
await out('wikimedia thumb 185', 'https://thumb.wikimedia.org/wikipedia/commons/thumb/d/d8/Hugh_Jackman_Is_This_Thing_On-68_%28cropped%29.jpg/185px-Hugh_Jackman_Is_This_Thing_On-68_%28cropped%29.jpg');
