// Sugestões da Início (telemóvel, tablet, Mac e Windows): junta a biblioteca do perfil com data/sugestoes.json (só títulos com foto boa) e guarda a escolha do dia neste aparelho.
// Nada do histórico sai daqui: a conta faz-se toda na app, por sugestoes-regra.js.
(function (w) {
    'use strict';
    var FP = w.FP, R = FP.sugestoesRegra, GRANDE = w.innerWidth > 700 && Math.max(w.innerWidth, w.innerHeight) * (w.devicePixelRatio || 1) > 1920, V = GRANDE ? 2 : 1,   // GRANDE: tablet ou monitor com mais de 1920 pontos
        VISTOS = 14, GUARDADOS = 14, META = 'fp.sug.m1', META_MAX = 80, ESPERA = 3500;
    // os géneros do Cinemeta nos números do nosso catálogo (GENRE_IDS em tools/build-catalogs.mjs)
    var GEN = { action: 0, adventure: 0, animation: 1, comedy: 2, crime: 3, documentary: 4, drama: 5, family: 6, fantasy: 7, history: 8, biography: 8, horror: 9, music: 10, musical: 10, 'reality-tv': 11, romance: 12, 'sci-fi': 13, 'science fiction': 13, sport: 14, thriller: 15, mystery: 15, war: 16, western: 17 };
    var base = null, corre = {};

    function perfil() { return (FP.profiles && FP.profiles.id()) || ''; }
    function chave(p) { return 'fp.sug.' + p; }
    // o que já saiu neste perfil (id: dia), para não se repetir
    function historia(p) { return FP.ls.getJSON('fp.sugh.' + p, {}); }
    function diaN(dia) { return Math.floor(Date.parse(dia + 'T12:00:00Z') / 864e5); }
    function lista(v) { return Array.isArray(v) ? v : v ? [v] : []; }
    function dados() {
        if (!base) { base = FP.json(FP.DATA + 'sugestoes.json?v=' + FP.dataVer, { timeout: 15000 }).then(function (d) { var t = d && Array.isArray(d.t) ? d.t : []; if (t.length < 40) throw new Error('sem sugestões'); return t; }); base.catch(function () { base = null; }); }
        return base;
    }
    // a biblioteca do perfil: a guardada no aparelho serve logo; sem ela espera um pouco pela conta. { lib, certa }: só uma escolha feita com a biblioteca à vista fica para o dia todo
    function biblioteca() {
        var S = FP.store;
        if (!FP.api.signedIn()) return Promise.resolve({ lib: {}, certa: true });
        if (S.lib) return Promise.resolve({ lib: S.lib, certa: true });
        return new Promise(function (ok) { var t = setTimeout(function () { ok({ lib: {}, certa: false }); }, ESPERA); S.refreshLibrary().then(function (l) { clearTimeout(t); ok({ lib: l || {}, certa: true }); }, function () { clearTimeout(t); ok({ lib: {}, certa: false }); }); });
    }
    function separa(lib) {
        var vistos = [], guardados = [], fora = [];
        Object.keys(lib).forEach(function (id) {
            var it = lib[id], st = (it && it.state) || {}; if (!it || (it.type !== 'movie' && it.type !== 'series')) return;
            var visto = FP.surpresaRegra.seen(st), guardado = !it.removed && !it.temp;
            if (visto || guardado) fora.push(id);
            if (!/^tt\d+$/.test(id)) return;
            if (visto) vistos.push({ it: it, kind: 'seen', t: String(st.lastWatched || it._mtime || '') }); else if (guardado) guardados.push({ it: it, kind: 'later', t: String(it._ctime || it._mtime || '') });
        });
        function ult(l, n) { return l.sort(function (a, b) { return a.t < b.t ? 1 : a.t > b.t ? -1 : 0; }).slice(0, n); }
        return { fora: fora, sem: ult(vistos, VISTOS).concat(ult(guardados, GUARDADOS)).sort(function (a, b) { return a.t < b.t ? 1 : a.t > b.t ? -1 : 0; }) };
    }
    // géneros e pessoas de cada semente: do nosso ficheiro se lá estiver; senão da ficha (guardada depois da primeira vez); sem rede conta sem eles
    function semente(x, por) {
        var it = x.it, s = { id: it._id, type: it.type, name: FP.nm ? FP.nm({ id: it._id, name: it.name }) : it.name, kind: x.kind, g: [], d: [], c: [] }, p = por[it._id], g = FP.ls.getJSON(META, {})[it._id];
        if (p) { s.g = p.g || []; s.d = p.d || []; s.c = p.c || []; if (FP.lang() === 'pt') s.name = p.name; return Promise.resolve(s); }
        if (g) { s.g = g.g; s.d = g.d; s.c = g.c; return Promise.resolve(s); }
        return new Promise(function (ok) {
            var t = setTimeout(function () { ok(s); }, ESPERA);
            FP.addons.meta(it.type, it._id).then(function (m) {
                var gs = []; lista(m.genres || m.genre).forEach(function (n) { var k = GEN[String(n).trim().toLowerCase()]; if (k != null && gs.indexOf(k) < 0) gs.push(k); });
                s.g = gs; s.d = lista(m.director).slice(0, 2); s.c = lista(m.cast).slice(0, 4);
                var c = FP.ls.getJSON(META, {}), ks; c[it._id] = { g: s.g, d: s.d, c: s.c }; ks = Object.keys(c); while (ks.length > META_MAX) delete c[ks.shift()]; FP.ls.setJSON(META, c);
                clearTimeout(t); ok(s);
            }, function () { clearTimeout(t); ok(s); });
        });
    }
    function calcula(p, dia) {
        return Promise.all([dados(), biblioteca()]).then(function (r) {
            // num ecrã grande só entram as fotos com mais de 1400 pontos de altura (hi): as de 1080 teriam de ser esticadas
            var cands = r[0], altas = GRANDE ? cands.filter(function (m) { return m.hi; }) : []; if (altas.length >= 300) cands = altas;
            var sp = separa(r[1].lib), por = {}; r[0].forEach(function (m) { por[m.id] = m; });
            return Promise.all(sp.sem.map(function (x) { return semente(x, por); })).then(function (sem) {
                var l = R.escolhe({ cands: cands, sementes: sem, fora: sp.fora.concat(R.jaSairam(historia(p), diaN(dia), cands.length)), perfil: p, dia: dia }).map(function (x) {
                    var m = {}; for (var k in x.m) if (k !== 'd' && k !== 'c' && k !== 'n') m[k] = x.m[k];
                    m.porque = x.porque; m.novo = !sem.length; return m;
                });
                if (l.length < 3) throw new Error('poucas sugestões');
                if (r[1].certa) { FP.ls.setJSON(chave(p), { v: V, dia: dia, l: l }); var h = historia(p), n = diaN(dia); l.forEach(function (m) { h[m.id] = n; }); FP.ls.setJSON('fp.sugh.' + p, h); FP.ls.set('fp.sug.sim', '1'); }   // «sim»: o index.html deixa de pedir de antemão os destaques dos serviços
                return l;
            });
        });
    }
    /** as sugestões de hoje deste perfil: Promise<[título]>, ou null se não houver. Sem rede ficam as últimas que este perfil teve; os destaques dos serviços só aparecem nas páginas deles */
    FP.sugestoesHoje = function () {
        var p = perfil(), dia = FP.today(), k = p + '|' + dia, g = FP.ls.getJSON(chave(p), null);
        if (g && g.v === V && g.dia === dia && Array.isArray(g.l) && g.l.length >= 3) {
            // o que entretanto viu ou guardou continua lá até amanhã, menos o que já viu
            var lib = FP.store.lib || {}, l = g.l.filter(function (m) { var it = lib[m.id]; return !it || !FP.surpresaRegra.seen(it.state); }); if (l.length >= 3) return Promise.resolve(l);
        }
        if (!corre[k]) { corre[k] = calcula(p, dia).catch(function () { return g && g.v === V && Array.isArray(g.l) && g.l.length ? g.l : null; }); corre[k].then(function () { delete corre[k]; }); }
        return corre[k];
    };
    FP.sugestoesDia = function () { var g = FP.ls.getJSON(chave(perfil()), null); return g && g.dia === FP.today(); };
})(window);
