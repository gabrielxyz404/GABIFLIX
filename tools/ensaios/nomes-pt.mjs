// Ensaio (nunca publica): compara os dados gerados agora com os de antes. Escreve avisos no resumo do Actions.
import { readFile, readdir, stat } from 'node:fs/promises';
const J = async f => { try { return JSON.parse(await readFile(f, 'utf8')); } catch { return null; } };
const a = await J('/tmp/antes/search-index.json'), b = await J('data/search-index.json'), info = await J('data/info.json'), out = [];
const A = new Map(a.t.map(r => [r[0], r])); let mud = 0, vazio = 0, capa = 0, br = 0; const ex = [];
for (const r of b.t) { if (!r[2]) vazio++; if (r[6]) br++; const x = A.get(r[0]); if (!x) continue; if (x[4] !== r[4]) capa++; if (x[2] !== r[2]) { mud++; if (ex.length < 24 && mud % 60 === 0) ex.push(x[2] + ' → ' + r[2]); } }
out.push(`índice: antes ${a.t.length}, agora ${b.t.length}; nomes mudados ${mud}, capas mudadas ${capa}, vazios ${vazio}, com nome do Brasil ${br}`, 'erros: ' + JSON.stringify(info.errors).slice(0, 500));
for (const id of ['tt0099785', 'tt0095016', 'tt0170016', 'tt0317248', 'tt0386676']) { const r = b.t.find(x => x[0] === id); out.push(id + ' ' + JSON.stringify(r)); }
const small = [];
for (const f of (await readdir('/tmp/antes')).filter(f => f.endsWith('.json'))) { const x = (await stat('/tmp/antes/' + f)).size, y = await stat('data/' + f).then(s => s.size, () => 0); if (y < x * 0.85 || y > x * 1.25) small.push(f + ' ' + x + '→' + y); }
out.push('tamanhos fora do normal: ' + (small.join(', ') || 'nenhum'));
for (const f of ['netflix-top10-br-movie', 'netflix-top10-pt-series', 'disney-filas']) { const x = await J(`data/${f}.json`), l = x.metas || x.filas[0].metas; out.push(f + ': ' + l.slice(0, 10).map(m => m.name).join(', ')); }
const d = await J('data/destaques.json'); out.push('destaques: ' + JSON.stringify(d).slice(0, 700));
for (const l of out) console.log('::notice::' + l); console.log('::notice::' + ex.join('%0A'));
