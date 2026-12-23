// O ponto onde se parou, do leitor até à conta: corre o player.js e o store.js verdadeiros com uma conta de mentira. node tools/continuar-netflix-test/progresso.test.js
const fs = require('fs'), vm = require('vm'), path = require('path'), assert = require('assert');
const UI = path.join(__dirname, '../../ui/js/'), H = 3600e3, M = 60e3;
const any = () => new Proxy(function () {}, { get: (t, k) => k === Symbol.toPrimitive ? () => '' : k === 'then' ? undefined : any(), apply: () => undefined });
function app(remote, offline) {
    const ls = {}, puts = [], w = { addEventListener() {} }, net = { offline: !!offline };
    const FP = w.FP = { app: 'android', t: s => s, lang: () => 'pt', today: () => '2026-12-23', emit() {}, on() {}, settings: { get() {} }, emUso: {}, profiles: { id: () => 'p1', current: () => null },
        lru: () => { const m = new Map(); return { get: k => m.get(k), set: (k, v) => m.set(k, v), has: k => m.has(k), del: k => m.delete(k) }; },
        ls: { get: () => null, set() {}, getJSON: (k, d) => k in ls ? JSON.parse(ls[k]) : d, setJSON: (k, v) => { ls[k] = JSON.stringify(v); }, del: k => { delete ls[k]; } },
        addons: { meta: () => Promise.resolve({ videos: [1, 2, 3].map(e => ({ id: 'tt1:1:' + e, season: 1, episode: e })) }) },
        api: { signedIn: () => true, libraryItem: () => net.offline ? Promise.reject(new Error('rede')) : Promise.resolve(remote ? JSON.parse(JSON.stringify(remote)) : null),
            libraryPut: it => net.offline ? Promise.reject(new Error('rede')) : (puts.push(JSON.parse(JSON.stringify(it))), Promise.resolve()) } };
    const c = vm.createContext({ window: w, document: any(), location: {}, navigator: {}, localStorage: any(), setTimeout, clearTimeout, setInterval() {}, Date, JSON, Math, Promise, Object, String, Array, Map, Uint8Array, console,
        fetch: () => new Promise(() => {}), FP, atob, btoa, Blob, Response, CompressionStream, DecompressionStream });
    ['continuar', 'store', 'player'].forEach(f => vm.runInContext(fs.readFileSync(UI + f + '.js', 'utf8'), c));
    if (!FP.continuar) FP.continuar = w.FPContinuar || c.FPContinuar;
    return { FP, w, puts, net, ls, session: (o) => FP.ls.setJSON('gf-vlc-session', o) };
}
const wait = ms => new Promise(r => setTimeout(r, ms)), iso = ms => new Date(ms).toISOString();
const film = { id: 'tt9', type: 'movie', name: 'F' }, ses = at => ({ stream: { url: 'http://x/f' }, type: 'movie', id: 'tt9', videoId: 'tt9', at, meta: film });
const saved = (id, st) => ({ _id: id, type: st.video_id.includes(':') ? 'series' : 'movie', name: 'F', removed: false, temp: false, state: Object.assign({ timesWatched: 0 }, st) });
const tests = {
    async 'filme deixado em pausa de um dia para o outro não perde o ponto'() {
        const a = app(null), at = Date.now() - 20 * H; a.session(ses(at - H));
        a.w.gfNativeProgress(60 * M, 120 * M, false, 'http://x/f', 'tt9', at, 0); await wait(50);
        assert.equal(a.puts.length, 1); assert.equal(a.puts[0].state.timeOffset, 60 * M); assert.equal(a.puts[0].state.lastWatched, iso(at));
    },
    async 'uma entrega atrasada não apaga o que se viu depois noutro aparelho'() {
        const at = Date.now() - 5 * H, a = app(saved('tt9', { video_id: 'tt9', timeOffset: 90 * M, duration: 120 * M, lastWatched: iso(at + H) })); a.session(ses(at));
        a.w.gfNativeProgress(30 * M, 120 * M, false, 'http://x/f', 'tt9', at, 0); await wait(50);
        assert.equal(a.puts.length, 0);
    },
    async 'um episódio acabado que chega atrasado conta como visto sem mexer no ponto mais recente'() {
        const at = Date.now() - 5 * H, a = app(saved('tt1', { video_id: 'tt1:1:3', timeOffset: 9 * M, duration: 40 * M, watched: null, lastWatched: iso(at + H) }));
        a.session({ stream: { url: 'http://x/1' }, type: 'series', id: 'tt1', videoId: 'tt1:1:1', at, meta: { id: 'tt1', type: 'series', name: 'S' } });
        a.w.gfNativeProgress(40 * M, 40 * M, true, 'http://x/1', 'tt1:1:1', at, 0); await wait(150);
        assert.equal(a.puts.length, 1); assert.equal(a.puts[0].state.video_id, 'tt1:1:3'); assert.equal(a.puts[0].state.timeOffset, 9 * M); assert(a.puts[0].state.watched);
    },
    async 'perto do fim, antes do genérico, o ponto fica; já no genérico conta como visto'() {
        for (const [t, done] of [[112, false], [117, true]]) {
            const a = app(null); a.session(ses(Date.now()));
            a.w.gfNativeProgress(t * M, 120 * M, false, 'http://x/f', 'tt9', Date.now() - 1000, 116 * M); await wait(50);
            const st = a.puts[0].state; assert.equal(st.timeOffset, done ? 0 : t * M); assert.equal(!!st.flaggedWatched, done); assert.equal(!!st.credits, !done);
            a.FP.store.lib = { tt9: a.puts[0] }; assert.equal(a.FP.store.resumeFor('tt9', 'tt9'), done ? 0 : t * M);
        }
    },
    async 'sem rede fica guardado e segue quando ela volta'() {
        const a = app(null, true), at = Date.now() - 1000; a.session(ses(at));
        a.w.gfNativeProgress(60 * M, 120 * M, false, 'http://x/f', 'tt9', at, 0); await wait(50); assert.equal(a.puts.length, 0);
        a.net.offline = false; await a.FP.store.flushPending(); assert.equal(a.puts.length, 1); assert.equal(a.puts[0].state.timeOffset, 60 * M);
    },
    async 'uma app antiga, sem hora nem genérico, grava como antes'() {
        const a = app(null); a.session(ses(Date.now()));
        a.w.gfNativeProgress(60 * M, 120 * M, false, 'http://x/f', 'tt9'); await wait(50); assert.equal(a.puts[0].state.timeOffset, 60 * M);
    }
};
(async () => { let bad = 0; for (const n in tests) { try { await tests[n](); console.log('OK    ' + n); } catch (e) { bad++; console.log('FALHA ' + n + ': ' + e.message.split('\n').slice(0, 6).join(' ')); } } process.exit(bad ? 1 : 0); })();
