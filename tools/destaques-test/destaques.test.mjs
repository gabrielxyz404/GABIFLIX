// node --test tools/destaques-test/destaques.test.mjs
import test from 'node:test'; import assert from 'node:assert/strict'; import { pick, forget } from '../build-destaques.mjs';
const L = n => Array.from({ length: n }, (_, i) => ({ id: 'tt' + (i + 1), name: 'T' + (i + 1), background: 'b' }));
test('o 1.º do Top 10 não fica dois dias seguidos; em 14 dias nenhum se repete', () => {
    let past = {}; const seen = [];
    for (let d = 1; d <= 14; d++) { const t = `2026-12-${String(d).padStart(2, '0')}`; past = forget(past, t); const m = pick(L(20), past, t); past[m.id] = t; seen.push(m.id); }
    assert.equal(seen[0], 'tt1'); assert.equal(new Set(seen).size, 14);
});
test('no mesmo dia mantém-se, mesmo que o ranking mude', () => { const past = { tt3: '2026-12-23' }; assert.equal(pick(L(10), past, '2026-12-23').id, 'tt3'); });
test('com poucos títulos volta o que lá esteve há mais tempo', () => assert.equal(pick(L(3), { tt1: '2026-12-22', tt2: '2026-12-20', tt3: '2026-12-21' }, '2026-12-23').id, 'tt2'));
test('dois serviços não mostram o mesmo', () => assert.equal(pick(L(3), {}, '2026-12-23', new Set(['tt1'])).id, 'tt2'));
test('sem candidatos não há destaque', () => assert.equal(pick([{ id: 'x', name: 'sem imagem' }, null], {}, '2026-12-23'), null));
