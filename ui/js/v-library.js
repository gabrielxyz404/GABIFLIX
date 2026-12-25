// Mais tarde: a lista de desejos da conta (filmes e séries guardados para ver depois). Grelha de cartazes (a mesma das páginas de serviço) com o título em português (do índice da Pesquisa) e o tipo.
// Filtros com contagem (Tudo, Filmes, Séries, Por ver, Vistos), três ordens, selecionar vários e remover. As ações não têm "⋮": pressão longa no telemóvel,
// clique direito e botões ao passar o rato no Mac. Os vistos ficam na lista (escurecidos). "Novo episódio" vem de um pedido de ficha por série, no máximo um por dia.
(function (w) {
    'use strict';
    var FP = w.FP, el = FP.el;

    var SHORT = { recent: 'Recentes', az: 'A–Z', year: 'Ano' };
    var SORTS = [['recent', 'Adicionados há pouco'], ['az', 'A–Z'], ['year', 'Ano (mais recentes)']];
    var TYPE_LABEL = { movie: 'Filme', series: 'Série' };
    var IC = {
        check: 'M5 12.5l4.5 4.5L19 7.5', more: 'M5 12h.01M12 12h.01M19 12h.01', chev: 'M9 5l7 7-7 7', down: 'M6 9l6 6 6-6', sort: 'M4 7h16M7 12h10M10 17h4',
        trash: 'M4 7h16M10 11v6M14 11v6M6 7l1 12a2 2 0 0 0 2 2h6a2 2 0 0 0 2-2l1-12M9 7V4h6v3',
        open: 'M12 21a9 9 0 1 0 0-18 9 9 0 0 0 0 18zM12 11v5.5M12 7.6v.1',
        seen: 'M12 21a9 9 0 1 0 0-18 9 9 0 0 0 0 18zM8 12.5l3 3 5-6',
        unseen: 'M9 14L4 9l5-5M4 9h10a6 6 0 0 1 0 12h-3',
        close: 'M6 6l12 12M18 6L6 18',
        select: 'M5 4h14a1 1 0 0 1 1 1v14a1 1 0 0 1-1 1H5a1 1 0 0 1-1-1V5a1 1 0 0 1 1-1zM8.5 12.5l2.5 2.5 4.5-5'
    };
    function ico(name, size, sw) { var s = FP.svg(IC[name], size || 18, false, sw || 2); s.setAttribute('class', 'fp-mt-i'); return s; }
    function detailHref(it) { return '#/detail/' + encodeURIComponent(it.type) + '/' + encodeURIComponent(it._id); }
    function lsGet(k) { return FP.ls.get(k); }

    // ---------- títulos em português: data/search-index.json (o mesmo da Pesquisa, uma só cópia em data.js) ----------
    var IDX = null, idxP = null;
    function loadIdx() {
        if (IDX) return Promise.resolve(IDX);
        if (!idxP) idxP = new Promise(function (res) { FP.data.index(function () { IDX = FP.data.indexMap(); if (!IDX) idxP = null; res(IDX); }, false); });
        return idxP;
    }
    function info(it) {
        var r = IDX && IDX[it._id], y = r && /^\d{4}/.test(r.releaseInfo || '') ? r.releaseInfo.slice(0, 4) : '';
        return { title: FP.nm({ id: it._id, name: (r && r.name) || it.name }) || it._id, year: y, poster: it.poster || (r ? r.poster : '') };
    }

    // ---------- estado de cada título ----------
    // visto (e por isso fora do Mais tarde, só escondido: a conta não se mexe): filme com marca, ou com contador e sem progresso a meio; série só quando foi marcada como vista (ter um episódio visto não faz a série "vista")
    function isSeen(it) { var s = it.state || {}; return it.type === 'series' ? s.flaggedWatched > 0 : (s.flaggedWatched > 0 || (s.timesWatched > 0 && !(s.timeOffset > 0))); }
    function listItems() {
        var lib = FP.store.lib || {};
        return Object.keys(lib).map(function (k) { return lib[k]; }).filter(function (it) { return it && !it.removed && (it.type === 'movie' || it.type === 'series') && !isSeen(it); });
    }

    // ---------- "Novo episódio": uma ficha por série (só as que já começaste ou marcaste), guardada um dia no aparelho ----------
    var NE_KEY = 'fp.newep', DAY = 864e5, NEW_DAYS = 21, ne = FP.ls.getJSON(NE_KEY, {}), neBusy = {}, neRun = 0;
    function parseVid(v) { var p = String(v || '').split(':'); if (p.length < 3) return null; var s = +p[p.length - 2], e = +p[p.length - 1]; return isNaN(s) || isNaN(e) ? null : [s, e]; }
    function started(it) { var s = it.state || {}; return !!parseVid(s.video_id) || s.timesWatched > 0 || s.flaggedWatched > 0; }
    function hasNew(it) {
        if (it.type !== 'series') return false;
        var rec = ne[it._id]; if (!rec || !rec.r || !started(it)) return false;
        var s = it.state || {}, ptr = parseVid(s.video_id), lw = Date.parse(s.lastWatched || ''), lim = new Date(Date.now() - NEW_DAYS * DAY).toISOString().slice(0, 10);
        for (var i = 0; i < rec.r.length; i++) {
            var x = rec.r[i]; if (x[2] < lim) continue;
            if (s.flaggedWatched > 0 && !isNaN(lw) && Date.parse(x[2]) <= lw) continue;   // já marcaste a série como vista depois de ele sair
            if (ptr) { var c = (x[0] - ptr[0]) || (x[1] - ptr[1]); if (c > 0 || (c === 0 && s.timeOffset > 0 && s.timeOffset < 5000)) return true; }
            else if (s.timesWatched > 0 || s.flaggedWatched > 0) { if (isNaN(lw) || Date.parse(x[2]) > lw) return true; }
        }
        return false;
    }
    function recentEps(videos) {
        var today = FP.today(), from = new Date(Date.now() - 30 * DAY).toISOString().slice(0, 10), out = [];
        (videos || []).forEach(function (v) {
            var s = v && v.season, e = v && (v.episode != null ? v.episode : v.number), rel = String((v && (v.released || v.firstAired)) || '').slice(0, 10);
            if (s > 0 && e >= 0 && rel && rel <= today && rel >= from) out.push([s, e, rel]);
        });
        return out;
    }
    function refreshNew(items, onChange, alive) {
        var now = Date.now(), todo = items.filter(function (it) {
            if (it.type !== 'series' || !started(it) || neBusy[it._id]) return false;
            var r = ne[it._id]; return !r || now - r.t > (r.f ? 36e5 : DAY);
        }).slice(0, 40);
        var run = ++neRun;
        function next() {
            var it = todo.shift();
            if (!it) return;
            if (!alive() || run !== neRun) return;
            neBusy[it._id] = 1;
            FP.addons.meta('series', it._id).then(function (m) { return { t: Date.now(), r: recentEps(m && m.videos) }; }, function () { return { t: Date.now(), f: 1, r: [] }; }).then(function (rec) {
                delete neBusy[it._id]; ne[it._id] = rec;
                var keep = {}; listItems().forEach(function (x) { keep[x._id] = 1; });
                Object.keys(ne).forEach(function (k) { if (!keep[k]) delete ne[k]; });
                FP.ls.setJSON(NE_KEY, ne);
                if (alive()) onChange();
                next();
            });
        }
        next(); next();   // dois pedidos de cada vez
    }

    function routeState(parts) {
        var h = location.hash.replace(/^#/, ''), q = h.indexOf('?'), qs = new URLSearchParams(q < 0 ? '' : h.slice(q + 1));
        var f = qs.get('f') || (parts && parts[0]) || '', o = qs.get('o') || lsGet('fp.mt.o') || 'recent';
        if (f !== 'movie' && f !== 'series') f = '';
        if (!SORTS.some(function (x) { return x[0] === o; })) o = 'recent';
        return { f: f, o: o };
    }
    function hashFor(st) {
        var p = [];
        if (st.f) p.push('f=' + st.f);
        if (st.o !== 'recent') p.push('o=' + st.o);
        return '#/library' + (p.length ? '?' + p.join('&') : '');
    }

    var coarse = function () { return !!(w.matchMedia && w.matchMedia('(pointer: coarse)').matches); };
    var sheetMode = function () { return !!(w.matchMedia && w.matchMedia('(max-width: 700px), (pointer: coarse)').matches); };
    function hue(id) { var h = 0; for (var i = 0; i < id.length; i++) h = (h * 31 + id.charCodeAt(i)) % 360; return h; }
    function plural(n, one, many) { return FP.t('{n} ' + (n === 1 ? one : many), { n: n }); }

    FP.router.add('library', function (parts) {
        var nwUi = true, wideUi = !FP.phone(), groups = {};   // Mais Tarde nova (sem etiqueta em cada capa, agrupada por data): telemóvel em css/maistarde.css (html[data-fp-mtn]); Mac e navegador largo em css/mac.css (html[data-fp-mtnm])
        var st = routeState(parts), alive = true, selecting = false, sel = Object.create(null), rows = Object.create(null), idxWait = !IDX, lpAt = 0, touchAt = 0, lpTimer = 0, lpXY = null;
        var page = el('main', 'fp-mt'), head = el('div', 'fp-mt-head'), chipsBox = el('div', 'fp-mt-chips'), tools = el('div', 'fp-mt-tools'), list = el('div', 'fp-mt-list'), body = el('div', 'fp-mt-body');
        var empty = null, undoBox = null, undoTimer = 0, layerClose = null, chipEls = {};
        chipsBox.setAttribute('role', 'group'); chipsBox.setAttribute('aria-label', FP.t('Filtrar'));
        list.setAttribute('data-fp', 'mt-list');
        page.setAttribute('data-fp', 'mt');
        head.appendChild(chipsBox); head.appendChild(tools);
        body.appendChild(list);
        var sub = null;
        if (nwUi) { sub = el('div', 'mtn-sub'); sub.setAttribute('data-fp', 'mt-sub'); sub.setAttribute('role', 'status'); list.className = 'fp-mt-list mtn-list'; document.documentElement.setAttribute(wideUi ? 'data-fp-mtnm' : 'data-fp-mtn', ''); page.appendChild(sub); }
        page.appendChild(head); page.appendChild(body);
        var bar = el('div', 'fp-mt-selbar'); bar.hidden = true; bar.setAttribute('data-fp', 'mt-selbar');
        var barCount = el('b', 'fp-mt-sel-n'), bSeen = el('button', 'fp-mt-pill'), bDel = el('button', 'fp-mt-pill is-danger');
        bSeen.type = bDel.type = 'button'; bSeen.setAttribute('data-fp', 'mt-sel-seen'); bDel.setAttribute('data-fp', 'mt-sel-del');
        bDel.appendChild(ico('trash', 17, 2.2)); bDel.appendChild(el('span', null, FP.t('Remover')));
        bar.appendChild(barCount); bar.appendChild(bSeen); bar.appendChild(bDel); page.appendChild(bar);

        // ---- filtros ----
        function mkChip(key, label, fn) {
            var b = el('button', 'fp-mt-chip'); b.type = 'button'; b.setAttribute('data-fp', 'mt-chip-' + key);
            b.appendChild(el('span', 'fp-mt-chip-t', label)); var n = el('b', 'fp-mt-chip-n', ''); b.appendChild(n);
            b.addEventListener('click', fn); chipsBox.appendChild(b); chipEls[key] = { b: b, n: n }; return b;
        }
        function setSt(patch, keepScroll) {
            var old = JSON.stringify(st); Object.keys(patch).forEach(function (k) { st[k] = patch[k]; });
            if (JSON.stringify(st) === old) return;
            if (patch.o) FP.ls.set('fp.mt.o', st.o);
            try { history.replaceState(null, '', hashFor(st)); } catch (e) {}
            list.classList.remove('is-fade'); void list.offsetWidth; list.classList.add('is-fade');
            if (!keepScroll && w.scrollY > 0) { var top = head.offsetTop; if (w.scrollY > top) w.scrollTo(0, 0); }
            paint();
        }
        mkChip('all', FP.t('Tudo'), function () { setSt({ f: '' }); });
        mkChip('movie', FP.t('Filmes'), function () { setSt({ f: st.f === 'movie' ? '' : 'movie' }); });
        mkChip('series', FP.t('Séries'), function () { setSt({ f: st.f === 'series' ? '' : 'series' }); });

        // ---- barra de ferramentas ----
        var sortBtn = el('button', 'fp-mt-tool fp-mt-sortbtn'); sortBtn.type = 'button'; sortBtn.setAttribute('data-fp', 'mt-sort'); sortBtn.setAttribute('aria-haspopup', 'listbox');
        var sortVal = el('b', null, ''); sortBtn.setAttribute('aria-label', FP.t('Ordenar')); sortBtn.appendChild(ico('sort', 16)); sortBtn.appendChild(el('span', 'fp-mt-tool-l', FP.t('Ordenar:'))); sortBtn.appendChild(sortVal); sortBtn.appendChild(ico('down', 14, 2.4));
        var selBtn = el('button', 'fp-mt-tool is-r'), allBtn = el('button', 'fp-mt-tool is-r');
        selBtn.type = allBtn.type = 'button'; selBtn.setAttribute('data-fp', 'mt-select'); allBtn.setAttribute('data-fp', 'mt-select-all');
        tools.appendChild(sortBtn); tools.appendChild(el('span', 'fp-mt-sp')); tools.appendChild(allBtn); tools.appendChild(selBtn);
        sortBtn.addEventListener('click', function () {
            var r = sortBtn.getBoundingClientRect();
            openLayer({ kind: 'pop', x: r.left, y: r.bottom + 6, label: FP.t('Ordenar'), items: SORTS.map(function (s) { return { k: s[0], label: FP.t(s[1]), on: s[0] === st.o }; }), pick: function (k) { setSt({ o: k }, true); } });
        });
        selBtn.addEventListener('click', function () { if (selecting) exitSelect(); else enterSelect(); });
        allBtn.addEventListener('click', function () { visible().forEach(function (it) { sel[it._id] = 1; }); paint(); });

        // ---- selecionar vários ----
        function enterSelect(id) { selecting = true; if (id) sel[id] = 1; document.documentElement.setAttribute('data-fp-mt-sel', ''); paint(); }
        function exitSelect() { selecting = false; sel = Object.create(null); document.documentElement.removeAttribute('data-fp-mt-sel'); paint(); }
        function selIds() { var lib = FP.store.lib || {}; return Object.keys(sel).filter(function (id) { return lib[id] && !lib[id].removed; }); }
        bSeen.addEventListener('click', function () {
            var ids = selIds(); if (!ids.length) return;
            doSeen(ids); exitSelect();
        });
        bDel.addEventListener('click', function () { var ids = selIds(); if (!ids.length) return; doRemove(ids); exitSelect(); });

        // ---- ações (uma só gravação para vários) ----
        function fail() {
            FP.toast && FP.toast('error', FP.t('Não foi possível guardar'), FP.t('Verifica a ligação e tenta de novo.'));
            FP.store.refreshLibrary().catch(function () {});
        }
        function doSeen(ids) {
            ids.forEach(function (id) { if (rows[id]) rows[id].classList.add('is-leaving'); });
            setTimeout(function () {
                var r = FP.store.libSeenOut(ids); r.done.catch(fail);
                undo(ids, r.snaps);
            }, rows[ids[0]] ? 200 : 0);
        }
        function doRemove(ids) {
            ids.forEach(function (id) { if (rows[id]) rows[id].classList.add('is-leaving'); });
            setTimeout(function () {
                FP.store.libSetRemovedMany(ids, true).catch(fail);
                undo(ids);
            }, rows[ids[0]] ? 200 : 0);
        }
        function undo(ids, snaps) {
            if (!alive) return;
            if (undoBox) undoBox.remove(); clearTimeout(undoTimer);
            undoBox = el('div', 'fp-mt-undo'); undoBox.setAttribute('role', 'status'); undoBox.setAttribute('data-fp', 'mt-undo');
            undoBox.appendChild(el('span', null, snaps ? (ids.length === 1 ? FP.t('Marcado como visto') : plural(ids.length, 'título visto', 'títulos vistos')) : (ids.length === 1 ? FP.t('Removido do Mais tarde') : plural(ids.length, 'título removido', 'títulos removidos'))));
            var b = el('button', 'fp-mt-undo-b', FP.t('Anular')); b.type = 'button'; b.setAttribute('data-fp', 'mt-undo-btn');
            b.addEventListener('click', function () { (snaps ? FP.store.libRestoreMany(snaps) : FP.store.libSetRemovedMany(ids, false)).catch(fail); hideUndo(); });
            undoBox.appendChild(b); page.appendChild(undoBox);
            undoTimer = setTimeout(hideUndo, 7000);
        }
        function hideUndo() { clearTimeout(undoTimer); if (undoBox) { var u = undoBox; undoBox = null; u.classList.add('is-out'); setTimeout(function () { u.remove(); }, 220); } }

        // ---- folha de ações (telemóvel) / menu (Mac) ----
        function closeLayer() { if (layerClose) { var c = layerClose; layerClose = null; c(); } }
        function openLayer(o) {
            closeLayer();
            var root = el('div', 'fp-mt-layer is-' + o.kind), back = document.activeElement, box;
            var scrim = el('div', 'fp-mt-scrim'); root.appendChild(scrim);
            box = el('div', o.kind === 'sheet' ? 'fp-mt-sheet' : 'fp-mt-pop'); box.setAttribute('role', o.kind === 'pop' && o.label === FP.t('Ordenar') ? 'listbox' : 'menu'); box.setAttribute('aria-label', o.label || FP.t('Ações'));
            if (o.kind === 'sheet') {
                box.appendChild(el('i', 'fp-mt-grip'));
                var h = el('div', 'fp-mt-sh-head'), po = el('div', 'fp-mt-poster is-s'); fillPoster(po, o.it);
                var tx = el('div', 'fp-mt-sh-tx'); tx.appendChild(el('div', 'fp-mt-sh-name', o.label)); tx.appendChild(el('div', 'fp-mt-sh-meta', o.meta || ''));
                h.appendChild(po); h.appendChild(tx); box.appendChild(h);
            }
            var btns = [];
            o.items.forEach(function (x) {
                var b = el('button', 'fp-mt-mi' + (x.danger ? ' is-danger' : '') + (x.on ? ' is-on' : '')); b.type = 'button'; b.setAttribute('role', o.label === FP.t('Ordenar') ? 'option' : 'menuitem'); b.setAttribute('data-fp', 'mt-mi-' + x.k);
                if (x.icon) b.appendChild(ico(x.icon, 19, 2));
                b.appendChild(el('span', 'fp-mt-mi-l', x.label)); if (x.on) { b.appendChild(ico('check', 16, 2.6)); b.setAttribute('aria-selected', 'true'); }
                b.addEventListener('click', function (e) { e.stopPropagation(); closeLayer(); o.pick(x.k); });
                box.appendChild(b); btns.push(b);
            });
            root.appendChild(box); document.body.appendChild(root);
            if (o.kind === 'pop') {
                var vw = w.innerWidth, vh = w.innerHeight, bw = box.offsetWidth, bh = box.offsetHeight;
                box.style.left = Math.max(8, Math.min(o.x, vw - bw - 8)) + 'px'; box.style.top = Math.max(8, Math.min(o.y, vh - bh - 8)) + 'px';
            }
            requestAnimationFrame(function () { root.classList.add('is-in'); });
            function key(e) {
                if (e.key === 'Escape') { e.preventDefault(); e.stopPropagation(); closeLayer(); return; }
                var i = btns.indexOf(document.activeElement);
                if (e.key === 'ArrowDown' || (e.key === 'Tab' && !e.shiftKey)) { e.preventDefault(); btns[(i + 1) % btns.length].focus(); }
                else if (e.key === 'ArrowUp' || (e.key === 'Tab' && e.shiftKey)) { e.preventDefault(); btns[(i <= 0 ? btns.length : i) - 1].focus(); }
            }
            document.addEventListener('keydown', key, true);
            scrim.addEventListener('click', closeLayer); scrim.addEventListener('contextmenu', function (e) { e.preventDefault(); closeLayer(); });
            var on = btns.filter(function (b) { return b.classList.contains('is-on'); })[0];
            (on || btns[0]).focus({ preventScroll: true });
            layerClose = function () {
                document.removeEventListener('keydown', key, true);
                root.classList.remove('is-in'); root.classList.add('is-out');
                setTimeout(function () { root.remove(); }, 200);
                if (back && back.focus && document.contains(back)) { try { back.focus({ preventScroll: true }); } catch (e) {} }
            };
        }
        function openActions(it, e) {
            var d = info(it), items = [
                { k: 'open', label: FP.t('Abrir a ficha'), icon: 'open' },
                { k: 'seen', label: FP.t('Marcar como visto'), icon: 'seen' },
                { k: 'select', label: FP.t('Selecionar vários'), icon: 'select' },
                { k: 'remove', label: FP.t('Remover do Mais tarde'), icon: 'trash', danger: true }];
            var useSheet = e ? (Date.now() - touchAt < 1500 || sheetMode()) : sheetMode();
            openLayer({
                kind: useSheet ? 'sheet' : 'pop', x: e ? e.clientX : 80, y: e ? e.clientY : 120, it: it, label: d.title, meta: (d.year ? d.year + ' · ' : '') + FP.t(TYPE_LABEL[it.type] || ''), items: items,
                pick: function (k) {
                    if (k === 'open') location.hash = detailHref(it);
                    else if (k === 'seen') doSeen([it._id]);
                    else if (k === 'select') enterSelect(it._id);
                    else if (k === 'remove') doRemove([it._id]);
                }
            });
        }

        // ---- uma linha ----
        function fillPoster(box, it) {
            var d = info(it); box.replaceChildren();
            box.style.setProperty('--h', hue(it._id));
            var t = el('span', 'fp-mt-ph', d.title.replace(/^(O|A|Os|As|Um|Uma|The|An?)\s+/i, '').slice(0, 2).toUpperCase()); box.appendChild(t);
            if (d.poster) {
                var im = el('img'); im.alt = ''; im.decoding = 'async'; im.loading = 'lazy'; im.draggable = false; im.onerror = function () { im.remove(); }; im.onload = function () { box.classList.add('has-img'); }; im.src = FP.leve(d.poster); box.appendChild(im);
            }
        }
        // o selo de progresso e, nas séries, «Série · T2» em vez do ano. Só mexe no que mudou (a capa não se volta a carregar)
        function paintProg(r, it) {
            var po = r.querySelector('.fp-mt-poster'), p = po && FP.progressBadge(po, it), line = r.querySelector('.fp-mt-sub');
            if (p && line) line.textContent = FP.t(TYPE_LABEL.series) + ' \u00b7 T' + p.season;
        }
        function sigOf(it) { var d = info(it); return [d.title, d.year, d.poster, hasNew(it) ? 1 : 0, selecting ? (sel[it._id] ? 2 : 1) : 0].join('|'); }
        function fillRow(r, it, sig) {
            var d = info(it), nw = hasNew(it), picked = selecting && sel[it._id];
            r._sig = sig; r.className = 'fp-mt-row' + (picked ? ' is-picked' : '') + (selecting ? ' is-sel' : '') + (r.classList.contains('is-leaving') ? ' is-leaving' : '');
            r.setAttribute('data-year', d.year || ''); r.replaceChildren();
            var ck = el('span', 'fp-mt-ck' + (picked ? ' is-on' : '')); ck.setAttribute('aria-hidden', 'true'); if (picked) ck.appendChild(ico('check', 16, 3.2)); r.appendChild(ck);
            var a = el('a', 'fp-mt-link'); a.href = detailHref(it); a.draggable = false; if (selecting) { a.setAttribute('role', 'checkbox'); a.setAttribute('aria-checked', picked ? 'true' : 'false'); }
            var po = el('div', 'fp-mt-poster'); fillPoster(po, it); a.appendChild(po);
            if (!nwUi) { var ty = el('span', 'fp-mt-typ', FP.t(TYPE_LABEL[it.type] || '')); po.appendChild(ty); }
            if (nw) { var nt = el('span', 'fp-mt-tag is-new', FP.t('Novo ep.')); nt.setAttribute('data-fp', 'mt-tag-new'); po.appendChild(nt); }
            var tx = el('div', 'fp-mt-tx'); tx.appendChild(el('div', 'fp-mt-name', d.title));
            if (nwUi) tx.appendChild(el('div', 'fp-mt-sub', [FP.t(TYPE_LABEL[it.type] || ''), d.year].filter(Boolean).join(' · ')));
            a.appendChild(tx); r.appendChild(a);
            paintProg(r, it);
            var q = el('div', 'fp-mt-quick');
            var qs = el('button', 'fp-mt-qb'); qs.type = 'button'; qs.setAttribute('data-act', 'seen'); qs.setAttribute('data-fp', 'mt-q-seen'); qs.title = FP.t('Marcar como visto'); qs.setAttribute('aria-label', qs.title); qs.appendChild(ico('seen', 18, 2));
            var qd = el('button', 'fp-mt-qb is-danger'); qd.type = 'button'; qd.setAttribute('data-act', 'remove'); qd.setAttribute('data-fp', 'mt-q-del'); qd.title = FP.t('Remover do Mais tarde'); qd.setAttribute('aria-label', qd.title); qd.appendChild(ico('trash', 18, 2));
            q.appendChild(qs); q.appendChild(qd); r.appendChild(q);
            if (!wideUi && !selecting) { var mb = el('button', 'fp-mt-more'); mb.type = 'button'; mb.setAttribute('data-fp', 'mt-more'); mb.setAttribute('aria-label', FP.t('Ações de {t}', { t: d.title })); mb.setAttribute('aria-haspopup', 'menu'); mb.appendChild(ico('more', 18, 3.2)); r.appendChild(mb); }   // T11: ⋯ em cada capa (alvo de 44 px)
        }

        // ---- delegação: clique, clique direito e pressão longa ----
        function rowOf(e) { var r = e.target.closest && e.target.closest('.fp-mt-row'); return r && r._id ? r : null; }
        function itemOf(r) { return (FP.store.lib || {})[r._id]; }
        list.addEventListener('click', function (e) {
            var r = rowOf(e); if (!r) return;
            var it = itemOf(r); if (!it) return;
            var mo = e.target.closest('.fp-mt-more');
            if (mo) { e.preventDefault(); e.stopPropagation(); openActions(it, null); return; }
            var qb = e.target.closest('.fp-mt-qb');
            if (qb) { e.preventDefault(); e.stopPropagation(); var ac = qb.getAttribute('data-act'); if (ac === 'seen') doSeen([it._id]); else doRemove([it._id]); return; }
            if (Date.now() - lpAt < 800) { e.preventDefault(); return; }   // o dedo levantou-se depois da pressão longa
            if (selecting) { e.preventDefault(); if (sel[it._id]) delete sel[it._id]; else sel[it._id] = 1; paint(); }
        });
        list.addEventListener('contextmenu', function (e) {
            var r = rowOf(e); if (!r) return;
            e.preventDefault();
            if (Date.now() - lpAt < 1200 || selecting) return;
            var it = itemOf(r); if (it) openActions(it, e);
        });
        list.addEventListener('touchstart', function (e) {
            touchAt = Date.now();
            var r = rowOf(e); if (!r || selecting || e.touches.length !== 1) return;
            var t = e.touches[0]; lpXY = [t.clientX, t.clientY]; clearTimeout(lpTimer);
            lpTimer = setTimeout(function () {
                var it = itemOf(r); if (!it) return;
                lpAt = Date.now(); try { navigator.vibrate && navigator.vibrate(12); } catch (x) {}
                openActions(it, null);
            }, 460);
        }, { passive: true });
        list.addEventListener('touchmove', function (e) { var t = e.touches[0]; if (lpXY && t && (Math.abs(t.clientX - lpXY[0]) > 10 || Math.abs(t.clientY - lpXY[1]) > 10)) clearTimeout(lpTimer); }, { passive: true });
        ['touchend', 'touchcancel'].forEach(function (n) { list.addEventListener(n, function () { clearTimeout(lpTimer); }, { passive: true }); });

        // ---- desenhar ----
        function visible() {
            var all = listItems(), cmp;
            var arr = all.filter(function (it) { return !st.f || it.type === st.f; });
            var inf = {}; arr.forEach(function (it) { inf[it._id] = info(it); });
            function ct(it) { return Date.parse(it._ctime || it._mtime || '') || 0; }
            function tt(it) { return inf[it._id].title.replace(/^[^\p{L}\p{N}]+/u, ''); }
            var coll = (w.Intl && Intl.Collator) ? new Intl.Collator('pt', { sensitivity: 'base', numeric: true }) : { compare: function (a, b) { return a < b ? -1 : a > b ? 1 : 0; } };
            if (st.o === 'az') cmp = function (a, b) { return coll.compare(tt(a), tt(b)); };
            else if (st.o === 'year') cmp = function (a, b) { var ya = +inf[a._id].year || 0, yb = +inf[b._id].year || 0; return (ya === 0) - (yb === 0) || yb - ya || coll.compare(tt(a), tt(b)); };
            else cmp = function (a, b) { return ct(b) - ct(a); };
            return arr.map(function (it, i) { return [it, i]; }).sort(function (x, y) { return cmp(x[0], y[0]) || x[1] - y[1]; }).map(function (x) { return x[0]; });
        }
        function counts(all) {
            var c = { all: 0, movie: 0, series: 0 };
            all.forEach(function (it) { c.all++; c[it.type]++; });
            return c;
        }
        function wipe() { list.replaceChildren(); rows = Object.create(null); groups = {}; }
        function skeleton() {
            wipe(); var n = Math.max(4, Math.min(10, listItems().length || 8)), sk0 = nwUi ? list.appendChild(el('div', 'mtn-grid')) : null;
            for (var i = 0; i < n; i++) { var s = el('div', 'fp-mt-row is-sk'); s.appendChild(el('span', 'fp-mt-poster')); var t = el('div', 'fp-mt-tx'); t.appendChild(el('i', 'fp-mt-skl')); t.appendChild(el('i', 'fp-mt-skl is-s')); s.appendChild(t); (sk0 || list).appendChild(s); }
        }
        function showEmpty(kind) {
            if (empty) empty.remove(); empty = null;
            if (!kind) return;
            empty = el('div', 'fp-mt-empty is-' + kind); empty.setAttribute('data-fp', 'mt-empty' + (kind === 'filter' ? '-filter' : ''));
            if (kind === 'none') {
                var art = el('div', 'fp-mt-art'); art.setAttribute('aria-hidden', 'true');
                if (nwUi) art.innerHTML = '<svg viewBox="0 0 24 24" width="64" height="64" fill="none" stroke="currentColor" stroke-width="1.3" stroke-linecap="round" stroke-linejoin="round"><path d="M7 4h10a1 1 0 0 1 1 1v15l-6-4-6 4V5a1 1 0 0 1 1-1zM9.5 8.5h5M9.5 11.5h3"/></svg>';
                else art.innerHTML = '<i class="a"></i><i class="b"></i><i class="c"><svg viewBox="0 0 24 24" width="34" height="34" fill="none" stroke="currentColor" stroke-width="1.8" stroke-linecap="round" stroke-linejoin="round"><circle cx="12" cy="12" r="9"/><path d="M12 7v5l3 2"/></svg></i>';
                empty.appendChild(art);
                empty.appendChild(el('h2', 'fp-mt-eh', nwUi ? FP.t('Ainda não guardaste nada') : FP.t('O teu Mais tarde está vazio')));
                empty.appendChild(el('p', 'fp-mt-ep', nwUi ? FP.t('Abre um filme ou uma série e toca em «Mais tarde». Fica aqui à tua espera.') : FP.t('Guarda aqui os filmes e as séries que queres ver depois. Abre um título e toca em «Mais tarde»: fica nesta lista, à espera de ti.')));
                var go = el('a', 'fp-mt-cta', nwUi ? FP.t('Ver o que está em alta') : FP.t('Descobrir títulos')); go.href = '#/search'; go.setAttribute('data-fp', 'mt-cta'); empty.appendChild(go);
            } else {
                empty.appendChild(el('h2', 'fp-mt-eh', st.f === 'series' ? FP.t('Sem séries em Mais tarde') : FP.t('Sem filmes em Mais tarde')));
                empty.appendChild(el('p', 'fp-mt-ep', FP.t('Nenhum título corresponde a estes filtros.')));
                var cl = el('button', 'fp-mt-cta is-g', FP.t('Limpar filtros')); cl.type = 'button'; cl.setAttribute('data-fp', 'mt-clear'); cl.addEventListener('click', function () { setSt({ f: '' }); }); empty.appendChild(cl);
            }
            body.appendChild(empty);
        }
        var firstPaint = true, fontsOk = !(document.fonts && document.fonts.load);
        function paint() {
            if (!alive) return;
            var S = FP.store, known = !!(S.lib || S.libReady);
            head.classList.toggle('is-wait', !known || idxWait || !fontsOk);   // o cabeçalho só aparece com as contagens e a letra prontas: nada se mexe depois
            if (!known || idxWait) { if (!list.querySelector('.is-sk')) { skeleton(); showEmpty(null); } return; }
            var all = listItems(), c = counts(all);
            if (selecting) { var lib = S.lib || {}; Object.keys(sel).forEach(function (id) { if (!lib[id] || lib[id].removed) delete sel[id]; }); }
            chipEls.all.n.textContent = c.all; chipEls.movie.n.textContent = c.movie; chipEls.series.n.textContent = c.series;
            [['all', !st.f], ['movie', st.f === 'movie'], ['series', st.f === 'series']].forEach(function (x) { chipEls[x[0]].b.classList.toggle('is-on', x[1]); chipEls[x[0]].b.setAttribute('aria-pressed', x[1] ? 'true' : 'false'); });
            sortVal.textContent = FP.t(SHORT[st.o]);
            selBtn.replaceChildren(ico(selecting ? 'close' : 'select', 16)); selBtn.appendChild(el('span', null, selecting ? FP.t('Cancelar') : FP.t('Selecionar'))); selBtn.setAttribute('aria-label', selecting ? FP.t('Cancelar seleção') : FP.t('Selecionar')); allBtn.textContent = FP.t('Todos'); allBtn.hidden = !selecting;
            head.classList.toggle('is-sel', selecting);
            var n = selIds().length; barCount.textContent = n ? plural(n, 'escolhido', 'escolhidos') : FP.t('Escolhe títulos');
            bSeen.replaceChildren(ico('seen', 17, 2.2)); bSeen.appendChild(el('span', null, FP.t('Visto'))); bSeen.disabled = bDel.disabled = !n;
            bar.hidden = !selecting; page.classList.toggle('is-selecting', selecting);
            if (!all.length) { wipe(); head.hidden = true; if (sub) sub.textContent = FP.t('Sem títulos'); showEmpty('none'); return; }
            head.hidden = false;
            var vis = visible();
            if (!vis.length) { wipe(); showEmpty('filter'); return; }
            showEmpty(null);
            var sk = list.querySelector('.is-sk'); if (sk) wipe();
            var want = Object.create(null);
            function place(box, items) {
                var prev = null;
                items.forEach(function (it) {
                    var id = it._id, r = rows[id], sig = sigOf(it); want[id] = 1;
                    if (!r) { r = rows[id] = el('div'); r._id = id; r.setAttribute('data-fp', 'mt-row'); r.setAttribute('data-id', id); fillRow(r, it, sig); }
                    else if (r._sig !== sig) fillRow(r, it, sig);
                    else paintProg(r, it);   // a lista de episódios chegou, ou viu-se um: só o selo
                    var ref = prev ? prev.nextSibling : box.firstChild;
                    if (r !== ref) box.insertBefore(r, ref);
                    prev = r;
                });
            }
            if (sub) sub.textContent = plural(c.all, 'título', 'títulos');
            if (!nwUi) place(list, vis);
            else {   // uma só grelha contínua, sem cabeçalhos de data (a ordem escolhida manda; por omissão, o mais recente primeiro)
                var bk = [vis], keep = [];
                bk.forEach(function (items, gi) {
                    if (!items.length) return;
                    var key = 'flat', g = groups[key];
                    if (!g) {
                        g = groups[key] = el('section', 'mtn-grp'); g.setAttribute('data-fp', 'mt-group'); g.setAttribute('data-group', key);
                        g._grid = el('div', 'mtn-grid'); g.appendChild(g._grid);
                    }
                    keep.push(g); place(g._grid, items);
                });
                Object.keys(groups).forEach(function (k) { if (keep.indexOf(groups[k]) < 0) { groups[k].remove(); delete groups[k]; } });
                var gref = list.firstChild;
                keep.forEach(function (g) { if (g === gref) gref = gref.nextSibling; else list.insertBefore(g, gref); });
            }
            Object.keys(rows).forEach(function (id) { if (!want[id]) { rows[id].remove(); delete rows[id]; } });
            if (firstPaint) { firstPaint = false; refreshNew(all, paint, function () { return alive; }); }
        }

        // arranque: com o índice já carregado desenha logo; senão espera até meio segundo (esqueleto) e depois mostra os nomes da conta
        if (idxWait) {
            loadIdx().then(function () { if (!alive) return; idxWait = false; paint(); });
            setTimeout(function () { if (alive && idxWait) { idxWait = false; paint(); loadIdx().then(function () { if (alive) paint(); }); } }, 500);
            setTimeout(function () { if (alive && !IDX) loadIdx().then(function () { if (alive) paint(); }); }, 20000);   // a rede falhou: tenta mais uma vez
        }
        if (!fontsOk) {
            var fdone = function () { if (alive && !fontsOk) { fontsOk = true; paint(); } };
            Promise.race([document.fonts.load('600 13.5px PlusJakartaSans'), new Promise(function (r) { setTimeout(r, 900); })]).then(fdone, fdone);
        }
        paint();
        var off = FP.on('library', function () { if (alive) paint(); });
        var onKey = function (e) { if (e.key === 'Escape' && selecting && !layerClose) { e.preventDefault(); exitSelect(); } };
        document.addEventListener('keydown', onKey);
        return {
            el: page,
            update: function () { var n = routeState(); if (JSON.stringify(n) === JSON.stringify(st)) return true; st = n; paint(); return true; },
            destroy: function () {
                alive = false; off(); closeLayer(); clearTimeout(lpTimer); clearTimeout(undoTimer); neRun++;
                document.removeEventListener('keydown', onKey); document.documentElement.removeAttribute('data-fp-mt-sel'); document.documentElement.removeAttribute('data-fp-mtn'); document.documentElement.removeAttribute('data-fp-mtnm');
            }
        };
    });
})(window);
