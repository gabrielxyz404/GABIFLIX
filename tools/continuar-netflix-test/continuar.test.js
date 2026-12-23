// Provas das regras do «Continuar a ver» em JavaScript (ui/js/continuar.js) sobre os casos partilhados com a JVM (casos.json). Uso: node continuar.test.js
const fs = require('fs'), path = require('path');
global.FP = { t: (s, v) => s.replace(/\{(\w+)\}/g, (m, k) => v && v[k] !== undefined ? v[k] : m) };   // o tradutor da app, em português
const C = require('../../ui/js/continuar.js');
const casos = JSON.parse(fs.readFileSync(path.join(__dirname, 'casos.json'), 'utf8'));
let falhas = 0, n = 0;
function ok(nome, cond, info) { n++; if (!cond) { falhas++; console.log('FALHA', nome, info === undefined ? '' : JSON.stringify(info)); } else console.log('OK   ', nome); }

function videos(spec, sid) {
  if (!spec) return null;
  return spec.map(s => { const [se, rest] = s.split(':'); const [ep, data] = rest.split('@'); return { id: `${sid}:${se}:${ep}`, season: +se, episode: +ep, released: data ? data + 'T00:00:00.000Z' : '2020-01-01T00:00:00.000Z', name: 'Episódio ' + ep }; });
}
casos.guardado.forEach(c => ok('guardado: ' + c.nome, C.isDone(c.estado, c.filme) === c.esperado, c));
casos.acabado.forEach(c => ok('acabado: ' + c.nome, C.isFinished(c.off, c.dur, c.filme) === c.esperado, c));
casos.planos.forEach(c => {
  const v = videos(c.videos, casos.seriesId), w = c.vistos ? Object.fromEntries(c.vistos.map(s => { const [a, b] = s.split(':'); return [`${casos.seriesId}:${a}:${b}`, 1]; })) : null;
  const p = C.plan(c.tipo === 'movie' ? 'movie' : 'series', c.tipo === 'movie' ? 'tt9' : casos.seriesId, c.estado, v, w, c.hoje);
  const e = c.esperado;
  ok('plano: ' + c.nome, p.kind === e.tipo && p.videoId === (e.video === undefined ? null : e.video) && p.startMs === e.inicio && p.advancedFrom === (e.de === undefined ? null : e.de), { got: p, want: e });
});
casos.cartoes.forEach(c => {
  const v = videos(c.videos, casos.seriesId), tipo = c.tipo === 'movie' ? 'movie' : 'series';
  const p = C.plan(tipo, tipo === 'movie' ? 'tt9' : casos.seriesId, c.estado, v, null, c.hoje), k = C.card(tipo, c.estado, p, v), e = c.esperado;
  ok('cartão: ' + c.nome, k.line2 === e.linha2 && k.badge === e.selo && k.pct === e.pct && k.leftMin === e.faltam, { got: k, want: e });
});
// etiquetas
ok('etiqueta T1 E2', C.episodeTag('tt1:1:2') === 'T1 E2');
ok('etiqueta de filme vazia', C.episodeTag('tt1') === '');
ok('nome do episódio', C.episodeName([{ id: 'tt1:1:2', name: 'O Piloto' }], 'tt1:1:2') === 'O Piloto');
// fontes: o episódio seguinte com a «mesma» fonte (mesmo addon, qualidade e grupo)
const cur = C.srcOf('Torrentio', 'Torrentio [RD+] 1080p', 'Serie.S01E01.1080p.WEB-DL.x265-GRP\n💾 1.4 GB', 'https://x/1');
const same = C.srcOf('Torrentio', 'Torrentio [RD+] 1080p', 'Serie.S01E02.1080p.WEB-DL.x265-GRP\n💾 1.5 GB', 'https://x/2');
const other = C.srcOf('Torrentio', 'Torrentio [RD+] 1080p', 'Serie.S01E02.1080p.WEB-DL.x265-OUTRO\n💾 9 GB', 'https://x/3');
const k4 = C.srcOf('Torrentio', 'Torrentio [RD+] 4k', 'Serie.S01E02.2160p.WEB-DL.x265-GRP\n💾 9 GB', 'https://x/4');
const diffAddon = C.srcOf('Outro', 'Outro [RD+] 1080p', 'Serie.S01E02.1080p.WEB-DL.x265-GRP\n💾 1.5 GB', 'https://x/5');
ok('fonte igual: escolhe o mesmo grupo', C.matchNext(cur, [other, k4, diffAddon, same]) === same);
ok('fonte igual: nenhuma de outro addon/qualidade', C.matchNext(cur, [k4, diffAddon]) === null);
ok('fonte igual: lista vazia', C.matchNext(cur, []) === null);
console.log(`${n - falhas}/${n}`);
process.exit(falhas ? 1 : 0);
