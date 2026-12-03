// Mais Tarde: a lista da conta (a biblioteca do Stremio sem os removidos), com filtro por tipo e as mesmas ordens da app atual.
(function (w) {
    'use strict';
    var FP = w.FP, el = FP.el;
    var SORTS = [['lastwatched', 'Últimos Vistos'], ['name', 'Ordem Alfabética'], ['namereverse', 'Z-A'], ['timeswatched', 'Mais Vistos'], ['watched', 'Vistos'], ['notwatched', 'Não Vistos']];
    var TYPE_NAMES = { movie: 'Filme', series: 'Série', channel: 'Canal', tv: 'Canal de TV', other: 'Outro' };
    function typeName(t) { return TYPE_NAMES[t] || (t ? t.charAt(0).toUpperCase() + t.slice(1) : t); }
    var PAGE = 100, ICON_DOT = 'M256 120a40 40 0 1 1 0-80 40 40 0 0 1 0 80zM256 296a40 40 0 1 1 0-80 40 40 0 0 1 0 80zM256 472a40 40 0 1 1 0-80 40 40 0 0 1 0 80z';
    var CHEV = 'M98 190.06l139.78 163.12a24 24 0 0 0 36.44 0L414 190.06c13.34-15.57 2.28-39.62-18.22-39.62h-279.6c-20.5 0-31.56 24.05-18.18 39.62z';

    function routeState() {
        var h = location.hash.replace(/^#/, ''), q = h.indexOf('?'), path = q < 0 ? h : h.slice(0, q);
        var parts = path.split('/').filter(Boolean), type = parts[1] ? decodeURIComponent(parts[1]) : '';
        var sort = new URLSearchParams(q < 0 ? '' : h.slice(q + 1)).get('sort') || 'lastwatched';
        if (!SORTS.some(function (s) { return s[0] === sort; })) sort = 'lastwatched';
        return { type: type, sort: sort };
    }
    function hashFor(type, sort) { return '#/library' + (type ? '/' + encodeURIComponent(type) : '') + '?sort=' + sort; }
    function ico(d, cls) {
        var s = document.createElementNS('http://www.w3.org/2000/svg', 'svg'), p = document.createElementNS('http://www.w3.org/2000/svg', 'path');
        s.setAttribute('viewBox', '0 0 512 512'); s.setAttribute('aria-hidden', 'true'); if (cls) s.setAttribute('class', cls);
        p.setAttribute('d', d); p.setAttribute('fill', 'currentColor'); s.appendChild(p); return s;
    }
    function detailHref(it) { return '#/detail/' + encodeURIComponent(it.type) + '/' + encodeURIComponent(it._id); }

    // menu de opções (abre ao lado do botão ⋮ ou por baixo do seletor); fecha com Esc, clique fora ou escolhendo
    var openMenu = null;
    function closeMenus() { if (openMenu) { var m = openMenu; openMenu = null; m(); } }
    function away(e) { if (openMenu && !e.target.closest('[data-fp-pop]')) closeMenus(); }
    document.addEventListener('click', away, true);
    document.addEventListener('keydown', function (e) { if (e.key === 'Escape' && openMenu) { e.preventDefault(); closeMenus(); } }, true);

    FP.router.add('library', function () {
        var rs = routeState(), page = el('main', 'fp-lib'), bar = el('div', 'fp-lib-bar'), grid = null, alive = true, shown = 0, list = [];
        page.appendChild(bar);

        // ---- seletor de tipo ----
        function typeSelect() {
            var types = FP.store.libraryTypes(), sel = el('div', 'fp-lib-select'); sel.setAttribute('data-fp-pop', '1');
            var btn = el('div', 'fp-lib-select-btn'); btn.tabIndex = 0; btn.setAttribute('role', 'button'); btn.setAttribute('aria-haspopup', 'listbox'); btn.setAttribute('aria-expanded', 'false'); btn.setAttribute('data-fp', 'lib-type');
            btn.appendChild(el('div', 'fp-lib-select-text', rs.type ? typeName(rs.type) : 'Tudo')); btn.appendChild(ico(CHEV, 'fp-lib-select-ico'));
            var dd = el('div', 'fp-lib-dd'); dd.hidden = true; dd.setAttribute('role', 'listbox');
            [''].concat(types).forEach(function (t) {
                var o = el('div', 'fp-lib-opt'); o.tabIndex = 0; o.setAttribute('role', 'option'); o.setAttribute('data-fp', 'lib-type-' + (t || 'all')); o.setAttribute('aria-selected', t === rs.type ? 'true' : 'false');
                o.appendChild(el('div', 'fp-lib-opt-label', t ? typeName(t) : 'Tudo')); if (t === rs.type) o.appendChild(el('i', 'fp-lib-opt-dot'));
                function pick() { closeMenus(); location.hash = hashFor(t, rs.sort); }
                o.addEventListener('click', pick); o.addEventListener('keydown', function (e) { if (e.key === 'Enter' || e.key === ' ') { e.preventDefault(); pick(); } });
                dd.appendChild(o);
            });
            function close() { dd.hidden = true; sel.classList.remove('active'); btn.classList.remove('open'); btn.setAttribute('aria-expanded', 'false'); }
            function open() { closeMenus(); dd.hidden = false; sel.classList.add('active'); btn.classList.add('open'); btn.setAttribute('aria-expanded', 'true'); openMenu = close; }
            btn.addEventListener('click', function () { if (dd.hidden) open(); else closeMenus(); });
            btn.addEventListener('keydown', function (e) { if (e.key === 'Enter' || e.key === ' ') { e.preventDefault(); if (dd.hidden) open(); else closeMenus(); } });
            sel.appendChild(btn); sel.appendChild(dd); return sel;
        }
        function chips() {
            var box = el('div', 'fp-lib-chips'); box.setAttribute('role', 'tablist');
            SORTS.forEach(function (s) {
                var c = el('div', 'fp-lib-chip' + (s[0] === rs.sort ? ' active' : ''), s[1]); c.tabIndex = 0; c.setAttribute('role', 'tab'); c.setAttribute('data-fp', 'lib-sort-' + s[0]); c.setAttribute('aria-selected', s[0] === rs.sort ? 'true' : 'false');
                function pick() { location.hash = hashFor(rs.type, s[0]); }
                c.addEventListener('click', pick); c.addEventListener('keydown', function (e) { if (e.key === 'Enter' || e.key === ' ') { e.preventDefault(); pick(); } });
                box.appendChild(c);
            });
            return box;
        }

        // ---- um cartão ----
        function item(it) {
            var box = el('div', 'fp-lib-item'); box.setAttribute('data-fp', 'lib-item'); box.setAttribute('data-id', it._id);
            var a = el('a', 'fp-lib-link'); a.href = detailHref(it); a.title = it.name || ''; a.tabIndex = 0;
            var pc = el('div', 'fp-lib-poster'), il = el('div', 'fp-lib-img'), img = el('img', 'fp-lib-img-el'); img.alt = ' '; img.loading = 'lazy'; img.decoding = 'async'; if (it.poster) img.src = it.poster; il.appendChild(img); pc.appendChild(il);
            if (FP.store.isWatched(it)) { var wl = el('div', 'fp-lib-watched'); wl.setAttribute('data-fp', 'lib-watched'); var wsv = ico('M421 128 197 384l-96-96', 'fp-lib-watched-ico'); var wp = wsv.querySelector('path'); wp.setAttribute('fill', 'none'); wp.setAttribute('stroke', 'currentColor'); wp.setAttribute('stroke-width', '60'); wp.setAttribute('stroke-linecap', 'round'); wp.setAttribute('stroke-linejoin', 'round'); wl.appendChild(wsv); pc.insertBefore(wl, il); }
            var pct = FP.store.progressPct(it);
            if (pct > 0) { var pl = el('div', 'fp-lib-prog'), bar = el('div', 'fp-lib-prog-bar'); bar.style.width = pct + '%'; pl.appendChild(bar); pl.appendChild(el('div', 'fp-lib-prog-bg')); pc.appendChild(pl); }
            a.appendChild(pc);
            var tb = el('div', 'fp-lib-titlebar'); tb.appendChild(el('div', 'fp-lib-title', it.name || '')); a.appendChild(tb);
            box.appendChild(a);
            var mb = el('div', 'fp-lib-menu-btn'); mb.tabIndex = -1; mb.setAttribute('data-fp', 'lib-menu'); mb.setAttribute('data-fp-pop', '1'); mb.appendChild(ico(ICON_DOT));
            var dd = el('div', 'fp-lib-ctx'); dd.hidden = true; dd.setAttribute('role', 'menu');
            function close() { dd.hidden = true; box.classList.remove('active'); mb.classList.remove('active'); }
            function opt(label, key, fn) {
                var o = el('div', 'fp-lib-ctx-opt'); o.tabIndex = 0; o.setAttribute('role', 'menuitem'); o.setAttribute('data-fp', 'lib-ctx-' + key); o.appendChild(el('div', 'fp-lib-ctx-label', label));
                function go(e) { e.stopPropagation(); closeMenus(); fn(); }
                o.addEventListener('click', go); o.addEventListener('keydown', function (e) { if (e.key === 'Enter' || e.key === ' ') { e.preventDefault(); go(e); } });
                dd.appendChild(o);
            }
            function build() {
                dd.replaceChildren();
                var watched = FP.store.isWatched(it);
                opt('Detalhes', 'details', function () { location.hash = detailHref(it); });
                if (it.state && it.state.timeOffset > 0) opt('Fechar', 'dismiss', function () { FP.store.rewind(it._id).catch(function () {}); });
                opt(watched ? 'Marcar como não visto' : 'Marcar como visto', 'watched', function () { FP.store.libMarkWatched(it._id, !watched).catch(function () {}); });
                opt('Remover', 'remove', function () { FP.store.libRemove(it._id).catch(function () {}); });
            }
            mb.addEventListener('click', function (e) {
                e.preventDefault(); e.stopPropagation();
                if (!dd.hidden) { closeMenus(); return; }
                closeMenus(); build(); dd.hidden = false; box.classList.add('active'); mb.classList.add('active'); openMenu = close;
            });
            mb.appendChild(dd); box.appendChild(mb);
            box.addEventListener('mouseenter', function () { box.classList.add('hovered'); }); box.addEventListener('mouseleave', function () { box.classList.remove('hovered'); });
            return box;
        }

        // ---- lista (por páginas de 100, como a app atual) ----
        function more() {
            if (!grid || shown >= list.length) return;
            var frag = document.createDocumentFragment();
            list.slice(shown, shown + PAGE).forEach(function (it) { frag.appendChild(item(it)); });
            shown = Math.min(list.length, shown + PAGE); grid.appendChild(frag);
        }
        function fill() {
            closeMenus();
            list = FP.store.libraryList(rs.type, rs.sort); shown = 0;
            if (grid) grid.remove();
            if (!FP.store.lib && !FP.store.libReady) { grid = null; return; }   // a lista da conta ainda não chegou: nada de "vazio" por engano
            if (!list.length) { grid = el('div', 'fp-lib-empty'); grid.setAttribute('data-fp', 'lib-empty'); var im = el('img', 'fp-lib-empty-img'); im.src = '../images/empty.png'; im.alt = ' '; im.loading = 'lazy'; grid.appendChild(im); grid.appendChild(el('div', 'fp-lib-empty-msg', 'Nada guardado no Mais Tarde')); page.appendChild(grid); return; }
            grid = el('div', 'fp-lib-grid'); page.appendChild(grid); more();
            grid.addEventListener('scroll', function () { if (grid.scrollTop + grid.clientHeight > grid.scrollHeight - 600) more(); }, { passive: true });
        }
        function bars() { bar.replaceChildren(typeSelect(), chips()); }
        // a ordem escolhida fica ao centro da fila de botões (como na app atual)
        function centerChip() {
            var box = bar.querySelector('.fp-lib-chips'), c = box && box.querySelector('.fp-lib-chip.active');
            if (!c) return;
            box.scrollLeft = Math.max(0, Math.min(box.scrollWidth - box.clientWidth, c.offsetLeft + c.offsetWidth / 2 - box.clientWidth / 2));
        }
        bars(); fill();
        // a lista da conta chega (ou muda noutro sítio): refaz sem perder a rolagem
        var off = FP.on('library', function () {
            if (!alive) return;
            var y = grid ? grid.scrollTop : 0, hadFocus = document.activeElement && page.contains(document.activeElement);
            if (openMenu) return;
            bars(); centerChip(); fill(); if (grid && y) grid.scrollTop = y;
        });
        return { el: page, shown: centerChip, destroy: function () { alive = false; off(); closeMenus(); } };
    });
})(window);
