// «Surpresa»: o botão do Início (telemóvel: cartão; Mac: botão junto da pesquisa) e o ecrã do resultado. A escolha é a de surpresa-regra.js (igual à da TV);
// aqui só se juntam os dados: até 4 vistos + 4 de Mais tarde (a ficha de cada um fica guardada) e os catálogos «top» dos 2 géneros que mais aparecem.
(function (w) {
    'use strict';
    var FP = w.FP, el = FP.el, R = FP.surpresaRegra;
    var SHUFFLE = 'M3 7h3.5c1.5 0 2.6.7 3.4 1.9l4.2 6.2c.8 1.2 1.9 1.9 3.4 1.9H21M3 17h3.5c1.5 0 2.6-.7 3.4-1.9M14.1 8.9C14.9 7.7 16 7 17.5 7H21M18.5 4.5 21 7l-2.5 2.5M18.5 14.5 21 17l-2.5 2.5';
    var CLOSE = 'M6 6l12 12M18 6 6 18', PLAY = 'M7 4.5v15l13-7.5z', PLUS = 'M12 5v14M5 12h14', CHECK = 'M5 12.5l4.5 4.5L19 7.5', FILM = 'M4 5h16v14H4zM10 9.5v5l4.5-2.5z';
    var META = 'fp.sur.m1', META_MAX = 60, PER_KIND = 4;
    var shown = {}, cur = null;

    // ---------- dados ----------
    function profileId() { return (FP.profiles && FP.profiles.id()) || ''; }
    function library() {
        var S = FP.store;
        if (!FP.api.signedIn() || S.libReady) return Promise.resolve(S.lib || {});
        return S.refreshLibrary();   // sem a biblioteca toda não se sabe o que já foi visto: se falhar, é erro («Tentar de novo»)
    }
    function seedItems(lib) {
        var seen = [], later = [], all = [];
        Object.keys(lib).forEach(function (id) {
            var it = lib[id], st = (it && it.state) || {};
            if (!it || !/^tt\d+$/.test(id) || (it.type !== 'movie' && it.type !== 'series')) return;
            if (R.seen(st)) { all.push(id); seen.push({ it: it, t: String(st.lastWatched || it._mtime || '') }); }
            else if (!it.removed && !it.temp) later.push({ it: it, t: String(it._ctime || '') });
        });
        function top(l) { return l.sort(function (a, b) { return a.t < b.t ? 1 : a.t > b.t ? -1 : 0; }).slice(0, PER_KIND).map(function (x) { return x.it; }); }
        return { seen: top(seen), later: top(later), watched: all };
    }
    function list(v) { return Array.isArray(v) ? v : (v ? [v] : []); }
    function slim(m) { return { genres: list(m.genres || m.genre), cast: list(m.cast).slice(0, 4), director: list(m.director), releaseInfo: m.releaseInfo || m.year || '', released: m.released || '', imdbRating: m.imdbRating || '' }; }
    // a ficha de cada semente, guardada no aparelho (só o que a regra lê); sem rede fica sem géneros, não falha
    function seedMeta(it) {
        var all = FP.ls.getJSON(META, {});
        if (all[it._id]) return Promise.resolve(all[it._id]);
        return FP.addons.meta(it.type, it._id).then(function (m) {
            var c = FP.ls.getJSON(META, {}), ks;
            c[it._id] = slim(m); ks = Object.keys(c);
            while (ks.length > META_MAX) delete c[ks.shift()];
            FP.ls.setJSON(META, c); return c[it._id] || slim(m);
        }, function () { return null; });
    }
    function assign(a, b) { for (var k in b) a[k] = b[k]; return a; }
    function gather() {
        return library().then(function (lib) {
            var s = seedItems(lib), items = s.seen.concat(s.later);
            return Promise.all(items.map(seedMeta)).then(function (metas) {
                var seeds = [], cands = [], count = {};
                items.forEach(function (it, i) {
                    var m = metas[i] || {}, kind = i < s.seen.length ? 'seen' : 'later';
                    seeds.push(assign({ id: it._id, name: it.name, poster: it.poster, kind: kind, genres: [], cast: [], director: [] }, m));
                    if (kind === 'later' && metas[i]) cands.push(assign({ id: it._id, type: it.type, name: it.name, poster: it.poster, later: true }, m));
                    (m.genres || []).forEach(function (g) { count[g] = (count[g] || 0) + 1; });
                });
                var genres = Object.keys(count).sort(function (a, b) { return count[b] - count[a]; }).slice(0, 2);
                if (!genres.length) genres = [''];
                var asks = [];
                genres.forEach(function (g) { ['movie', 'series'].forEach(function (ty) { asks.push(FP.similar.catalog(ty, g).then(function (v) { return v && v.map(function (m) { return assign(assign({}, m), { type: m.type || ty }); }); })); }); });
                return Promise.all(asks).then(function (cats) {
                    if (!cats.some(Boolean)) throw new Error('sem catálogos');
                    cats.forEach(function (v) { (v || []).forEach(function (m) { cands.push(m); }); });
                    return { seeds: seeds, cands: cands, watched: s.watched };
                });
            });
        });
    }
    // escolhe e traz a ficha do escolhido; um que afinal ainda não estreou fica de fora e escolhe-se outro (até 3)
    function choose(data) {
        var p = profileId(), done = shown[p] || (shown[p] = []), tries = 0;
        function ask(excl) { return R.pick({ seeds: data.seeds, cands: data.cands, exclude: excl, today: FP.today(), r1: Math.random(), r2: Math.random() }); }
        function next() {
            var r = ask(data.watched.concat(done));
            if (!r && done.length) { done.length = 0; r = ask(data.watched); }   // já saíram todos: recomeça
            if (!r) return Promise.resolve(null);
            var c = data.cands.filter(function (x) { return x.id === r.id; })[0];
            done.push(r.id);
            return FP.addons.meta(c.type, c.id).then(function (m) { return m; }, function () { return null; }).then(function (m) {
                if (m && String(m.released || '').slice(0, 10) > FP.today() && ++tries < 3) return next();
                return { pick: r, item: c, meta: m || {}, seeds: data.seeds };
            });
        }
        return next();
    }
    // o nome em português vem do índice (os catálogos do Cinemeta são em inglês)
    function named(res) {
        if (!res || FP.lang() !== 'pt') return res;
        return new Promise(function (ok) { FP.data.index(function () { var e = (FP.data.indexMap() || {})[res.item.id]; if (e && e.name) res.name = e.name; ok(res); }, false); });
    }

    // ---------- ecrã ----------
    function button(cls, fp, path, label, fill) {
        var b = el('button', 'fp-sur-btn ' + cls); b.type = 'button'; b.setAttribute('data-fp', fp);
        if (path) b.appendChild(FP.svg(path, 18, !!fill, 1.8));
        b.appendChild(el('span', null, label));
        return b;
    }
    function runtime(r) {
        var m = r && String(r).match(/(\d+)\s*min/), n = m && +m[1];
        return !n ? '' : n >= 60 ? Math.floor(n / 60) + ' h' + (n % 60 ? ' ' + (n % 60) + ' min' : '') : n + ' min';
    }
    function playTrailer(yt, name) {
        var N = w.FramePlayNative || w.GabiFlixNative;
        if (FP.app === 'mac' && N && typeof N.playTrailer === 'function') { try { N.playTrailer(String(yt), String(name || '')); return; } catch (e) {} }
        if (FP.app === 'android' && FP.trailer && FP.trailer.open(yt, name)) return;
        w.open('https://www.youtube.com/watch?v=' + encodeURIComponent(yt), '_blank');
    }
    // «Porque viste X / guardaste Y»: só o que a regra confirmou para este título
    function why(res) {
        var p = res.pick, title = '', sub = '', names = [];
        if (p.from === 'later') title = FP.t('Está no teu Mais tarde');
        else if (p.from === 'popular') { title = FP.t('Popular agora'); sub = FP.t('Ainda não há histórico neste perfil.'); }
        else if (p.seen) { title = FP.t('Porque viste {a}', { a: p.seen }); names.push(p.seen); if (p.later) { sub = FP.t('e guardaste {a} em Mais tarde.', { a: p.later }); names.push(p.later); } }
        else if (p.later) { title = FP.t('Porque guardaste {a}', { a: p.later }); names.push(p.later); }
        if (!title) return null;
        var box = el('div', 'fp-sur-why'); box.setAttribute('data-fp', 'surpresa-porque');
        names.forEach(function (n) { var s = res.seeds.filter(function (x) { return x.name === n; })[0]; if (s && s.poster) box.appendChild(FP.img(s.poster)); });
        var tx = el('div'); tx.appendChild(el('p', 'fp-sur-why-t', title)); if (sub) tx.appendChild(el('p', 'fp-sur-why-s', sub)); box.appendChild(tx);
        return box;
    }
    function skeleton(body) {
        body.textContent = ''; body.setAttribute('aria-busy', 'true');
        var art = el('div', 'fp-sur-art'); art.appendChild(el('div', 'fp-sur-poster is-skel')); body.appendChild(art);
        var info = el('div', 'fp-sur-info'); info.setAttribute('data-fp', 'surpresa-skel');
        ['is-title', 'is-meta', 'is-why', 'is-main', 'is-row'].forEach(function (c) { info.appendChild(el('div', 'fp-sur-skel is-skel ' + c)); });
        body.appendChild(info);
    }
    function message(c, text, retry) {
        c.body.textContent = ''; c.body.removeAttribute('aria-busy');
        var m = el('div', 'fp-sur-msg'); m.setAttribute('role', 'alert'); m.appendChild(el('p', null, text));
        if (retry) { var b = button('is-main', 'surpresa-retry', '', FP.t('Tentar de novo')); b.addEventListener('click', function () { roll(c); }); m.appendChild(b); }
        c.body.appendChild(m);
    }
    function paint(c, res) {
        var m = res.meta, it = res.item, name = res.name || m.name || it.name, type = m.type || it.type;
        var item = { id: it.id, type: type, name: name, poster: m.poster || it.poster || '' };
        c.body.textContent = ''; c.body.removeAttribute('aria-busy');
        c.bg.textContent = ''; var bg = m.background || FP.backdrop(it.id); if (bg) c.bg.appendChild(FP.img(bg));
        var art = el('div', 'fp-sur-art'), poster = el('div', 'fp-sur-poster'); if (item.poster) poster.appendChild(FP.img(FP.bigPoster(item.poster), true, item.poster)); art.appendChild(poster); c.body.appendChild(art);
        var info = el('div', 'fp-sur-info');
        var h = el('h2', 'fp-sur-name', name); h.setAttribute('data-fp', 'surpresa-nome'); info.appendChild(h);
        var year = String(m.releaseInfo || it.releaseInfo || m.year || '').replace(/[–-]$/, '');
        info.appendChild(el('p', 'fp-sur-meta', [year, type === 'series' ? FP.t('Série') : FP.t('Filme'), runtime(m.runtime)].filter(Boolean).join(' · ')));
        var reason = why(res); if (reason) info.appendChild(reason);
        var acts = el('div', 'fp-sur-acts');
        var see = button('is-main', 'surpresa-ver', PLAY, FP.t('Ver'), true);
        see.addEventListener('click', function () { close(); FP.openTitle(assign({ background: bg }, item)); });
        acts.appendChild(see);
        var row = el('div', 'fp-sur-row');
        var tr = (m.trailerStreams || [])[0], yt = (tr && (tr.ytId || tr.yt)) || ((m.trailers || [])[0] || {}).source;
        if (yt) { var t = button('', 'surpresa-trailer', FILM, FP.t('Trailer')); t.addEventListener('click', function () { playTrailer(yt, name); }); row.appendChild(t); }
        var later = button('', 'surpresa-tarde', PLUS, FP.t('Mais tarde'));
        function mark() {
            var on = FP.store.inLibrary(item.id);
            later.setAttribute('aria-pressed', on ? 'true' : 'false');
            later.replaceChild(FP.svg(on ? CHECK : PLUS, 18, false, 1.8), later.firstChild);
            later.setAttribute('aria-label', on ? FP.t('Em Mais tarde') : FP.t('Mais tarde'));
        }
        later.addEventListener('click', function () { FP.store.setInLibrary(item, !FP.store.inLibrary(item.id)).catch(function () {}); });
        if (c.off) c.off(); c.off = FP.on('library', mark); mark(); row.appendChild(later);
        var again = button('', 'surpresa-outra', SHUFFLE, FP.t('Outra')); again.addEventListener('click', function () { roll(c); }); row.appendChild(again);
        acts.appendChild(row); info.appendChild(acts);
        info.appendChild(el('p', 'fp-sur-note', FP.t('Não repete o que já viste')));
        c.body.appendChild(info);
        try { see.focus({ preventScroll: true }); } catch (e) {}
    }
    function roll(c) {
        var n = ++c.n;
        if (c.off) { c.off(); c.off = null; }
        skeleton(c.body);
        gather().then(choose).then(named).then(function (res) {
            if (cur !== c || c.n !== n) return;
            if (res) paint(c, res); else message(c, FP.t('Não há nada novo para sugerir.'), false);
        }).catch(function () { if (cur === c && c.n === n) message(c, FP.t('Não foi possível carregar.'), true); });
    }
    function close() {
        if (!cur) return false;
        var c = cur; cur = null;
        if (c.off) c.off();
        document.removeEventListener('keydown', c.onKey, true); document.removeEventListener('focusin', c.onFocus, true); w.removeEventListener('hashchange', close);
        FP.closeMenu = c.prevClose;
        c.box.remove(); document.documentElement.removeAttribute('data-fp-surpresa');
        try { if (c.opener && c.opener.focus) c.opener.focus({ preventScroll: true }); } catch (e) {}
        return true;
    }
    function trailerOpen() { return !!(FP.trailer && FP.trailer.isOpen && FP.trailer.isOpen()); }
    function open() {
        if (cur) return;
        var box = el('div', 'fp-sur'); box.setAttribute('role', 'dialog'); box.setAttribute('aria-modal', 'true'); box.setAttribute('aria-label', FP.t('Surpresa')); box.setAttribute('data-fp', 'surpresa');
        var bg = el('div', 'fp-sur-bg'); bg.setAttribute('aria-hidden', 'true');
        var head = el('div', 'fp-sur-head'), x = el('button', 'fp-sur-x'); x.type = 'button'; x.setAttribute('aria-label', FP.t('Fechar')); x.setAttribute('data-fp', 'surpresa-x'); x.appendChild(FP.svg(CLOSE, 20, false, 1.8)); x.addEventListener('click', close);
        head.appendChild(x); head.appendChild(el('p', 'fp-sur-h', FP.t('Surpresa')));
        var body = el('div', 'fp-sur-body');
        box.appendChild(bg); box.appendChild(head); box.appendChild(body);
        var c = cur = { box: box, bg: bg, body: body, n: 0, off: null, opener: document.activeElement, prevClose: FP.closeMenu };
        c.onKey = function (e) { if (e.key === 'Escape' && !trailerOpen()) { e.preventDefault(); e.stopPropagation(); close(); } };
        c.onFocus = function (e) { if (!box.contains(e.target) && !trailerOpen()) x.focus(); };
        FP.closeMenu = function () { if (trailerOpen()) { FP.trailer.close(); return true; } return close(); };   // o Voltar da app fecha primeiro o que está por cima
        document.addEventListener('keydown', c.onKey, true); document.addEventListener('focusin', c.onFocus, true); w.addEventListener('hashchange', close);
        document.body.appendChild(box); document.documentElement.setAttribute('data-fp-surpresa', '');
        x.focus({ preventScroll: true });
        roll(c);
    }

    // a entrada no Início: no Mac um botão ao lado da pesquisa; no telemóvel um cartão com três capas da biblioteca
    function entry(mac) {
        var b = el('button', mac ? 'fp-sur-pill' : 'fp-sur-card'); b.type = 'button'; b.setAttribute('data-fp', 'ini-surpresa');
        b.addEventListener('click', open);
        if (mac) { b.appendChild(FP.svg(SHUFFLE, 18, false, 1.8)); b.appendChild(el('span', null, FP.t('Surpresa'))); return b; }
        var fan = el('span', 'fp-sur-fan'), spots = [0, 1, 2].map(function () { return fan.appendChild(el('span')); });
        function covers() {
            var lib = FP.store.lib || {};
            Object.keys(lib).map(function (k) { return lib[k]; }).filter(function (it) { return it && it.poster && !it.removed; }).slice(0, 3).forEach(function (it, i) {
                if (spots[i].getAttribute('data-src') !== it.poster) { spots[i].setAttribute('data-src', it.poster); spots[i].textContent = ''; spots[i].appendChild(FP.img(it.poster)); }
            });
        }
        b._off = FP.on('library', covers); covers();
        var tx = el('span', 'fp-sur-card-tx'); tx.appendChild(el('span', 'fp-sur-card-t', FP.t('Surpresa'))); tx.appendChild(el('span', 'fp-sur-card-s', FP.t('Escolhemos por ti')));
        var go = el('span', 'fp-sur-card-go'); go.appendChild(FP.svg(SHUFFLE, 20, false, 1.9));
        b.appendChild(fan); b.appendChild(tx); b.appendChild(go);
        return b;
    }

    FP.surpresa = { open: open, close: close, entry: entry };
})(window);
