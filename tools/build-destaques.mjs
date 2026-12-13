// Destaques da Início: data/destaques.json, um objeto { <serviço>: <título> } com o primeiro título em alta de cada <serviço>-home.json que tem imagem.
// É o mesmo critério de FP.data.trend (ui/js/data.js): top10, depois filmes, depois séries; o título precisa de nome e de fundo (ou de um código tt...).
// A Início escolhe os destaques por aqui (cerca de 2 kB) em vez de descarregar 2 a 5 ficheiros *-home.json de 70 kB; sem este ficheiro usa os *-home.json como antes.
// Uso: node tools/build-destaques.mjs   (roda no GitHub Actions depois de build-catalogs.mjs; sem dependências; serviços novos entram sozinhos)
import { readdir, readFile, writeFile } from 'node:fs/promises';

const DIR = 'data';
const files = (await readdir(DIR)).filter(f => /-home\.json$/.test(f)).sort();
const out = {};
for (const f of files) {
    try {
        const h = JSON.parse(await readFile(`${DIR}/${f}`, 'utf8'));
        const list = [].concat(h.top10 || [], h.movie || [], h.series || []);
        const m = list.find(x => x && x.id && x.name && (x.background || /^tt/.test(x.id)));
        if (m) out[f.replace(/-home\.json$/, '')] = m;
    } catch (e) { console.warn('ignorado', f, e.message); }
}
await writeFile(`${DIR}/destaques.json`, JSON.stringify(out));
console.log(`data/destaques.json: ${Object.keys(out).length} serviços`);
