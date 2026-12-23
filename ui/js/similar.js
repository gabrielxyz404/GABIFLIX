// "Semelhantes" da ficha (telemóvel e ecrã largo): rápido por desenho.
//  1. Aparece logo uma lista feita só com o que já está cá (as fileiras do Início, em português, em memória ou guardadas no aparelho): zero rede.
//  2. Em paralelo, e com prioridade baixa, vêm os catálogos "top" do Cinemeta por género (o 1.º sozinho, depois os outros): cada um chega, é guardado
//     (memória + localStorage, LRU) e refina a ordem. Cada pedido tem limite de tempo: um lento nunca prende os outros. Se a rede falhar, fica a lista local.
//  3. O resultado final fica guardado por título (memória + LRU pequeno): abrir outra vez é instantâneo e sem pedidos.
// A ordem é a de sempre (mesma regra da TV, ver Similar.java): géneros até 85 (55 x cobertura + 20 x Jaccard + 10 se tem todos), ano até 10, realizador/elenco em comum
// até 12, nota IMDb até 6, posição no catálogo até 4. Fora: o próprio título, sem capa, de outro tipo.
(function (w) {
    'use strict';
    var FP = w.FP;
    var CAT_KEY = 'fp.sim.c1', RES_KEY = 'fp.sim.r1', POOL_KEY = 'fp.sim.p2';
    var CAT_FRESH = 12 * 36e5, CAT_STALE = 7 * 864e5, RES_FRESH = 24 * 36e5, CAT_MAX = 16, RES_MAX = 30, POOL_MAX = 700, MAX_GENRES = 3, LIST = 14, REQ_MS = 6500;

    // ---------- pontuação ----------
    function simYear(m) { var r = String(m.releaseInfo || m.year || ''); return /^\d{4}/.test(r) ? +r.slice(0, 4) : 0; }
    function simNames(m, k) { var v = m[k]; v = Array.isArray(v) ? v : (v ? [v] : []); var o = {}; v.forEach(function (x) { x = String(x).trim().toLowerCase(); if (x) o[x] = 1; }); return o; }
    function simOverlap(a, b) { var n = 0; for (var k in a) if (b[k]) n++; return n; }
    function similarScore(src, genres, m, hits, pos) {
        var cg = {}; (m.genres || []).forEach(function (g) { cg[String(g).trim()] = 1; });
        var ncg = Object.keys(cg).length, shared = 0; genres.forEach(function (g) { if (cg[g]) shared++; });
        if (!ncg) shared = Math.min(hits, genres.length);   // sem a lista de géneros: vale o número de catálogos em que apareceu
        var cover = genres.length ? shared / genres.length : 0, union = ncg ? genres.length + ncg - shared : genres.length, jac = union > 0 ? shared / union : 0;
        var s = 55 * cover + 20 * jac + (shared === genres.length ? 10 : 0), y0 = simYear(src), y1 = simYear(m);
        if (y0 && y1) s += 10 * Math.exp(-Math.abs(y0 - y1) / 8);
        if (simOverlap(simNames(src, 'director'), simNames(m, 'director')) > 0) s += 8;
        s += 4 * Math.min(3, simOverlap(simNames(src, 'cast'), simNames(m, 'cast'))) / 3;
        var r = parseFloat(m.imdbRating); if (r > 0) s += 6 * Math.min(10, r) / 10;
        return s + 4 * (1 - pos);
    }
    FP.similarRank = function (src, genres, catalogs, ty, max) {
        var by = {}, order = [];
        catalogs.forEach(function (arr) {
            (arr || []).forEach(function (m, i) {
                if (!m || !m.id || !m.name || m.id === src.id || !m.poster || (m.type && m.type !== ty)) return;
                var c = by[m.id]; if (!c) { c = by[m.id] = { m: m, hits: 0, pos: 1, n: order.length }; order.push(c); }
                c.hits++; c.pos = Math.min(c.pos, i / Math.max(1, arr.length));
            });
        });
        order.forEach(function (c) { c.score = similarScore(src, genres, c.m, c.hits, c.pos); });
        order.sort(function (a, b) { return b.score - a.score || a.n - b.n; });
        return order.slice(0, max || LIST).map(function (c) { var x = c.m; return { id: x.id, type: x.type || ty, name: x.name, poster: x.poster, background: x.background, year: simYear(x) || '', rating: parseFloat(x.imdbRating) > 0 ? String(x.imdbRating) : '', score: c.score }; });
    };

    // ---------- armazenamento: LRU pequeno e preguiçoso ----------
    function lru(key, max) {
        var s = null, t = 0;
        function load() { if (s) return s; var v = FP.ls.getJSON(key, null); s = v && Array.isArray(v.o) && v.m ? v : { o: [], m: {} }; return s; }
        return {
            get: function (k) { var e = load().m[k]; return e || null; },
            put: function (k, v) {
                var d = load(); d.o = d.o.filter(function (x) { return x !== k; }); d.o.push(k); d.m[k] = v;
                while (d.o.length > max) delete d.m[d.o.shift()];
                if (!t) t = setTimeout(function () { t = 0; FP.ls.setJSON(key, d); }, 1200);
            }
        };
    }
    var cats = lru(CAT_KEY, CAT_MAX), ress = lru(RES_KEY, RES_MAX);
    function mark(n) { try { performance.mark('fp-sim-' + n); } catch (e) {} }
    function idle(f, ms) { if (w.requestIdleCallback) return w.requestIdleCallback(f, { timeout: ms || 500 }); return setTimeout(f, 60); }

    // ---------- catálogos do Cinemeta (um pedido por tipo+género; limite de tempo; no máximo 2 ao mesmo tempo) ----------
    var inflight = {}, active = 0, waitQ = [], memCat = {};
    function slim(m) { return { id: m.id, type: m.type, name: m.name, poster: m.poster, releaseInfo: m.releaseInfo || m.year || '', imdbRating: m.imdbRating || '', genres: m.genres || m.genre || [], director: m.director || [], cast: (m.cast || []).slice(0, 3) }; }
    function pump() {
        while (active < 2 && waitQ.length) { var j = waitQ.shift(); active++; j(); }
    }
    function fetchCat(ty, g) {
        var k = ty + '/' + g;
        if (inflight[k]) return inflight[k];
        return inflight[k] = new Promise(function (resolve) {
            waitQ.push(function () {
                var ctl = typeof AbortController === 'function' ? new AbortController() : null, to = setTimeout(function () { if (ctl) ctl.abort(); fin(null); }, REQ_MS), over = false;
                function fin(v) { if (over) return; over = true; mark('cat-' + g + (v ? '-ok' : '-falhou')); clearTimeout(to); active--; delete inflight[k]; if (v) { var e = { t: Date.now(), v: v }; memCat[k] = e; cats.put(k, e); } resolve(v); pump(); }
                var opt = { credentials: 'omit' }; if (ctl) opt.signal = ctl.signal;
                fetch(FP.CINEMETA + '/catalog/' + ty + '/top' + (g ? '/genre=' + encodeURIComponent(g) : '') + '.json', opt)
                    .then(function (r) { if (!r.ok) throw new Error('HTTP ' + r.status); return r.json(); })
                    .then(function (d) { fin(((d && d.metas) || []).map(slim)); }, function () { fin(null); });
            });
            pump();
        });
    }
    // memória ou disco: { v, fresh } ou null
    function catNow(ty, g) {
        var k = ty + '/' + g, e = memCat[k] || cats.get(k);
        if (!e || Date.now() - e.t > CAT_STALE) return null;
        memCat[k] = e; return { v: e.v, fresh: Date.now() - e.t < CAT_FRESH };
    }

    // catálogo «top» (g vazio = sem género) para a «Surpresa»: o guardado se for recente, senão a rede (e, sem ela, o guardado antigo); null se não há nada
    function catalog(ty, g) {
        var c = catNow(ty, g);
        return c && c.fresh ? Promise.resolve(c.v) : fetchCat(ty, g).then(function (v) { return v || (c && c.v) || null; });
    }

    // ---------- candidatos já à mão: as fileiras do Início (em português) ----------
    var CODE_GEN = { act: 'Action', cmy: 'Comedy', drm: 'Drama', trl: 'Thriller', hrr: 'Horror', scf: 'Sci-Fi', rma: 'Romance', crm: 'Crime', ani: 'Animation', fml: 'Family', doc: 'Documentary', rly: 'Reality-TV' };
    var GEN_PRIMARY = { Adventure: 'Action', Mystery: 'Thriller', 'Science Fiction': 'Sci-Fi', 'Sci-Fi & Fantasy': 'Sci-Fi', 'Action & Adventure': 'Action', 'War & Politics': 'Thriller', Fantasy: 'Sci-Fi' };
    function primary(g) { return GEN_PRIMARY[g] || g; }
    var poolMem = null, poolSig = -1, poolStored = null, poolSaveT = 0;
    // capa da lista: a mesma do Cinemeta/Metahub (a do cartaz pequeno), no servidor que já serve a imagem principal da ficha (ligação já aberta, cabe em ~38 kB); a de JustWatch obrigava a abrir outra ligação
    function posterOf(id, fallback) { return /^tt\d+$/.test(id) ? 'https://images.metahub.space/poster/small/' + id + '/img' : (fallback || ''); }
    function fromHomes(homes) {
        var by = {}, list = [];
        function add(m, code, i, n) {
            if (!m || !m.id || !m.name || !m.poster) return;
            var e = by[m.id];
            if (!e) { e = by[m.id] = { id: m.id, type: m.type === 'series' ? 'series' : 'movie', name: m.name, poster: posterOf(m.id, m.poster), releaseInfo: m.releaseInfo || '', codes: [], pos: 1 }; list.push(e); }
            if (code && e.codes.indexOf(code) < 0) e.codes.push(code);
            e.pos = Math.min(e.pos, i / Math.max(1, n));
        }
        homes.forEach(function (h) {
            if (!h || h.cine) return;
            (h.genres || []).forEach(function (g) { (g.metas || []).forEach(function (m, i) { add(m, g.code, i, g.metas.length); }); });
            ['top10', 'movie', 'series'].forEach(function (k) { (h[k] || []).forEach(function (m, i) { add(m, '', i, (h[k] || []).length); }); });
        });
        return list;
    }
    function loadPoolStore() {
        if (poolStored) return poolStored;
        var v = FP.ls.getJSON(POOL_KEY, null), out = [];
        if (v && v.v === 1 && Array.isArray(v.e)) v.e.forEach(function (r) { out.push({ id: r[0], type: r[1] ? 'series' : 'movie', name: r[2], poster: posterOf(r[0], ''), releaseInfo: r[3], codes: r[4] ? String(r[4]).split(',') : [], pos: r[5] / 100 }); });
        return poolStored = out;
    }
    function savePool(list) {
        if (poolSaveT) return;
        poolSaveT = setTimeout(function () {
            poolSaveT = 0;
            var rows = list.filter(function (e) { return e.codes.length; }).sort(function (a, b) { return a.pos - b.pos; }).slice(0, POOL_MAX);
            FP.ls.setJSON(POOL_KEY, { v: 1, e: rows.map(function (e) { return [e.id, e.type === 'series' ? 1 : 0, e.name, e.releaseInfo, e.codes.join(','), Math.round(e.pos * 100)]; }) });
        }, 2500);
    }
    // todas as entradas à mão: as das fileiras já carregadas (memória) e, por baixo, as guardadas no aparelho
    function poolNow() {
        var homes = FP.data && FP.data.homesNow ? FP.data.homesNow() : [];
        if (poolMem && poolSig === homes.length) return poolMem;
        var live = fromHomes(homes), seen = {}, out = [];
        live.forEach(function (e) { seen[e.id] = 1; out.push(e); });
        loadPoolStore().forEach(function (e) { if (!seen[e.id]) out.push(e); });
        if (live.length >= 100) savePool(live.concat(loadPoolStore().filter(function (e) { return !seen[e.id]; })));
        poolSig = homes.length; return poolMem = out;
    }
    var poolAsk = null;
    // sem nada à mão (abertura direta): traz 2 inícios (comprimidos ~15 kB cada)
    function ensurePool() {
        if (poolNow().length >= 80) return Promise.resolve();
        if (!poolAsk) poolAsk = Promise.all(['netflix', 'prime'].map(function (s) { return FP.data.home(s).catch(function () {}); })).then(function () {}, function () {});
        return poolAsk;
    }
    function quick(src, genres, ty) {
        var g = []; genres.forEach(function (x) { x = primary(x); if (g.indexOf(x) < 0) g.push(x); });
        var arr = poolNow().filter(function (e) { return e.type === ty && e.codes.length; }).sort(function (a, b) { return a.pos - b.pos; }).map(function (e) {
            var eg = []; e.codes.forEach(function (c) { if (CODE_GEN[c] && eg.indexOf(CODE_GEN[c]) < 0) eg.push(CODE_GEN[c]); });
            return { id: e.id, type: e.type, name: e.name, poster: e.poster, releaseInfo: e.releaseInfo, genres: eg };
        });
        // só entra quem partilha pelo menos um género; ordenado pela mesma regra
        arr = arr.filter(function (m) { return m.genres.some(function (x) { return g.indexOf(x) >= 0; }); });
        return FP.similarRank(src, g, [arr], ty, LIST);
    }
    function ptOverlay(list) {
        var by = {}; poolNow().forEach(function (e) { by[e.id] = e; });
        return list.map(function (x) { var p = by[x.id]; if (p) { x = Object.assign({}, x); x.name = p.name; x.poster = p.poster || x.poster; } return x; });
    }

    // ---------- pedido ----------
    function compact(list) { return list.map(function (x) { return { id: x.id, type: x.type, name: x.name, poster: x.poster, year: x.year, rating: x.rating }; }); }
    var memRes = {};
    // ask(ficha, géneros, cb): cb(lista, final) 1 a 3 vezes (local, refinada, final). Devolve { cancel }.
    function ask(src, genres, cb, gate) {
        var ty = src.type === 'series' ? 'series' : 'movie', rk = ty + ':' + src.id, dead = false, h = { cancel: function () { dead = true; } };
        function emit(l, fin) { if (!dead && cb) cb(l, fin); }
        var gens = []; genres.forEach(function (g) { g = String(g).trim(); if (g && gens.indexOf(g) < 0 && gens.length < MAX_GENRES) gens.push(g); });
        if (!gens.length) { emit([], true); return h; }
        var r = memRes[rk] || ress.get(rk);
        if (r && Date.now() - r.t < RES_FRESH) { memRes[rk] = r; emit(r.list, true); return h; }
        mark('ask');
        var got = new Array(gens.length), settled = 0, shown = '', stage = 0, qlist = null, refT = 0;
        function put(l, fin) { mark((fin ? 'final-' : 'parcial-') + l.length); var s = l.map(function (x) { return x.id; }).join(); if (s === shown && !fin) return; shown = s; emit(l, fin); }
        gens.forEach(function (g, i) { var c = catNow(ty, g); if (c && c.fresh) { got[i] = c.v; settled++; } else if (c) got[i] = c.v; });   // antigo serve já, e volta a pedir
        function build() { return ptOverlay(FP.similarRank(src, gens, got.filter(Boolean), ty, LIST)); }
        function finish() {
            if (dead) return;
            var any = got.some(Boolean);
            if (!any && !(qlist && qlist.length)) { ensurePool().then(function () { if (!dead) put(quick(src, gens, ty), true); }); return; }   // a rede falhou: fica a lista local (espera pelos candidatos se ainda vierem a caminho)
            var l = any ? build() : qlist;
            if (any && l.length) { var rec = { t: Date.now(), list: compact(l) }; memRes[rk] = rec; ress.put(rk, rec); }
            put(l, true);
        }
        function refine() { if (refT || dead) return; refT = idle(function () { refT = 0; if (dead || settled >= gens.length || shown) return; if (got.some(Boolean)) put(build(), false); }, 200); }
        if (settled >= gens.length) { finish(); return h; }
        // 1) lista local (sem rede), assim que houver candidatos
        ensurePool().then(function () {
            if (dead || stage) return;
            qlist = quick(src, gens, ty);
            if (!got.some(Boolean) && qlist.length >= 4) put(qlist, false);
        });
        // 2) rede: o 1.º género sozinho (não disputa a largura de banda com os outros), os restantes logo a seguir
        function one(i) {
            return fetchCat(ty, gens[i]).then(function (v) { settled++; if (v) got[i] = v; if (!dead) { if (settled >= gens.length) { stage = 2; finish(); } else if (v) refine(); } });
        }
        var pend = [];
        gens.forEach(function (g, i) { var c = catNow(ty, g); if (!(c && c.fresh)) pend.push(i); });
        if (!pend.length) { finish(); return h; }
        var first = pend.shift(), rest = function () { pend.forEach(one); pend = []; };
        // gate: quem chama pode adiar a rede (ex.: até a imagem principal chegar); a lista local já está à vista
        // o 1.º género pede-se já (um só catálogo: quase não pesa na imagem principal); os restantes esperam pela imagem principal (gate) ou por h.now()
        // (o utilizador tocou em Semelhantes: arranca tudo em paralelo, já). Nunca se pede duas vezes.
        var started = false;
        function go() { if (dead || started) return; started = true; rest(); }
        h.now = go;
        one(first);
        (gate || function (f) { f(); })(go);
        return h;
    }
    // só aquece (ao tocar/pairar numa capa, já com a ficha): guarda tudo, não mostra nada
    var warmed = {};
    function warm(src) {
        if (!src || !src.id || warmed[src.id]) return; warmed[src.id] = 1;
        var gens = ((src.links || []).filter(function (x) { return x.category === 'Genres'; }).map(function (x) { return x.name; }));
        if (!gens.length) gens = src.genres || src.genre || [];
        idle(function () { ask(src, gens, null); }, 800);
    }
    FP.similar = { catalog: catalog, ask: ask, warm: warm };
})(window);
