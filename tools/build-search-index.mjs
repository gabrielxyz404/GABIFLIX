// Índice de pesquisa local: um só arquivo (data/search-index.json) com todos os títulos de todos os catálogos, com o NOME EM PORTUGUÊS.
// O Cinemeta (a pesquisa de fábrica) só conhece nomes em inglês: "Homem-Aranha" ou "Ataque dos Titãs" não davam nada. A TV e os apps
// procuram aqui primeiro (sem internet extra) e só depois no Cinemeta.
// Uso: node tools/build-search-index.mjs   (roda no GitHub Actions depois de build-catalogs.mjs; sem dependências)
import { readdir, readFile, writeFile } from 'node:fs/promises';

const DIR = 'data';
const SKIP = /(-ids|info|nomes-br|pesquisa-nomes)\.json$/;
const files = (await readdir(DIR)).filter(f => f.endsWith('.json') && !SKIP.test(f));
// as listas "home" primeiro (são as mais populares): a ordem de entrada serve de desempate na pesquisa
files.sort((a, b) => (/-home\.json$/.test(a) ? 0 : 1) - (/-home\.json$/.test(b) ? 0 : 1) || a.localeCompare(b));

const byId = new Map();
function take(o) {
    if (Array.isArray(o)) { o.forEach(take); return; }
    if (!o || typeof o !== 'object') return;
    if (typeof o.id === 'string' && /^tt\d+$/.test(o.id) && typeof o.name === 'string' && o.name) {
        if (!byId.has(o.id)) byId.set(o.id, o);
        else { const b = byId.get(o.id); if (!b.poster && o.poster) b.poster = o.poster; if (!b.en && o.en) b.en = o.en; }
        return;
    }
    Object.values(o).forEach(take);
}
for (const f of files) {
    try { take(JSON.parse(await readFile(`${DIR}/${f}`, 'utf8'))); } catch (e) { console.warn('ignorado', f, e.message); }
}

// capa do JustWatch (a quase totalidade): guarda só o número; o app reconstrói o endereço
const JW = /^https:\/\/images\.justwatch\.com\/poster\/(\d+)\/s332\/img$/;
let br = {};
try { br = JSON.parse(await readFile(`${DIR}/nomes-br.json`, 'utf8')); } catch { /* sem o ficheiro, só os nomes de Portugal */ }
const rows = [];
for (const m of byId.values()) {
    const jw = JW.exec(m.poster || '');
    const year = String(m.releaseInfo || '').slice(0, 4);
    const row = [m.id, m.type === 'series' ? 's' : 'm', m.name, /^\d{4}$/.test(year) ? year : '', jw ? 'jw' + jw[1] : (m.poster || '')];
    if (m.en || br[m.id]) row.push(m.en || '');   // 6.º campo: nome internacional (inglês), só quando difere
    if (br[m.id]) row.push(br[m.id]);   // 7.º campo: o nome do Brasil, só para a pesquisa
    rows.push(row);
}
await writeFile(`${DIR}/search-index.json`, JSON.stringify({ v: 1, t: rows }));
console.log(`data/search-index.json: ${rows.length} títulos`);
