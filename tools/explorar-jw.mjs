// ensaio: nomes de campos e filtros do JustWatch (não publica dados)
const API = 'https://apis.justwatch.com/graphql';
const sleep = ms => new Promise(r => setTimeout(r, ms));
async function q(label, query, variables, trim = 3000) {
    await sleep(900);
    try {
        const r = await fetch(API, { method: 'POST', headers: { 'content-type': 'application/json', 'user-agent': 'Mozilla/5.0 GabiFlix catalog builder' }, body: JSON.stringify({ query, variables }) });
        const t = await r.text();
        console.log('=== ' + label + ' [' + r.status + ']\n' + t.slice(0, trim));
        return JSON.parse(t);
    } catch (e) { console.log('=== ' + label + ' ERRO ' + e.message); return {}; }
}
const N = (extra) => `query N($filter: TitleFilter, $date: Date!) { newTitles(country: BR, date: $date, first: 100, filter: $filter, pageType: NEW) { totalCount pageInfo { hasNextPage endCursor } edges { ${extra} node { __typename ... on Movie { content(country: BR, language: "pt") { title externalIds { imdbId } } } ... on Season { show { content(country: BR, language: "pt") { title externalIds { imdbId } } } } } } } }`;
const all = ['nfx','dnp','prv','mxx','atp','pmp','gop','clv'];
const day = new Date(Date.now() - 864e5).toISOString().slice(0, 10);
await q('newOffer na aresta', N('newOffer(platform: WEB) { package { shortName } }'), { date: day, filter: { packages: all } }, 4000);
await q('sem newOffer todos', N(''), { date: day, filter: { packages: all } }, 600);
const sp = async (l, query) => { await sleep(1000); const r = await fetch('https://query.wikidata.org/sparql', { method: 'POST', headers: { 'content-type': 'application/x-www-form-urlencoded', accept: 'application/sparql-results+json', 'user-agent': 'GabiFlixCatalogBuilder/1.0 (https://github.com/gabrielxyz404/GABIFLIX)' }, body: 'format=json&query=' + encodeURIComponent(query) }); const t = await r.text(); try { const b = JSON.parse(t).results.bindings; console.log('=== ' + l, b.length, JSON.stringify(b.slice(0, 5))); } catch (e) { console.log('=== ' + l, r.status, t.slice(0, 300)); } };
await sp('oscar P31 Q19020', 'SELECT DISTINCT ?imdb WHERE { ?a wdt:P31 wd:Q19020 . ?f wdt:P166 ?a . ?f wdt:P345 ?imdb . FILTER(STRSTARTS(?imdb, "tt")) }');
await sp('oscar classe', 'SELECT DISTINCT ?c ?cl (COUNT(?f) AS ?n) WHERE { VALUES ?a { wd:Q102427 wd:Q103360 } ?a wdt:P31 ?c . ?c rdfs:label ?cl FILTER(LANG(?cl)="en") ?f wdt:P166 ?a } GROUP BY ?c ?cl');
await sp('portico P1027', 'SELECT DISTINCT ?imdb WHERE { ?a wdt:P1027 wd:Q212329 . ?f wdt:P166 ?a . ?f wdt:P345 ?imdb . FILTER(STRSTARTS(?imdb, "tt")) }');
