// Pesquisar: mesmas fontes e mesma ordem da app atual (catálogos de pesquisa dos addons da conta + o índice em português do FramePlay),
// mesmo histórico (localStorage search_history, o da app atual) e mesmo filtro Filmes/Séries.
(function (w) {
    'use strict';
    var FP = w.FP, el = FP.el;
    var HIST = 'search_history', FILTER = 'gf-search-filter', SKIP = { channel: true, tv: true };   // canais e TV ao vivo não entram na grade

    // ---------- consulta (#/search?search=...) ----------
    function queryFromHash() {
        var m = location.hash.match(/^#\/search(?:\?(.*))?$/);
        if (!m) return null;
        return new URLSearchParams(m[1] || '').get('search') || '';
    }
    FP.searchQuery = queryFromHash;
    FP.searchGo = function (q) { location.hash = '#/search?' + new URLSearchParams({ search: q }).toString(); };

    // ---------- histórico (o mesmo da app atual) ----------
    function uid() {
        var p = FP.ls.getJSON('profile', null), u = p && p.auth && p.auth.user && p.auth.user._id;
        return u || FP.ls.get('fp.uid') || '';
    }
    function readHist() {
        var h = FP.ls.getJSON(HIST, null), u = uid();
        if (!h || typeof h !== 'object' || !h.items || (h.uid && u && h.uid !== u)) return { uid: u, items: {} };
        return h;
    }
    function history() {
        var h = readHist();
        return Object.keys(h.items).map(function (q) { return { q: q, t: Date.parse(h.items[q]) || 0 }; }).filter(function (x) { return x.q; })
            .sort(function (a, b) { return b.t - a.t; }).slice(0, 10).map(function (x) { return x.q; });
    }
    function addHist(q) {
        var h = readHist(); if (!h.uid) h.uid = uid();
        h.items[q] = new Date().toISOString();
        var ks = Object.keys(h.items);
        if (ks.length > 200) ks.sort(function (a, b) { return Date.parse(h.items[a]) - Date.parse(h.items[b]); }).slice(0, ks.length - 200).forEach(function (k) { delete h.items[k]; });
        FP.ls.setJSON(HIST, h);
    }
    function clearHist() { var h = readHist(); h.items = {}; FP.ls.setJSON(HIST, h); }
    FP.searchHistory = { list: history, add: addHist, clear: clearHist };
    // o histórico é da conta: guarda o código do utilizador quando a app atual ainda não o guardou
    if (FP.api && FP.api.signedIn() && !uid()) FP.api.getUser().then(function (u) { if (u && u._id) FP.ls.set('fp.uid', u._id); }).catch(function () {});

    // ---------- índice de títulos em português (data/search-index.json) ----------
    var idx = null, idxState = '', idxWait = [];
    function norm(s) {
        try { return String(s || '').normalize('NFD').replace(/[̀-ͯ]/g, '').toLowerCase().replace(/[^\p{L}\p{N}]+/gu, ' ').trim(); }
        catch (e) { return String(s || '').toLowerCase().replace(/[^a-z0-9]+/g, ' ').trim(); }
    }
    function loadIndex(cb) {
        if (idxState === 'ready') { cb(); return; }
        if (idxState === 'error') return;
        idxWait.push(cb);
        if (idxState) return;
        idxState = 'loading';
        FP.json(FP.DATA + 'search-index.json?v=' + FP.dataVer).then(function (d) {
            // monta o índice por fatias de ~6 ms (são dezenas de milhares de títulos: de uma vez, a Pesquisa congelava o telemóvel)
            var rows = d.t || [], out = new Array(rows.length), i = 0;
            (function slice() {
                var t0 = performance.now();
                while (i < rows.length) {
                    var r = rows[i], p = r[4] || '';
                    if (/^jw\d+$/.test(p)) p = 'https://images.justwatch.com/poster/' + p.slice(2) + '/s332/img';
                    out[i++] = { id: r[0], type: r[1] === 's' ? 'series' : 'movie', name: r[2], releaseInfo: r[3] || '', poster: p, n: ' ' + norm(r[2]) + ' ' };
                    if ((i & 63) === 0 && performance.now() - t0 > 6) break;
                }
                if (i < rows.length) { setTimeout(slice, 0); return; }
                idx = out; idxState = 'ready'; idxWait.splice(0).forEach(function (f) { f(); });
            })();
        }).catch(function () { idxState = 'error'; });
    }
    // aquece o índice antes de a pessoa abrir a Pesquisa (ao tocar no separador ou no campo): a primeira pesquisa já o encontra pronto
    FP.searchWarm = function () { loadIndex(function () {}); };
    // 0 = nome igual, 1 = começa assim, 2 = cada palavra começa uma palavra do nome, 3 = está dentro do nome (3+ letras)
    function localList(q) {
        if (!idx) return [];
        var nq = norm(q);
        if (nq.length < 2) return [];
        var tokens = nq.split(' '), buckets = [[], [], [], []], limit = 40;
        for (var i = 0; i < idx.length; i++) {
            var e = idx[i], n = e.n, sc = -1;
            if (n === ' ' + nq + ' ') sc = 0;
            else if (n.indexOf(' ' + nq) === 0) sc = 1;
            else {
                var pre = true, ins = true;
                for (var k = 0; k < tokens.length; k++) { if (n.indexOf(' ' + tokens[k]) < 0) pre = false; if (n.indexOf(tokens[k]) < 0) ins = false; }
                sc = pre ? 2 : (ins && nq.length >= 3 ? 3 : -1);
            }
            if (sc >= 0 && buckets[sc].length < limit) buckets[sc].push(e);
        }
        return buckets[0].concat(buckets[1], buckets[2], buckets[3]).slice(0, limit);
    }

    // ---------- catálogos de pesquisa dos addons da conta ----------
    function searchCatalogs(addons) {
        var out = [];
        (addons || []).forEach(function (a) {
            var m = a && a.manifest; if (!m || !Array.isArray(m.catalogs)) return;
            var base = FP.addons.base(a);
            if (!/^https?:/.test(base) || !hasCatalogResource(m)) return;
            m.catalogs.forEach(function (c) {
                if (!c || !c.id || !c.type || SKIP[c.type]) return;
                var ex = c.extra || [], ok = false, other = false;
                ex.forEach(function (e) { if (e && e.name === 'search') ok = true; else if (e && e.isRequired) other = true; });
                (c.extraSupported || []).forEach(function (n) { if (n === 'search') ok = true; });
                (c.extraRequired || []).forEach(function (n) { if (n !== 'search') other = true; });
                if (ok && !other) out.push({ base: base, type: c.type, id: c.id });
            });
        });
        return out;
    }
    function hasCatalogResource(m) { return (m.resources || []).some(function (r) { return r === 'catalog' || (r && r.name === 'catalog'); }); }
    function catUrl(c, q) { return c.base + '/catalog/' + encodeURIComponent(c.type) + '/' + encodeURIComponent(c.id) + '/search=' + encodeURIComponent(q) + '.json'; }

    // junta tudo: primeiro o índice em português; depois os catálogos intercalados (1º filme, 1ª série, 2º filme...), sem repetir códigos
    function collect(q, cats, got) {
        var lists = [], loading = false;
        cats.forEach(function (c, i) {
            var r = got[i];
            if (r === undefined) { loading = true; return; }
            if (r) lists.push(r.map(function (m) { return Object.assign({ type: c.type }, m); }));
        });
        var seen = {}, out = [];
        localList(q).forEach(function (m) { if (!seen[m.id]) { seen[m.id] = true; out.push(m); } });
        var max = Math.max.apply(null, [0].concat(lists.map(function (l) { return l.length; })));
        for (var i = 0; i < max; i++) lists.forEach(function (l) { var m = l[i]; if (m && m.id && !seen[m.id]) { seen[m.id] = true; out.push(m); } });
        return { items: out, loading: loading, total: cats.length };
    }

    function detailHref(m) { return '#/detail/' + encodeURIComponent(m.type) + '/' + encodeURIComponent(m.id); }
    function card(m, vis) {
        var a = el('a', 'fp-s-item'); a.href = detailHref(m); a.setAttribute('aria-label', m.name || 'Título'); a.setAttribute('data-fp', 'search-item');
        var box = el('span', 'fp-s-poster'), img = el('img');
        img.alt = ''; img.loading = 'lazy'; img.decoding = 'async';
        img.onload = function () { box.classList.add('img-ready'); if (vis) vis.unwatch(box); };
        img.onerror = function () { img.remove(); box.classList.add('no-img'); if (vis) vis.unwatch(box); };
        if (m.poster) { img.src = m.poster; if (vis) vis.watch(box); } else box.classList.add('no-img');
        box.appendChild(img); box.appendChild(el('span', 'fp-s-fallback', m.name || ''));
        a.appendChild(box); a.appendChild(el('span', 'fp-s-name', m.name || ''));
        return a;
    }

    FP.router.add('search', function () {
        var page = el('main', 'fp-search'), root = el('div', 'fp-s'); page.appendChild(root);
        var vis = FP.visWatcher(), q = queryFromHash() || '', alive = true, cancel = function () {}, filter = null, data = null, lastSig = '';
        try { filter = sessionStorage.getItem(FILTER) || null; } catch (e) {}

        function chips() {
            var bar = root.querySelector('.fp-s-filters');
            if (bar) return bar;
            bar = el('div', 'fp-s-filters'); bar.setAttribute('role', 'group'); bar.setAttribute('aria-label', 'Filtrar resultados');
            [['movie', 'Filmes'], ['series', 'Séries']].forEach(function (f) {
                var b = el('button', 'fp-s-chip', f[1]); b.type = 'button'; b.setAttribute('data-filter', f[0]); b.setAttribute('data-fp', 'search-filter-' + f[0]);
                b.addEventListener('click', function () {
                    filter = filter === f[0] ? null : f[0];
                    try { if (filter) sessionStorage.setItem(FILTER, filter); else sessionStorage.removeItem(FILTER); } catch (e) {}
                    lastSig = ''; window.scrollTo(0, 0); if (data) render();
                });
                bar.appendChild(b);
            });
            root.insertBefore(bar, root.firstChild);
            return bar;
        }
        function render() {
            var bar = chips();
            [].forEach.call(bar.children, function (b) { var on = b.getAttribute('data-filter') === filter; b.classList.toggle('is-active', on); b.setAttribute('aria-pressed', on ? 'true' : 'false'); });
            var items = filter ? data.items.filter(function (m) { return m.type === filter; }) : data.items;
            var sig = (filter || '*') + '|' + items.map(function (m) { return m.id; }).join(',') + '|' + (data.loading && !items.length ? 'L' : '');
            var body = root.querySelector('.fp-s-body');
            if (sig === lastSig && body) return;
            lastSig = sig;
            if (!body) { body = el('div', 'fp-s-body'); root.appendChild(body); }
            vis.stop(); vis = FP.visWatcher();   // os cartões antigos saem: o observador também
            body.replaceChildren();
            if (!items.length) {
                if (data.loading || !data.total) {
                    var grid = el('div', 'fp-s-grid'); grid.setAttribute('data-fp', 'search-loading');
                    for (var i = 0; i < 9; i++) grid.appendChild(el('div', 'fp-s-skel'));
                    body.appendChild(grid);
                } else body.appendChild(el('div', 'fp-s-empty', filter === 'movie' ? 'Nenhum filme encontrado.' : filter === 'series' ? 'Nenhuma série encontrada.' : 'Nenhum resultado encontrado.'));
                return;
            }
            var g = el('div', 'fp-s-grid'), frag = document.createDocumentFragment();
            items.forEach(function (m) { frag.appendChild(card(m, vis)); });
            g.appendChild(frag); body.appendChild(g);
        }

        function idle() {
            var items = history(), box = el('div', 'fp-s-idle');
            if (!items.length) { box.appendChild(el('div', 'fp-s-hint', 'Pesquise filmes e séries')); root.appendChild(box); return; }
            var head = el('div', 'fp-s-idle-head');
            head.appendChild(el('h2', 'fp-s-idle-title', 'Pesquisas recentes'));
            var clear = el('button', 'fp-s-clear', 'Limpar'); clear.type = 'button'; clear.setAttribute('data-fp', 'search-clear');
            clear.addEventListener('click', function () { clearHist(); root.replaceChildren(); idle(); });
            head.appendChild(clear); box.appendChild(head);
            var list = el('div', 'fp-s-recent');
            items.forEach(function (h) {
                var a = el('a', 'fp-s-chip fp-s-recent-item', h); a.href = '#/search?' + new URLSearchParams({ search: h }).toString(); a.setAttribute('data-fp', 'search-recent');
                list.appendChild(a);
            });
            box.appendChild(list); root.appendChild(box);
        }

        function run() {
            var term = q.trim();
            addHist(q);
            data = { items: [], loading: true, total: 1 }; render();
            var got = [], cats = [], stopped = false, ctls = [];
            cancel = function () { stopped = true; ctls.forEach(function (c) { try { c.abort(); } catch (e) {} }); };
            function update() { if (stopped || !alive) return; data = collect(term, cats, got); render(); }
            loadIndex(update);
            FP.store.addonsNow().then(function (addons) {
                if (stopped) return;
                cats = searchCatalogs(addons); got = cats.map(function () { return undefined; });
                if (!cats.length) { update(); return; }
                cats.forEach(function (c, i) {
                    var ctl = typeof AbortController === 'function' ? new AbortController() : null; if (ctl) ctls.push(ctl);
                    fetch(catUrl(c, term), ctl ? { signal: ctl.signal } : undefined).then(function (r) { if (!r.ok) throw new Error('HTTP ' + r.status); return r.json(); })
                        .then(function (d) { got[i] = ((d && d.metas) || []).filter(function (m) { return m && m.id; }); }, function () { got[i] = null; })
                        .then(update);
                });
                update();
            }, function () { got = []; cats = []; update(); });
        }

        if (!q.trim()) idle(); else run();
        return { el: page, destroy: function () { alive = false; cancel(); vis.stop(); }, shown: function () { var i = FP.searchInput; if (i) { i.value = q; try { i.focus(); } catch (e) {} } } };
    });
})(window);
