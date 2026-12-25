// Filas da Início de cada serviço: data/<serviço>-filas.json = { destaque, filas: [{ id, title, a?, metas }] }.
// Regra: cada título aparece no máximo UMA vez na página (destaque e Top 10 incluídos). As filas com menos candidatos escolhem primeiro, à vez.
// Cada fila tira de um conjunto maior (até POOL_MAX) com uma ordem que muda todos os dias (semente = data + serviço + fila), a favor dos mais populares.
// Corre depois de build-catalogs.mjs (que deixa os candidatos em .filas-pool/) e de validar-imdb.mjs. Sem rede, sem dependências.
import { readFile, writeFile } from 'node:fs/promises';
import { pathToFileURL } from 'node:url';
import { GENRE_IDS } from './build-catalogs.mjs';

const SERVICES = ['netflix', 'disney', 'prime', 'hbo', 'appletv', 'paramount', 'globoplay', 'clarovideo'];
const ROW = 24;          // títulos por fila
const ROW_MIN = 8;       // com menos do que isto a fila não aparece (nada de encher com repetidos)
const POOL_MAX = 100;    // candidatos por fila de onde sai a rotação do dia
const ROWS_MAX = 20;     // filas por página, Top 10 incluído
const BRANDS = [['Disney', 'disney'], ['Pixar', 'pixar'], ['Marvel', 'marvel'], ['Star Wars', 'starwars'], ['National Geographic', 'natgeo']];

// ---------- as filas, pela ordem em que aparecem (temas alternados). core = aparece sempre que houver títulos; as outras revezam-se de dia para dia ----------
const has = (m, ...codes) => codes.every(c => (m.g || []).includes(GENRE_IDS.indexOf(c)));
const from = (m, c) => (m.pc || []).includes(c);
const movie = m => m.type === 'movie', series = m => m.type === 'series';
const rated = m => movie(m) ? m.vt >= 20000 && m.sc >= 7 : m.vt >= 8000 && m.sc >= 7.3;
const local = c => m => from(m, c) && !from(m, 'US') && !from(m, 'GB');   // coproduções americanas não contam como «do país»

export function definitions(year) {
    return [
        { id: 'novos', title: 'Adicionados recentemente', core: true, added: true },
        { id: 'estreias', title: 'Estreias de {a}', a: year, core: true, is: m => m.y === year },
        { id: 'acao', title: 'Ação e aventura', core: true, is: m => has(m, 'act') },
        { id: 'melhores-filmes', title: 'Filmes mais bem avaliados', core: true, best: true, is: m => movie(m) && rated(m) },
        { id: 'maratona', title: 'Séries para maratonar', core: true, is: m => series(m) && m.ns >= 3 && !has(m, 'rly') && !has(m, 'doc') },
        { id: 'comedia', title: 'Comédia', core: true, is: m => has(m, 'cmy') },
        { id: 'br-filmes', title: 'Filmes brasileiros', core: true, is: m => movie(m) && local('BR')(m) },
        { id: 'suspense', title: 'Suspense e mistério', core: true, is: m => has(m, 'trl') },
        { id: 'curtos', title: 'Filmes até 90 minutos', is: m => movie(m) && m.rt >= 60 && m.rt <= 90 },
        { id: 'br-series', title: 'Séries brasileiras', core: true, is: m => series(m) && local('BR')(m) },
        { id: 'familia', title: 'Para ver em família', core: true, is: m => has(m, 'fml') && !has(m, 'hrr') },
        { id: 'oscares', title: 'Vencedores de Óscares', oscar: true, is: movie },
        { id: 'ficcao', title: 'Ficção científica', is: m => has(m, 'scf') },
        { id: 'crimes-reais', title: 'Crimes reais', is: m => has(m, 'doc', 'crm') },
        { id: 'melhores-series', title: 'Séries mais bem avaliadas', core: true, best: true, is: m => series(m) && rated(m) },
        { id: 'drama', title: 'Drama', core: true, is: m => has(m, 'drm') },
        { id: 'terror', title: 'Terror', is: m => has(m, 'hrr') },
        { id: 'comedias-romanticas', title: 'Comédias românticas', is: m => has(m, 'cmy', 'rma') },
        { id: 'coreia', title: 'Séries coreanas', is: m => series(m) && local('KR')(m) && !has(m, 'ani') },
        { id: 'anos-80-90', title: 'Clássicos dos anos 80 e 90', best: true, is: m => movie(m) && m.y >= 1980 && m.y <= 1999 && m.vt >= 5000 },
        { id: 'crime', title: 'Crime', is: m => has(m, 'crm') && !has(m, 'doc') },
        { id: 'anime', title: 'Anime', is: m => has(m, 'ani') && from(m, 'JP') },
        { id: 'uma-temporada', title: 'Séries de uma temporada', is: m => series(m) && m.ns === 1 && m.y < year && !has(m, 'rly') },
        { id: 'romance', title: 'Romance', is: m => has(m, 'rma') },
        { id: 'anos-2000', title: 'Anos 2000', is: m => m.y >= 2000 && m.y <= 2009 },
        { id: 'espanholas', title: 'Séries espanholas', is: m => series(m) && local('ES')(m) },
        { id: 'animacao', title: 'Animação', is: m => has(m, 'ani') && !from(m, 'JP') },
        { id: 'portugal', title: 'Feito em Portugal', is: m => local('PT')(m) },
        { id: 'documentarios', title: 'Documentários', is: m => has(m, 'doc') && !has(m, 'crm') },
        { id: 'turcas', title: 'Séries turcas', is: m => series(m) && local('TR')(m) },
        { id: 'reality', title: 'Reality shows', is: m => has(m, 'rly') }
    ];
}

// ---------- rotação determinística ----------
export function hash(s) {   // FNV-1a, depois baralhado: 0 < x < 1
    let h = 2166136261;
    for (let i = 0; i < s.length; i++) { h ^= s.charCodeAt(i); h = Math.imul(h, 16777619); }
    h ^= h >>> 15; h = Math.imul(h, 2246822507); h ^= h >>> 13; h = Math.imul(h, 3266489909); h ^= h >>> 16;
    return ((h >>> 0) + 0.5) / 4294967296;
}
// amostragem pesada sem reposição: os primeiros da lista (os melhores) têm mais peso, mas todos podem subir
function rotate(list, seed) {
    const n = list.length;
    return list.map((m, i) => ({ m, k: -Math.log(hash(seed + '|' + m.id)) / Math.pow((n - i) / n + 0.08, 2) })).sort((a, b) => a.k - b.k).map(x => x.m);
}

const titleKey = m => String(m.name || '').toLowerCase() + '|' + (m.releaseInfo || '');

/**
 * pool = { movie, series (por ordem de popularidade), top: { movie, series }, added: [ids] }; brands = [{ id, title, metas }] (Disney);
 * oscars = Set de ids; today = 'AAAA-MM-DD'. Devolve { destaque, filas }.
 */
export function build(svc, pool, { today, brands = [], oscars = new Set() }) {
    const year = Number(today.slice(0, 4)), seed = today + '|' + svc + '|';
    const all = [], byId = new Map();
    // popularidade: a posição na lista do seu tipo (filmes e séries intercalados); a nota dá um empurrão
    const len = Math.max(pool.movie.length, pool.series.length);
    for (let i = 0; i < len; i++) for (const m of [pool.movie[i], pool.series[i]]) if (m && !byId.has(m.id)) {
        byId.set(m.id, m);
        m._pop = 1 - i / len + (m.vt >= 500 ? (m.sc - 6.3) * 0.12 : -0.15);
        m._best = (m.vt * m.sc + 10000 * 6.5) / (m.vt + 10000);
        all.push(m);
    }
    const popular = all.slice().sort((a, b) => b._pop - a._pop);

    const used = new Set();
    const free = m => !used.has(m.id) && !used.has(titleKey(m));
    const take = m => { used.add(m.id); used.add(titleKey(m)); };
    const out = (m, background) => {
        // produção brasileira: o nome original já é o português (o JustWatch às vezes dá o nome em inglês)
        const r = { id: m.id, type: m.type, name: m.orig && local('BR')(m) ? m.orig : m.name, poster: m.poster };
        if (m.releaseInfo) r.releaseInfo = m.releaseInfo;
        if (m.en) r.en = m.en;
        if (background && m.background) r.background = m.background;
        return r;
    };

    // 1) Top 10 do dia (filmes e séries); sem ranking, os mais vistos do momento
    const tops = [];
    for (const [type, title] of [['movie', 'Top 10 filmes hoje'], ['series', 'Top 10 séries hoje']]) {
        const chart = ((pool.top && pool.top[type]) || []).map(m => byId.get(m.id) || m);
        const list = [];
        for (const m of chart.concat(pool[type])) {
            if (list.length >= 10) break;
            if (m.type === type && m.poster && free(m)) { take(m); list.push(m); }
        }
        if (list.length >= ROW_MIN) tops.push({ id: 'top10-' + type, title, top10: true, metas: list.map((m, i) => out(m, i < (type === 'movie' ? 6 : 1))) });   // o destaque roda pelos primeiros do Top 10: sem a foto daqui, a app pedia a de 800 KB de outro sítio
    }

    // 2) destaque do topo: um título popular e bem visto, fora de todas as filas
    let destaque = null;
    const stars = popular.filter(m => free(m) && m.background && m.sc >= 6.5 && m.vt >= 5000).slice(0, 30);
    if (stars.length) {
        const m = rotate(stars, seed + 'destaque')[0];
        take(m);
        destaque = out(m, true);
        if (m.g) destaque.g = m.g;
    }

    // 3) candidatos de cada fila
    const candidates = d => {
        if (d.added) return (pool.added || []).map(id => byId.get(id)).filter(Boolean);
        let l = popular.filter(m => d.is(m) && (!d.oscar || oscars.has(m.id)) && (m.sc >= 5.5 || m.vt < 1000));
        if (d.best) l.sort((a, b) => b._best - a._best);
        return l;
    };
    const rows = [];
    brands.forEach((b, i) => rows.push({ id: b.id, title: b.title, brand: true, order: i, all: b.metas }));
    definitions(year).forEach((d, i) => rows.push(Object.assign({}, d, { order: 10 + i, all: candidates(d) })));
    for (const r of rows) {
        r.all = r.all.filter(free);
        r.draw = r.added ? r.all : rotate(r.all.slice(0, POOL_MAX), seed + r.id);
    }

    // 4) escolha das filas do dia e distribuição: as marcas primeiro, depois à vez, começando pelas filas com menos candidatos
    const room = ROWS_MAX - tops.length;
    const viable = rows.filter(r => r.all.length >= ROW_MIN);
    const fixed = viable.filter(r => r.brand || r.core);
    const extra = viable.filter(r => !r.brand && !r.core).sort((a, b) => hash(seed + 'fila|' + a.id) - hash(seed + 'fila|' + b.id));
    const dropped = new Set();
    let chosen;
    for (;;) {
        chosen = fixed.concat(extra).filter(r => !dropped.has(r.id)).slice(0, room);
        const taken = new Set(used);
        const isFree = m => !taken.has(m.id) && !taken.has(titleKey(m));
        const grab = r => {
            while (r.at < r.draw.length) {
                const m = r.draw[r.at++];
                if (isFree(m)) { taken.add(m.id); taken.add(titleKey(m)); r.picked.push(m); return true; }
            }
            return false;
        };
        for (const r of chosen) { r.picked = []; r.at = 0; }
        for (const r of chosen.filter(r => r.brand)) while (r.picked.length < ROW && grab(r));
        const others = chosen.filter(r => !r.brand).sort((a, b) => a.all.length - b.all.length || a.order - b.order);
        for (let i = 0; i < ROW; i++) for (const r of others) if (r.picked.length === i) grab(r);
        const short = chosen.filter(r => r.picked.length < ROW_MIN).sort((a, b) => a.picked.length - b.picked.length)[0];
        if (!short) break;
        dropped.add(short.id);
    }
    chosen.sort((a, b) => a.order - b.order);
    const filas = tops.concat(chosen.map(r => {
        const f = { id: r.id, title: r.title };
        if (r.a) f.a = r.a;
        f.metas = r.picked.map(m => out(m));
        return f;
    }));
    return { destaque, filas };
}

const readJson = async (file, or) => { try { return JSON.parse(await readFile(file, 'utf8')); } catch (e) { if (or !== undefined) return or; throw e; } };

// os mesmos acertos de ids do validar-imdb.mjs (os candidatos não passam por ele)
function fixer(cache) {
    return list => {
        const seen = new Set(), out = [];
        for (const m of list) {
            const c = cache[m.id];
            if (c && c.bad && !c.to) continue;
            const id = c && c.bad ? c.to : m.id;
            const t = (cache[id] && cache[id].t) || (c && c.t) || m.type;
            if (!seen.has(id)) { seen.add(id); out.push(Object.assign({}, m, { id, type: t })); }
        }
        return out;
    };
}

async function main() {
    const today = new Date().toISOString().slice(0, 10);
    const cache = await readJson('data/imdb-cache.json', {});
    const fix = fixer(cache);
    const oscars = new Set(await readJson('.filas-pool/oscars.json', []));
    for (const svc of SERVICES) {
        const pool = await readJson(`.filas-pool/${svc}.json`, null);
        if (!pool) { console.warn(`${svc}: sem candidatos, fica o ficheiro anterior`); continue; }
        pool.movie = fix(pool.movie).filter(m => m.type === 'movie');
        pool.series = fix(pool.series).filter(m => m.type === 'series');
        for (const t of ['movie', 'series']) pool.top[t] = fix(pool.top[t] || []);
        pool.added = (pool.added || []).map(id => (cache[id] && cache[id].bad ? cache[id].to : id)).filter(Boolean);
        // Netflix: o Top 10 já gravado (o mesmo que as apps antigas mostram)
        if (svc === 'netflix') for (const t of ['movie', 'series']) pool.top[t] = (await readJson(`data/netflix-top10-br-${t}.json`, { metas: pool.top[t] })).metas;
        const brands = [];
        if (svc === 'disney') for (const [title, id] of BRANDS) brands.push({ id: 'marca-' + id, title, metas: (await readJson(`data/disney-${id}.json`, { metas: [] })).metas });
        const page = build(svc, pool, { today, brands, oscars });
        if (!page.filas.length) { console.warn(`${svc}: sem filas, fica o ficheiro anterior`); continue; }
        const text = JSON.stringify(page);
        await writeFile(`data/${svc}-filas.json`, text);
        console.log(`  data/${svc}-filas.json: ${page.filas.length} filas, ${page.filas.reduce((n, f) => n + f.metas.length, 0)} títulos, ${Math.round(Buffer.byteLength(text) / 1024)} KB (${page.filas.map(f => f.id + ':' + f.metas.length).join(' ')})`);
    }
}

if (process.argv[1] && import.meta.url === pathToFileURL(process.argv[1]).href) main().catch(e => { console.error(e); process.exit(1); });
