// Destaques da Início: data/destaques.json, um objeto { <serviço>: <título> }: por dia, um título em alta de cada serviço que não tenha estado em destaque há pouco.
// Antes era sempre o 1.º do Top 10, e o mesmo filme ficava dias no topo. Agora: o mais bem colocado (top10, depois filmes, depois séries; com nome e imagem) que não foi
// destaque nos últimos DAYS dias; se já foram todos, o que lá esteve há mais tempo. Duas gerações no mesmo dia dão o mesmo destaque; dois serviços não mostram o mesmo título.
// data/destaques-historico.json guarda { <serviço>: { <id>: 'AAAA-MM-DD' } }. Telemóvel, Mac e TV leem só destaques.json; sem ele usam os *-home.json como antes.
// Uso: node tools/build-destaques.mjs   (roda no GitHub Actions depois de build-catalogs.mjs; sem dependências; serviços novos entram sozinhos)
import { readdir, readFile, writeFile } from 'node:fs/promises';
import { pathToFileURL } from 'node:url';

const DIR = 'data', DAYS = 14, POOL = 20;

/** list = candidatos por ordem; past = { id: dia }; taken = ids já usados hoje por outros serviços */
export function pick(list, past, today, taken = new Set()) {
    const ok = list.filter((x, i) => x && x.id && x.name && (x.background || /^tt/.test(x.id)) && !taken.has(x.id) && list.findIndex(y => y && y.id === x.id) === i);
    const kept = ok.find(x => past[x.id] === today); if (kept) return kept;
    const pool = ok.slice(0, POOL);
    return pool.find(x => !past[x.id]) || pool.slice().sort((a, b) => past[a.id] < past[b.id] ? -1 : past[a.id] > past[b.id] ? 1 : 0)[0] || null;
}
export function forget(past, today) {
    const min = new Date(Date.parse(today) - DAYS * 864e5).toISOString().slice(0, 10);
    return Object.fromEntries(Object.entries(past).filter(([, d]) => d > min));
}

if (process.argv[1] && import.meta.url === pathToFileURL(process.argv[1]).href) {
    const today = new Date().toISOString().slice(0, 10), H = `${DIR}/destaques-historico.json`;
    const hist = await readFile(H, 'utf8').then(JSON.parse, () => ({}));
    const files = (await readdir(DIR)).filter(f => /-home\.json$/.test(f)).sort();
    const out = {}, taken = new Set();
    for (const f of files) {
        const svc = f.replace(/-home\.json$/, '');
        try {
            const h = JSON.parse(await readFile(`${DIR}/${f}`, 'utf8')), past = forget(hist[svc] || {}, today);
            const m = pick([].concat(h.top10 || [], h.movie || [], h.series || []), past, today, taken);
            if (m) { out[svc] = m; taken.add(m.id); past[m.id] = today; }
            hist[svc] = past;
        } catch (e) { console.warn('ignorado', f, e.message); }
    }
    await writeFile(`${DIR}/destaques.json`, JSON.stringify(out));
    await writeFile(H, JSON.stringify(hist));
    console.log(`data/destaques.json: ${Object.keys(out).length} serviços`);
}
