// Contrato dos módulos sem ecrã: dadas as mesmas entradas, o módulo novo tem de responder o mesmo que está gravado em publica/especificacao/contrato.json.
//   node tools/publica/provar_contrato.js [fontes|addons|leitor|api]   confere (usa publica/ui/js/X.js; sem ele, ui/js/X.js)
//   node tools/publica/provar_contrato.js --gravar PASTA_JS             grava as respostas a partir dos módulos de PASTA_JS (a montagem pública)
// Endereços, contas e títulos inventados.
'use strict';
const fs = require('fs'), vm = require('vm'), path = require('path'), assert = require('assert');
const RAIZ = path.join(__dirname, '../..');
const GRAVADO = path.join(RAIZ, 'publica/especificacao/contrato.json');
const args = process.argv.slice(2);
const gravarDe = args[0] === '--gravar' ? path.resolve(args[1]) : null;
const so = gravarDe ? null : args[0];
const ficheiro = n => {
    if (gravarDe) return path.join(gravarDe, n);
    const p = path.join(RAIZ, 'publica/ui/js', n);
    return fs.existsSync(p) ? p : path.join(RAIZ, 'ui/js', n);
};
const J = x => x === undefined ? null : JSON.parse(JSON.stringify(x));
const espera = () => new Promise(r => setTimeout(r, 20));

// uma janela de mentira com o mínimo do navegador; os pedidos ficam em «pedidos» e respondem com «responde(url, init)»
function janela(modulos, opts = {}) {
    const ls = Object.assign({}, opts.ls), pedidos = [], nativo = [];
    const armazem = { getItem: k => k in ls ? ls[k] : null, setItem: (k, v) => { ls[k] = String(v); }, removeItem: k => { delete ls[k]; }, key: i => Object.keys(ls)[i], get length() { return Object.keys(ls).length; } };
    const w = {
        innerWidth: 1280, addEventListener() {}, localStorage: armazem,
        matchMedia: () => ({ matches: false }), location: { search: '', hash: '' },
        FramePlayNative: opts.semNativo ? undefined : { playSession() {}, playSessionX(...a) { nativo.push(a); } }
    };
    w.window = w;
    const c = vm.createContext({
        window: w, navigator: { userAgent: opts.ua || 'GabiFlixApp/android' }, document: { documentElement: { setAttribute() {} } }, location: w.location,
        localStorage: armazem, sessionStorage: armazem, setTimeout, clearTimeout, console, URL, AbortController,
        fetch: (url, init) => { pedidos.push({ url, init }); const r = opts.responde ? opts.responde(url, init) : {}; return Promise.resolve({ ok: !r.estado, status: r.estado || 200, json: () => Promise.resolve(r.corpo === undefined ? r : r.corpo) }); }
    });
    vm.runInContext(fs.readFileSync(ficheiro('fp.js'), 'utf8'), c, { filename: 'fp.js' });
    w.FP.t = w.FP.t || (s => s);
    for (const n of modulos) vm.runInContext(fs.readFileSync(ficheiro(n), 'utf8'), c, { filename: n });
    if (!w.FP.t) w.FP.t = s => s;
    return { w, FP: w.FP, ls, pedidos, nativo };
}

// ---------- fontes (sources.js) ----------
const F = n => JSON.parse(fs.readFileSync(path.join(RAIZ, 'tools/fontes-fixtures', n), 'utf8')).streams;
const STREAMS = [].concat(F('fixtures.json'), F('res4k.json')).map((s, i) => ({ name: s.name, description: s.title, url: 'https://cdn.exemplo.test/' + i, addon: { name: i % 3 ? 'Alfa' : 'Beta', base: 'https://a.test' }, behaviorHints: s.filename ? { filename: s.filename, videoSize: s.size } : {} })).concat([
    { name: 'Gama\n[AD ⬇️] 576p', title: 'Filme 2020 German DL DTS', infoHash: 'abc' },
    { name: '  [TB] Delta HDR10+ dovi', description: 'x', url: 'https://cdn.exemplo.test/d' },
    { name: '', description: 'real-debrid torbox 4K HLG', url: 'magnet:?x=1' },
    { externalUrl: 'https://exemplo.test/pagina' }, { ytId: 'abc def' }, { name: 'PKP [PKP+] uhd' }, {}
]);
function fontes() {
    const S = janela(['sources.js']).FP.sources;
    const nomes = [...new Set(S.tabs(STREAMS))];
    return {
        porFonte: STREAMS.map(st => J({ parse: S.parse(st), hdr: S.hdr(st), langs: S.langs(st), langCodes: S.langCodes(S.langs(st)), isTorrent: S.isTorrent(st), playable: S.playable(st), external: S.external(st),
            estado: S.res.state(st), chave: S.res.streamKey(st), heavy: S.heavy.test((st.name || '') + ' ' + (st.description || st.title || '')) })),
        servicos: ['RD', 'TB', 'AD', 'PM', 'DL', 'OC', 'ED', 'PKP', 'ZZ', ''].map(x => S.serviceLabel(x)),
        abas: nomes,
        linhas: nomes.map(n => S.rows(STREAMS, n).map(r => r.i)),
        ordem: S.ordered(STREAMS).map(st => STREAMS.indexOf(st))
    };
}

// ---------- protocolo dos addons (addons.js) ----------
const addon = (nome, url, manifest) => ({ transportUrl: url, manifest: Object.assign({ name: nome }, manifest) });
const ADDONS = [
    addon('Tudo', 'https://tudo.test/chave-inventada/manifest.json', { types: ['movie', 'series'], idPrefixes: ['tt'], resources: ['stream', 'subtitles', 'meta'] }),
    addon('Objetos', 'https://obj.test/manifest.json?x=1', { types: ['movie'], resources: [{ name: 'stream', types: ['series'], idPrefixes: ['kit:'] }, { name: 'subtitles' }, null, 5] }),
    addon('Sem filtro', 'https://livre.test/manifest.json', { resources: ['stream'], idPrefixes: [] }),
    addon('OpenSubtitles', 'https://opensubtitles-v3.strem.io/manifest.json', { types: ['movie', 'series'], resources: ['subtitles'] }),
    addon('', 'ftp://velho.test/manifest.json', { resources: ['stream', 'subtitles'] }),
    { transportUrl: 'https://semmanifesto.test/manifest.json' }
];
const RESPOSTA = { streams: [
    { url: 'https://cdn.exemplo.test/1', name: 'n', title: 't', behaviorHints: { filename: 'f.mkv' } }, { url: 'https://cdn.exemplo.test/2', description: 'd', title: 'não' },
    { infoHash: 'abc' }, { ytId: 'y' }, { externalUrl: 'https://exemplo.test/p' }, { url: 'magnet:?x' }, null] };
const CASOS_ID = [['movie', 'tt1'], ['series', 'tt1:1:1'], ['series', 'kit:5'], ['other', 'tt1'], ['tv', 'x']];
async function addons() {
    const j = janela(['addons.js'], { responde: u => u.includes('livre.test') ? { estado: 500 } : RESPOSTA }), A = j.FP.addons;
    const avisos = [];
    A.streams(ADDONS, 'movie', 'tt1 à', (lista, fim) => avisos.push({ lista: J(lista), fim }));
    await espera();
    const vazios = [];
    A.streams([], 'movie', 'tt1', (lista, fim) => vazios.push([lista.length, fim]));
    await espera();
    return {
        base: ADDONS.map(a => A.base(a)).concat(A.base(null)),
        nome: ADDONS.map(a => A.nameOf(a)),
        serve: ADDONS.map(a => ['stream', 'subtitles', 'meta'].map(r => CASOS_ID.map(([t, i]) => A.serves(a, r, t, i)))),
        streamBases: CASOS_ID.map(([t, i]) => J(A.streamBases(ADDONS, t, i))),
        subtitleBases: CASOS_ID.map(([t, i]) => J(A.subtitleBases(ADDONS, t, i))),
        ligacaoDaInternet: RESPOSTA.streams.map(s => A.isWebLink(s)),
        pedidos: j.pedidos.map(p => p.url).sort(),
        // a ordem em que os addons respondem não importa: conta o último aviso e quantos houve
        avisos: avisos.length, ultimo: avisos[avisos.length - 1], semAddons: vazios
    };
}

// ---------- ponte do leitor (player.js) ----------
const META = { id: 'tt9', type: 'series', name: 'Série Inventada', poster: 'https://img.test/p.jpg', videos: [{ id: 'tt9:1:2', season: 1, episode: 2, number: 2, released: '2020-01-01', title: 'fora' }] };
const FILME = { id: 'tt8', type: 'movie', name: '  Filme Inventado  ' };
const FONTE = { url: 'https://cdn.exemplo.test/v.mkv', name: 'Alfa\n4K', description: 'Filme 2160p', behaviorHints: { filename: 'v.mkv', videoSize: 123 }, addon: { name: 'Tudo', base: 'https://tudo.test/chave-inventada' } };
function leitorJanela(opts) {
    const j = janela(['sources.js', 'addons.js', 'player.js'], opts), eventos = [], gravados = [];
    const FP = j.FP;
    FP.emit = n => eventos.push(n);
    FP.store = { addons: ADDONS, rememberSource: (v) => eventos.push('lembra ' + v), resumeFor: () => 61000.6, saveProgress: (...a) => { gravados.push(J(a)); return Promise.resolve(); } };
    FP.emUso = { providerOf: () => 'RD', identity: () => ({ device: 'x' }), begin: (s, t) => eventos.push('em uso ' + t) };
    FP.settings = { get: k => ({ audioLang: 'pt', subLang: 'en' })[k] };
    FP.profiles = null;
    FP.continuar = { isDone: () => false };
    return Object.assign(j, { eventos, gravados });
}
const sessao = j => { const s = JSON.parse(j.ls['gf-vlc-session'] || 'null'); if (s) delete s.at; return s; };
const argumentos = a => a && a.map((x, i) => { if (i !== 5) return x; const o = JSON.parse(x); delete o.clickMs; return o; });
async function leitor() {
    const out = {};
    for (const [nome, ua] of [['android', 'GabiFlixApp/android'], ['mac', 'GabiFlixApp/mac']]) {
        const j = leitorJanela({ ua });
        const abriu = j.FP.player.play(META, 'tt9:1:2', FONTE, Date.now());
        out[nome] = { abriu, outraVez: j.FP.player.play(META, 'tt9:1:2', FONTE), argumentos: argumentos(j.nativo[0]), vezes: j.nativo.length, sessao: sessao(j), eventos: j.eventos.slice() };
    }
    const sem = leitorJanela({ semNativo: true });
    out.semNativo = sem.FP.player.play(META, 'tt9:1:2', FONTE);
    const t = leitorJanela();
    out.semLigacao = [t.FP.player.play(META, 'x', { infoHash: 'a' }), t.FP.player.play(META, 'x', null)];
    out.titulos = [[FILME, 'tt8'], [META, 'tt9:01:02'], [META, 'tt9'], [{ type: 'series' }, 'a:1:2']].map(([m, v]) => t.FP.player.episodeTitle(m, v));
    const l = leitorJanela();
    out.local = { abriu: l.FP.player.playLocal(FILME, 'tt8', 'file:///x.mkv', ['file:///x.srt']), recusa: l.FP.player.playLocal(FILME, 'tt8', 'https://x.test/a', []), argumentos: argumentos(l.nativo[0]), sessao: sessao(l) };
    // o progresso que volta do leitor
    const p = leitorJanela();
    p.FP.player.play(META, 'tt9:1:2', FONTE);
    const passos = [
        [1000, 5000, false, FONTE.url, ''], [1000, 5000, false, FONTE.url, ''],            // repetida: grava uma vez
        [0, 5000, false, FONTE.url, ''], [2000, 5000, false, 'https://outro.test/v', ''],   // sem tempo; outro vídeo
        [2000, 5000, true, FONTE.url, '', 111, 4500],                                        // acabou: tempo = duração
        [3000, 6000, false, '', 'tt9:1:3']                                                   // passou sozinho ao seguinte
    ];
    for (const a of passos) { p.w.gfNativeProgress(...a); await espera(); }
    out.progresso = p.gravados.map(g => [g[0], g[1], g[2], g[3], g[4], g[5]]);
    out.sessaoDepois = sessao(p);
    p.w.gfOpenEpisodeSources('tt9:1:4');
    out.abreFontes = p.w.location.hash;
    return J(out);
}

// ---------- conta (api.js) ----------
async function api() {
    let resposta = () => ({ result: { authKey: 'k', user: {} } });
    const j = janela(['api.js'], { ls: { 'fp.auth': 'velha', 'fp.noLegacy': '1', 'fp.lib.p1': '{}', 'fp.addons': '[]', 'gf-vlc-session': '{}' }, responde: (u, i) => resposta(u, i) });
    const FP = j.FP, A = FP.api, sinais = [];
    FP.emit = n => sinais.push(n);
    const limpouAntiga = !('fp.auth' in j.ls) && !('fp.noLegacy' in j.ls);
    const corre = async (nome, f) => {
        const antes = j.pedidos.length;
        let fim;
        try { fim = { ok: J(await f()) }; } catch (e) { fim = { erro: e.message }; }
        return { nome, pedidos: j.pedidos.slice(antes).map(p => ({ metodo: p.url.slice(FP.API_BASE.length), post: p.init.method, corpo: JSON.parse(p.init.body) })), fim };
    };
    const casos = [];
    casos.push(await corre('sem sessão', () => A.addonCollection()));
    casos.push(await corre('login', () => A.login('a@exemplo.test', 'segredo-inventado')));
    casos.push(await corre('register', () => A.register('a@exemplo.test', 'segredo-inventado')));
    casos.push(await corre('sem perfil', () => A.library()));
    casos.push(await corre('sem perfil (gravar)', () => A.libraryPut({ _id: 'tt1' })));
    FP.profiles = { id: () => 'p1', reset: () => sinais.push('perfis limpos') };
    resposta = () => ({ result: [{ _id: 'tt1' }] });
    casos.push(await corre('library', () => A.library()));
    casos.push(await corre('libraryItem', () => A.libraryItem('tt1')));
    casos.push(await corre('libraryItem outro', () => A.libraryItem('tt2')));
    casos.push(await corre('libraryPut', () => A.libraryPut({ _id: 'tt1' })));
    casos.push(await corre('libPutMany', () => A.libPutMany([{ _id: 'tt1' }])));
    casos.push(await corre('libraryPutMany', () => A.libraryPutMany([{ _id: 'tt2' }])));
    resposta = () => ({ result: { addons: [1] } });
    casos.push(await corre('getUser', () => A.getUser()));
    casos.push(await corre('addonCollection', () => A.addonCollection()));
    casos.push(await corre('addonCollectionSet', () => A.addonCollectionSet([1])));
    casos.push(await corre('profiles', () => A.profiles()));
    casos.push(await corre('profileCreate', () => A.profileCreate({ name: 'n' })));
    casos.push(await corre('profileUpdate', () => A.profileUpdate('p2', { name: 'm' })));
    casos.push(await corre('profileDelete', () => A.profileDelete('p2')));
    const erros = [2, 3, 4, 5, 429, 9].map(c => A.errText({ api: { code: c } })).concat(A.errText({ status: 429 }), A.errText(null));
    const estado = [A.signedIn(), A.email(), A.authKey()];
    resposta = () => ({ error: { code: 1, message: 'sessão inválida' } });
    casos.push(await corre('sessão recusada', () => A.profiles()));
    const depois = { signedIn: A.signedIn(), chaves: Object.keys(j.ls).sort(), sinais };
    return { limpouAntiga, casos, erros, estado, depois };
}

(async () => {
    const todos = { fontes, addons, leitor, api };
    const quais = Object.keys(todos).filter(n => !so || n === so);
    if (gravarDe) {
        const out = {};
        for (const n of quais) out[n] = J(await todos[n]());
        fs.writeFileSync(GRAVADO, '{\n' + Object.keys(out).map(n => ' ' + JSON.stringify(n) + ': ' + JSON.stringify(out[n])).join(',\n') + '\n}\n');
        console.log('gravado: ' + quais.join(', '));
        return;
    }
    const g = JSON.parse(fs.readFileSync(GRAVADO, 'utf8'));
    let falhas = 0;
    for (const n of quais) {
        try {
            const r = J(await todos[n]());
            for (const k of Object.keys(g[n])) {
                try { assert.deepStrictEqual(r[k], g[n][k]); console.log('OK    ' + n + '.' + k); }
                catch (e) { falhas++; console.log('FALHA ' + n + '.' + k + '\n' + String(e.message).slice(0, 600)); }
            }
        } catch (e) { falhas++; console.log('FALHA ' + n + ': ' + (e && e.stack || e)); }
    }
    console.log(falhas ? falhas + ' FALHAS' : 'TUDO CERTO');
    process.exit(falhas ? 1 : 0);
})();
