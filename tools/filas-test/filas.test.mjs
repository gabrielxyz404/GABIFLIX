// As filas da Início dos serviços: nenhum título repetido na página (destaque e Top 10 incluídos), nada de filas curtas, ficheiros pequenos.
// Uso: node --test tools/filas-test/filas.test.mjs
import test from 'node:test';
import assert from 'node:assert';
import { readFile, stat } from 'node:fs/promises';
import { build, definitions } from '../build-filas.mjs';

const SERVICES = ['netflix', 'disney', 'prime', 'hbo', 'appletv', 'paramount', 'globoplay', 'clarovideo'];
const root = new URL('../../data/', import.meta.url);
const idsOf = page => (page.destaque ? [page.destaque.id] : []).concat(...page.filas.map(f => f.metas.map(m => m.id)));
const repeated = ids => [...new Set(ids.filter((id, i) => ids.indexOf(id) !== i))];

for (const svc of SERVICES) test(`data/${svc}-filas.json`, async () => {
    const file = new URL(`${svc}-filas.json`, root);
    const page = JSON.parse(await readFile(file, 'utf8'));
    assert.deepStrictEqual(repeated(idsOf(page)), [], 'ids repetidos na página');
    assert.ok(page.filas.length >= 8 && page.filas.length <= 20, `filas: ${page.filas.length}`);
    assert.strictEqual(new Set(page.filas.map(f => f.id)).size, page.filas.length, 'filas repetidas');
    for (const f of page.filas) {
        assert.ok(f.metas.length >= 8, `${f.id}: só ${f.metas.length}`);
        assert.ok(!/em alta|bombando/i.test(f.title), `título removido: ${f.title}`);
    }
    assert.ok((await stat(file)).size <= 120 * 1024, `ficheiro com ${(await stat(file)).size} bytes`);
});

// dados inventados: o gerador nunca repete, é determinístico e muda de dia para dia
function fakePool(n) {
    const make = (type, i) => ({ id: `tt${type === 'movie' ? 1 : 2}${String(i).padStart(6, '0')}`, type, name: `${type} ${i}`, poster: 'p', background: 'b', releaseInfo: String(1980 + i % 47), y: 1980 + i % 47,
        rt: 70 + i % 80, pc: [['US'], ['BR'], ['KR'], ['ES'], ['JP'], ['PT']][i % 6], sc: 5.6 + (i % 35) / 10, vt: 1000 + (i % 50) * 2000, ns: type === 'series' ? 1 + i % 5 : 0, g: [i % 18, (i * 7) % 18] });
    const movie = [], series = [];
    for (let i = 0; i < n; i++) { movie.push(make('movie', i)); series.push(make('series', i)); }
    return { movie, series, top: { movie: movie.slice(0, 20), series: series.slice(0, 20) }, added: movie.slice(30, 60).map(m => m.id) };
}

test('o gerador não repete, mesmo com marcas e catálogos pequenos', () => {
    for (const n of [40, 160, 2000]) {
        const pool = fakePool(n);
        const brands = [{ id: 'marca-x', title: 'X', metas: pool.movie.slice(0, 30) }];
        const page = build('teste', structuredClone(pool), { today: '2026-12-22', brands, oscars: new Set(pool.movie.map(m => m.id)) });
        assert.deepStrictEqual(repeated(idsOf(page)), []);
        assert.ok(page.filas.every(f => f.metas.length >= 8));
    }
});

test('determinístico no mesmo dia, diferente no dia seguinte', () => {
    const run = today => build('teste', fakePool(1500), { today });
    assert.deepStrictEqual(run('2026-12-22'), run('2026-12-22'));
    const first = p => p.filas.filter(f => !/^top10|novos/.test(f.id)).map(f => f.metas.slice(0, 4).map(m => m.id).join()).join('|');
    assert.notStrictEqual(first(run('2026-12-22')), first(run('2026-12-23')));
});

test('os géneros das filas existem', () => {
    for (const d of definitions(2026)) assert.ok(d.added || typeof d.is === 'function', d.id);
});
