import { readFileSync, readdirSync, statSync } from 'node:fs';
import { GENRE_IDS } from '../build-catalogs.mjs';
const dir = process.argv[2]; let bad = 0;
const fail = m => { console.log('FALHA', m); bad++; };
const j = f => JSON.parse(readFileSync(dir + '/' + f, 'utf8'));
let withG = 0, total = 0, files = 0;
for (const f of readdirSync(dir).filter(f => f.endsWith('.json'))) {
    const d = j(f), isCat = /^(netflix|disney|prime|hbo|appletv|paramount|globoplay|clarovideo)-(movie|series)(-extra)?\.json$|^cine-(movie|series)\.json$/.test(f);
    const metas = d.metas || [];
    for (const m of metas) {
        if (!('g' in m)) { if (isCat) continue; else continue; }
        if (!isCat && !/^disney-|^cine-/.test(f)) fail(f + ' tem "g" e não devia');
        if (!Array.isArray(m.g) || !m.g.length || m.g.some(i => !Number.isInteger(i) || i < 0 || i >= GENRE_IDS.length)) fail(f + ' "g" inválido ' + JSON.stringify(m.g));
        if (m.g.some((x, i) => i && x <= m.g[i - 1])) fail(f + ' "g" por ordem e sem repetidos ' + JSON.stringify(m.g));
    }
    if (isCat) { files++; total += metas.length; withG += metas.filter(m => m.g).length; }
    if (/-home\.json$|top10/.test(f)) for (const k of ['top10', 'movie', 'series', 'brMovie', 'brSeries']) for (const m of d[k] || d.metas || []) if ('g' in m) fail(f + ' tem "g"');
}
if (!files) fail('nenhum catálogo encontrado');
if (!withG) fail('nenhum título com géneros');
console.log(`${files} catálogos, ${total} títulos, ${withG} com géneros (${Math.round(100 * withG / total)}%)`);
for (const f of ['netflix-movie.json', 'netflix-home.json', 'info.json', 'service-art.json']) { try { statSync(dir + '/' + f); } catch (e) { fail('falta ' + f); } }
const info = j('info.json'); if ((info.errors || []).length) console.log('erros no info:', info.errors.slice(0, 3));
const nm = j('netflix-movie.json').metas; console.log('amostra:', JSON.stringify(nm.slice(0, 4)));
console.log(bad ? 'FALHOU' : 'OK'); process.exit(bad ? 1 : 0);
