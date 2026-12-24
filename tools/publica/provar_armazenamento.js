// Provas do armazenamento da edição pública (publica/ui/js/store.js), escritas a partir de publica/especificacao/armazenamento.md.
// Corre o store.js e o continuar.js verdadeiros com um servidor de mentira. Endereços, contas e títulos inventados.
//   node tools/publica/provar_armazenamento.js            as provas daqui e, a seguir, as antigas do progresso sobre o store novo
'use strict';
const fs = require('fs'), vm = require('vm'), path = require('path'), assert = require('assert'), zlib = require('zlib');
const RAIZ = path.join(__dirname, '../..');
const STORE = path.join(RAIZ, 'publica/ui/js/store.js');

const HOJE = '2026-12-23', H = 3600e3, M = 60e3;
const iso = ms => new Date(ms).toISOString(), copia = o => o == null ? o : JSON.parse(JSON.stringify(o));
const espera = (ms = 20) => new Promise(r => setTimeout(r, ms));
const eps = (temporadas, extra = []) => [].concat(...temporadas.map((n, s) => Array.from({ length: n }, (_, e) => ({ id: `tt5:${s + 1}:${e + 1}`, season: s + 1, episode: e + 1, released: '2020-01-01' }))), extra);

function app(opts = {}) {
    const ls = opts.ls || {}, servidor = { lib: {}, addons: [], puts: [], sets: [], offline: false, recusa: false };
    let perfil = 'p1';
    const rede = f => servidor.offline ? Promise.reject(new Error('Failed to fetch')) : Promise.resolve().then(f);
    const gravar = itens => rede(() => {
        if (servidor.recusa) { const e = new Error('recusado'); e.api = { code: 9 }; throw e; }
        itens.forEach(it => { servidor.lib[it._id] = copia(it); servidor.puts.push(copia(it)); });
    });
    const w = { addEventListener() {} };
    const FP = w.FP = {
        t: s => s, today: () => HOJE, emit: n => { FP.eventos.push(n); }, eventos: [], on() {},
        profiles: { id: () => perfil }, emUso: null,
        lru: max => { const m = new Map(); return { get: k => m.get(k), has: k => m.has(k), del: k => m.delete(k), set: (k, v) => { m.delete(k); m.set(k, v); while (m.size > max) m.delete(m.keys().next().value); } }; },
        ls: { get: () => null, set() {}, getJSON: (k, d) => k in ls ? JSON.parse(ls[k]) : d, setJSON: (k, v) => { ls[k] = JSON.stringify(v); }, del: k => { delete ls[k]; } },
        addons: { meta: (t, id) => Promise.resolve({ id, videos: opts.videos || [] }) },
        api: {
            signedIn: () => true, authKey: () => 'chave-inventada',
            libraryItem: id => rede(() => copia(servidor.lib[id]) || null),
            library: () => rede(() => Object.values(servidor.lib).map(copia)),
            libraryPut: it => gravar([it]), libraryPutMany: gravar,
            addonCollection: () => rede(() => copia(servidor.addons)),
            addonCollectionSet: l => rede(() => { if (servidor.recusa) { const e = new Error('recusado'); e.api = {}; throw e; } servidor.addons = copia(l); servidor.sets.push(copia(l)); })
        }
    };
    const c = vm.createContext({ window: w, FP, setTimeout, clearTimeout, Date, JSON, Math, Promise, Object, String, Array, Map, atob, btoa, console });
    for (const f of [path.join(RAIZ, 'ui/js/continuar.js'), STORE]) vm.runInContext(fs.readFileSync(f, 'utf8'), c, { filename: f });
    return { FP, S: FP.store, w, ls, servidor, perfil: p => { perfil = p; } };
}
const item = (id, st = {}, extra = {}) => Object.assign({ _id: id, type: st.video_id && st.video_id.includes(':') ? 'series' : 'movie', name: 'Título ' + id, poster: '', removed: false, temp: false,
    _ctime: iso(Date.now() - 100 * H), _mtime: iso(Date.now() - 50 * H), state: Object.assign({ timeOffset: 0, duration: 0, timesWatched: 0, flaggedWatched: 0, video_id: null, watched: null, lastWatched: iso(Date.now() - 50 * H) }, st) }, extra);
const vistosDe = (a, txt, l) => Object.keys(a.S.watched.read(txt, l) || {}).sort();

const provas = {
    'vistos: ida e volta, com especiais fora de ordem'() {
        const a = app(), l = eps([10, 8, 13], [{ id: 'tt5:0:1', season: 0, episode: 1 }]).reverse();
        const marcados = { 'tt5:0:1': 1, 'tt5:1:1': 1, 'tt5:1:10': 1, 'tt5:2:3': 1 };
        const txt = a.S.watched.write(marcados, l);
        const m = /^(.+):(\d+):([^:]+)$/.exec(txt);
        assert.strictEqual(m[1], 'tt5:2:3'); assert.strictEqual(+m[2], 14);   // especial + 10 + 3
        const bytes = zlib.inflateSync(Buffer.from(m[3], 'base64'));   // deflate de verdade, legível por outro
        assert.deepStrictEqual([bytes[0] & 3, bytes.length], [3, 2]);   // bit 0 = especial, bit 1 = T1E1 (bit menos significativo primeiro)
        assert.deepStrictEqual(vistosDe(a, txt, l), Object.keys(marcados).sort());
        assert.strictEqual(a.S.watched.write({}, l), null);
    },
    'vistos: lê o que outro comprimiu (Huffman fixo e dinâmico), também sem cabeçalho zlib'() {
        const a = app(), l = eps([4000, 1000]);
        let x = 7; const rnd = () => (x = (x * 1103515245 + 12345) >>> 0) / 2 ** 32;
        for (const dens of [0.001, 0.05, 0.5, 0.97]) {
            const b = Buffer.alloc(625), m = {};
            for (let i = 0; i < 5000; i++) if (rnd() < dens || i === 4999) { b[i >> 3] |= 1 << (i & 7); m[l[i].id] = 1; }
            for (const z of [zlib.deflateSync(b), zlib.deflateSync(b, { level: 1 }), zlib.deflateRawSync(b)])
                assert.deepStrictEqual(vistosDe(a, `tt5:2:1000:5000:${z.toString('base64')}`, l), Object.keys(m).sort());
        }
    },
    'vistos: episódios novos depois do último não estragam a leitura'() {
        const a = app(), txt = a.S.watched.write({ 'tt5:1:2': 1 }, eps([3]));
        assert.deepStrictEqual(vistosDe(a, txt, eps([6, 2])), ['tt5:1:2']);
    },
    async 'vistos: texto estragado fica exactamente como estava'() {
        const l = eps([5]), a = app({ videos: l }), bom = a.S.watched.write({ 'tt5:1:3': 1 }, l);
        const b64 = bom.split(':').pop();
        const maus = ['lixo', 'tt5:1:3:3', `tt5:1:4:3:${b64}`, `tt5:1:3:99:${b64}`, `tt5:1:3:0:${b64}`, 'tt5:1:3:3:@@@@', `tt5:1:3:3:${b64.slice(0, 8)}`,
            `tt5:1:3:3:${zlib.deflateSync(Buffer.alloc(0)).toString('base64')}`, `tt5:1:3:3:${Buffer.from('nada disto').toString('base64')}`];
        for (const mau of maus) {
            assert.strictEqual(a.S.watched.read(mau, l), null, mau);
            a.servidor.lib.tt5 = item('tt5', { video_id: 'tt5:1:1', watched: mau }); await a.S.refreshLibrary();
            await a.S.setWatched({ id: 'tt5', type: 'series', name: 'S' }, 'tt5:1:2', true, l);
            assert.strictEqual(a.servidor.lib.tt5.state.watched, mau, mau);
            await assert.rejects(a.S.setSeasonWatched({ id: 'tt5', type: 'series' }, ['tt5:1:2'], true, l));
            assert.strictEqual(a.servidor.lib.tt5.state.watched, mau, mau);
        }
        // o último id já não está na posição indicada (apareceu um episódio antes dele)
        const mexido = [{ id: 'tt5:0:9', season: 0, episode: 9 }].concat(l);
        assert.strictEqual(a.S.watched.read(bom, mexido), null);
        assert.strictEqual(a.S.episodeWatched('tt5', 'tt5:1:3', mexido), false);
    },
    async 'conflito: pôr na lista não apaga o ponto mais recente do outro aparelho'() {
        const a = app(); a.servidor.lib.tt9 = item('tt9', { video_id: 'tt9', timeOffset: 10 * M, duration: 100 * M }, { removed: true, temp: true }); await a.S.refreshLibrary();
        a.servidor.lib.tt9 = item('tt9', { video_id: 'tt9', timeOffset: 70 * M, duration: 100 * M, lastWatched: iso(Date.now() - M) }, { removed: true, temp: true });
        const p = a.S.setInLibrary({ id: 'tt9', type: 'movie', name: 'F' }, true);
        assert.strictEqual(a.S.inLibrary('tt9'), true, 'o ecrã muda já');
        await p;
        assert.strictEqual(a.servidor.lib.tt9.state.timeOffset, 70 * M); assert.strictEqual(a.servidor.lib.tt9.removed, false);
    },
    async 'conflito: ao ler, a pendente mais recente ganha e a mais antiga é descartada'() {
        for (const [difer, fica] of [[-H, 40 * M], [H, 20 * M]]) {
            const a = app(), base = Date.now() - 5 * H;
            a.ls['fp.lib.pend.p1'] = JSON.stringify({ tt9: item('tt9', { video_id: 'tt9', timeOffset: 20 * M, lastWatched: iso(base) }) });
            a.servidor.lib.tt9 = item('tt9', { video_id: 'tt9', timeOffset: 40 * M, lastWatched: iso(base - difer * -1) });
            a.servidor.lib.tt9.state.lastWatched = iso(base + difer);
            if (difer < 0) a.servidor.lib.tt9.state.timeOffset = 40 * M;
            await a.S.refreshLibrary();
            assert.strictEqual(a.S.item('tt9').state.timeOffset, difer < 0 ? 20 * M : 40 * M);
            assert.strictEqual('fp.lib.pend.p1' in a.ls, difer < 0);
            await a.S.flushPending();
            assert.strictEqual(a.servidor.lib.tt9.state.timeOffset, difer < 0 ? 20 * M : 40 * M);
            assert.strictEqual('fp.lib.pend.p1' in a.ls, false);
        }
    },
    async 'sem rede fica pendente; recusado pelo servidor não fica e falha'() {
        const a = app(); a.servidor.offline = true;
        await a.S.setInLibrary({ id: 'tt9', type: 'movie', name: 'F' }, true);
        assert.ok(JSON.parse(a.ls['fp.lib.pend.p1']).tt9);
        await a.S.flushPending(); assert.strictEqual(a.servidor.puts.length, 0); assert.ok(a.ls['fp.lib.pend.p1'], 'continua à espera');
        const b = app({ ls: a.ls }); b.S.loadCache(); assert.strictEqual(b.S.inLibrary('tt9'), true, 'sobrevive a fechar a app');
        a.servidor.offline = false; await a.S.flushPending();
        assert.strictEqual(a.servidor.lib.tt9.removed, false); assert.strictEqual('fp.lib.pend.p1' in a.ls, false);
        a.servidor.recusa = true;
        await assert.rejects(a.S.setInLibrary({ id: 'tt9', type: 'movie' }, false)); await espera();
        assert.strictEqual('fp.lib.pend.p1' in a.ls, false); assert.strictEqual(a.S.inLibrary('tt9'), true, 'releu o que está no servidor');
    },
    async 'sem perfil não há cópia nem gravação; trocar de perfil larga a biblioteca'() {
        const a = app(); a.perfil('');
        await a.S.setInLibrary({ id: 'tt9', type: 'movie' }, true); await a.S.saveProgress({ id: 'tt9', type: 'movie' }, 'tt9', M, H, false, {});
        assert.deepStrictEqual([a.servidor.puts.length, Object.keys(a.ls).length], [0, 0]);
        a.perfil('p1'); await a.S.setInLibrary({ id: 'tt9', type: 'movie' }, true);
        a.perfil('p2'); a.servidor.offline = true; await a.S.switchProfile();
        assert.strictEqual(a.S.inLibrary('tt9'), false);
        a.perfil('p1'); await a.S.switchProfile(); assert.strictEqual(a.S.inLibrary('tt9'), true, 'a cópia do perfil');
    },
    async 'cópia no aparelho: só a lista e o que tem tempo parado, no máximo 300'() {
        const a = app();
        for (let i = 0; i < 320; i++) a.servidor.lib['t' + i] = item('t' + i, { lastWatched: iso(Date.now() - i * M) });
        a.servidor.lib.fora = item('fora', {}, { removed: true, temp: false }); a.servidor.lib.ver = item('ver', { timeOffset: M, lastWatched: iso(Date.now()) }, { removed: true, temp: true });
        await a.S.refreshLibrary();
        const c = JSON.parse(a.ls['fp.lib.p1']);
        assert.strictEqual(c.length, 300); assert.ok(c.some(x => x._id === 'ver')); assert.ok(!c.some(x => x._id === 'fora'));
    },
    async 'episódio seguinte: T1E3 acaba e passa a T2E1; especiais só seguem especiais; sem seguinte sai'() {
        const esp = [{ id: 'tt5:0:1', season: 0, episode: 1 }, { id: 'tt5:0:2', season: 0, episode: 2 }];
        const l = eps([3, 2], esp.concat({ id: 'tt5:2:3', season: 2, episode: 3, released: '2099-01-01' }));
        const a = app({ videos: l }), meta = { id: 'tt5', type: 'series', name: 'S' };
        const acaba = async v => { await a.S.saveProgress(meta, v, 40 * M, 40 * M, true, {}); return a.servidor.lib.tt5.state; };
        let s = await acaba('tt5:1:3');
        assert.deepStrictEqual([s.video_id, s.timeOffset, a.S.episodeWatched('tt5', 'tt5:1:3', l)], ['tt5:2:1', 1, true]);
        assert.strictEqual(a.S.continueItems().length, 1); assert.strictEqual(a.servidor.lib.tt5.temp, true, 'só a ver');
        assert.strictEqual(a.S.resumeFor('tt5', 'tt5:2:1'), 0);
        s = await acaba('tt5:0:1'); assert.strictEqual(s.video_id, 'tt5:0:2');
        s = await acaba('tt5:2:2');   // o T2E3 ainda não estreou
        assert.strictEqual(s.timeOffset, 0); assert.strictEqual(a.S.continueItems().length, 0);
    },
    async 'sem lista de episódios fica tempo = duração; quando ela chega passa ao seguinte'() {
        const a = app(), meta = { id: 'tt5', type: 'series', name: 'S' };
        await a.S.saveProgress(meta, 'tt5:1:1', 39 * M, 40 * M, true, {});
        assert.strictEqual(a.servidor.lib.tt5.state.timeOffset, 40 * M);
        a.FP.addons.meta = () => Promise.resolve({ videos: eps([3]) });
        const b = app({ ls: a.ls, videos: eps([3]) }); b.servidor.lib = a.servidor.lib; await b.S.refreshLibrary();
        assert.strictEqual(b.S.continueItems().length, 1); await espera(40);
        b.S.continueItems(); await espera(40);
        const s = b.servidor.lib.tt5.state;
        assert.deepStrictEqual([s.video_id, s.timeOffset, b.S.episodeWatched('tt5', 'tt5:1:1')], ['tt5:1:2', 1, true]);
    },
    async 'filme que já cumpre a regra de acabado não aparece e é marcado como visto'() {
        const a = app(); a.servidor.lib.tt9 = item('tt9', { video_id: 'tt9', timeOffset: 99 * M, duration: 100 * M });
        a.servidor.lib.o = item('o', { timeOffset: M }, { type: 'other' }); await a.S.refreshLibrary();
        assert.strictEqual(a.S.continueItems().length, 0); await espera(40);
        const s = a.servidor.lib.tt9.state; assert.deepStrictEqual([s.flaggedWatched, s.timesWatched, s.timeOffset], [1, 1, 0]);
    },
    async 'temporada: marca numa só gravação, avança, e o anular só desfaz o que mudou'() {
        const l = eps([4, 4]), a = app({ videos: l }), meta = { id: 'tt5', type: 'series', name: 'S' };
        a.servidor.lib.tt5 = item('tt5', { video_id: 'tt5:1:2', timeOffset: 1, watched: a.S.watched.write({ 'tt5:1:1': 1 }, l) }); await a.S.refreshLibrary();
        const t1 = a.S.airedOfSeason(l, 1); assert.deepStrictEqual(t1, l.slice(0, 4).map(v => v.id));
        const n = a.servidor.puts.length, anular = await a.S.setSeasonWatched(meta, t1, true, l);
        let s = a.servidor.lib.tt5.state;
        assert.strictEqual(a.servidor.puts.length, n + 1);
        assert.deepStrictEqual([s.video_id, s.timeOffset, vistosDe(a, s.watched, l).length], ['tt5:2:1', 1, 4]);
        // entretanto outro aparelho marcou um episódio da T2
        a.servidor.lib.tt5.state.watched = a.S.watched.write(Object.assign(a.S.watched.read(s.watched, l), { 'tt5:2:4': 1 }), l);
        a.servidor.lib.tt5._mtime = iso(Date.now() + M); await a.S.refreshLibrary();
        await anular(); s = a.servidor.lib.tt5.state;
        assert.deepStrictEqual(vistosDe(a, s.watched, l), ['tt5:1:1', 'tt5:2:4']);
        assert.deepStrictEqual([s.video_id, s.timeOffset], ['tt5:1:2', 1]);
    },
    async 'temporada: um episódio a meio fora do conjunto fica; desmarcar tudo tira do Continuar a ver; a última sai'() {
        const l = eps([2, 2]), a = app({ videos: l }), meta = { id: 'tt5', type: 'series' };
        a.servidor.lib.tt5 = item('tt5', { video_id: 'tt5:2:1', timeOffset: 10 * M, duration: 40 * M }); await a.S.refreshLibrary();
        await a.S.setSeasonWatched(meta, a.S.airedOfSeason(l, 1), true, l);
        assert.deepStrictEqual([a.servidor.lib.tt5.state.video_id, a.servidor.lib.tt5.state.timeOffset], ['tt5:2:1', 10 * M]);
        await a.S.setSeasonWatched(meta, a.S.airedOfSeason(l, 2), true, l);
        assert.strictEqual(a.servidor.lib.tt5.state.timeOffset, 0);
        await a.S.setSeasonWatched(meta, l.map(v => v.id), false, l);
        assert.deepStrictEqual([a.servidor.lib.tt5.state.timeOffset, a.servidor.lib.tt5.state.watched], [0, null]);
    },
    async 'lotes: uma gravação para todos; vistos e fora; anular repõe'() {
        const a = app(); let lotes = 0;
        const p = a.FP.api.libraryPutMany; a.FP.api.libraryPutMany = x => { lotes++; return p(x); };
        a.servidor.lib.a = item('a', { timeOffset: 10 * M, duration: H }); a.servidor.lib.b = item('b'); await a.S.refreshLibrary();
        await a.S.libSetRemovedMany(['a', 'b'], true);
        assert.deepStrictEqual([a.servidor.lib.a.removed, a.servidor.lib.a.temp, a.servidor.lib.b.removed, a.servidor.lib.b.temp, lotes], [true, true, true, false, 1]);
        await a.S.libSetRemovedMany(['a', 'b'], false);
        const r = a.S.libSeenOut(['a', 'b']); assert.strictEqual(r.snaps.length, 2); await r.done;
        assert.deepStrictEqual([a.servidor.lib.a.removed, a.servidor.lib.a.temp, a.servidor.lib.a.state.flaggedWatched, a.servidor.lib.a.state.timeOffset], [true, false, 1, 0]);
        await a.S.libRestoreMany(r.snaps);
        assert.deepStrictEqual([a.servidor.lib.a.removed, a.servidor.lib.a.state.flaggedWatched, a.servidor.lib.a.state.timeOffset, a.servidor.lib.b.removed], [false, 0, 10 * M, false]);
    },
    async 'addons: substitui no mesmo lugar, respeita o protegido e volta a ler se falhar'() {
        const a = app(), m = (u, extra) => Object.assign({ transportUrl: `https://${u}.exemplo.test/manifest.json`, manifest: { id: u, name: u, version: '1', resources: [], types: [] }, flags: {} }, extra);
        a.servidor.addons = [m('um'), m('dois', { flags: { protected: true } })];
        assert.strictEqual(a.S.addons, null);
        await a.S.addonInstall(m('tres'));   // sem nada carregado não pode apagar o que lá está
        await a.S.addonInstall(m('um', { manifest: { id: 'um', name: 'Um novo', version: '2', resources: [], types: [] } }));
        assert.deepStrictEqual(a.servidor.addons.map(x => x.manifest.name), ['Um novo', 'dois', 'tres']);
        assert.strictEqual(a.S.addonInstalled(m('tres').transportUrl), true);
        assert.strictEqual(await a.S.addonUninstall(m('dois').transportUrl), false);
        await a.S.addonUninstall(m('tres').transportUrl); assert.strictEqual(a.servidor.addons.length, 2);
        const sets = a.servidor.sets.length, l = a.servidor.addons.slice().reverse();
        const p1 = a.S.setAddons(l), p2 = a.S.setAddons(l.slice().reverse()); assert.strictEqual(a.S.addons.length, 2); await Promise.all([p1, p2]);
        assert.strictEqual(a.servidor.sets.length, sets + 2); assert.strictEqual(a.servidor.addons[0].manifest.name, 'Um novo');
        a.servidor.recusa = true;
        await assert.rejects(a.S.setAddons(l));
        assert.strictEqual(a.S.addons[0].manifest.name, 'Um novo'); assert.ok(a.FP.eventos.includes('addons'));
        assert.strictEqual(JSON.parse(a.ls['fp.addons'])[0].manifest.name, 'Um novo');
    },
    async 'progresso da temporada: por começar não se diz nada; a partir de um visto, sim'() {
        const l = eps([4]), a = app({ videos: l });
        a.S.lib = { tt5: item('tt5', { video_id: 'tt5:1:1', timeOffset: 1 }) }; await a.S.loadVideos('tt5', 'series');
        assert.strictEqual(a.S.progressOf(a.S.lib.tt5), null);
        a.S.lib.tt5.state.watched = a.S.watched.write({ 'tt5:1:1': 1 }, l);
        assert.deepStrictEqual(copia(a.S.progressOf(a.S.lib.tt5)), { season: 1, seen: 1, total: 4 });
    },
    'fontes: no máximo 80, sai a mais antiga; retomar só com o mesmo vídeo e acima do mínimo'() {
        const a = app(); let t = 1000; const D = Date.now;
        for (let i = 0; i < 90; i++) a.S.rememberSource('tt5:1:' + i, { url: 'https://v.exemplo.test/' + i, name: 'n' });
        const m = JSON.parse(a.ls['fp.src']); assert.strictEqual(Object.keys(m).length, 80);
        a.S.lib = { tt9: item('tt9', { video_id: 'tt9', timeOffset: 4000, duration: H }) };
        assert.strictEqual(a.S.resumeFor('tt9', 'tt9'), 0); a.S.lib.tt9.state.timeOffset = 6000; assert.strictEqual(a.S.resumeFor('tt9', 'tt9'), 6000);
        assert.strictEqual(a.S.resumeFor('tt9', 'outro'), 0); assert.strictEqual(a.S.progressOf(a.S.lib.tt9), null);
    }
};

(async () => {
    let mas = 0, n = 0;
    for (const nome in provas) {
        n++;
        try { await provas[nome](); console.log('OK    ' + nome); } catch (e) { mas++; console.log('FALHA ' + nome + ': ' + String(e.stack || e).split('\n').slice(0, 7).join(' ')); }
    }
    console.log(`${n - mas}/${n}`);
    // as provas antigas do ponto onde se parou, sem as copiar: o mesmo ficheiro, a ler o store novo
    const r = require('child_process').spawnSync(process.execPath, ['-e', `
        const fs = require('fs'), ler = fs.readFileSync;
        fs.readFileSync = (f, ...a) => ler(/[\\\\/]ui[\\\\/]js[\\\\/]store\\.js$/.test(String(f)) ? ${JSON.stringify(STORE)} : f, ...a);
        require(${JSON.stringify(path.join(RAIZ, 'tools/continuar-netflix-test/progresso.test.js'))});`], { stdio: 'inherit' });
    process.exit(mas || r.status ? 1 : 0);
})();
