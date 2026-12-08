// Pré-carregado com `node --import ./mock-jw.mjs ../build-catalogs.mjs`: responde no lugar do JustWatch e do Wikidata
// (sem rede, sem espera entre pedidos) para provar que o gerador escreve os géneros e que o resto dos ficheiros continua igual.
const realSetTimeout = globalThis.setTimeout;
globalThis.setTimeout = (f, ms, ...a) => realSetTimeout(f, 0, ...a);

const PKG = { BR: ['Netflix', 'Disney Plus', 'Amazon Prime Video', 'Max', 'Apple TV Plus', 'Paramount Plus', 'Globoplay', 'Claro video'], PT: ['Netflix', 'Disney Plus', 'Amazon Prime Video', 'Max', 'Apple TV Plus', 'Paramount Plus'] };
const SHORT = ['nfx', 'dnp', 'prv', 'hbm', 'atp', 'pmp', 'gop', 'clv'];
const GEN = ['act', 'ani', 'cmy', 'crm', 'doc', 'drm', 'eur', 'fml', 'fnt', 'hist', 'hrr', 'msc', 'rly', 'rma', 'scf', 'spt', 'trl', 'war', 'wsn'];
const TOTAL = 140;

function node(i, objectType, country, genreFilter) {
    const n = i % 4;   // 4 formas de género: vários, um só, nenhum, nulo
    const genres = n === 0 ? [GEN[i % 19], GEN[(i * 7 + 3) % 19]] : n === 1 ? [GEN[(i * 5) % 19]] : n === 2 ? [] : null;
    if (genreFilter && genres) genres.push(genreFilter);
    return {
        objectType,
        content: {
            title: (country === 'PT' ? 'Título PT ' : 'Título BR ') + i, originalTitle: 'Original ' + i, shortDescription: 'Sinopse ' + i,
            originalReleaseYear: 1950 + (i % 76), originalReleaseDate: (1950 + (i % 76)) + '-05-01',
            externalIds: { imdbId: 'tt' + String(1000000 + i + (objectType === 'SHOW' ? 500000 : 0)) },
            posterUrl: '/poster/' + (100000 + i) + '/{profile}/titulo.{format}', backdrops: [{ backdropUrl: '/backdrop/' + (200000 + i) + '/{profile}/titulo.{format}' }],
            genres: genres && genres.map(shortName => ({ shortName }))
        },
        offersBR: [{ monetizationType: 'FLATRATE' }], offersPT: [{ monetizationType: 'FLATRATE' }]
    };
}

globalThis.fetch = async (url, init) => {
    const u = String(url);
    if (u.includes('wikidata')) return new Response(JSON.stringify({ results: { bindings: [] } }), { status: 200 });
    if (!u.includes('justwatch')) return new Response('{}', { status: 404 });
    const { query, variables: v } = JSON.parse(init.body);
    let data;
    if (query.includes('packages(')) data = { packages: PKG[v.country].map((clearName, i) => ({ shortName: SHORT[i], clearName, technicalName: SHORT[i] })) };
    else if (query.includes('streamingCharts')) data = { streamingCharts: { edges: Array.from({ length: v.first }, (_, i) => ({ streamingChartInfo: { rank: i + 1 }, node: node(i, v.filter.objectType, v.country) })) } };
    else {
        const start = v.after ? Number(v.after) : 0, end = Math.min(TOTAL, start + v.first), gf = v.filter.genres && v.filter.genres[0];
        const off = v.country === 'PT' ? 7 : 0;   // Brasil e Portugal repetem alguns títulos e trazem outros
        data = { popularTitles: { pageInfo: { endCursor: String(end), hasNextPage: end < TOTAL }, edges: Array.from({ length: end - start }, (_, k) => ({ node: node(start + k + off, v.filter.objectTypes[0], v.country, gf) })) } };
    }
    return new Response(JSON.stringify({ data }), { status: 200 });
};
