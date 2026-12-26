// node tools/sugestoes-test/gerar-casos.js: escreve casos.json com o que ui/js/sugestoes-regra.js escolhe; os testes do JavaScript e do Java têm de dar o mesmo
const R = require('../../ui/js/sugestoes-regra.js'), fs = require('fs');
const h = (s, n) => Math.floor(R.hash(s) * n), cands = [];
for (let i = 0; i < 260; i++) cands.push({ id: 'tt' + (1000 + i), type: h('t' + i, 3) ? 'movie' : 'series', name: 'Título ' + i, n: 6 + h('n' + i, 30) / 10, g: [...new Set([h('a' + i, 18), h('b' + i, 18), h('c' + i, 18)])].slice(0, 1 + h('k' + i, 3)), d: ['Dir ' + h('d' + i, 60)], c: ['Ator ' + h('e' + i, 80), 'Atriz ' + h('f' + i, 80)] });
const S = (i, kind) => ({ id: 's' + i, type: i % 2 ? 'movie' : 'series', name: 'Semente ' + i, kind, g: [h('sg' + i, 18), h('sh' + i, 18)], d: ['Dir ' + h('sd' + i, 60)], c: ['Ator ' + h('se' + i, 80)] });
const perfis = { vazio: [], terror: [S(1, 'seen'), S(2, 'later')], cheio: Array.from({ length: 24 }, (_, i) => S(i + 10, i % 3 ? 'seen' : 'later')) }, casos = [];
for (const p in perfis) for (const dia of ['2026-12-26', '2026-12-27', '2027-01-07', '2027-02-28']) { const fora = p === 'cheio' ? cands.slice(0, 40).map(m => m.id) : [];
    casos.push({ perfil: p, dia, fora, espera: R.escolhe({ cands, sementes: perfis[p], fora, perfil: p, dia }).map(x => [x.m.id, x.porque ? x.porque.name : null]) }); }
if (require.main === module) fs.writeFileSync(__dirname + '/casos.json', JSON.stringify({ cands, perfis, casos }) + '\n');
module.exports = casos;
