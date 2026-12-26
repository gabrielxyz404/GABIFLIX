// node --test tools/pesquisa-test/pesquisa.test.js
const test = require('node:test'), assert = require('node:assert'), fs = require('fs'), { corre, norm } = require('./gerar-casos.js'), R = require('../../ui/js/pesquisa-regra.js');
const d = JSON.parse(fs.readFileSync(__dirname + '/dados.json', 'utf8')), ids = q => corre(d, [q])[0].ids;
test('os casos guardados (os mesmos da TV)', () => assert.deepStrictEqual(corre(d, d.q), JSON.parse(fs.readFileSync(__dirname + '/casos.json', 'utf8')).casos));
for (const l of d.iguais) test('iguais em qualquer língua: ' + l.join(' = '), () => { const a = ids(l[0]); assert.ok(a.length > 0); for (const q of l) assert.deepStrictEqual(ids(q), a, q); });
test('nomes curtos e parecidos não se trocam', () => { assert.deepStrictEqual(ids('dart'), []); assert.strictEqual(corre(d, ['zzzzzzzzz'])[0].como, ''); });
test('distância com troca de letras', () => { assert.strictEqual(R.dist('homem', 'ohmem', 2), 1); assert.strictEqual(R.dist('abc', 'xyz', 1), 2); assert.strictEqual(norm('Homem-Aranha: Ação'), 'homem aranha acao'); });
