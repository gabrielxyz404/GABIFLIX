// Marvel e National Geographic completos: junta a data/disney-marvel*.json e data/disney-natgeo*.json tudo o que existe, esteja ou não no Disney+ de Portugal ou do Brasil
// (os Homem-Aranha da Sony, Venom, Blade, Hulk…; os documentários e séries do National Geographic que o Disney+ não tem).
// De onde vêm os títulos: as listas da Wikipédia e a Wikidata (filmes e séries com personagens da Marvel; canal ou estúdio National Geographic). O nome, a sinopse e a capa em português vêm do
// JustWatch, pelo código IMDb; o que lá não existe fica de fora. Cache em data/cache/marcas.json (numa pasta à parte: os outros programas leem todos os data/*.json): por dia só se pedem os novos e uma parte dos antigos.
// Corre depois de build-catalogs.mjs e antes de build-search-index.mjs. Se algo falhar, ficam os ficheiros de build-catalogs.mjs.   Uso: node tools/build-marcas.mjs [--ensaio]
import { readFile, writeFile, mkdir } from 'node:fs/promises';
import { pathToFileURL } from 'node:url';
import { gql, POPULAR_Q, sparql, toMeta, clean } from './build-catalogs.mjs';

const CACHE = 'data/cache/marcas.json', UA = 'FramePlay-catalogos/1.0 (https://github.com/gabrielxyz404/GABIFLIX)';
const sleep = ms => new Promise(r => setTimeout(r, ms));
const json = async (f, or) => { try { return JSON.parse(await readFile(f, 'utf8')); } catch { return or; } };

export const MARCAS = {
    marvel: {
        categorias: ['Films based on Marvel Comics', 'Live-action films based on Marvel Comics', 'Animated films based on Marvel Comics', 'Television shows based on Marvel Comics', 'Animated television series based on Marvel Comics', 'Animated television shows based on Marvel Comics', 'Spider-Man films', 'X-Men films'],
        paginas: ['List of films based on Marvel Comics publications', 'List of television series based on Marvel Comics publications'],
        // personagem ou banda desenhada da Marvel em que o título se baseia, universo, franquia ou estúdio
        sparql: [`SELECT DISTINCT ?imdb WHERE { VALUES ?u { wd:Q931597 wd:Q642878 wd:Q173496 } ?item (wdt:P1434|wdt:P8345|wdt:P144|wdt:P272) ?u ; wdt:P345 ?imdb }`,
            `SELECT DISTINCT ?imdb WHERE { ?p wdt:P1080 wd:Q931597 . ?item wdt:P144 ?p ; wdt:P345 ?imdb }`,
            `SELECT DISTINCT ?imdb WHERE { ?p wdt:P123 wd:Q173496 . ?item wdt:P144 ?p ; wdt:P345 ?imdb }`]
    },
    natgeo: {
        paginas: ['List of programs broadcast by National Geographic', 'National Geographic Documentary Films', 'List of National Geographic original programming', 'National Geographic (American TV channel)', 'Nat Geo Wild'], soltas: /^Nat Geo Wild$/,
        categorias: ['National Geographic Society films', 'National Geographic Documentary Films films', 'National Geographic Films films', 'National Geographic Partners', 'National Geographic (American TV channel) original programming', 'National Geographic (TV channel) original programming', 'Nat Geo Wild original programming'],
        sparql: ['National Geographic', 'National Geographic Channel', 'National Geographic Partners', 'National Geographic Society', 'National Geographic Global Networks', 'Nat Geo Wild', 'National Geographic Wild',
            'National Geographic Documentary Films', 'National Geographic Films', 'National Geographic Studios', 'National Geographic Television', 'National Geographic Documentary Films', 'NatGeo'].map(l => `SELECT DISTINCT ?imdb WHERE { VALUES ?n { "${l}"@en "${l}"@mul } ?o rdfs:label|skos:altLabel ?n . ?item (wdt:P272|wdt:P449|wdt:P750|wdt:P8345|wdt:P179) ?o ; wdt:P345 ?imdb }`)
    }
};

// ---------- as listas ----------
async function wiki(params) {
    for (let i = 1; ; i++) try {
        const r = await fetch('https://en.wikipedia.org/w/api.php?' + new URLSearchParams({ format: 'json', formatversion: '2', ...params }), { headers: { 'user-agent': UA } });
        if (!r.ok) throw new Error('Wikipedia HTTP ' + r.status);
        return await r.json();
    } catch (e) { if (i >= 4) throw e; await sleep(4000 * i); }
}
// os títulos de obras estão em itálico: ''[[Blade (1998 film)|Blade]]''. Só as tabelas e listas (linhas começadas por | ! ou *), não o texto corrido
export function obras(wikitext, soltas) {
    const out = new Set();
    for (const line of wikitext.split('\n')) {
        if (!/^\s*[|!*]/.test(line)) continue;
        for (const m of line.matchAll(soltas ? /\[\[([^\]|#:]+)(?:#[^\]|]*)?(?:\|[^\]]*)?\]\]/g : /''+\s*(?:"|\{\{[^{}|]*\|)?\s*\[\[([^\]|#]+)(?:#[^\]|]*)?(?:\|[^\]]*)?\]\]/g)) out.add(m[1].replace(/_/g, ' ').trim());
    }
    return [...out];
}
async function daWikipedia({ paginas, soltas, categorias = [] }, mais = []) {
    const qids = new Map(), usadas = [];
    const junta = async l => {
        for (let i = 0; i < l.length; i += 50) {
            const q = await wiki({ action: 'query', titles: l.slice(i, i + 50).join('|'), prop: 'pageprops', ppprop: 'wikibase_item', redirects: '1' });
            for (const x of (q.query && q.query.pages) || []) if (x.pageprops && x.pageprops.wikibase_item) qids.set(x.pageprops.wikibase_item, x.title); else if (mais.includes(x.title)) console.log(`  Wikipédia: não há «${x.title}»`);
            await sleep(250);
        }
    };
    for (const p of paginas) {
        const d = await wiki({ action: 'parse', page: p, prop: 'wikitext', redirects: '1' });
        if (d.error) { console.log(`  Wikipédia: não há «${p}»`); continue; }
        const l = obras(d.parse.wikitext, soltas && soltas.test(p)); usadas.push(`${d.parse.title}: ${l.length}`);
        await junta(l);
    }
    for (const c of categorias) {
        const d = await wiki({ action: 'query', list: 'categorymembers', cmtitle: 'Category:' + c, cmnamespace: '0', cmlimit: '500' }), l = ((d.query && d.query.categorymembers) || []).map(x => x.title);
        if (l.length) usadas.push(`[${c}]: ${l.length}`);
        await junta(l);
    }
    await junta(mais);
    console.log('  Wikipédia: ' + usadas.join('; '));
    return qids;
}
// só filmes e séries (nada de episódios, jogos, revistas ou pessoas), com o nome inglês e o ano para os procurar
// (muitos nomes estão só na língua «mul», comum a todas; em último caso, o título da Wikipédia)
async function fichas(ids, por, qids = new Map()) {
    const out = new Map();
    for (let i = 0; i < ids.length; i += 150) {
        const vals = ids.slice(i, i + 150).map(x => por === 'imdb' ? `"${x}"` : 'wd:' + x).join(' ');
        const rows = await sparql(`SELECT ?item ?imdb ?en ?mul ?pt (MIN(YEAR(?d)) AS ?y) WHERE { VALUES ${por === 'imdb' ? '?imdb' : '?item'} { ${vals} } ?item wdt:P345 ?imdb ; wdt:P31/wdt:P279* ?t . VALUES ?t { wd:Q11424 wd:Q5398426 wd:Q15416 }
 OPTIONAL { ?item rdfs:label ?en FILTER(LANG(?en) = "en") } OPTIONAL { ?item rdfs:label ?mul FILTER(LANG(?mul) = "mul") } OPTIONAL { ?item rdfs:label ?pt FILTER(LANG(?pt) = "pt") } OPTIONAL { ?item wdt:P577|wdt:P580 ?d } FILTER NOT EXISTS { ?item wdt:P31 wd:Q21191270 } FILTER NOT EXISTS { ?item wdt:P31 wd:Q3464665 } } GROUP BY ?item ?imdb ?en ?mul ?pt`);
        for (const b of rows) {
            const n = (b.en || b.mul || { value: qids.get(b.item.value.split('/').pop()) }).value;
            if (/^tt\d+$/.test(b.imdb.value) && n) out.set(b.imdb.value, { nome: n.replace(/\s*\([^)]*\)$/, ''), pt: b.pt ? b.pt.value.replace(/\s*\([^)]*\)$/, '') : '', ano: b.y ? Number(b.y.value) : 0 });
        }
        await sleep(400);
    }
    return out;
}

// ---------- o JustWatch, pelo nome, e só serve se o código IMDb for o mesmo ----------
async function noJustWatch(id, f) {
    for (const [country, language] of [['US', 'en'], ['PT', 'pt']]) {
        const d = await gql(POPULAR_Q, { country, language, first: 12, after: null, sortBy: 'POPULAR', filter: { objectTypes: ['MOVIE', 'SHOW'], searchQuery: f.nome, excludeIrrelevantTitles: false } }, 3);
        for (const e of d.popularTitles.edges) { const m = toMeta(e.node); if (m && m.id === id) return m; }
    }
    return null;
}
// o que o JustWatch não tem («Wicked Tuna», «MegaStructures»): a ficha do Cinemeta, com capa; o nome em português se a Wikidata o souber
async function noCinemeta(id, f) {
    for (const type of ['series', 'movie']) {
        const r = await fetch(`https://v3-cinemeta.strem.io/meta/${type}/${id}.json`, { headers: { 'user-agent': UA } });
        if (!r.ok) continue;
        const m = (await r.json().catch(() => ({}))).meta;
        if (!m || !m.name || !m.poster) continue;
        const capa = await fetch(m.poster, { method: 'HEAD' }).catch(() => null), ano = Number(String(m.releaseInfo || m.year || f.ano || '').slice(0, 4)) || 0;
        if (!capa || !capa.ok || !ano) continue;
        return { id, type, name: f.pt || m.name, poster: m.poster, background: m.background, releaseInfo: String(ano), _year: ano, _en: m.name, _vt: 0, _g: [], _cm: 1 };
    }
    return null;
}

export function juntar(base, novos) {
    const k = m => String(m.en || m._en || m.name).toLowerCase().replace(/[^a-z0-9]+/g, '') + (m.releaseInfo || ''), ja = new Set(base.flatMap(m => [m.id, k(m)]));
    const l = novos.filter(m => !ja.has(m.id) && !ja.has(k(m))).sort((a, b) => (b._vt || 0) - (a._vt || 0)), out = [];
    // um dos de sempre, um dos novos (os mais votados primeiro), para os novos não ficarem todos no fim
    for (let i = 0; i < Math.max(base.length, l.length); i++) { if (base[i]) out.push(base[i]); if (l[i]) out.push(l[i]); }
    return out;
}

async function main() {
    const ensaio = process.argv.includes('--ensaio'), hoje = new Date().toISOString().slice(0, 10), cache = await json(CACHE, { v: 1, t: {} }), extra = await json('tools/marcas-extra.json', {}), fora = extra.fora || {};
    const desc = {}, br = {};
    // o que já está nos catálogos da app (nome e capa em português): daqui saem os que faltam na página da marca, sem os pedir a ninguém
    const casa = new Map();
    for (const f of ['disney-movie', 'disney-series', 'disney-movie-extra', 'disney-series-extra', 'disney-marvel-cronologia', ...['netflix', 'prime', 'hbo', 'appletv', 'paramount', 'cine'].flatMap(s => [`${s}-movie`, `${s}-series`])])
        for (const m of (await json(`data/${f}.json`, { metas: [] })).metas) if (!casa.has(m.id)) casa.set(m.id, m);
    for (const [marca, M] of Object.entries(MARCAS)) {
        const ids = new Map();
        const qids = await daWikipedia(M, extra.mais && extra.mais[marca]);
        for (const [k, v] of await fichas([...qids.keys()], 'item', qids)) ids.set(k, { ...v, w: 1 });
        const nw = ids.size, sq = new Set();
        for (const q of M.sparql) { for (const b of await sparql(q)) if (!ids.has(b.imdb.value)) sq.add(b.imdb.value); await sleep(400); }
        for (const [k, v] of await fichas([...sq], 'imdb')) ids.set(k, v);
        console.log(`${marca}: ${nw} da Wikipédia + ${ids.size - nw} da Wikidata`);
        const daqui = new Set((extra.ids && extra.ids[marca]) || []), base0 = (await json(`data/disney-${marca}.json`, { metas: [] })).metas, ja0 = new Set(base0.map(m => m.id));
        const base = base0.concat([...casa.values()].filter(m => daqui.has(m.id) && !ja0.has(m.id))), tem = new Set(base.map(m => m.id)), novos = [], sem = [];
        for (const [id, f] of ids) {
            if (tem.has(id) || (fora[marca] || []).some(x => x.toLowerCase() === f.nome.toLowerCase())) continue;
            const nosso = casa.get(id);
            let c = cache.t[id];
            // os que não se encontraram tentam-se de novo ao fim de 14 dias; os encontrados renovam-se ao fim de 45 (votos, capa)
            const dias = c ? (Date.parse(hoje) - Date.parse(c.d)) / 864e5 : 1e9;
            if (!c || dias >= (c.m ? 45 : 14) + Number(id.slice(-1))) {
                try { c = cache.t[id] = { d: hoje, m: await noJustWatch(id, f) || await noCinemeta(id, f) }; } catch (e) { console.warn('  JustWatch', id, e.message.slice(0, 80)); if (!c) continue; }
            }
            const nomes = [f.nome, c.m && c.m._en, c.m && c.m.name].map(x => String(x || '').toLowerCase());
            if ((fora[marca] || []).some(x => nomes.includes(x.toLowerCase())) || nomes.some(x => /^untitled /.test(x)) || (c.m && c.m._cm && c.m._year >= Number(hoje.slice(0, 4)) - (c.m.type === 'movie' ? 1 : 0))) continue;   // projetos anunciados ou cancelados
            if (c.m && c.m._cm && nosso) novos.push({ ...nosso, _vt: 0 });
            else if (c.m && (c.m._cm || !/metahub/.test(c.m.poster))) { novos.push(c.m); if (ensaio) c.m._w = f.w; } else sem.push(`${f.nome} (${f.ano})`);
        }
        const tudo = juntar(base, novos.filter(m => !m._year || m._year <= Number(hoje.slice(0, 4)) + 1));
        for (const m of novos) { if (m._desc) desc[m.id] = m._desc.trim(); if (m._br) br[m.id] = m._br.trim(); }
        console.log(`${marca}: ${base0.length} (+${base.length - base0.length} da casa) -> ${tudo.length}; sem capa ou fora do JustWatch: ${sem.length}`);
        if (ensaio) {
            const b = x => x.replace(/%/g, '%25').replace(/\n/g, '%0A'), nota = (t, l) => { for (let i = 0, p = '', k = 0; i <= l.length; i++) { if (i === l.length || (p + l[i]).length > 3600) { if (p) console.log(`::notice::${t} ${++k} ${b(p)}`); p = ''; } if (l[i]) p += l[i] + ' | '; } };
            const ord = novos.slice().sort((a, b) => b._vt - a._vt), f = m => `${m._en || m._orig || m.name}${m._w ? '' : '*'}${m._cm ? '^' : ''} (${m._year}${m.type === 'series' ? ' s' : ''} ${m._vt > 999 ? Math.round(m._vt / 1000) + 'k' : m._vt || 0})`;
            nota(marca + '-novos', ord.map(f)); nota(marca + '-sem', sem.slice(0, 160));
            continue;
        }
        const limpar = l => clean(l.map(m => ({ ...m })), true).map(({ _w, _cm, ...m }) => m);
        const grava = (n, l) => writeFile(`data/${n}.json`, JSON.stringify({ metas: limpar(l) }));
        await grava(`disney-${marca}`, tudo.slice(0, 700));
        for (const t of ['movie', 'series']) await grava(`disney-${marca}-${t}`, tudo.filter(m => m.type === t).slice(0, 500));
    }
    if (ensaio) return;
    await mkdir('data/cache', { recursive: true });
    await writeFile(CACHE, JSON.stringify(cache));
    // as sinopses e os nomes do Brasil dos novos, nos mesmos ficheiros de build-catalogs.mjs
    const porK = {};
    for (const id in desc) (porK[id.slice(-2)] = porK[id.slice(-2)] || {})[id] = desc[id];
    for (const k in porK) { const f = `data/desc/${k}.json`, d = await json(f, {}); for (const id in porK[k]) if (!d[id]) d[id] = porK[k][id]; await writeFile(f, JSON.stringify(d)); }
    const nb = await json('data/nomes-br.json', {});
    for (const id in br) if (!nb[id]) nb[id] = br[id];
    await writeFile('data/nomes-br.json', JSON.stringify(Object.fromEntries(Object.entries(nb).sort((a, b) => a[0] < b[0] ? -1 : 1))));
}

if (process.argv[1] && import.meta.url === pathToFileURL(process.argv[1]).href) main().catch(e => { console.error(e); process.exit(1); });
