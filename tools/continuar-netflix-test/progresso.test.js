// O selo de progresso das capas (C.seasonProgress) sobre os casos partilhados com a JVM (progresso-casos.json). Uso: node progresso.test.js
const assert = require('assert');
const C = require('../../ui/js/continuar.js');
const d = require('./progresso-casos.json');
for (const c of d.casos) {
    const p = C.seasonProgress(d.videos, Object.fromEntries(c.vistos.map((v) => [v, 1])), c.cur, d.hoje);
    assert.deepStrictEqual([p.season, p.seen, p.total], c.esperado, c.nome);
}
for (const c of d.sem) assert.strictEqual(C.seasonProgress(c.videos, {}, null, d.hoje), null);
console.log('progresso: ' + (d.casos.length + d.sem.length) + ' casos ok');
