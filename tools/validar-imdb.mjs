// Valida os ids IMDb dos catálogos contra o Cinemeta v3 (público, sem chave) e corrige/remove os que não abrem ficha.
// Corre depois de build-catalogs.mjs e build-search-index.mjs. Cache em data/imdb-cache.json: só pede ids novos ou ainda falhados.
// Uso: node tools/validar-imdb.mjs [pasta-do-resumo]
import { readdir, readFile, writeFile, mkdir } from 'node:fs/promises';

const DIR = 'data', CINE = 'https://v3-cinemeta.strem.io';
const CONC = 8, LOTE = 200, PAUSA = 300;
const CACHE_F = `${DIR}/imdb-cache.json`;
const sleep = ms => new Promise(r => setTimeout(r, ms));
const norm = s => String(s || '').normalize('NFD').replace(/[\u0300-\u036f]/g, '').toLowerCase().replace(/[^a-z0-9]+/g, ' ').trim();
const yearOf = m => { const y = parseInt(String((m && (m.releaseInfo || m.year)) || '').slice(0, 4), 10); return y || null; };

async function getJson(url) {
    for (let i = 0; i < 4; i++) {
        try {
            const r = await fetch(url, { signal: AbortSignal.timeout(20000) });
            if (r.status === 404) return {};
            if (r.status >= 500 || r.status === 429) { await sleep(800 * (i + 1)); continue; }
            if (!r.ok) return {};
            return await r.json();
        } catch (e) { await sleep(800 * (i + 1)); }
    }
    return null; // erro de rede: não concluir nada
}

// devolve {meta, type} para o primeiro tipo que abre ficha; null se nenhum; undefined se houve erro de rede
async function ficha(id, pref) {
    // o tipo do catálogo manda: só se o original devolve {} (sem ficha) se tenta o outro; erro de rede no original nunca troca o tipo
    let erro = false;
    for (const t of pref === 'series' ? ['series', 'movie'] : ['movie', 'series']) {
        const d = await getJson(`${CINE}/meta/${t}/${id}.json`);
        if (d === null) { erro = true; if (t === pref) return undefined; continue; }
        if (d.meta && d.meta.id) {
            // um meta «filme» com temporadas (videos com season/episode) é uma série
            const vs = Array.isArray(d.meta.videos) ? d.meta.videos : [];
            return { meta: d.meta, type: vs.some(v => v && v.season > 0 && v.episode > 0) ? 'series' : t };
        }
    }
    return erro ? undefined : null;
}

async function procurar(name, year, pref, evitar) {
    const tipos = pref === 'series' ? ['series', 'movie'] : ['movie', 'series'];
    const alvo = norm(name);
    let cands = [];
    for (const t of tipos) {
        const d = await getJson(`${CINE}/catalog/${t}/top/search=${encodeURIComponent(name)}.json`);
        for (const m of (d && d.metas) || []) if (m.id !== evitar && norm(m.name) === alvo) cands.push({ id: m.id, y: yearOf(m), t });
    }
    cands = cands.filter(c => !year || !c.y || Math.abs(c.y - year) <= 1);
    cands.sort((a, b) => (Math.abs((a.y || year || 0) - (year || 0))) - (Math.abs((b.y || year || 0) - (year || 0))));
    for (const c of cands.slice(0, 3)) {
        const f = await ficha(c.id, c.t);
        if (f) return { id: c.id, type: f.type };
    }
    return null;
}

const idx = JSON.parse(await readFile(`${DIR}/search-index.json`, 'utf8'));
let cache = {};
try { cache = JSON.parse(await readFile(CACHE_F, 'utf8')); } catch { }
const hoje = new Date().toISOString().slice(0, 10);

// ids de todos os catálogos que não estão no índice também contam (ex. cronologias): vêm só do índice, que já os reúne
const linhas = idx.t;
// também volta a validar os tipos trocados pela versão antiga (sem v:2): podem ter sido trocados por um erro de rede
const pend = linhas.filter(r => { const c = cache[r[0]]; return !c || (c.bad && c.to === undefined) || c.erro || (c.t && !c.v && (c.t === 'series') !== (r[1] === 's')); });
console.log(`índice: ${linhas.length} títulos; a validar: ${pend.length} (cache: ${Object.keys(cache).length})`);

const t0 = Date.now();
async function validar(r) {
    const [id, ty, name, ys] = r, year = parseInt(ys, 10) || null, pref = ty === 's' ? 'series' : 'movie';
    let f = await ficha(id, pref);
    if (f === null) { await sleep(1500); f = await ficha(id, pref); } // 2.ª tentativa antes de dar por falhado
    if (f === undefined) { cache[id] = { erro: 1, d: hoje }; return; }
    if (f) {
        const fy = yearOf(f.meta);
        if (!year || !fy || Math.abs(fy - year) <= 1) { cache[id] = { t: f.type, d: hoje, v: 2 }; return; }
        // ano diferente mas com poster: mantém e só avisa (nome diferente nunca chega; só se substitui sem poster)
        if (f.meta.poster) { cache[id] = { t: f.type, d: hoje, aviso: 'ano', v: 2 }; return; }
    }
    // sem ficha, ou ano que não bate: procurar pelo nome + ano
    const alt = await procurar(name, year, pref, id);
    if (alt) cache[id] = { bad: 1, to: alt.id, t: alt.type, d: hoje, r: f ? 'ano ' + yearOf(f.meta) : 'sem-ficha' };
    else if (f) cache[id] = { t: f.type, d: hoje, aviso: 'ano' };      // ficha existe mas o ano não bate e não há melhor: mantém
    else cache[id] = { bad: 1, to: null, d: hoje };                     // nenhuma ficha: sai
}
for (let i = 0; i < pend.length; i += LOTE) {
    const lote = pend.slice(i, i + LOTE); let k = 0;
    await Promise.all(Array.from({ length: CONC }, async () => { while (k < lote.length) await validar(lote[k++]); }));
    await sleep(PAUSA);
    if ((i / LOTE) % 10 === 0) console.log(`  ${Math.min(i + LOTE, pend.length)}/${pend.length}`);
}

// aplicar: troca de id, remoção, e tipo certo no índice
const fix = new Map(), drop = new Set(), exemplos = { corrigidos: [], removidos: [] };
for (const [id, c] of Object.entries(cache)) if (c.bad) { if (c.to) fix.set(id, c.to); else drop.add(id); }
const nomes = new Map(linhas.map(r => [r[0], r]));
let nFix = 0, nDrop = 0, nTipo = 0;
const vistos = new Set(), out = [];
for (const r of linhas) {
    const c = cache[r[0]];
    if (drop.has(r[0])) { nDrop++; if (exemplos.removidos.length < 15) exemplos.removidos.push([r[0], r[2], r[3]]); continue; }
    let row = r;
    if (fix.has(r[0])) { row = r.slice(); row[0] = fix.get(r[0]); nFix++; exemplos.corrigidos.push([r[0], row[0], r[2], r[3], (c || {}).r]); }
    const ct = (cache[row[0]] || (fix.has(r[0]) ? cache[r[0]] : c) || {}).t;
    if (ct && (ct === 'series') !== (row[1] === 's')) { row = row.slice(); row[1] = ct === 'series' ? 's' : 'm'; nTipo++; }
    if (vistos.has(row[0])) continue; vistos.add(row[0]); out.push(row);
}
idx.t = out;
await writeFile(`${DIR}/search-index.json`, JSON.stringify(idx));

// mesmas correções nos catálogos de serviços (objetos com id tt e listas de ids)
function walk(o) {
    if (Array.isArray(o)) {
        const r = [], ids = new Set();
        for (const x of o) {
            if (typeof x === 'string' && /^tt\d+$/.test(x)) {
                if (drop.has(x)) continue;
                const n = fix.get(x) || x; if (ids.has(n)) continue; ids.add(n); r.push(n); continue;
            }
            if (x && typeof x === 'object' && typeof x.id === 'string' && /^tt\d+$/.test(x.id)) {
                if (drop.has(x.id)) continue;
                const n = fix.get(x.id) || x.id; if (ids.has(n)) continue; ids.add(n);
            }
            r.push(walk(x));
        }
        return r;
    }
    if (o && typeof o === 'object') {
        for (const k of Object.keys(o)) o[k] = walk(o[k]);
        if (typeof o.id === 'string' && fix.has(o.id)) o.id = fix.get(o.id);
    }
    return o;
}
let nFiles = 0;
if (fix.size || drop.size) for (const f of (await readdir(DIR)).filter(f => f.endsWith('.json') && f !== 'search-index.json' && f !== 'imdb-cache.json')) {
    const txt = await readFile(`${DIR}/${f}`, 'utf8');
    if (![...fix.keys(), ...drop].some(id => txt.includes(id))) continue;
    await writeFile(`${DIR}/${f}`, JSON.stringify(walk(JSON.parse(txt)))); nFiles++;
}
await writeFile(CACHE_F, JSON.stringify(cache));

const resumo = { validados: pend.length, total: linhas.length, corrigidos: nFix, removidos: nDrop, tipo_trocado: nTipo, avisos_ano: Object.values(cache).filter(c => c.aviso).length, ficheiros_alterados: nFiles, segundos: Math.round((Date.now() - t0) / 1000), exemplos };
console.log(JSON.stringify(resumo, null, 1));
if (process.argv[2]) { await mkdir(process.argv[2], { recursive: true }); await writeFile(`${process.argv[2]}/resumo.json`, JSON.stringify(resumo, null, 1)); }
