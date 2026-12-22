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
for (const t of ['TitleFilter', 'PopularTitlesSorting', 'StreamingChartsFilter', 'StreamingChartCategory', 'NewTitlesType', 'MovieContent', 'ShowContent', 'Scoring', 'Show'])
    await q('tipo ' + t, `{ __type(name: "${t}") { kind inputFields { name type { name kind ofType { name } } } enumValues { name } fields { name } } }`, {}, 4000);
const POP = `query P($filter: TitleFilter, $first: Int!, $sortBy: PopularTitlesSorting!) { popularTitles(country: BR, filter: $filter, first: $first, sortBy: $sortBy) { totalCount edges { node { objectType ... on Show { totalSeasonCount } content(country: BR, language: "pt") { title originalTitle originalReleaseYear runtime ageCertification productionCountries scoring { imdbScore imdbVotes tmdbScore } genres { shortName } externalIds { imdbId } } } } } }`;
const f = (o) => Object.assign({ objectTypes: ['MOVIE'], packages: ['nfx'], excludeIrrelevantTitles: false }, o);
await q('campos filmes', POP, { first: 8, sortBy: 'TRENDING', filter: f({}) });
await q('campos series', POP, { first: 8, sortBy: 'TRENDING', filter: f({ objectTypes: ['SHOW'] }) });
await q('brasileiros', POP, { first: 8, sortBy: 'TRENDING', filter: f({ productionCountries: ['BR'] }) }, 6000);
await q('os crentes', POP, { first: 3, sortBy: 'POPULAR', filter: f({ searchQuery: 'Os Crentes' }) });
const CH = `query C($filter: StreamingChartsFilter) { streamingCharts(country: BR, first: 10, filter: $filter) { edges { streamingChartInfo { rank updatedAt } node { objectType content(country: BR, language: "pt") { title originalReleaseYear } } } } }`;
const pk = await q('pacotes', `{ packages(country: BR, platform: WEB) { shortName clearName } }`, {}, 200);
const want = /^(netflix|disney plus|disney\+|amazon prime video|hbo max|max|apple tv\+?|paramount plus|paramount\+|globoplay|claro video|claro tv\+?)$/i;
for (const p of (pk.data?.packages || []).filter(p => want.test(p.clearName))) for (const ot of ['MOVIE', 'SHOW'])
    await q(`chart ${p.clearName} ${p.shortName} ${ot}`, CH, { filter: { category: 'DAILY_POPULARITY_SAME_CONTENT_TYPE', objectType: ot, packages: [p.shortName] } }, 700);
const NEW = `query N($filter: TitleFilter, $date: Date!) { newTitles(country: BR, date: $date, first: 20, filter: $filter, pageType: NEW) { totalCount edges { node { __typename ... on MovieOrSeason { objectType content(country: BR, language: "pt") { title ... on MovieContent { externalIds { imdbId } } ... on SeasonContent { seasonNumber } } } ... on Season { show { content(country: BR, language: "pt") { title externalIds { imdbId } } } } } } } } }`;
for (let d = 0; d < 3; d++) await q('newTitles -' + d, NEW, { date: new Date(Date.now() - d * 864e5).toISOString().slice(0, 10), filter: { packages: ['nfx'] } }, 2500);
for (const s of ['POPULAR', 'IMDB_SCORE', 'RELEASE_YEAR', 'TMDB_POPULARITY'])
    await q('sort ' + s, POP, { first: 8, sortBy: s, filter: f({}) }, 1500);
await q('filtros extra', POP, { first: 5, sortBy: 'POPULAR', filter: f({ runtime: { max: 90 }, imdbScore: { min: 7.5 } }) }, 1500);
