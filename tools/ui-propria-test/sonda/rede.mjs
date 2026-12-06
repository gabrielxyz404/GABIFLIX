// Sonda de rede (CI): mede o Cinemeta real (catalogo por genero, ficha), a Wikipedia (REST e API em lote) e o JustWatch (creditos). So endpoints publicos, sem chaves.
const T = (u, o) => { const t0 = performance.now(); return fetch(u, o).then(async r => { const b = await r.text(); return { ms: Math.round(performance.now() - t0), status: r.status, bytes: b.length, cors: r.headers.get('access-control-allow-origin'), cache: r.headers.get('x-cache') || r.headers.get('cf-cache-status') || r.headers.get('age'), body: b }; }).catch(e => ({ ms: Math.round(performance.now() - t0), err: String(e).slice(0, 120) })); };
const show = (k, r) => console.log(k.padEnd(60), r.err ? 'ERRO ' + r.err : `${r.status} ${r.ms}ms ${r.bytes}B cors=${r.cors} cache=${r.cache}`);
const CM = 'https://v3-cinemeta.strem.io';
for (const rep of [1, 2]) {
  for (const g of ['Action', 'Drama', 'Sci-Fi', 'Sport', 'Adventure']) { const r = await T(`${CM}/catalog/movie/top/genre=${g}.json`); show(`cinemeta catalog ${g} #${rep}`, r); if (rep === 1 && g === 'Action' && r.body) { const j = JSON.parse(r.body); console.log('  metas', j.metas.length, 'chaves', Object.keys(j.metas[0]).join(','), 'amostra', JSON.stringify(j.metas[0]).slice(0, 500)); } }
}
const par = performance.now(); const rs = await Promise.all(['Action', 'Drama', 'Sci-Fi', 'Sport', 'Adventure'].map(g => T(`${CM}/catalog/movie/top/genre=${g}.json`))); console.log('5 generos em paralelo (aquecido):', Math.round(performance.now() - par), 'ms');
const m = await T(`${CM}/meta/movie/tt0433035.json`); show('cinemeta meta tt0433035', m);
if (m.body) { const j = JSON.parse(m.body).meta; console.log('  chaves meta:', Object.keys(j).join(',')); console.log('  app_extras:', j.app_extras ? JSON.stringify(j.app_extras).slice(0, 600) : 'AUSENTE'); console.log('  cast:', JSON.stringify(j.cast), 'director:', JSON.stringify(j.director), 'genres:', JSON.stringify(j.genres)); console.log('  links Cast:', JSON.stringify((j.links || []).filter(x => x.category === 'Cast').slice(0, 2))); }
for (const n of ['Hugh_Jackman', 'Evangeline_Lilly', 'Dakota_Goyo', 'Shawn_Levy']) { const r = await T(`https://en.wikipedia.org/api/rest_v1/page/summary/${n}`); show('wikipedia rest ' + n, r); if (r.body) { const j = JSON.parse(r.body); console.log('  ', j.type, '|', j.description, '|', j.thumbnail && j.thumbnail.source); } }
const names = ['Hugh Jackman', 'Evangeline Lilly', 'Dakota Goyo', 'Anthony Mackie', 'Shawn Levy', 'Kevin Durand', 'Jackie Moore', 'Ator Um'];
const ql = `https://en.wikipedia.org/w/api.php?action=query&format=json&origin=*&redirects=1&prop=pageimages|description|pageprops&ppprop=disambiguation&piprop=thumbnail&pithumbsize=185&titles=${encodeURIComponent(names.join('|'))}`;
const wb = await T(ql); show('wikipedia action batch (8 nomes)', wb); if (wb.body) { const j = JSON.parse(wb.body); Object.values(j.query.pages).forEach(p => console.log('  ', p.title, '|', p.description, '|', p.pageprops ? 'disamb' : '', '|', p.thumbnail && p.thumbnail.source)); console.log('  redirects', JSON.stringify(j.query.redirects || []), 'normalized', JSON.stringify(j.query.normalized || [])); }
const img = await T('https://upload.wikimedia.org/wikipedia/commons/thumb/a/a0/Hugh_Jackman_by_Gage_Skidmore.jpg/185px-Hugh_Jackman_by_Gage_Skidmore.jpg'); show('upload.wikimedia thumb', img);
// JustWatch: creditos com foto?
const JW = 'https://apis.justwatch.com/graphql';
async function jw(query, variables) { const r = await T(JW, { method: 'POST', headers: { 'content-type': 'application/json', 'user-agent': 'Mozilla/5.0 catalog builder' }, body: JSON.stringify({ query, variables }) }); show('justwatch', r); return r.body; }
console.log((await jw(`{ __type(name:"Credit") { fields { name type { name kind ofType { name } } } } }`, {})) || '');
console.log((await jw(`{ __type(name:"Person") { fields { name } } }`, {})) || '');
console.log(((await jw(`query($c:Country!,$l:Language!){ popularTitles(country:$c, first:1, filter:{searchQuery:"Real Steel", objectTypes:[MOVIE]}){ edges{ node{ content(country:$c,language:$l){ title externalIds{imdbId} credits{ role name characterName personId } } } } } }`, { c: 'PT', l: 'pt' })) || '').slice(0, 1500));
