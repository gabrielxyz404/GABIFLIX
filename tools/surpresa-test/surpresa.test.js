// A regra da «Surpresa» em JS (os mesmos casos que a JVM: SurpresaRegraTest). node tools/surpresa-test/surpresa.test.js
const test = require('node:test'), assert = require('node:assert');
const R = require('../../ui/js/surpresa-regra.js'), D = require('./casos.json');
for (const c of D.casos) test(c.nome, () => assert.deepStrictEqual(R.pick(c.q), c.espera));
test('já visto', () => { for (const [st, e] of D.vistos) assert.strictEqual(R.seen(st), e, JSON.stringify(st)); });
