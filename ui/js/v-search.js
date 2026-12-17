// Pesquisar: catálogos de pesquisa dos addons da conta + o índice em português do FramePlay, histórico (localStorage search_history) e filtro Filmes/Séries.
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
    FP.searchGo = function (q) { location.hash = '#/search?' + new URLSearchParams({ search: q }).toString(); };

    // ---------- histórico ----------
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
    // o histórico é da conta: guarda o código do utilizador se ainda não estiver guardado
    if (FP.api && FP.api.signedIn() && !uid()) FP.api.getUser().then(function (u) { if (u && u._id) FP.ls.set('fp.uid', u._id); }).catch(function () {});

    // ---------- índice de títulos em português: um só, em data.js (FP.data.index), partilhado com o Mais Tarde ----------
    var norm = FP.data.norm;
    function loadIndex(cb) { FP.data.index(cb, true); }
    // aquece o índice antes de a pessoa abrir a Pesquisa (ao tocar no separador ou no campo): a primeira pesquisa já o encontra pronto
    FP.searchWarm = function () { loadIndex(function () {}); };
    // 0 = nome igual, 1 = começa assim, 2 = cada palavra começa uma palavra do nome, 3 = está dentro do nome (3+ letras)
    function localList(q) {
        var idx = FP.data.indexNow();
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
                var ex = c.extra || [], ok = false, other = false, skip = false;
                ex.forEach(function (e) { if (e && e.name === 'search') ok = true; else if (e && e.name === 'skip') skip = true; else if (e && e.isRequired) other = true; });
                (c.extraSupported || []).forEach(function (n) { if (n === 'search') ok = true; else if (n === 'skip') skip = true; });
                (c.extraRequired || []).forEach(function (n) { if (n !== 'search') other = true; });
                if (ok && !other) out.push({ base: base, type: c.type, id: c.id, skip: skip });
            });
        });
        return out;
    }
    function hasCatalogResource(m) { return (m.resources || []).some(function (r) { return r === 'catalog' || (r && r.name === 'catalog'); }); }
    function catUrl(c, q, skip) { return c.base + '/catalog/' + encodeURIComponent(c.type) + '/' + encodeURIComponent(c.id) + '/search=' + encodeURIComponent(q) + (skip ? '&skip=' + skip : '') + '.json'; }

    // ---------- limpeza e ordem ----------
    var JUNK = /\b(reactions?|reacts?|blind wave|abridged|fan film|fan edit|trailers?|teasers?|making of|behind the scenes)\b/;
    var failedPoster = {};   // ids cuja capa não carregou de nenhuma maneira: vão para o fim
    function yearOf(m) { return String(m.releaseInfo || m.year || '').trim(); }
    function isJunk(m, local) {
        if (JUNK.test(norm(m.name || ''))) return true;
        return !local && !yearOf(m) && !m.poster;
    }
    // capas por ordem: a do catálogo, a média do metahub, a do índice local (mesmo código)
    function posterChain(m) {
        var out = [];
        function add(u) { if (u && out.indexOf(u) < 0) out.push(u); }
        add(m.poster);
        if (/^tt\d+$/.test(m.id || '')) add('https://images.metahub.space/poster/medium/' + m.id + '/img');
        var map = FP.data.indexMap && FP.data.indexMap(), e = map && map[m.id]; if (e) add(e.poster);
        return out;
    }
    // título igual ao termo (sem acentos/maiúsculas) primeiro; capa que falhou por último; mantém a ordem de chegada dentro de cada grupo
    function rank(items, q) {
        var nq = norm(q).trim();
        function g(m) { return failedPoster[m.id] ? 2 : (nq && norm(m.name || '').trim() === nq ? 0 : 1); }
        return items.map(function (m, i) { return { m: m, i: i, g: g(m) }; }).sort(function (a, b) { return a.g - b.g || a.i - b.i; }).map(function (x) { return x.m; });
    }

    // junta tudo: primeiro o índice em português; depois os catálogos intercalados (1º filme, 1ª série, 2º filme...), sem repetir códigos
    function collect(q, cats, got) {
        var localIds = {}, imap = FP.data.indexMap && FP.data.indexMap();
        var lists = [], loading = false;
        cats.forEach(function (c, i) {
            var r = got[i];
            if (r === undefined) { loading = true; return; }
            if (r) lists.push(r.map(function (m) { var o = Object.assign({ type: c.type }, m), e = imap && imap[m.id]; if (e && e.type && e.type !== o.type) o.type = e.type; return o; }));   // o índice local já sabe o tipo certo
        });
        var seen = {}, out = [];
        localList(q).forEach(function (m) { if (!seen[m.id]) { seen[m.id] = true; localIds[m.id] = 1; out.push(m); } });
        var max = Math.max.apply(null, [0].concat(lists.map(function (l) { return l.length; })));
        for (var i = 0; i < max; i++) lists.forEach(function (l) { var m = l[i]; if (m && m.id && !seen[m.id] && !isJunk(m, false)) { seen[m.id] = true; out.push(m); } });
        // mesmo nome e ano: fica o que tem capa (o 1.º se ambos ou nenhum)
        var byKey = {}, drop = {};
        out.forEach(function (m) {
            var key = norm(m.name || '') + '|' + yearOf(m); if (!yearOf(m)) return;
            var o = byKey[key];
            if (!o) { byKey[key] = m; return; }
            if (!o.poster && m.poster) { drop[o.id] = 1; byKey[key] = m; } else drop[m.id] = 1;
        });
        out = out.filter(function (m) { return !drop[m.id]; });
        return { items: rank(out, q), loading: loading, total: cats.length };
    }

    function detailHref(m) { return '#/detail/' + encodeURIComponent(m.type) + '/' + encodeURIComponent(m.id); }
    var onFail = null;
    function card(m, vis) {
        var a = el('a', 'fp-s-item'); a.href = detailHref(m); a.setAttribute('aria-label', m.name || FP.t('Título')); a.setAttribute('data-fp', 'search-item');
        var box = el('span', 'fp-s-poster'), img = el('img');
        img.alt = ''; img.loading = 'lazy'; img.decoding = 'async';
        img.onload = function () { box.classList.add('img-ready'); if (vis) vis.unwatch(box); };
        var tried = [], first = posterChain(m)[0];
        function giveUp() { img.remove(); box.classList.add('no-img'); if (vis) vis.unwatch(box); if (!failedPoster[m.id]) { failedPoster[m.id] = 1; if (onFail) onFail(); } }
        img.onerror = function () {
            // tenta a capa seguinte (cada endereço só uma vez, sem ciclo); sem mais nenhuma, fica o nome e o cartão vai para o fim
            var next = posterChain(m).filter(function (u) { return tried.indexOf(u) < 0; })[0];
            if (next) { tried.push(next); img.src = next; } else giveUp();
        };
        if (first) { tried.push(first); img.src = first; if (vis) vis.watch(box); } else { box.classList.add('no-img'); failedPoster[m.id] = 1; }
        box.appendChild(img); box.appendChild(el('span', 'fp-s-fallback', m.name || ''));
        a.appendChild(box); a.appendChild(el('span', 'fp-s-name', m.name || ''));
        return a;
    }

    FP.router.add('search', function () {
        var page = el('main', 'fp-search'), root = el('div', 'fp-s'); page.appendChild(root);
        var vis = FP.visWatcher(), q = queryFromHash() || '', alive = true, cancel = function () {}, filter = null, data = null, lastSig = '', grid = null, nodes = {};
        try { filter = sessionStorage.getItem(FILTER) || null; } catch (e) {}

        function chips() {
            var bar = root.querySelector('.fp-s-filters');
            if (bar) return bar;
            bar = el('div', 'fp-s-filters'); bar.setAttribute('role', 'group'); bar.setAttribute('aria-label', FP.t('Filtrar resultados'));
            [['movie', FP.t('Filmes')], ['series', FP.t('Séries')]].forEach(function (f) {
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
            if (!items.length) {
                vis.stop(); vis = FP.visWatcher(); grid = null; nodes = {};
                body.replaceChildren();
                if (data.loading || !data.total) {
                    var sk = el('div', 'fp-s-grid'); sk.setAttribute('data-fp', 'search-loading');
                    for (var i = 0; i < 9; i++) sk.appendChild(el('div', 'fp-s-skel'));
                    body.appendChild(sk);
                } else body.appendChild(el('div', 'fp-s-empty', filter === 'movie' ? FP.t('Nenhum filme encontrado.') : filter === 'series' ? FP.t('Nenhuma série encontrada.') : FP.t('Nenhum resultado encontrado.')));
                return;
            }
            // a grelha cresce com cada catálogo que responde: os cartões que já lá estão ficam (imagens e posição), só entram, saem ou mudam de sítio os que mudaram
            if (!grid || grid.parentNode !== body) { vis.stop(); vis = FP.visWatcher(); nodes = {}; body.replaceChildren(); grid = el('div', 'fp-s-grid'); body.appendChild(grid); }
            var want = {};
            items.forEach(function (m) { want[m.id] = 1; });
            Object.keys(nodes).forEach(function (id) { if (!want[id]) { vis.unwatch(nodes[id].firstChild); nodes[id].remove(); delete nodes[id]; } });
            var ref = grid.firstChild;
            items.forEach(function (m) {
                var n = nodes[m.id] || (nodes[m.id] = card(m, vis));
                if (n === ref) ref = ref.nextSibling; else grid.insertBefore(n, ref);
            });
        }

        // T6: 6 géneros à mão (tocar pesquisa pelo nome do género)
        function genresBox() {
            var g = el('section', 'fp-s-genres'); g.appendChild(el('h2', 'fp-s-idle-title', FP.t('Géneros')));
            var l = el('div', 'fp-s-genre-list');
            ['Ação', 'Comédia', 'Drama', 'Terror', 'Ficção científica', 'Animação'].forEach(function (n) {
                var a = el('a', 'fp-s-genre', FP.t(n)); a.href = '#/search?' + new URLSearchParams({ search: n }).toString(); a.setAttribute('data-fp', 'search-genre'); l.appendChild(a);
            });
            g.appendChild(l); return g;
        }
        function idle() {
            var items = history(), box = el('div', 'fp-s-idle');
            if (!items.length) { box.appendChild(el('div', 'fp-s-hint', FP.t('Pesquise filmes e séries'))); box.appendChild(genresBox()); root.appendChild(box); return; }
            var head = el('div', 'fp-s-idle-head');
            head.appendChild(el('h2', 'fp-s-idle-title', FP.t('Pesquisas recentes')));
            var clear = el('button', 'fp-s-clear', FP.t('Limpar')); clear.type = 'button'; clear.setAttribute('data-fp', 'search-clear');
            clear.addEventListener('click', function () { clearHist(); root.replaceChildren(); idle(); });
            head.appendChild(clear); box.appendChild(head);
            var list = el('div', 'fp-s-recent');
            items.forEach(function (h) {
                var a = el('a', 'fp-s-chip fp-s-recent-item', h); a.href = '#/search?' + new URLSearchParams({ search: h }).toString(); a.setAttribute('data-fp', 'search-recent');
                list.appendChild(a);
            });
            box.appendChild(list); box.appendChild(genresBox()); root.appendChild(box);
        }

        function run() {
            var term = q.trim();
            addHist(q);
            data = { items: [], loading: true, total: 1 }; render();
            var got = [], cats = [], stopped = false, ctls = [];
            cancel = function () { stopped = true; ctls.forEach(function (c) { try { c.abort(); } catch (e) {} }); };
            function update() { if (stopped || !alive) return; data = collect(term, cats, got); render(); }
            var rq = 0; onFail = function () { if (rq) return; rq = setTimeout(function () { rq = 0; update(); }, 500); };
            loadIndex(update);
            FP.store.addonsNow().then(function (addons) {
                if (stopped) return;
                cats = searchCatalogs(addons); got = cats.map(function () { return undefined; });
                if (!cats.length) { update(); return; }
                cats.forEach(function (c, i) {
                    var ctl = typeof AbortController === 'function' ? new AbortController() : null; if (ctl) ctls.push(ctl);
                    function page(skip) { return FP.fetch(catUrl(c, term, skip), { signal: ctl ? ctl.signal : undefined, timeout: 10000 }).then(function (r) { if (!r.ok) throw new Error('HTTP ' + r.status); return r.json(); }).then(function (d) { return ((d && d.metas) || []).filter(function (m) { return m && m.id; }); }); }
                    page(0).then(function (l) { got[i] = l; return l; }, function () { got[i] = null; return null; })
                        .then(function (l) { update(); return l; })
                        .then(function (l) {
                            // 2.ª página (o Cinemeta devolve ~20 por pedido): só se a 1.ª veio cheia e o catálogo aceita skip
                            if (stopped || !c.skip || !l || l.length < 15) return;
                            return page(l.length).then(function (l2) { if (!stopped) { got[i] = got[i].concat(l2.slice(0, 40)); update(); } }, function () {});
                        });
                });
                update();
            }, function () { got = []; cats = []; update(); });
        }

        if (!q.trim()) idle(); else run();
        // shown: no telemóvel, ao voltar de uma ficha com resultados, o teclado não abre por cima deles
        return { el: page, destroy: function () { alive = false; cancel(); vis.stop(); }, shown: function () { var i = FP.searchInput; if (i) { if (i.value !== q) i.value = q; if (!q || !(w.matchMedia && w.matchMedia('(pointer: coarse)').matches)) { try { i.focus(); } catch (e) {} } } } };
    });
})(window);
