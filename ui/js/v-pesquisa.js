// Pesquisa do telemóvel (versão nova): o campo fica no topo, por baixo os filtros Tudo / Filmes / Séries; sem texto mostra as pesquisas recentes e «Em alta esta semana»;
// com texto mostra uma lista (capa, título, «2014 · Filme» e, se os dados dizem, «Disponível em ...»). O motor (índice em português + catálogos dos addons) e o histórico são os de v-search.js.
// No Mac e no navegador largo continua a Pesquisa de sempre (v-search.js). Estilos: css/pesquisa.css (tudo sob html[data-fp-psq]).
(function (w) {
    'use strict';
    var FP = w.FP, el = FP.el;
    var FILTER = 'gf-search-filter', TL = { movie: 'Filme', series: 'Série' }, PLACE = 'Pesquisar filmes e séries';

    // ---------- «Em alta esta semana»: os mais vistos de cada serviço (os mesmos ficheiros da Início), intercalados por posição ----------
    var trendP = null;
    function trending() {
        if (trendP) return trendP;
        var ids = FP.SERVICES.slice(0, 5).map(function (s) { return s.id; });
        trendP = Promise.all(ids.map(function (id) { return FP.data.home(id).then(function (h) { return (h && h.top10) || []; }, function () { return []; }); })).then(function (lists) {
            var seen = {}, out = [];
            for (var i = 0; i < 10; i++) lists.forEach(function (l) { var m = l[i]; if (m && m.id && m.name && m.poster && !seen[m.id]) { seen[m.id] = 1; out.push(m); } });
            return out;
        });
        trendP.catch(function () { trendP = null; });
        return trendP;
    }

    function yearOf(m) { var y = /\d{4}/.exec(String(m.releaseInfo || m.year || '')); return y ? y[0] : ''; }
    function metaOf(m) { return [yearOf(m), TL[m.type] || ''].filter(Boolean).join(' · '); }

    FP.searchPhone = function () {
        var C = FP.searchCore, root = document.documentElement, input = null, attached = false;
        var page = el('main', 'fp-search psq'), box = el('div', 'fp-s'); page.appendChild(box);
        var alive = true, q = C.queryFromHash() || '', filter = null, data = null, cancel = function () {}, vis = FP.visWatcher(), nodes = {}, list = null, lastSig = '', typed = 0, runId = 0, trendList = null;
        try { filter = sessionStorage.getItem(FILTER) || null; } catch (e) {}
        if (filter !== 'movie' && filter !== 'series') filter = null;
        root.setAttribute('data-fp-psq', '');
        var oldPlace = '';   // o campo é o da barra de cima (shell.js): só existe depois de a rota estar montada (ver attach, chamado em shown)

        // ---- botão de limpar dentro do campo (que é o da barra de cima) ----
        var clear = el('button', 'psq-clear'); clear.type = 'button'; clear.setAttribute('aria-label', 'Limpar a pesquisa'); clear.setAttribute('data-fp', 'search-field-clear'); clear.appendChild(FP.line('close', 18)); clear.hidden = true;
        function syncClear() { clear.hidden = !(input && input.value); }
        function setHash(v) { try { history.replaceState(history.state, '', '#/search' + (v ? '?' + new URLSearchParams({ search: v }).toString() : '')); } catch (e) {} }

        // ---- filtros ----
        var chips = el('div', 'fp-s-filters'); chips.setAttribute('role', 'group'); chips.setAttribute('aria-label', 'Filtrar resultados');
        [['all', 'Tudo'], ['movie', 'Filmes'], ['series', 'Séries']].forEach(function (f) {
            var b = el('button', 'fp-s-chip', f[1]); b.type = 'button'; b.setAttribute('data-filter', f[0]); b.setAttribute('data-fp', 'search-filter-' + f[0]);
            b.addEventListener('click', function () {
                var nf = f[0] === 'all' ? null : f[0]; if (nf === filter) return;
                filter = nf; try { if (filter) sessionStorage.setItem(FILTER, filter); else sessionStorage.removeItem(FILTER); } catch (e) {}
                lastSig = ''; paintChips(); if (q) { if (data) render(); } else paintTrend();
            });
            chips.appendChild(b);
        });
        function paintChips() { [].forEach.call(chips.children, function (b) { var k = b.getAttribute('data-filter'), on = (k === 'all' && !filter) || k === filter; b.classList.toggle('is-active', on); b.setAttribute('aria-pressed', on ? 'true' : 'false'); }); }
        paintChips(); box.appendChild(chips);
        var main = el('div', 'psq-main'); box.appendChild(main);

        // ---- estado inicial: pesquisas recentes e «Em alta esta semana» ----
        var trendBox = null;
        function recents() {
            var items = C.history(); if (!items.length) return null;
            var sec = el('section', 'psq-sec'); sec.setAttribute('data-fp', 'search-recents');
            var head = el('div', 'psq-head'); head.appendChild(el('h2', 'psq-h', 'Pesquisas recentes'));
            var cl = el('button', 'psq-link', 'Limpar'); cl.type = 'button'; cl.setAttribute('data-fp', 'search-clear');
            cl.addEventListener('click', function () { C.clearHist(); idle(); });
            head.appendChild(cl); sec.appendChild(head);
            var ul = el('div', 'psq-recent');
            items.forEach(function (h) {
                var row = el('div', 'psq-rrow');
                var a = el('a', 'psq-rlink'); a.href = '#/search?' + new URLSearchParams({ search: h }).toString(); a.setAttribute('data-fp', 'search-recent');
                var ic = FP.line('clock', 20); ic.setAttribute('class', 'psq-ric'); a.appendChild(ic); a.appendChild(el('span', 'psq-rtx', h));
                var x = el('button', 'psq-rx'); x.type = 'button'; x.setAttribute('aria-label', 'Apagar «' + h + '» das pesquisas recentes'); x.setAttribute('data-fp', 'search-recent-x'); x.appendChild(FP.line('close', 18));
                x.addEventListener('click', function () { C.removeHist(h); row.remove(); if (!ul.children.length) sec.remove(); });
                row.appendChild(a); row.appendChild(x); ul.appendChild(row);
            });
            sec.appendChild(ul); return sec;
        }
        function paintTrend() {
            if (!trendBox) return;
            var grid = trendBox.querySelector('.psq-grid'); grid.replaceChildren();
            if (!trendList) { for (var i = 0; i < 6; i++) grid.appendChild(el('div', 'psq-tsk')); return; }
            var l = trendList.filter(function (m) { return !filter || m.type === filter; }).slice(0, 6);
            if (!l.length) { trendBox.hidden = true; return; }
            trendBox.hidden = false;
            l.forEach(function (m) {
                var a = el('a', 'psq-t'); a.href = C.detailHref(m); a.setAttribute('data-fp', 'search-trend'); a.setAttribute('data-id', m.id); a.setAttribute('aria-label', m.name);
                var po = el('span', 'psq-tp'), img = el('img'); img.alt = ''; img.loading = 'lazy'; img.decoding = 'async';
                img.onload = function () { po.classList.add('img-ready'); }; img.onerror = function () { img.remove(); po.classList.add('no-img'); };
                img.src = m.poster; po.appendChild(img); po.appendChild(el('span', 'psq-tfb', m.name));
                a.appendChild(po); a.appendChild(el('span', 'psq-tn', m.name)); grid.appendChild(a);
            });
        }
        function idle() {
            cancel(); cancel = function () {}; runId++; data = null; lastSig = ''; vis.stop(); vis = FP.visWatcher(); nodes = {}; list = null;
            main.replaceChildren(); main.className = 'psq-main is-idle';
            var r = recents(); if (r) main.appendChild(r);
            trendBox = el('section', 'psq-sec'); trendBox.setAttribute('data-fp', 'search-trending');
            trendBox.appendChild(el('h2', 'psq-h', 'Em alta esta semana')); trendBox.appendChild(el('div', 'psq-grid'));
            main.appendChild(trendBox); paintTrend();
            if (!trendList) trending().then(function (l) { if (!alive) return; trendList = l; if (!q) paintTrend(); });
        }

        // ---- resultados: lista com capa, título, «2014 · Filme» e onde ver ----
        var avail = {};
        function availText(ids) { return 'Disponível em ' + ids.slice(0, 3).map(function (s) { return s.name; }).join(' · ') + (ids.length > 3 ? ' · +' + (ids.length - 3) : ''); }
        function row(m) {
            var a = el('a', 'fp-s-item psq-item'); a.href = C.detailHref(m); a.setAttribute('aria-label', m.name || 'Título'); a.setAttribute('data-fp', 'search-item'); a.setAttribute('data-id', m.id);
            var po = el('span', 'fp-s-poster psq-poster'), img = el('img');
            img.alt = ''; img.loading = 'lazy'; img.decoding = 'async';
            img.onload = function () { po.classList.add('img-ready'); vis.unwatch(po); };
            img.onerror = function () { img.remove(); po.classList.add('no-img'); vis.unwatch(po); };
            if (m.poster) { img.src = m.poster; vis.watch(po); } else po.classList.add('no-img');
            po.appendChild(img); po.appendChild(el('span', 'fp-s-fallback', m.name || ''));
            var tx = el('span', 'psq-tx'); tx.appendChild(el('span', 'psq-name', m.name || '')); tx.appendChild(el('span', 'psq-meta', metaOf(m)));
            var av = el('span', 'psq-av'); tx.appendChild(av);
            a.appendChild(po); a.appendChild(tx);
            a.addEventListener('click', function () { C.addHist(q); });   // abrir um resultado guarda a pesquisa nas recentes
            // «Disponível em»: os serviços que têm este título (as listas de códigos de cada serviço, as mesmas da ficha); sem a lista, a linha fica vazia
            if (/^tt\d+/.test(m.id) && FP.data && FP.data.where) {
                if (avail[m.id]) av.textContent = avail[m.id];
                else FP.data.where(m.id).then(function (l) { if (!l || !l.length) return; avail[m.id] = availText(l); av.textContent = avail[m.id]; }, function () {});
            }
            return a;
        }
        function render() {
            var items = filter ? data.items.filter(function (m) { return m.type === filter; }) : data.items;
            var sig = (filter || '*') + '|' + items.map(function (m) { return m.id; }).join(',') + '|' + (data.loading ? 'L' : '');
            if (sig === lastSig && list) return;
            lastSig = sig;
            var head = main.querySelector('.psq-count');
            if (!head) { main.replaceChildren(); main.className = 'psq-main is-results'; head = el('div', 'psq-count'); head.setAttribute('role', 'status'); main.appendChild(head); list = null; }
            var empty = main.querySelector('.psq-empty'), skel = main.querySelector('.psq-skels');
            if (!items.length) {
                if (list) { vis.stop(); vis = FP.visWatcher(); nodes = {}; list.remove(); list = null; }
                if (data.loading || !data.total) {
                    head.textContent = 'A procurar…'; if (empty) empty.remove();
                    if (!skel) { skel = el('div', 'psq-skels'); skel.setAttribute('data-fp', 'search-loading'); for (var i = 0; i < 7; i++) { var s = el('div', 'psq-sk'); s.appendChild(el('i', 'psq-sk-p')); var t = el('i', 'psq-sk-t'); s.appendChild(t); skel.appendChild(s); } main.appendChild(skel); }
                } else {
                    head.textContent = ''; if (skel) skel.remove();
                    if (!empty) { empty = el('div', 'psq-empty'); empty.setAttribute('data-fp', 'search-empty'); main.appendChild(empty); }
                    empty.replaceChildren();
                    empty.appendChild(el('div', 'psq-eh', filter === 'movie' ? 'Nenhum filme encontrado' : filter === 'series' ? 'Nenhuma série encontrada' : 'Nada encontrado para «' + q + '»'));
                    empty.appendChild(el('div', 'psq-ep', filter ? 'Experimenta «Tudo» ou outro nome.' : 'Tenta outro nome ou só o início do título.'));
                }
                return;
            }
            if (skel) skel.remove(); if (empty) empty.remove();
            head.textContent = data.loading ? 'A procurar…' : items.length + (items.length === 1 ? ' resultado' : ' resultados') + ' para «' + q + '»';
            if (!list) { list = el('div', 'psq-list'); main.appendChild(list); }
            var want = {}; items.forEach(function (m) { want[m.id] = 1; });
            Object.keys(nodes).forEach(function (id) { if (!want[id]) { vis.unwatch(nodes[id].firstChild); nodes[id].remove(); delete nodes[id]; } });
            var ref = list.firstChild;
            items.forEach(function (m) {
                var n = nodes[m.id] || (nodes[m.id] = row(m));
                if (n === ref) ref = ref.nextSibling; else list.insertBefore(n, ref);
            });
        }
        function run(term, commit) {
            cancel(); var my = ++runId; lastSig = ''; list = null; nodes = {}; vis.stop(); vis = FP.visWatcher(); main.replaceChildren(); main.className = 'psq-main is-results';
            if (commit) C.addHist(term);
            data = { items: [], loading: true, total: 1 }; render();
            cancel = C.start(term, function (d) { if (!alive || my !== runId) return; data = d; render(); });
        }
        // muda a pesquisa (digitar, Enter, recente, endereço): igual ao que já está não refaz nada
        function setQ(v, commit) {
            v = String(v || '').trim(); var same = v === q.trim() && (v ? !!data : !!trendBox);
            q = v; syncClear();
            if (same) { if (commit && v) C.addHist(v); return; }
            if (!v) idle(); else run(v, commit);
        }

        // ---- digitar: resultados enquanto se escreve (as pesquisas parciais não vão para as recentes) ----
        function onInput(e) {
            if (e.isComposing) return; syncClear(); clearTimeout(typed);
            typed = setTimeout(function () { var v = input.value.trim(); if (v && v.length < 2) return; setHash(v); setQ(v, false); }, 280);
        }
        function onKey(e) { if (e.key === 'Enter') { clearTimeout(typed); var v = input.value.trim(); setHash(v); setQ(v, true); try { input.blur(); } catch (er) {} } }
        function onComp() { onInput({}); }
        function attach() {
            if (attached || !FP.searchInput) return;
            attached = true; input = FP.searchInput; oldPlace = input.placeholder; input.placeholder = PLACE;
            input.addEventListener('input', onInput); input.addEventListener('keydown', onKey); input.addEventListener('compositionend', onComp);
            if (input.parentNode) input.parentNode.appendChild(clear);
        }
        clear.addEventListener('click', function () { if (!input) return; input.value = ''; syncClear(); clearTimeout(typed); setHash(''); setQ('', false); try { input.focus(); } catch (e) {} });

        if (!q.trim()) idle(); else run(q.trim(), true);
        return {
            el: page,
            // mesma página, outro texto (Enter, uma recente, um nome do elenco): atualiza sem reconstruir
            update: function () { var n = (C.queryFromHash() || '').trim(); if (input && input.value !== n) input.value = n; setQ(n, true); return true; },
            destroy: function () {
                alive = false; cancel(); vis.stop(); clearTimeout(typed); runId++;
                if (attached && input) { input.removeEventListener('input', onInput); input.removeEventListener('keydown', onKey); input.removeEventListener('compositionend', onComp); input.placeholder = oldPlace; }
                clear.remove(); root.removeAttribute('data-fp-psq');
            },
            shown: function () {
                attach(); if (!input) return; syncClear();
                if (input.value !== q) { input.value = q; syncClear(); }
                if (!q) { try { input.focus(); } catch (e) {} }   // sem texto, o teclado abre; ao voltar de uma ficha com resultados, não tapa a lista
            }
        };
    };
})(window);
