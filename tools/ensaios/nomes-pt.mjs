// Ensaio (nunca publica): que nomes dá o JustWatch para Portugal? Escreve avisos no resumo do Actions.
const API = 'https://apis.justwatch.com/graphql';
const Q = `query S($q: String!, $f: TitleFilter) { popularTitles(country: BR, first: 100, filter: $f) { edges { node { objectType
  br: content(country: BR, language: "pt-BR") { title originalTitle externalIds { imdbId } posterUrl }
  pt: content(country: PT, language: "pt") { title shortDescription posterUrl }
  ptpt: content(country: PT, language: "pt-PT") { title }
  en: content(country: US, language: "en") { title } } } } }`.replace('$q: String!, ', '');
const r = async (f, q = Q) => { const x = await fetch(API, { method: 'POST', headers: { 'content-type': 'application/json' }, body: JSON.stringify({ query: q, variables: { f } }) }); const t = await x.text(); try { return JSON.parse(t); } catch { return { errors: [{ message: x.status + ' ' + t.slice(0, 200) }] }; } };
const out = [];
for (const q of ['Home Alone', 'The Grinch', 'Scary Movie', 'The Office', 'Black Knight', 'Die Hard', 'Spider-Man: Across the Spider-Verse', 'Interstellar', 'The Hangover', 'Fast & Furious', 'Margo', 'Frieren', 'Avatar: The Last Airbender']) {
    const d = await r({ searchQuery: q }); if (d.errors) { out.push(q + ' ERRO ' + JSON.stringify(d.errors).slice(0, 300)); continue; }
    const n = d.data.popularTitles.edges.slice(0, 2).map(e => e.node); for (const x of n) out.push([x.en && x.en.title, 'BR ' + x.br.title, 'PT ' + (x.pt && x.pt.title), 'pt-PT ' + (x.ptpt && x.ptpt.title), (x.pt && x.pt.posterUrl) === x.br.posterUrl ? 'mesma capa' : 'capa diferente'].join(' | '));
}
let tot = 0, dif = 0, igualEn = 0, vazio = 0; const ex = [];
for (const t of ['MOVIE', 'SHOW']) { const d = await r({ objectTypes: [t] }); if (d.errors) { out.push(JSON.stringify(d.errors).slice(0, 300)); continue; }
    for (const { node: x } of d.data.popularTitles.edges) { tot++; const p = x.pt && x.pt.title; if (!p) { vazio++; continue; } if (p !== x.br.title) { dif++; if (p === (x.en && x.en.title)) igualEn++; if (ex.length < 40) ex.push(x.br.title + ' → ' + p); } } }
out.push(`populares: ${tot}, diferentes ${dif}, dos quais iguais ao inglês ${igualEn}, sem nome ${vazio}`);
for (let i = 0; i < out.length; i += 9) console.log('::notice::' + out.slice(i, i + 9).join('%0A')); console.log('::notice::' + ex.slice(0, 20).join('%0A')); console.log('::notice::' + ex.slice(20).join('%0A'));
