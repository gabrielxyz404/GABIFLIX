// Provas em Node dos módulos base (sem ecrã), escritas a partir da especificação e de contrato.json.
//   node tools/publica/provar_base.js
// Para o leitor, o FP.sources é de mentira (só o que a ponte usa). Endereços, contas e títulos inventados.
'use strict';
const fs = require('fs'), vm = require('vm'), path = require('path'), assert = require('assert');
const RAIZ = path.join(__dirname, '../..');
const ler = n => fs.readFileSync(path.join(RAIZ, 'publica/ui/js', n), 'utf8');
const J = x => x === undefined ? null : JSON.parse(JSON.stringify(x));
const pausa = (ms = 20) => new Promise(r => setTimeout(r, ms));

function janela(modulos, o = {}) {
    const ls = Object.assign({}, o.ls), ss = {}, pedidos = [], nativo = [], ouv = {}, atributos = {}, historia = [];
    const armazem = m => ({ getItem: k => k in m ? m[k] : null, setItem: (k, v) => { m[k] = String(v); }, removeItem: k => { delete m[k]; }, key: i => Object.keys(m)[i], get length() { return Object.keys(m).length; } });
    const location = { search: o.search || '', hash: o.hash || '', pathname: '/ui/index.html', replace(h) { location.hash = h; historia.push('troca ' + h); setTimeout(() => (ouv.hashchange || []).forEach(f => f()), 0); } };
    const document = { documentElement: { setAttribute: (k, v) => { atributos[k] = v; }, removeAttribute: k => { delete atributos[k]; } }, createElement: () => ({}) };
    const w = {
        innerWidth: o.largura || 1280, scrollY: 0, location, document, localStorage: armazem(ls), sessionStorage: armazem(ss),
        addEventListener: (n, f) => (ouv[n] = ouv[n] || []).push(f), removeEventListener() {}, scrollTo: (x, y) => historia.push('rola ' + y),
        matchMedia: () => ({ matches: !!o.toque }),
        history: { length: 2, back: () => historia.push('atrás'), replaceState: (a, b, u) => { const [antes, h] = u.split('#'); location.hash = '#' + h; location.search = antes.includes('?') ? antes.slice(antes.indexOf('?')) : ''; historia.push('estado ' + u); } },
        FramePlayNative: o.semNativo ? undefined : { playSession() {}, playSessionX: (...a) => nativo.push(a) },
        console: { warn: () => historia.push('aviso') }
    };
    w.window = w;
    const c = vm.createContext({
        window: w, document, navigator: { userAgent: o.ua || 'Mozilla/5.0' }, location, localStorage: w.localStorage, sessionStorage: w.sessionStorage,
        setTimeout, clearTimeout, console: w.console, URL, URLSearchParams, AbortController,
        fetch: (url, init) => { pedidos.push({ url, init }); return (o.fetch || (() => resposta({})))(url, init); }
    });
    for (const n of ['fp.js'].concat(modulos)) {
        vm.runInContext(ler(n), c, { filename: n });
        if (n === 'fp.js') { w.FP.t = (s, v) => v ? s.replace(/\{(\w+)\}/g, (m, k) => v[k]) : s; w.FP.lang = () => o.lingua || 'pt'; }
    }
    return { w, FP: w.FP, ls, ss, pedidos, nativo, atributos, historia, ouv, mudaHash: h => { location.hash = h; (ouv.hashchange || []).forEach(f => f()); } };
}
const resposta = (corpo, estado) => Promise.resolve({ ok: !estado || estado < 300, status: estado || 200, json: () => Promise.resolve(corpo) });

const provas = [];
const prova = (nome, f) => provas.push([nome, f]);

prova('fp: aparelho, teclas do Windows e forma do ecrã', () => {
    const mac = janela([], { ua: 'x GabiFlixApp/mac GabiFlixWin', largura: 1280 });
    assert.strictEqual(mac.FP.app, 'mac'); assert.strictEqual(mac.atributos['data-fp-app'], 'mac');
    assert.strictEqual(mac.FP.kbd('\u2318F'), 'Ctrl+F'); assert.strictEqual(mac.FP.aria('Meta+F'), 'Control+F');
    assert.strictEqual(mac.FP.form(), 'desktop');
    const web = janela([], { largura: 700 });
    assert.strictEqual(web.atributos['data-fp-app'], 'web'); assert.strictEqual(web.FP.form(), 'phone');
    assert.strictEqual(janela([], { ua: 'GabiFlixApp/android' }).FP.form(), 'tablet');
    assert.strictEqual(janela([], { toque: true }).FP.form(), 'tablet');
});
prova('fp: valores da edição, CINEMETA e ?fpt= só para o emulador', () => {
    const a = janela([]);
    assert.strictEqual(a.FP.CINEMETA, ''); a.FP.metaBase = () => 'https://m.test'; assert.strictEqual(a.FP.CINEMETA, 'https://m.test');
    a.FP.CINEMETA = 'https://outra.test'; assert.strictEqual(a.FP.CINEMETA, 'https://outra.test');
    const e = janela([], { search: '?fpt=http://10.0.2.2:9000' });
    assert.strictEqual(e.FP.API_BASE, 'http://10.0.2.2:9000/api/'); assert.strictEqual(e.FP.CINEMETA, 'http://10.0.2.2:9000'); assert.ok(e.ls['fp.auth2']);
    const mau = janela([], { search: '?fpt=https://ladrao.test' });
    assert.strictEqual(mau.FP.API_BASE, '__FP_CONTAS_API__'); assert.ok(!mau.ls['fp.auth2']);
    assert.ok(ler('fp.js').includes("FP.API_BASE = '__FP_CONTAS_API__'; FP.TMDB_URL = '__FP_TMDB__';"));
});
prova('fp: guardar, lru e eventos', () => {
    const { FP, ls, historia } = janela([], { ls: { mau: '{' } });
    assert.strictEqual(FP.ls.getJSON('mau', 5), 5); assert.strictEqual(FP.ls.getJSON('falta', 6), 6); FP.ls.setJSON('a', [1]); assert.strictEqual(ls.a, '[1]');
    const sai = [], l = FP.lru(2, k => { sai.push(k); throw new Error(); });
    l.set('a', 1); l.set('b', 2); assert.strictEqual(l.get('a'), 1); assert.strictEqual(l.set('c', 3), 3); assert.deepStrictEqual(sai, ['b']); assert.ok(l.has('a') && !l.has('b'));
    const visto = [], off = FP.on('x', () => { throw new Error('um'); }); FP.on('x', d => visto.push(d)); FP.emit('x', 1); off(); FP.emit('x', 2);
    assert.deepStrictEqual(visto, [1, 2]); assert.deepStrictEqual(historia, ['aviso']);
});
prova('fp: limite de tempo, repetições e erros HTTP', async () => {
    let n = 0;
    const j = janela([], { fetch: () => new Promise(() => {}) });
    await assert.rejects(j.FP.fetch('u', { timeout: 10, retries: 3 }), e => e.name === 'TimeoutError' && e.timeout === true && e.message === 'Failed to fetch');
    assert.ok(!('retries' in j.pedidos[0].init) && !('timeout' in j.pedidos[0].init));
    const k = janela([], { fetch: () => resposta({ a: 1 }, ++n < 2 ? 503 : 200) });
    assert.deepStrictEqual(J(await k.FP.fetchJSON('u', { retryDelay: 1 })), { a: 1 }); assert.strictEqual(n, 2);
    const q = janela([], { fetch: () => resposta({}, 404) });
    await assert.rejects(q.FP.fetchJSON('u', { retryDelay: 1 }), e => e.status === 404 && e.message === 'HTTP 404'); assert.strictEqual(q.pedidos.length, 1);
    const c = new AbortController(), s = janela([], { fetch: () => new Promise(() => {}) });
    const p = s.FP.fetchJSON('u', { signal: c.signal }); c.abort();
    await assert.rejects(p, e => e.name === 'AbortError'); assert.strictEqual(s.pedidos.length, 1);
});
prova('api: códigos de convite, sessão de convidado e respostas sem resultado', async () => {
    let r = { result: { authKey: 'k', user: { _id: 'u9', name: 'Convidada', codeVer: 1 } } };
    const j = janela(['api.js'], { fetch: () => resposta(r) }), A = j.FP.api;
    assert.strictEqual(A.cleanCode(' abcd-efgh\u2013ij kl '), 'ABCDEFGHIJKL');
    assert.strictEqual(A.label(), '');
    await A.codeLogin('abcd-efgh-ijkl');
    assert.deepStrictEqual(J(JSON.parse(j.pedidos[0].init.body)), { type: 'CodeLogin', code: 'ABCDEFGHIJKL' });
    assert.deepStrictEqual(J(JSON.parse(j.ls['fp.auth2'])), { key: 'k', email: '', id: 'u9', name: 'Convidada', guest: true, code: 'ABCD-EFGH-IJKL', ver: 1 });
    assert.deepStrictEqual([A.isGuest(), A.myCode(), A.label(), A.owner(), A.isAdmin()], [true, 'ABCD-EFGH-IJKL', 'Convidada', 'u9', false]);
    r = { result: { _id: 'u9', name: 'Outro nome', codeVer: 2, admin: true } };
    await A.refreshUser();
    assert.deepStrictEqual([A.myCode(), A.label(), A.isAdmin()], ['', 'Outro nome', true]);
    r = { result: {} }; await A.inviteRenew('c1', true);
    assert.deepStrictEqual(J(JSON.parse(j.pedidos.at(-1).init.body)), { authKey: 'k', type: 'InviteRenew', id: 'c1', endSessions: true });
    r = {}; await assert.rejects(A.getUser());
    r = { error: { code: 13 } }; await assert.rejects(A.codeLogin('x'), e => e.message === 'Esse código não serve. Confirma-o ou pede um novo.');
});
prova('addons: avisos pela ordem dos addons, calar e antecipar uma vez', async () => {
    const solta = {};
    const j = janela(['addons.js'], { fetch: u => new Promise(ok => { solta[u.split('/')[2]] = () => resposta({ streams: [{ url: 'https://cdn.test/' + u.split('/')[2] }] }).then(ok); }) });
    const A = j.FP.addons, um = n => ({ transportUrl: 'https://' + n + '.test/manifest.json', manifest: { name: n, resources: ['stream'] } });
    const avisos = [];
    A.streams([um('a'), um('b')], 'movie', 'x', (l, fim) => avisos.push([l.map(s => s.addon.name), fim]));
    solta['b.test'](); await pausa(); solta['a.test'](); await pausa();
    assert.deepStrictEqual(J(avisos), [[['b'], false], [['a', 'b'], true]]);
    const cala = A.streams([um('a')], 'movie', 'y', () => { throw new Error('não devia'); }); cala(); solta['a.test'](); await pausa();
    let n = 0, falha = true;
    A.meta = () => { n++; return falha ? Promise.reject(new Error()) : Promise.resolve({}); };
    A.prefetch('movie', 'z'); await pausa(); falha = false; A.prefetch('movie', 'z'); await pausa(); A.prefetch('movie', 'z');
    assert.strictEqual(n, 2);
});
prova('player: sessão velha, entrega de outro título e fontes pedidas pelo leitor', async () => {
    const j = janela(['addons.js', 'player.js']), gravados = [];
    j.FP.store = { saveProgress: (...a) => { gravados.push(a[1]); return Promise.reject(new Error()); } };
    const poe = at => j.FP.ls.setJSON('gf-vlc-session', { stream: { url: 'https://v.test/a' }, id: 'tt5', videoId: 'tt5:1:1', at, meta: { id: 'tt5', type: 'series' } });
    poe(Date.now() - 13 * 3600e3); j.w.gfNativeProgress(10, 100, false, 'https://x.test/b', 'outro:1:1'); await pausa();
    assert.ok(!j.ls['gf-vlc-session']);
    poe(Date.now() - 13 * 3600e3); j.w.gfNativeProgress(10, 100, false, '', 'tt5:1:2'); await pausa();
    assert.deepStrictEqual(J(gravados), ['tt5:1:2']); assert.strictEqual(JSON.parse(j.ls['gf-vlc-session']).videoId, 'tt5:1:2');
    j.w.gfNativeProgress(10, 100, false, '', 'tt9:1:2'); await pausa(); assert.strictEqual(gravados.length, 1);
    j.w.gfOpenEpisodeSources('tt5:2:1'); assert.strictEqual(j.w.location.hash, '#/detail/series/tt5/tt5%3A2%3A1');
});
prova('router: partes, guardas, ligação de addon, update e rota que não existe', async () => {
    const j = janela(['router.js'], { hash: '#/a/um%20dois/%E0%A4%A' }), F = j.FP, log = [];
    let sessao = true, perfil = 'p', local = false;
    F.api = { signedIn: () => sessao, local: () => local };
    F.profiles = { id: () => perfil };
    F.shell = (r, s) => log.push('barra ' + r + ' ' + s);
    const el = { textContent: '', appendChild() {} };
    const vista = (n, extra) => F.router.add(n, p => { log.push(n + ':' + p.join('|')); return Object.assign({ el: {} }, extra); });
    vista('a', { update: () => true, destroy: () => log.push('fim a') }); vista(''); vista('notfound', { route: 'notfound' }); vista('login'); vista('perfis'); vista('addons'); vista('b');
    F.router.start(el);
    assert.deepStrictEqual(log.splice(0), ['a:um dois|%E0%A4%A', 'barra a true']);
    j.mudaHash('#/a/um%20dois/%E0%A4%A?x=1'); assert.deepStrictEqual(log.splice(0), []);
    j.mudaHash('#/nada'); assert.deepStrictEqual(log.splice(0), ['fim a', 'notfound:', 'barra notfound true']);
    j.mudaHash('#/discover/x'); assert.deepStrictEqual(log.splice(0), [':', 'barra home true']);
    j.mudaHash('#/login'); await pausa(); assert.strictEqual(j.w.location.hash, '#/'); log.length = 0;
    sessao = false; j.mudaHash('#/perfis'); await pausa(); assert.strictEqual(j.w.location.hash, '#/login'); log.length = 0;
    sessao = true; perfil = ''; j.mudaHash('#/b'); await pausa(); assert.strictEqual(j.w.location.hash, '#/perfis'); assert.strictEqual(F.profiles.after, '#/b'); perfil = 'p'; log.length = 0;
    j.w.location.search = '?addon=https%3A%2F%2Fx.test%2Fmanifest.json&z=1'; j.mudaHash('#/b');
    assert.strictEqual(j.w.location.hash, '#/addons?addon=https%3A%2F%2Fx.test%2Fmanifest.json'); assert.strictEqual(j.w.location.search, '?z=1');
    j.mudaHash('#/b?addon=https://y.test/m'); assert.strictEqual(j.w.location.hash, '#/addons?addon=https%3A%2F%2Fy.test%2Fm');
    j.mudaHash('#/b'); j.historia.length = 0; F.router.back(); j.w.location.hash = '#/'; F.router.back();
    assert.deepStrictEqual(j.historia.filter(x => x === 'atrás'), ['atrás']);
});
prova('data e abrir: nomes, promessas vazias e retomar', async () => {
    const j = janela(['data.js', 'router.js', 'v-home.js'], { lingua: 'en' }), F = j.FP, log = [];
    assert.strictEqual(F.nm({ name: 'Nome', en: 'Name' }), 'Name'); assert.strictEqual(F.nm(null), ''); assert.strictEqual(F.data.norm('Ação É'), 'acao e');
    assert.deepStrictEqual(J(await F.data.home()), { top10: [], movie: [], series: [], genres: [] }); assert.deepStrictEqual(J(await F.data.where('x')), []);
    F.openTitle({ id: 'a:1', type: 'movie' }, 'svc'); assert.strictEqual(j.w.location.hash, '#/detail/movie/a%3A1'); assert.strictEqual(F.origin.svc, 'svc');
    F.openTitle({ id: 'sem tipo' }); assert.strictEqual(j.w.location.hash, '#/detail/movie/a%3A1');
    j.w.location.hash = '#/';
    F.store = { resumeDirect: (m, v, rec) => { log.push([m.id, v, (m.videos || []).length]); rec(); }, plan: (it, l) => l ? { kind: 'RESUME', videoId: 's:1:2' } : { kind: 'NEED_VIDEOS' }, loadVideos: () => Promise.resolve([{ id: 's:1:2' }]) };
    F.resume({ _id: 's', type: 'series', name: 'S' }); await pausa();
    assert.deepStrictEqual(J(log), [['s', 's:1:2', 1]]); assert.strictEqual(j.w.location.hash, '#/detail/series/s/s%3A1%3A2'); assert.strictEqual(F.origin, null);
});

(async () => {
    let falhas = 0;
    for (const [nome, f] of provas) {
        try { await f(); console.log('OK    ' + nome); } catch (e) { falhas++; console.log('FALHA ' + nome + '\n' + (e && e.stack || e)); }
    }
    console.log(falhas ? falhas + ' FALHAS' : 'TUDO CERTO');
    process.exit(falhas ? 1 : 0);
})();
