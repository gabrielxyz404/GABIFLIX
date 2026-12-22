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
const NEW = `query N($filter: TitleFilter, $date: Date!) {
  newTitles(country: BR, date: $date, first: 40, filter: $filter, pageType: NEW) {
    totalCount
    edges { node {
      __typename
      ... on Movie { content(country: BR, language: "pt") { title externalIds { imdbId } } }
      ... on Season { content(country: BR, language: "pt") { title seasonNumber } show { content(country: BR, language: "pt") { title externalIds { imdbId } } } }
    } }
  }
}`;
for (const d of [0, 1, 3, 10, 30]) await q('newTitles -' + d, NEW, { date: new Date(Date.now() - d * 864e5).toISOString().slice(0, 10), filter: { packages: ['nfx'] } }, 2500);
const CH = `query C($filter: StreamingChartsFilter) { streamingCharts(country: BR, first: 30, filter: $filter) { edges { node { objectType content(country: BR, language: "pt") { title } } } } }`;
for (const ot of ['MOVIE', 'SHOW']) await q('chart clv ' + ot, CH, { filter: { category: 'DAILY_POPULARITY_SAME_CONTENT_TYPE', objectType: ot, packages: ['clv'] } }, 900);
await q('chart dnp 30', CH, { filter: { category: 'DAILY_POPULARITY_SAME_CONTENT_TYPE', objectType: 'MOVIE', packages: ['dnp'] } }, 3000);
const Y = `query P($filter: TitleFilter) { popularTitles(country: BR, filter: $filter, first: 100, sortBy: POPULAR) { totalCount edges { node { content(country: BR, language: "pt") { title } } } } }`;
await q('100 de uma vez', Y, { filter: { objectTypes: ['MOVIE'], packages: ['nfx'] } }, 200);
