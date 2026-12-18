// Auditoria do tipo (filme/série) de todo o índice contra o Cinemeta e correção do que é do mesmo erro. Corre depois de validar-imdb.mjs.
// Uso: node tools/auditar-tipos.mjs [pasta-do-resumo]   (escreve auditoria.json lá e corrige data/*.json)
import { readdir, readFile, writeFile, mkdir } from 'node:fs/promises';
const DIR = 'data', CINE = 'https://v3-cinemeta.strem.io', OUT = process.argv[2] || '/tmp/saida';
const sleep = ms => new Promise(r => setTimeout(r, ms));
async function get(t, id) {
    for (let i = 0; i < 3; i++) {
        try {
            const r = await fetch(`${CINE}/meta/${t}/${id}.json`, { signal: AbortSignal.timeout(20000) });
            if (r.status === 404) return {};
            if (r.status >= 500 || r.status === 429) { await sleep(800 * (i + 1)); continue; }
            return r.ok ? await r.json() : {};
        } catch { await sleep(800 * (i + 1)); }
    }
    return null;
}
const seasons = m => Array.isArray(m && m.videos) && m.videos.some(v => v && v.season > 0 && v.episode > 0);
const rt = m => { const x = parseInt(String((m && m.runtime) || ''), 10); return Number.isNaN(x) ? null : x; };
const idx = JSON.parse(await readFile(`${DIR}/search-index.json`, 'utf8'));
const rows = idx.t.filter(r => /^tt\d+$/.test(r[0]));
const res = { serie_como_filme: [], filme_como_serie: [], pobre: [], erro: 0, total: rows.length };
const novoTipo = new Map();
let k = 0;
async function um(r) {
    const [id, ty, name, year] = r, pref = ty === 's' ? 'series' : 'movie', other = ty === 's' ? 'movie' : 'series';
    const a = await get(pref, id); if (a === null) { res.erro++; return; }
    let m = a.meta && a.meta.id ? a.meta : null, usado = pref;
    const b = (!m || (pref === 'movie' && !seasons(m) && !(rt(m) >= 5))) ? await get(other, id) : null;
    if (b && b.meta && b.meta.id && (!m || seasons(b.meta))) { m = b.meta; usado = other; }
    if (!m) return;
    const real = seasons(m) ? 's' : (usado === 'series' ? 's' : 'm');
    if (ty === 'm' && real === 's') { res.serie_como_filme.push([id, name, year]); novoTipo.set(id, 's'); }
    else if (ty === 's' && usado === 'movie' && !seasons(m)) { res.filme_como_serie.push([id, name, year]); novoTipo.set(id, 'm'); }
    else if (real === 's' && !seasons(m)) res.pobre.push([id, name, year, 'série sem episódios']);
    else if (real === 'm' && rt(m) !== null && rt(m) <= 2) res.pobre.push([id, name, year, 'duração ' + rt(m) + ' min']);
}
await Promise.all(Array.from({ length: 12 }, async () => { while (k < rows.length) { await um(rows[k++]); if (k % 1000 === 0) console.log(k + '/' + rows.length); } }));
// corrige o campo do tipo no índice e nos catálogos (objetos com id tt e type)
function walk(o) {
    if (Array.isArray(o)) return o.map(walk);
    if (o && typeof o === 'object') {
        for (const key of Object.keys(o)) o[key] = walk(o[key]);
        if (typeof o.id === 'string' && novoTipo.has(o.id) && (o.type === 'movie' || o.type === 'series')) o.type = novoTipo.get(o.id) === 's' ? 'series' : 'movie';
    }
    return o;
}
idx.t = idx.t.map(r => novoTipo.has(r[0]) ? [r[0], novoTipo.get(r[0]), ...r.slice(2)] : r);
await writeFile(`${DIR}/search-index.json`, JSON.stringify(idx));
let nf = 0;
if (novoTipo.size) for (const f of (await readdir(DIR)).filter(f => f.endsWith('.json') && f !== 'search-index.json' && f !== 'imdb-cache.json')) {
    const txt = await readFile(`${DIR}/${f}`, 'utf8');
    if (![...novoTipo.keys()].some(id => txt.includes(id))) continue;
    await writeFile(`${DIR}/${f}`, JSON.stringify(walk(JSON.parse(txt)))); nf++;
}
await mkdir(OUT, { recursive: true });
await writeFile(`${OUT}/auditoria.json`, JSON.stringify(res, null, 1));
console.log(JSON.stringify({ total: res.total, erro: res.erro, serie_como_filme: res.serie_como_filme.length, filme_como_serie: res.filme_como_serie.length, pobre: res.pobre.length, ficheiros: nf }));
