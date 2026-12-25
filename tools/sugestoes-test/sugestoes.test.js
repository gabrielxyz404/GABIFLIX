// node --test tools/sugestoes-test/sugestoes.test.js
const test = require('node:test'), assert = require('node:assert'), R = require('../../ui/js/sugestoes-regra.js');
const cands = []; for (let i = 0; i < 300; i++) cands.push({ id: 'tt' + i, type: i % 3 ? 'movie' : 'series', name: 'T' + i, n: 7 + (i % 10) / 10, g: i % 4 === 0 ? [9, 15] : i % 4 === 1 ? [2, 12] : i % 4 === 2 ? [0, 13] : [5], d: ['Dir ' + (i % 40)], c: ['Ator ' + (i % 60)] });
const terror = [{ id: 's1', type: 'movie', name: 'Visto A', kind: 'seen', g: [9, 15], d: [], c: [] }, { id: 's2', type: 'movie', name: 'Guardado B', kind: 'later', g: [9], d: [], c: [] }];
const q = (o) => Object.assign({ cands, sementes: terror, fora: [], perfil: 'p1', dia: '2026-12-26' }, o), ids = (l) => l.map(x => x.m.id);
test('cinco por dia, sem repetidos, e iguais em todos os aparelhos', () => { const a = ids(R.escolhe(q())); assert.equal(new Set(a).size, 5); assert.deepEqual(a, ids(R.escolhe(q()))); });
test('todos os dias mudam: num ciclo de 12 dias nenhum se repete', () => { let ini = '2027-01-10'; while (Math.floor(Date.parse(ini + 'T12:00:00Z') / 864e5) % 12) ini = R.diaMenos(ini, 1); const v = []; for (let d = 0; d < 12; d++) v.push(...ids(R.escolhe(q({ dia: R.diaMenos(ini, -d) })))); assert.equal(new Set(v).size, 60); });
test('nunca os mesmos cinco em dias seguidos', () => { for (let d = 0; d < 40; d++) { const a = ids(R.escolhe(q({ dia: R.diaMenos('2027-03-01', d) }))), b = ids(R.escolhe(q({ dia: R.diaMenos('2027-03-01', d + 1) }))); assert.ok(a.filter(x => b.includes(x)).length <= 2); } });
test('segue o gosto: quem vê terror recebe sobretudo terror', () => { let t = 0, n = 0; for (let d = 0; d < 20; d++) for (const x of R.escolhe(q({ dia: R.diaMenos('2027-02-01', d) }))) { n++; if (x.m.g.includes(9)) t++; } assert.ok(t / n > 0.4, t + '/' + n); });
test('perfis diferentes, sugestões diferentes', () => { const c = [{ id: 's9', type: 'movie', name: 'Comédia', kind: 'seen', g: [2, 12], d: [], c: [] }]; assert.notDeepEqual(ids(R.escolhe(q())), ids(R.escolhe(q({ sementes: c, perfil: 'p2' })))); });
test('nunca sugere o que já viu ou guardou', () => { const fora = cands.slice(0, 250).map(m => m.id); for (const id of ids(R.escolhe(q({ fora })))) assert.ok(!fora.includes(id)); });
test('explica porquê, e só quando é verdade', () => { assert.equal(R.porque(terror, cands[0]).name, 'Visto A'); assert.equal(R.porque(terror, cands[1]), null); });
test('no máximo três do mesmo género principal', () => { const c = {}; for (const x of R.escolhe(q())) c[x.m.g[0]] = (c[x.m.g[0]] || 0) + 1; assert.ok(Math.max(...Object.values(c)) <= 3); });
test('perfil novo: também há cinco', () => assert.equal(R.escolhe(q({ sementes: [] })).length, 5));
test('poucos títulos: não rebenta', () => assert.equal(R.escolhe(q({ cands: cands.slice(0, 3) })).length, 3));
test('todos os dias há filmes e séries, mesmo para quem só viu filmes', () => { for (let d = 0; d < 40; d++) { const t = R.escolhe(q({ dia: R.diaMenos('2027-02-01', d) })).map(x => x.m.type), n = t.filter(x => x === 'series').length; assert.ok(n >= 2 && n <= 3, t.join()); } });
