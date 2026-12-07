// Descobrir: catálogos dos addons (tipo, catálogo, filtros), grelha com páginas seguintes ao rolar e pré-visualização do título escolhido.
// Mesmas regras da app atual: o que se vê vem dos catálogos dos addons instalados; a lista de títulos vem do próprio addon, cem de cada vez.
(function (w) {
    'use strict';
    var FP = w.FP, el = FP.el, S = FP.store, PAGE = 100;
    var CHEV = 'M98 190.06l139.78 163.12a24 24 0 0 0 36.44 0L414 190.06c13.34-15.57 2.28-39.62-18.22-39.62h-279.6c-20.5 0-31.56 24.05-18.18 39.62z';
    var MOBILE = '(max-width: 640px)';

    function ico(name, cls) { var s = FP.oldIcon(name); if (cls) s.setAttribute('class', cls); return s; }
    function baseOf(url) { return String(url || '').replace(/\/manifest\.json.*$/, ''); }
    function typeLabel(type) { return FP.tPrefix(type, 'TYPE_'); }
    function catTitle(a, id, name) { return FP.tPrefix(String(a.manifest.id).split('.').join('_') + '_' + id, 'CATALOG_', name); }
    function tick() { var s = chev('fp-lib-watched-ico'), p = s.querySelector('path'); p.setAttribute('d', 'M421 128 197 384l-96-96'); p.setAttribute('fill', 'none'); p.setAttribute('stroke', 'currentColor'); p.setAttribute('stroke-width', '60'); p.setAttribute('stroke-linecap', 'round'); p.setAttribute('stroke-linejoin', 'round'); return s; }
    function detailHref(m) { return '#/detail/' + encodeURIComponent(m.type) + '/' + encodeURIComponent(m.id); }
    function chev(cls) {
        var s = document.createElementNS('http://www.w3.org/2000/svg', 'svg'), p = document.createElementNS('http://www.w3.org/2000/svg', 'path');
        s.setAttribute('viewBox', '0 0 512 512'); s.setAttribute('aria-hidden', 'true'); s.setAttribute('class', cls); p.setAttribute('d', CHEV); p.setAttribute('fill', 'currentColor'); s.appendChild(p); return s;
    }

    // ---- que catálogos há (os dos addons instalados que se podem abrir sem preencher filtros à mão) ----
    function eligible() {
        var out = [];
        (S.addons || []).forEach(function (a) {
            ((a.manifest && a.manifest.catalogs) || []).forEach(function (c) {
                var req = (c.extra || []).filter(function (e) { return e && e.isRequired; });
                if (!req.every(function (e) { return e.options && e.options.length; })) return;
                out.push({ addon: a, type: c.type, id: c.id, name: c.name, extra: c.extra || [] });
            });
        });
        return out;
    }
    function defaultExtras(cat) { return (cat.extra || []).filter(function (e) { return e.isRequired && e.options && e.options.length; }).map(function (e) { return [e.name, e.options[0]]; }); }
    function hashFor(url, type, id, extras) {
        var h = '#/discover/' + encodeURIComponent(url) + '/' + encodeURIComponent(type) + '/' + encodeURIComponent(id);
        if (extras && extras.length) h += '?' + extras.map(function (kv) { return encodeURIComponent(kv[0]) + '=' + encodeURIComponent(kv[1]); }).join('&');
        return h;
    }
    function queryPairs() {
        var h = location.hash, q = h.indexOf('?'), out = [];
        if (q < 0) return out;
        new URLSearchParams(h.slice(q + 1)).forEach(function (v, k) { out.push([k, v]); });
        return out;
    }
    // o pedido selecionado: da morada, ou o primeiro catálogo
    function selection(parts) {
        var cats = eligible(), url = parts[0], type = parts[1], id = parts[2];
        if (url && type && id) return { url: url, type: type, id: id, extras: queryPairs(), cats: cats };
        if (!cats.length) return { url: null, cats: cats };
        var c = cats[0];
        return { url: c.addon.transportUrl, type: c.type, id: c.id, extras: defaultExtras(c), cats: cats };
    }
    function requestUrl(sel, skip) {
        var ex = sel.extras.slice();
        if (skip) ex.push(['skip', String(skip)]);
        return baseOf(sel.url) + '/catalog/' + encodeURIComponent(sel.type) + '/' + encodeURIComponent(sel.id) + (ex.length ? '/' + ex.map(function (kv) { return kv[0] + '=' + encodeURIComponent(kv[1]); }).join('&') : '') + '.json';
    }
    // os seletores: tipo, catálogo e os extras com opções do catálogo escolhido
    function inputs(sel) {
        var out = [], cats = sel.cats;
        var types = []; cats.forEach(function (c) { if (types.indexOf(c.type) < 0) types.push(c.type); });
        var cur = null; cats.forEach(function (c) { if (c.addon.transportUrl === sel.url && c.type === sel.type && c.id === sel.id) cur = c; });
        out.push({ id: 'type', label: FP.t('TYPE'), options: types.map(function (ty) { var c = cats.filter(function (x) { return x.type === ty; })[0]; return { value: hashFor(c.addon.transportUrl, c.type, c.id, defaultExtras(c)), label: typeLabel(ty) }; }),
            value: cur || sel.url ? hashFor(sel.url || '', '', '', []) && (function () { var c = cats.filter(function (x) { return x.type === sel.type; })[0]; return c ? hashFor(c.addon.transportUrl, c.type, c.id, defaultExtras(c)) : undefined; })() : undefined,
            title: sel.url ? typeLabel(sel.type) : FP.t('SELECT_TYPE') });
        var forType = cats.filter(function (c) { return c.type === sel.type; });
        out.push({ id: 'catalog', label: FP.t('CATALOG'), options: forType.map(function (c) { return { value: hashFor(c.addon.transportUrl, c.type, c.id, defaultExtras(c)), label: catTitle(c.addon, c.id, c.name), description: c.addon.manifest.name }; }),
            value: cur ? hashFor(cur.addon.transportUrl, cur.type, cur.id, defaultExtras(cur)) : undefined,
            title: sel.url ? (cur ? catTitle(cur.addon, cur.id, cur.name) : sel.id) : FP.t('SELECT_CATALOG') });
        if (cur) {
            cur.extra.forEach(function (e) {
                if (!e.options || !e.options.length || e.name === 'search' || e.name === 'skip') return;
                var curVal = null; sel.extras.forEach(function (kv) { if (kv[0] === e.name) curVal = kv[1]; });
                function link(val) {
                    var ex = [];
                    cur.extra.forEach(function (x) {
                        if (x.name === e.name) { if (val != null) ex.push([e.name, val]); return; }
                        sel.extras.forEach(function (kv) { if (kv[0] === x.name) ex.push(kv); });
                    });
                    return hashFor(cur.addon.transportUrl, cur.type, cur.id, ex);
                }
                var opts = []; if (!e.isRequired) opts.push({ value: link(null), label: FP.t('NONE'), none: true });
                e.options.forEach(function (v) { opts.push({ value: link(v), label: FP.t(String(v)) }); });
                var name = String(e.name), up = name.toUpperCase();
                out.push({ id: 'extra:' + name, label: FP.tPrefix(up, '', name.charAt(0).toUpperCase() + name.slice(1)), isRequired: !!e.isRequired, active: curVal != null, options: opts, value: link(curVal),
                    title: curVal == null ? FP.t(up) : FP.t(String(curVal)) });
            });
        }
        return out;
    }

    // ---- uma capa da grelha (a mesma do Mais Tarde, sem menu) ----
    function item(m, idx, selected) {
        var box = el('div', 'fp-lib-item fp-dc-item' + (selected ? ' selected' : '')); box.setAttribute('data-fp', 'dc-item'); box.setAttribute('data-id', m.id);
        var a = el('a', 'fp-lib-link'); a.href = detailHref(m); a.title = m.name || ''; a.tabIndex = 0; a.setAttribute('data-index', String(idx));
        var pc = el('div', 'fp-lib-poster'), il = el('div', 'fp-lib-img'), img = el('img', 'fp-lib-img-el'); img.alt = ' '; img.loading = 'lazy'; img.decoding = 'async'; if (m.poster) img.src = m.poster; il.appendChild(img); pc.appendChild(il);
        if (S.isWatched && S.item(m.id) && S.isWatched(S.item(m.id))) { var wl = el('div', 'fp-lib-watched'); wl.setAttribute('data-fp', 'dc-watched'); var wsv = tick(); wl.appendChild(wsv); pc.appendChild(wl); }
        a.appendChild(pc);
        var tb = el('div', 'fp-lib-titlebar'); tb.appendChild(el('div', 'fp-lib-title', m.name || '')); a.appendChild(tb);
        box.appendChild(a); return box;
    }
    function placeholders() {
        var frag = document.createDocumentFragment();
        for (var i = 0; i < PAGE; i++) { var p = el('div', 'fp-dc-ph'); p.appendChild(el('div', 'fp-dc-ph-poster')); var b = el('div', 'fp-dc-ph-bar'); b.appendChild(el('div', 'fp-dc-ph-title')); p.appendChild(b); frag.appendChild(p); }
        return frag;
    }

    // ---- pré-visualização do título (painel à direita; folha em baixo no celular) ----
    function linksOf(m) {
        var map = {}, order = [], imdb = null;
        (Array.isArray(m.links) ? m.links : []).forEach(function (l) {
            if (!l || typeof l.category !== 'string' || typeof l.url !== 'string') return;
            var u; try { u = new URL(l.url); } catch (e) { return; }
            if (l.category === 'imdb') { if (u.hostname === 'imdb.com') imdb = { label: l.name, href: l.url }; return; }
            if (l.category === 'share') return;
            var href;
            if (u.protocol === 'stremio:') {
                var p = (u.pathname || '') + (u.search || '');
                if (!/^\/(search|discover|metadetails|detail)(\/|\?|$)/.test(u.pathname || '')) return;
                href = '#' + p;
            } else if (u.hostname) href = l.url; else return;
            if (!map[l.category]) { map[l.category] = []; order.push(l.category); }
            map[l.category].push({ label: l.name, href: href });
        });
        return { map: map, order: order, imdb: imdb };
    }
    function preview(m, o) {
        o = o || {};
        var box = el('div', 'fp-mp' + (o.sheet ? ' fp-mp-sheet' : '')); box.setAttribute('data-fp', 'dc-preview');
        var bgSrc = o.sheet ? (m.background || m.poster) : m.poster;
        if (typeof bgSrc === 'string' && bgSrc) { var bl = el('div', 'fp-mp-bgl'), bi = el('img', 'fp-mp-bg'); bi.alt = ' '; bi.src = bgSrc; bl.appendChild(bi); box.appendChild(bl); }
        var info = el('div', 'fp-mp-info');
        function ph() { return el('div', 'fp-mp-logoph', m.name || ''); }
        if (typeof m.logo === 'string' && m.logo) { var lg = el('img', 'fp-mp-logo'); lg.alt = ' '; lg.title = m.name || ''; lg.src = m.logo; lg.addEventListener('error', function () { lg.replaceWith(ph()); }); info.appendChild(lg); } else info.appendChild(ph());
        var L = linksOf(m), rel = typeof m.releaseInfo === 'string' && m.releaseInfo ? m.releaseInfo : (m.released ? String(new Date(m.released).getFullYear()) : '');
        if (rel || m.runtime || L.imdb) {
            var rr = el('div', 'fp-mp-rel');
            if (typeof m.runtime === 'string' && m.runtime) rr.appendChild(el('div', 'fp-mp-runt', m.runtime));
            if (rel && rel !== 'NaN') rr.appendChild(el('div', 'fp-mp-relt', rel));
            if (L.imdb) { var ia = el('a', 'fp-mp-imdb'); ia.href = L.imdb.href; ia.target = '_blank'; ia.rel = 'noopener'; ia.title = L.imdb.label; ia.tabIndex = 0; ia.appendChild(el('div', 'fp-mp-imdb-l', L.imdb.label)); ia.appendChild(ico('dc_imdb')); rr.appendChild(ia); }
            info.appendChild(rr);
        }
        if (typeof m.description === 'string' && m.description) info.appendChild(el('div', 'fp-mp-desc', m.description));
        L.order.forEach(function (cat) {
            if (o.sheet && (cat === 'Cast' || cat === 'Directors')) return;
            if (cat === 'Writers') return;
            var wrap = el('div', 'fp-mp-links'); wrap.appendChild(el('div', 'fp-mp-links-l', FP.t('LINKS_' + cat.toUpperCase(), cat)));
            var cc = el('div', 'fp-mp-links-c');
            L.map[cat].forEach(function (l) { var a = el('a', 'fp-mp-link', cat === 'Genres' ? FP.t(l.label, l.label) : l.label); a.href = l.href; a.tabIndex = 0; if (!/^#/.test(l.href)) { a.target = '_blank'; a.rel = 'noopener'; } cc.appendChild(a); });
            wrap.appendChild(cc); info.appendChild(wrap);
        });
        box.appendChild(info);
        var acts = el('div', 'fp-mp-acts');
        var inLib = S.inLibrary(m.id), watched = !!(S.item(m.id) && S.isWatched(S.item(m.id)));
        var grp = el('div', 'fp-mp-group'); grp.setAttribute('data-fp', 'dc-group');
        function gbtn(name, label, fn) { var b = el('div', 'fp-mp-gbtn'); b.tabIndex = 0; b.setAttribute('role', 'button'); b.setAttribute('aria-label', label); b.title = label; b.appendChild(ico(name)); b.addEventListener('click', fn); b.addEventListener('keydown', function (e) { if (e.key === 'Enter' || e.key === ' ') { e.preventDefault(); fn(); } }); return b; }
        grp.appendChild(gbtn(inLib ? 'dc_rmlib' : 'dc_addlib', FP.t(inLib ? 'REMOVE_FROM_LIB' : 'ADD_TO_LIB'), function () { if (o.onLib) o.onLib(m, !inLib); }));
        grp.appendChild(gbtn(watched ? 'dc_eyeoff' : 'dc_eye', FP.t(watched ? 'CTX_MARK_UNWATCHED' : 'CTX_MARK_WATCHED'), function () { if (o.onWatched) o.onWatched(m, !watched); }));
        acts.appendChild(grp);
        var show = el('a', 'fp-mp-show'); show.href = detailHref(m); show.tabIndex = 0; show.setAttribute('data-fp', 'dc-show');
        var si = el('div', 'fp-mp-show-ic'); si.appendChild(ico(o.sheet ? 'dc_chevron' : 'dc_play')); show.appendChild(si);
        var sl = el('div', 'fp-mp-show-l'); sl.appendChild(el('div', 'fp-mp-show-lt', FP.t('SHOW'))); show.appendChild(sl);
        if (o.onShow) show.addEventListener('click', function (e) { e.preventDefault(); o.onShow(show.getAttribute('href')); });
        acts.appendChild(show); box.appendChild(acts);
        return box;
    }

    // ---- folha em baixo (celular) ----
    var sheetOpen = null;
    function bottomSheet(o) {
        var ov = el('div', 'fp-bs'), bd = el('div', 'fp-bs-backdrop'), ct = el('div', 'fp-bs-container'), hd = el('div', 'fp-bs-handle'), cn = el('div', 'fp-bs-content');
        ct.setAttribute('role', 'dialog'); ct.setAttribute('aria-modal', 'true'); if (o.label) ct.setAttribute('aria-label', o.label);
        if (o.cls) ct.classList.add(o.cls);
        cn.appendChild(o.body); ct.appendChild(hd); ct.appendChild(cn); ov.appendChild(bd); ov.appendChild(ct);
        var closed = false, y = 0, startY = 0, dragging = false;
        ct.style.transform = 'translateY(100%)'; bd.style.opacity = '0';
        document.body.appendChild(ov);
        requestAnimationFrame(function () { requestAnimationFrame(function () { ov.classList.add('open'); ct.style.transform = ''; bd.style.opacity = ''; }); });
        function close(done) {
            if (closed) return; closed = true; if (sheetOpen === h) sheetOpen = null;
            ov.classList.remove('open'); ct.style.transform = 'translateY(100%)'; bd.style.opacity = '0';
            setTimeout(function () { ov.remove(); if (o.onExited) o.onExited(); if (done) done(); }, 250);
            if (o.onClose) o.onClose();
        }
        bd.addEventListener('click', function () { close(); });
        hd.addEventListener('pointerdown', function (e) { dragging = true; startY = e.clientY; y = 0; ct.classList.add('dragging'); try { hd.setPointerCapture(e.pointerId); } catch (x) {} });
        hd.addEventListener('pointermove', function (e) { if (!dragging) return; y = Math.max(0, e.clientY - startY); ct.style.transform = 'translateY(' + y + 'px)'; });
        function end() { if (!dragging) return; dragging = false; ct.classList.remove('dragging'); if (y > ct.offsetHeight * 0.3) close(); else ct.style.transform = ''; }
        hd.addEventListener('pointerup', end); hd.addEventListener('pointercancel', end);
        var h = { el: ov, close: close, body: cn, container: ct };
        sheetOpen = h; return h;
    }

    // ---- a vista ----
    FP.router.add('discover', function (parts) {
        var page = el('main', 'fp-dc'), cat = el('div', 'fp-dc-cat'), bar = el('div', 'fp-dc-bar'), mq = w.matchMedia(MOBILE);
        var sel = null, selKey = '', state = { kind: 'idle', items: [], next: false, more: false, err: '' }, pe = 0, alive = true, token = 0, prevEl = null, listEl = null, lastLen = 0, openMenu = null, scrollT = 0, delayT = 0, showNone = false;
        page.appendChild(cat); cat.appendChild(bar);
        var offAddons = FP.on('addons', function () { if (alive) rebuild(false); }), offLib = FP.on('library', function () { if (alive) renderPrev(); });

        // seletores (versão do computador)
        function closeMenus() { if (openMenu) { openMenu(); openMenu = null; } }
        function select(inp) {
            var s = el('div', 'fp-lib-select'); s.setAttribute('data-fp-pop', '1'); s.setAttribute('data-input', inp.id);
            var btn = el('div', 'fp-lib-select-btn'); btn.tabIndex = 0; btn.setAttribute('role', 'button'); btn.setAttribute('aria-haspopup', 'listbox'); btn.setAttribute('aria-expanded', 'false');
            btn.appendChild(el('div', 'fp-lib-select-text', inp.title)); btn.appendChild(chev('fp-lib-select-ico'));
            var dd = el('div', 'fp-lib-dd'); dd.hidden = true; dd.setAttribute('role', 'listbox');
            inp.options.forEach(function (o) {
                var op = el('div', 'fp-lib-opt'); op.tabIndex = 0; op.setAttribute('role', 'option'); op.setAttribute('aria-selected', o.value === inp.value ? 'true' : 'false');
                op.appendChild(el('div', 'fp-lib-opt-label', o.label)); if (o.value === inp.value) op.appendChild(el('i', 'fp-lib-opt-dot'));
                function go() { closeMenus(); location.hash = o.value; }
                op.addEventListener('click', go); op.addEventListener('keydown', function (e) { if (e.key === 'Enter' || e.key === ' ') { e.preventDefault(); go(); } });
                dd.appendChild(op);
            });
            function close() { dd.hidden = true; s.classList.remove('active'); btn.classList.remove('open'); btn.setAttribute('aria-expanded', 'false'); }
            function open() { closeMenus(); if (!inp.options.length) return; dd.hidden = false; s.classList.add('active'); btn.classList.add('open'); btn.setAttribute('aria-expanded', 'true'); openMenu = close; }
            btn.addEventListener('click', function () { if (dd.hidden) open(); else closeMenus(); });
            btn.addEventListener('keydown', function (e) { if (e.key === 'Enter' || e.key === ' ') { e.preventDefault(); if (dd.hidden) open(); else closeMenus(); } });
            s.appendChild(btn); s.appendChild(dd); return s;
        }
        function onDoc(e) { if (!e.target.closest || !e.target.closest('[data-fp-pop]')) closeMenus(); }
        document.addEventListener('mousedown', onDoc, true);
        function onKey(e) { if (e.key === 'Escape' && openMenu) { e.preventDefault(); closeMenus(); } }
        document.addEventListener('keydown', onKey, true);

        var inps = [];
        function buildBar() {
            bar.replaceChildren(); closeMenus();
            inps = inputs(sel);
            if (mq.matches) {
                var mob = el('div', 'fp-dc-mobile'), sum = el('div', 'fp-dc-summary');
                sum.appendChild(el('div', 'fp-dc-summary-type', inps[0].title)); var nm = el('div', 'fp-dc-summary-name', inps[1].title); nm.title = inps[1].title; sum.appendChild(nm); mob.appendChild(sum);
                var fb = el('div', 'fp-dc-fbtn'); fb.tabIndex = 0; fb.setAttribute('role', 'button'); fb.setAttribute('aria-label', FP.t('CATALOG_FILTERS', 'Filtros de catálogo')); fb.setAttribute('aria-haspopup', 'dialog'); fb.setAttribute('data-fp', 'dc-filters');
                fb.appendChild(ico('dc_filters')); fb.appendChild(el('span', null, FP.t('FILTERS', 'Filtros')));
                var n = inps.filter(function (i) { return i.active; }).length; if (n > 0) fb.appendChild(el('span', 'fp-dc-fcount', String(n)));
                fb.addEventListener('click', openFilters); fb.addEventListener('keydown', function (e) { if (e.key === 'Enter' || e.key === ' ') { e.preventDefault(); openFilters(); } });
                mob.appendChild(fb); bar.appendChild(mob); bar.classList.remove('has4'); return;
            }
            var sels = el('div', 'fp-dc-sels'); inps.forEach(function (i) { sels.appendChild(select(i)); }); bar.appendChild(sels);
            var fx = el('div', 'fp-dc-filterbox'), fb2 = el('div', 'fp-dc-filterbtn'); fb2.tabIndex = 0; fb2.setAttribute('role', 'button'); fb2.title = FP.t('ALL_FILTERS', 'Todos os filtros'); fb2.setAttribute('data-fp', 'dc-filters'); fb2.appendChild(ico('dc_filters'));
            fb2.addEventListener('click', openFilters); fb2.addEventListener('keydown', function (e) { if (e.key === 'Enter' || e.key === ' ') { e.preventDefault(); openFilters(); } });
            fx.appendChild(fb2); bar.appendChild(fx); bar.classList.toggle('has4', inps.length > 3);
        }

        // ---- filtros (celular / janelas estreitas): abre a folha ou a janela com os mesmos seletores ----
        var filt = null;
        function openFilters() {
            if (filt) return;
            if (mq.matches) {
                var holder = el('div', 'fp-bs-holder');
                filt = bottomSheet({ body: holder, label: FP.t('CATALOG_FILTERS', 'Filtros de catálogo'), cls: 'fp-bs-filters', onClose: function () { filt = null; } });
                filtRows(holder); return;
            }
            var body = el('div', 'fp-ad-filtbody'); inputs(sel).forEach(function (i) { body.appendChild(select(i)); });
            var md = FP.modal({ cls: 'fp-md-filt', title: FP.t('CATALOG_FILTERS', 'Filtros de catálogo'), body: body, onClose: function () { filt = null; } }); filt = md;
        }
        function filtRows(holder) {
            var wrap = el('div', 'fp-bs-sel'), hd = el('div', 'fp-bs-sel-head');
            hd.appendChild(ico('dc_filters', 'fp-bs-sel-ico')); hd.appendChild(el('div', 'fp-bs-sel-title', FP.t('FILTERS', 'Filtros'))); wrap.appendChild(hd);
            var bd = el('div', 'fp-bs-sel-body'), ov = el('div', 'fp-bs-sel-ov');
            function group(list) {
                var g = el('div', 'fp-bs-sel-group');
                list.forEach(function (i) {
                    var b = el('button', 'fp-bs-row'); b.type = 'button'; var cp = el('span', 'fp-bs-row-copy');
                    cp.appendChild(el('span', 'fp-bs-row-filter', i.label)); cp.appendChild(el('span', 'fp-bs-row-value', i.title));
                    var cur = i.options.filter(function (o) { return o.value === i.value; })[0]; if (cur && cur.description) cp.appendChild(el('span', 'fp-bs-row-desc', cur.description));
                    b.appendChild(cp); b.appendChild(chev('fp-bs-row-caret'));
                    b.addEventListener('click', function () { pick(i); });
                    g.appendChild(b);
                });
                return g;
            }
            function pick(i) {
                var g = el('div', 'fp-bs-sel-group fp-bs-opts');
                i.options.forEach(function (o) {
                    var b = el('button', 'fp-bs-row fp-bs-opt' + (o.value === i.value ? ' on' : '')); b.type = 'button'; var cp = el('span', 'fp-bs-row-copy');
                    cp.appendChild(el('span', 'fp-bs-row-value', o.label)); if (o.description) cp.appendChild(el('span', 'fp-bs-row-desc', o.description)); b.appendChild(cp);
                    b.addEventListener('click', function () { if (filt) filt.close(function () { location.hash = o.value; }); });
                    g.appendChild(b);
                });
                ov.replaceChildren(g); wrap.classList.add('picking');
            }
            var base = inps, first = base.slice(0, 2), rest = base.slice(2);
            bd.appendChild(el('div', 'fp-bs-sel-overview')); var ovw = bd.firstChild; ovw.appendChild(group(first)); if (rest.length) ovw.appendChild(group(rest));
            wrap.appendChild(bd); wrap.appendChild(ov);
            var ft = el('div', 'fp-bs-sel-foot'), dn = el('button', 'fp-bs-done', FP.t('DONE', 'Concluído')); dn.type = 'button'; dn.addEventListener('click', function () { if (wrap.classList.contains('picking')) { wrap.classList.remove('picking'); ov.replaceChildren(); } else if (filt) filt.close(); });
            ft.appendChild(dn); wrap.appendChild(ft); holder.replaceChildren(wrap);
        }

        // ---- carregar ----
        function load() {
            var my = ++token; state = { kind: 'loading', items: [], next: false, more: false, err: '' }; pe = 0; lastLen = 0; window.clearTimeout(delayT); showNone = false;
            if (!sel.url) { state.kind = 'none'; delayT = window.setTimeout(function () { showNone = true; renderBody(); }, 500); renderBody(); return; }
            renderBody();
            FP.fetch(requestUrl(sel, 0), { timeout: 12000 }).then(function (r) { if (!r.ok) throw new Error('Unexpected HTTP status code ' + r.status); return r.json(); }).then(function (d) {
                if (my !== token || !alive) return;
                var metas = (d && Array.isArray(d.metas)) ? d.metas.filter(function (m) { return m && m.id && m.type; }) : [];
                if (!metas.length) { state.kind = 'err'; state.err = 'EmptyContent'; } else { state.kind = 'ready'; state.items = metas; state.next = true; state.skip = (d.metas || []).length; }
                pe = 0; renderBody(); autofill();
            }, function (e) { if (my !== token || !alive) return; state.kind = 'err'; state.err = 'Env: Failed to fetch: ' + (e && e.message ? e.message : 'network error'); renderBody(); });
        }
        function more() {
            if (state.kind !== 'ready' || !state.next || state.more) return;
            var my = token; state.more = true;
            FP.fetch(requestUrl(sel, state.skip), { timeout: 12000 }).then(function (r) { if (!r.ok) throw new Error('Unexpected HTTP status code ' + r.status); return r.json(); }).then(function (d) {
                if (my !== token || !alive) return; state.more = false;
                var metas = (d && Array.isArray(d.metas)) ? d.metas.filter(function (m) { return m && m.id && m.type; }) : [];
                var ids = {}; state.items.forEach(function (m) { ids[m.type + '/' + m.id] = 1; });
                metas = metas.filter(function (m) { return !ids[m.type + '/' + m.id]; });
                var got = (d.metas || []).length; state.skip += got; state.next = got > 0; var from = state.items.length; state.items = state.items.concat(metas);
                appendItems(from); autofill();
            }, function () { if (my !== token || !alive) return; state.more = false; state.next = false; });
        }
        function autofill() {}

        // ---- desenhar ----
        var body = null;
        function renderBody() {
            if (body) body.remove(); body = null; listEl = null;
            var warn = cat.querySelector('.fp-dc-warn'); if (warn) warn.remove();
            if (sel.url && !S.addonInstalled(sel.url)) {
                var wb = el('div', 'fp-dc-warn'); wb.appendChild(el('div', 'fp-dc-warn-label', FP.t('ERR_ADDON_NOT_INSTALLED')));
                var ib = el('div', 'fp-dc-warn-btn'); ib.tabIndex = 0; ib.setAttribute('role', 'button'); ib.title = FP.t('INSTALL_ADDON'); ib.setAttribute('data-fp', 'dc-install'); ib.appendChild(el('div', null, FP.t('ADDON_INSTALL')));
                function inst() { if (FP.discoverInstall) FP.discoverInstall(sel.url); else location.hash = '#/addons?addon=' + encodeURIComponent(sel.url); }
                ib.addEventListener('click', inst); ib.addEventListener('keydown', function (e) { if (e.key === 'Enter' || e.key === ' ') { e.preventDefault(); inst(); } });
                wb.appendChild(ib); cat.appendChild(wb);
            }
            if (state.kind === 'none') { if (showNone) { body = el('div', 'fp-dc-msg'); body.appendChild(msgImg()); body.appendChild(el('div', 'fp-dc-msg-label', FP.t('NO_CATALOG_SELECTED'))); cat.appendChild(body); } }
            else if (state.kind === 'err') { body = el('div', 'fp-dc-msg'); body.appendChild(msgImg()); body.appendChild(el('div', 'fp-dc-msg-label', state.err)); cat.appendChild(body); }
            else if (state.kind === 'loading') { body = el('div', 'fp-dc-grid'); body.appendChild(placeholders()); cat.appendChild(body); }
            else if (state.kind === 'ready') {
                body = el('div', 'fp-dc-grid'); listEl = body; var frag = document.createDocumentFragment(); state.items.forEach(function (m, i) { frag.appendChild(item(m, i, i === pe)); }); body.appendChild(frag);
                body.addEventListener('scroll', onScroll); body.addEventListener('focusin', onFocus); body.addEventListener('mousedown', onDown, true); body.addEventListener('touchstart', onDown, true); body.addEventListener('click', onClick);
                cat.appendChild(body);
            }
            renderPrev();
        }
        function msgImg() { var i = el('img'); i.src = '../images/empty.png'; i.alt = ' '; return i; }
        function appendItems(from) { if (!listEl) return; var frag = document.createDocumentFragment(); for (var i = from; i < state.items.length; i++) frag.appendChild(item(state.items[i], i, i === pe)); listEl.appendChild(frag); }
        function onScroll() { window.clearTimeout(scrollT); scrollT = window.setTimeout(function () { if (listEl && listEl.scrollTop + listEl.clientHeight >= listEl.scrollHeight - 100) more(); }, 400); }
        function setSel(i) {
            if (i === pe || !listEl) return; var items = listEl.children;
            if (items[pe]) items[pe].classList.remove('selected'); pe = i; if (items[pe]) items[pe].classList.add('selected'); renderPrev();
        }
        function onFocus(e) { var a = e.target.closest && e.target.closest('[data-index]'); if (a) setSel(parseInt(a.getAttribute('data-index'), 10)); }
        var was = null;
        function onDown(e) { var a = e.target.closest && e.target.closest('[data-index]'); was = a ? parseInt(a.getAttribute('data-index'), 10) === pe : null; }
        function onClick(e) {
            var a = e.target.closest && e.target.closest('[data-index]'); if (!a) return; var idx = parseInt(a.getAttribute('data-index'), 10), sameBefore = was != null ? was : idx === pe; was = null;
            if (mq.matches) { e.preventDefault(); setSel(idx); openSheet(); return; }
            var shown = prevEl && w.getComputedStyle(prevEl).display !== 'none';
            if (!sameBefore && shown) { e.preventDefault(); setSel(idx); a.focus(); }
        }
        function cm(m) { return { id: m.id, type: m.type, name: m.name, poster: m.poster, fromCatalog: true }; }
        function libAdd(m, on) { S.setInLibrary(cm(m), on).catch(function () {}); }
        function libWatch(m, on) { S.setWatched(cm(m), null, on).catch(function () {}); }
        function renderPrev() {
            var cur = state.kind === 'ready' ? state.items[pe] : null;
            if (prevEl && prevEl.parentNode) prevEl.remove(); prevEl = null;
            if (mq.matches) { refreshSheet(); return; }
            if (cur) { prevEl = preview(cur, { onLib: libAdd, onWatched: libWatch }); prevEl.classList.add('fp-dc-prev'); page.appendChild(prevEl); }
            else if (state.kind === 'loading') { prevEl = el('div', 'fp-dc-prev'); page.appendChild(prevEl); }
        }
        var sheet = null;
        function openSheet() {
            var cur = state.items[pe]; if (!cur) return; if (sheet) sheet.close();
            var holder = el('div', 'fp-bs-holder'); sheet = bottomSheet({ body: holder, label: cur.name, cls: 'fp-bs-preview', onClose: function () { sheet = null; } });
            sheet.holder = holder; refreshSheet();
        }
        function refreshSheet() {
            if (!sheet) return; var cur = state.items[pe]; if (!cur) { sheet.close(); return; }
            var p = preview(cur, { sheet: true, onLib: libAdd, onWatched: libWatch, onShow: function (href) { var s = sheet; if (s) s.close(function () { location.hash = href; }); } });
            sheet.holder.replaceChildren(p);
        }

        // ---- reconstruir quando muda a morada ou os addons ----
        function rebuild(reload) {
            var ns = selection(parts), key = (ns.url || '') + '|' + ns.type + '|' + ns.id + '|' + JSON.stringify(ns.extras || []);
            sel = ns; buildBar();
            if (key !== selKey) { selKey = key; load(); } else renderBody();
        }
        function onMq() { if (!alive) return; if (sheet) sheet.close(); if (filt) filt.close(); buildBar(); renderPrev(); }
        if (mq.addEventListener) mq.addEventListener('change', onMq); else if (mq.addListener) mq.addListener(onMq);
        if (!S.addons) S.addonsNow().catch(function () {});
        sel = selection(parts); selKey = (sel.url || '') + '|' + sel.type + '|' + sel.id + '|' + JSON.stringify(sel.extras || []); buildBar(); load();
        return {
            el: page,
            update: function () {
                // só mudou o que vem depois do ? (os extras): refaz a barra e carrega outra vez
                var ns = selection(parts), key = (ns.url || '') + '|' + ns.type + '|' + ns.id + '|' + JSON.stringify(ns.extras || []);
                if (key === selKey) return true; sel = ns; selKey = key; buildBar(); load(); return true;
            },
            destroy: function () { alive = false; token++; window.clearTimeout(delayT); window.clearTimeout(scrollT); if (offAddons) offAddons(); if (offLib) offLib(); document.removeEventListener('mousedown', onDoc, true); document.removeEventListener('keydown', onKey, true); if (mq.removeEventListener) mq.removeEventListener('change', onMq); if (sheet) sheet.close(); if (filt) filt.close(); closeMenus(); }
        };
    });
})(window);
