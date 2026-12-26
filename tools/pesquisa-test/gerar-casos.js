// node tools/pesquisa-test/gerar-casos.js: escreve casos.json com o que ui/js/pesquisa-regra.js dá; os testes do JavaScript e do Java têm de dar o mesmo
const R = require('../../ui/js/pesquisa-regra.js'), fs = require('fs'), F = __dirname + '/casos.json';
const norm = s => String(s || '').normalize('NFD').replace(/[̀-ͯ]/g, '').toLowerCase().replace(/[^\p{L}\p{N}]+/gu, ' ').trim();
const monta = d => d.t.map(r => { const pt = norm(r[2]), en = norm(r[5]), br = norm(r[6]), x = d.n[r[0]]; return { id: r[0], ns: [pt, en, br], n: ' ' + pt + ' ' + (en ? en + ' ' : '') + (br ? br + ' ' : ''), x: x ? '|' + x + '|' : '' }; });
const corre = (d, qs) => { const idx = monta(d), G = R.grupos(d.g); return qs.map(q => { const T = R.termos(norm(q), idx, G); return { q, como: T.como, local: T.local, solto: T.solto, fora: T.fora, ids: R.procurar(idx, T, 60).map(e => e.id) }; }); };
module.exports = { norm, monta, corre };
if (require.main === module) {
    const d = JSON.parse(fs.readFileSync(__dirname + '/dados.json', 'utf8'));
    fs.writeFileSync(F, JSON.stringify({ casos: corre(d, d.q) }, null, 0) + '\n');
}
