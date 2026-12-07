// Catálogo de um serviço (mesmo desenho e mesmos dados do app atual): abas, destaque, Continuar a ver, Top 10, em alta e uma fila por género.
(function (w) {
    'use strict';
    var FP = w.FP, el = FP.el;

    var BG = { netflix: ['#000000', '#4a0710'], disney: ['#000000', '#0a1d52'], prime: ['#000000', '#0b3b55'], hbo: ['#000000', '#2c0b4f'], appletv: ['#000000', '#2d2d31'], paramount: ['#000000', '#0a1d52'], globoplay: ['#0b2a12', '#4d3d05'], clarovideo: ['#000000', '#4f2205'], cinemateca: ['#0b0906', '#3b3020'] };
    var GRAD = { globoplay: ['#f5c518', '#3ecf6b'] };
    var TABS = {
        netflix: ['Início', 'Filmes', 'Séries', 'Bombando'],
        disney: ['Início', 'Filmes', 'Séries', 'Disney', 'Pixar', 'Marvel', 'Star Wars', 'National Geographic'],
        prime: ['Início', 'Filmes', 'Séries'], hbo: ['Início', 'Filmes', 'Séries'], appletv: ['Início', 'Filmes', 'Séries'], paramount: ['Início', 'Filmes', 'Séries'],
        globoplay: ['Início', 'Filmes', 'Séries'], clarovideo: ['Início', 'Filmes', 'Séries'],
        cinemateca: ['Início', 'Nos cinemas', 'Clássicos', 'Filmes', 'Séries']
    };
    var DISNEY_BRANDS = [['Disney', 'disney'], ['Pixar', 'pixar'], ['Marvel', 'marvel'], ['Star Wars', 'starwars'], ['National Geographic', 'natgeo']];
    var SERVICE_IDS = ['netflix', 'disney', 'prime', 'hbo', 'appletv', 'paramount', 'globoplay', 'clarovideo'];
    var ROW_MAX = 30, GENRES_MAX = 99, GRID_BATCH = 60;
    var EXTRA_FILE = /^(netflix|disney|prime|hbo|appletv|paramount|globoplay|clarovideo)-(movie|series)$/;

    // ---------- dados ----------
    var cache = {}, idsCache = {};
    function metas(url) { return FP.json(url).then(function (d) { return (d && d.metas) || []; }); }
    function foundInSearch(type) {
        try { var l = JSON.parse(localStorage.getItem('gf-cinetime-found') || '[]'); return type && type !== 'all' ? l.filter(function (m) { return m.type === type; }) : l; } catch (e) { return []; }
    }
    // nos apps (Android e Mac) as listas completas têm até 2000 títulos (lista de sempre + data/<ficheiro>-extra.json)
    function withExtra(file, list) {
        if (!list.length || !EXTRA_FILE.test(file || '') || !FP.app) return list;
        return metas(FP.DATA + file + '-extra.json?v=' + FP.dataVer).catch(function () { return []; }).then(function (more) {
            var seen = {}; list.forEach(function (m) { seen[m.id] = 1; });
            return list.concat(more.filter(function (m) { return !seen[m.id]; }));
        });
    }
    // Início do serviço; se o ficheiro pequeno falhar, monta-a com as listas completas (como no app atual)
    var homes = {};
    function homeData(svc) {
        if (!homes[svc]) {
            homes[svc] = FP.data.home(svc).catch(function (e) {
                if (e && e.timeout) throw e;   // o servidor não responde (já foram duas tentativas): as listas completas pedem-se ao mesmo sítio, por isso mostra o erro e o "Tentar de novo" em vez de esperar o dobro
                return Promise.all([loadCatalog({ file: svc + '-movie' }).catch(function () { return []; }), loadCatalog({ file: svc + '-series' }).catch(function () { return []; })]).then(function (r) {
                    var top = [];
                    for (var i = 0; i < 10; i++) { if (r[0][i]) top.push(r[0][i]); if (r[1][i]) top.push(r[1][i]); }
                    return { top10: top.slice(0, 10), movie: r[0].slice(0, 30), series: r[1].slice(0, 30), genres: [] };
                });
            });
        }
        homes[svc].catch(function () { delete homes[svc]; });   // um erro não fica guardado: "Tentar de novo" volta a pedir
        return homes[svc];
    }
    function loadCatalog(sec) {
        if (sec.local) return Promise.resolve(foundInSearch(sec.local));
        if (sec.withLocal) {
            return loadCatalog(Object.assign({}, sec, { withLocal: null })).catch(function () { return []; }).then(function (list) {
                var seen = {};
                return foundInSearch(sec.withLocal).concat(list).filter(function (m) { if (seen[m.id]) return false; seen[m.id] = 1; return true; });
            });
        }
        if (sec.home) {
            return homeData(sec.home).then(function (h) {
                if (sec.key === 'genre') { var g = (h.genres || []).filter(function (x) { return x.code === sec.code; })[0]; return (g && g.metas) || []; }
                return h[sec.key] || [];
            });
        }
        var key = sec.file || '';
        if (!cache[key]) {
            cache[key] = metas(FP.DATA + sec.file + '.json?v=' + FP.dataVer).then(function (m) { return withExtra(sec.file, m); });
            cache[key].catch(function () { delete cache[key]; });
        }
        return cache[key];
    }
    function loadIds(svc) {
        if (!idsCache[svc]) {
            idsCache[svc] = FP.json(FP.DATA + svc + '-ids.json?v=' + FP.dataVer).catch(function () {
                return Promise.all([svc + '-movie', svc + '-series'].map(function (f) { return loadCatalog({ file: f }).catch(function () { return []; }); })).then(function (r) { return r[0].concat(r[1]).map(function (m) { return m.id; }); });
            });
        }
        return idsCache[svc];
    }
    function toSet(lists) { var set = {}; lists.forEach(function (l) { (l || []).forEach(function (x) { set[typeof x === 'string' ? x : x.id] = true; }); }); return set; }
    function idsOf(s) {
        if (s.id === 'cinemateca') {
            return Promise.all(['cine-cinemas', 'cine-classicos', 'cine-movie', 'cine-series'].map(function (f) { return loadCatalog({ file: f }).catch(function () { return []; }); }).concat([Promise.resolve(foundInSearch('all'))])).then(toSet);
        }
        var extra = s.id === 'disney' ? ['disney-disney', 'disney-pixar', 'disney-marvel', 'disney-starwars', 'disney-natgeo'].map(function (f) { return loadCatalog({ file: f }).catch(function () { return []; }); }) : [];
        return Promise.all([loadIds(s.id)].concat(extra)).then(toSet);
    }

    // ---------- fileiras de cada aba ----------
    function homeSections(s, extras) {
        var top = s.id === 'netflix'
            ? [{ title: 'Top 10 filmes hoje', file: 'netflix-top10-br-movie', top10: true }, { title: 'Top 10 séries hoje', file: 'netflix-top10-br-series', top10: true }]
            : [{ title: 'Top 10 em alta', home: s.id, key: 'top10', top10: true }];
        return top.concat([
            { title: 'Filmes em alta', home: s.id, key: 'movie' },
            { title: 'Séries em alta', home: s.id, key: 'series' },
            { title: 'Filmes brasileiros', home: s.id, key: 'brMovie', hideEmpty: true },
            { title: 'Séries brasileiras', home: s.id, key: 'brSeries', hideEmpty: true }
        ], extras, [{ genresOf: s.id }]);
    }
    function sectionsFor(s, tab) {
        if (s.id === 'cinemateca') {
            switch (tab) {
                case 'Início': return [
                    { title: 'Encontrados na busca', local: 'all', hideEmpty: true },
                    { title: 'Nos cinemas e lançamentos', file: 'cine-cinemas' },
                    { title: 'Clássicos', file: 'cine-classicos' },
                    { title: 'Filmes fora dos streamings', file: 'cine-movie' },
                    { title: 'Séries fora dos streamings', file: 'cine-series' }
                ];
                case 'Nos cinemas': return [{ title: 'Nos cinemas e lançamentos', file: 'cine-cinemas', grid: true }];
                case 'Clássicos': return [{ title: 'Clássicos', file: 'cine-classicos', grid: true }];
                case 'Filmes': return [{ title: 'Filmes fora dos streamings', file: 'cine-movie', grid: true, withLocal: 'movie' }];
                case 'Séries': return [{ title: 'Séries fora dos streamings', file: 'cine-series', grid: true, withLocal: 'series' }];
                default: return [];
            }
        }
        if (s.id === 'disney') {
            for (var i = 0; i < DISNEY_BRANDS.length; i++) {
                if (tab === DISNEY_BRANDS[i][0]) {
                    var f = 'disney-' + DISNEY_BRANDS[i][1];
                    var secs = [{ title: 'Filmes', file: f + '-movie', grid: true }, { title: 'Séries', file: f + '-series', grid: true }];
                    if (tab === 'Marvel') secs.unshift({ title: 'Ordem cronológica', file: 'disney-marvel-cronologia', numbered: true });
                    return secs;
                }
            }
            if (tab === 'Início') return homeSections(s, DISNEY_BRANDS.map(function (b) { return { title: b[0], file: 'disney-' + b[1] }; }));
        }
        switch (tab) {
            case 'Início': return homeSections(s, []);
            case 'Filmes': return [{ title: 'Todos os filmes', file: s.id + '-movie', grid: true }];
            case 'Séries': return [{ title: 'Todas as séries', file: s.id + '-series', grid: true }];
            case 'Bombando': return [
                { title: 'Top 10 filmes hoje no Brasil', file: 'netflix-top10-br-movie', numbered: true },
                { title: 'Top 10 séries hoje no Brasil', file: 'netflix-top10-br-series', numbered: true },
                { title: 'Top 10 filmes hoje em Portugal', file: 'netflix-top10-pt-movie', numbered: true },
                { title: 'Top 10 séries hoje em Portugal', file: 'netflix-top10-pt-series', numbered: true }
            ];
            default: return [];
        }
    }

    // ---------- peças ----------
    var restore = null;   // ao voltar de um título: devolve a aba e a posição da lista
    function open(m, svc, tab) {
        restore = { svc: svc, tab: tab, y: w.scrollY };
        FP.openTitle(m, svc);
    }
    function posterEl(m, numbered, ctx) {
        var b = el('button', 'fp-poster is-filled'); b.type = 'button'; b.setAttribute('aria-label', m.name || 'Título'); b.setAttribute('data-fp', 'poster'); b.setAttribute('data-id', m.id); if (m.type) b.setAttribute('data-type', m.type);
        var img = el('img'); img.alt = ''; img.loading = 'lazy'; img.decoding = 'async';
        img.onload = function () { b.classList.add('img-ready'); if (ctx.vis) ctx.vis.unwatch(b); };
        img.onerror = function () { img.remove(); b.classList.add('no-img'); if (ctx.vis) ctx.vis.unwatch(b); };
        if (m.poster) { img.src = m.poster; if (ctx.vis) ctx.vis.watch(b); } else b.classList.add('no-img');
        b.appendChild(img);
        b.appendChild(el('span', 'fp-poster-name', m.name || ''));
        if (numbered && m.order) b.appendChild(el('span', 'fp-order', String(m.order)));
        b.addEventListener('click', function () { open(m, ctx.s.id, ctx.tab); });
        return b;
    }
    function fillHero(hero, m, ctx) {
        hero.innerHTML = '';
        if (m) {
            var bg = el('img', 'fp-hero-bg'); bg.alt = '';
            bg.onerror = function () { bg.remove(); }; bg.onload = function () { bg.classList.add('is-ready'); };
            bg.setAttribute('fetchpriority', 'high'); bg.decoding = 'async';
            bg.src = m.background || FP.backdrop(m.id) || '';
            hero.appendChild(bg);
        }
        var inner = el('div', 'fp-hero-inner');
        inner.appendChild(el('span', 'fp-hero-tag', 'Em destaque'));
        inner.appendChild(el('div', 'fp-hero-title', m ? m.name : (m === false ? 'Destaque indisponível' : 'A carregar…')));
        if (m && m.releaseInfo) inner.appendChild(el('div', 'fp-hero-text', m.releaseInfo));
        var actions = el('div', 'fp-hero-actions');
        var play = el('button', 'fp-hero-btn is-primary', '▶ Ver'), info = el('button', 'fp-hero-btn', 'Mais informações');
        play.type = info.type = 'button';
        if (m) { play.addEventListener('click', function () { open(m, ctx.s.id, ctx.tab); }); info.addEventListener('click', function () { open(m, ctx.s.id, ctx.tab); }); }
        else play.disabled = info.disabled = true;
        actions.appendChild(play); actions.appendChild(info); inner.appendChild(actions); hero.appendChild(inner);
    }
    function fillGrid(track, list, sec, ctx) {
        var shown = 0, sentinel = el('div', 'fp-grid-more'), io = null;
        function more() {
            var frag = document.createDocumentFragment();
            list.slice(shown, shown + GRID_BATCH).forEach(function (m) { frag.appendChild(posterEl(m, sec.numbered, ctx)); });
            shown = Math.min(list.length, shown + GRID_BATCH);
            track.appendChild(frag);
            if (shown >= list.length) { sentinel.remove(); if (io) io.disconnect(); } else if (track.parentNode) track.parentNode.appendChild(sentinel);
        }
        io = 'IntersectionObserver' in window ? new IntersectionObserver(function (es) { if (es.some(function (e) { return e.isIntersecting; })) more(); }, { rootMargin: '1200px 0px' }) : null;
        more();
        if (io && shown < list.length) io.observe(sentinel); else if (!io) while (shown < list.length) more();
        if (restore && restore.y) { var guard = 0; while (shown < list.length && track.scrollHeight < restore.y + 1500 && guard++ < 40) more(); }
        ctx.cleanups.push(function () { if (io) io.disconnect(); });
    }
    function renderGenres(sec, ctx) {
        var box = el('div', 'fp-genres');
        homeData(sec.genresOf).then(function (h) {
            if (!ctx.alive()) return;
            (h.genres || []).slice(0, GENRES_MAX).forEach(function (g) { box.appendChild(renderSection({ title: g.title, home: sec.genresOf, key: 'genre', code: g.code }, ctx, null, true)); });
            if (ctx.alive()) ctx.settle();
        }).catch(function () {});
        return box;
    }
    function renderSection(sec, ctx, onFirst, lazy) {
        if (sec.genresOf) return renderGenres(sec, ctx);
        var row = el('section', 'fp-row' + (sec.top10 ? ' fp-row-top10' : ''));
        row.appendChild(el('h2', 'fp-row-title', sec.title));
        var track = el('div', sec.grid ? 'fp-poster-grid' : 'fp-row-track');
        row.appendChild(track);
        for (var i = 0; i < (sec.grid ? 12 : 8); i++) { var ph = el('div', 'fp-poster'); track.appendChild(ph); if (ctx.vis) ctx.vis.watch(ph); }
        // as filas por género (muitas, quase todas abaixo do ecrã) só preenchem quando chegam perto; a altura é a mesma (os 8 espaços reservados têm o tamanho das capas)
        if (lazy && ctx.defer) ctx.defer(row, start); else start();
        return row;
        function start() {
            ctx.busy++; var fin = (function () { var d = false; return function () { if (!d) { d = true; ctx.busy--; } }; })();
            loadCatalog(sec).then(function (list) {
            fin();
            if (!ctx.alive()) return;
            track.innerHTML = '';
            if (!list.length && sec.hideEmpty) { row.remove(); return; }
            if (!list.length) { row.replaceChild(el('div', 'fp-row-msg', 'Nenhum título encontrado.'), track); if (onFirst) onFirst(false); return; }
            if (sec.grid) fillGrid(track, list, sec, ctx);
            else {
                var frag = document.createDocumentFragment();
                list.slice(0, sec.top10 ? 10 : (sec.numbered ? 100 : ROW_MAX)).forEach(function (m, i) {
                    if ((sec.numbered || sec.top10) && !m.order) m = Object.assign({}, m, { order: i + 1 });
                    var p = posterEl(m, sec.numbered || sec.top10, ctx);
                    if (sec.top10) { var wrap = el('div', 'fp-top10-item'); wrap.appendChild(el('span', 'fp-top10-num', String(i + 1))); wrap.appendChild(p); frag.appendChild(wrap); }
                    else frag.appendChild(p);
                });
                track.appendChild(frag);
            }
            if (onFirst) onFirst(list[0]);
            ctx.settle();
        }).catch(function () {
            fin();
            if (!ctx.alive()) return;
            var msg = el('div', 'fp-row-msg'); msg.appendChild(document.createTextNode('Não foi possível carregar. '));
            var retry = el('button', 'fp-link', 'Tentar de novo'); retry.type = 'button';
            retry.addEventListener('click', function () { row.replaceWith(renderSection(sec, ctx, onFirst)); });
            msg.appendChild(retry); row.replaceChild(msg, track); if (onFirst) onFirst(false);
        }); }
    }

    // ---------- Continuar a ver (deste serviço) ----------
    function continuePoster(it, ctx) {
        var b = posterEl({ id: it._id, type: it.type, name: it.name, poster: it.poster }, false, ctx);
        var pct = FP.store.progressPct(it);
        if (pct > 0) { var bar = el('span', 'fp-progress'), fill = el('span', 'fp-progress-fill'); fill.style.width = Math.min(100, Math.max(3, pct)).toFixed(1) + '%'; bar.appendChild(fill); b.appendChild(bar); }
        var pressed = false;
        FP.longPress(b, function () { pressed = true; FP.continueMenu(it, b); });
        b.addEventListener('click', function (e) {
            if (pressed) { pressed = false; e.preventDefault(); e.stopImmediatePropagation(); return; }
            e.stopImmediatePropagation(); restore = { svc: ctx.s.id, tab: ctx.tab, y: w.scrollY }; FP.resume(it);
        }, true);
        return b;
    }
    function renderContinue(ctx) {
        var s = ctx.s, row = el('section', 'fp-row'); row.hidden = true;
        row.appendChild(el('h2', 'fp-row-title', 'Continuar a ver'));
        var track = el('div', 'fp-row-track'); row.appendChild(track);
        var items = FP.store.continueItems();
        if (!items.length) return row;
        ctx.busy++;
        Promise.all([idsOf(s), s.id === 'cinemateca' ? Promise.all(SERVICE_IDS.map(loadIds)).then(toSet) : null]).then(function (r) {
            var mine = r[0], onServices = r[1];
            var list = items.filter(function (it) { return it && it._id && (mine[it._id] || (s.id === 'cinemateca' && onServices && !onServices[it._id])); });
            ctx.busy--;
            if (!list.length) { ctx.settle(); return; }
            list.forEach(function (it) { track.appendChild(continuePoster(it, ctx)); });
            row.hidden = false; ctx.settle();   // a fila nova empurra o resto para baixo: a rolagem guardada confirma-se depois dela
        }, function () { ctx.busy--; });
        return row;
    }

    // ---------- página ----------
    FP.router.add('servico', function (p) {
        var s = FP.service(p[0]);
        if (!s) return { el: el('main') };
        var bg = BG[s.id] || ['#000', '#0e0e0e'], grad = GRAD[s.id], tabs = TABS[s.id] || ['Início'];
        var rs = document.documentElement.style;
        rs.setProperty('--svc-bg0', bg[0]); rs.setProperty('--svc-bg1', bg[1]);
        var page = el('main', 'fp-svcpage'); page.id = 'fp-svcpage';
        var tab = restore && restore.svc === s.id ? restore.tab : 'Início', pendingY = restore && restore.svc === s.id ? restore.y : 0;
        restore = null;
        var cleanups = [], alive = true, library = null, gen = 0, ctx = null;
        // Mac: o logótipo do serviço (ou o nome, se não houver pasta de logótipos) vai para o topo, ao lado do cubo da app; a seta de voltar sai (Esc e gfBack continuam)
        if (FP.app === 'mac' && FP.topSvc) {
            var tn = el('span', 'fp-svc-top-name', s.name);
            FP.logos.when(s.id, function (lg) {
                if (!lg || !alive) return;
                tn.textContent = ''; tn.classList.add('has-logo');
                tn.appendChild(FP.logos.img(lg, function () { tn.textContent = s.name; tn.classList.remove('has-logo'); }));
                tn.appendChild(el('span', 'fp-lg-sr', s.name));
            });
            FP.topSvc(tn);
        }

        // devolve a lista para onde estava (confirma algumas vezes: a página cresce à medida que as filas chegam).
        // Para assim que a pessoa mexe na página (senão uma fila que chega tarde puxava a rolagem de volta) ou ao sair da vista.
        function settle() {
            if (!alive || !pendingY) return;
            if (Math.abs(w.scrollY - pendingY) > 2) w.scrollTo(0, pendingY);
            // só dá por terminado quando já nada está a chegar (filas e Continuar a ver): uma fila que entra por cima depois disto empurrava tudo
            if (ctx.busy <= 0 && document.documentElement.scrollHeight >= pendingY + w.innerHeight && Math.abs(w.scrollY - pendingY) <= 2) pendingY = 0;
        }

        function render(tabSwitch) {
            var my = ++gen, vis = FP.visWatcher(), io = null, waiting = [];
            // um contexto por desenho: os pedidos de um separador que já saiu não mexem no seguinte
            ctx = { s: s, tab: tab, cleanups: cleanups, settle: settle, vis: vis, busy: 0, alive: function () { return alive && my === gen; },
                defer: function (node, fn) {   // preenche quando a fila chega perto do ecrã
                    if (!('IntersectionObserver' in w)) { fn(); return; }
                    if (!io) io = new IntersectionObserver(function (es) { es.forEach(function (e) { if (!e.isIntersecting) return; io.unobserve(e.target); for (var k = 0; k < waiting.length; k++) if (waiting[k][0] === e.target) { var f = waiting[k][1]; waiting.splice(k, 1); f(); break; } }); }, { rootMargin: '1500px 0px' });
                    waiting.push([node, fn]); io.observe(node);
                } };
            var oldTabs = tabSwitch && page.querySelector('.fp-ctabs'), tabsScroll = oldTabs ? oldTabs.scrollLeft : 0;
            cleanups.splice(0).forEach(function (f) { f(); });
            cleanups.push(vis.stop, function () { if (io) io.disconnect(); waiting.length = 0; });
            page.innerHTML = '';
            var box = el('div', 'fp-svc' + (tabSwitch ? ' is-tab-switch' : ''));
            box.style.setProperty('--gf-brand', s.color);
            box.style.setProperty('--gf-on-brand', (s.id === 'appletv' || s.id === 'globoplay' || s.id === 'cinemateca') ? '#000' : '#fff');
            if (grad) box.style.setProperty('--gf-grad', 'linear-gradient(90deg, ' + grad.join(', ') + ')');
            var head = el('div', 'fp-svc-head');
            var back = el('button', 'fp-back'); back.type = 'button'; back.setAttribute('aria-label', 'Voltar'); back.appendChild(FP.svg('M15 5l-7 7 7 7', 22, false, 2.4));
            back.addEventListener('click', FP.router.back);
            var nameEl = el('h1', 'fp-svc-name' + (grad ? ' fp-grad-text' : ''), s.name);
            FP.logos.when(s.id, function (lg) {   // o logótipo do serviço no lugar do nome (sem ele fica o nome)
                if (!lg) return;
                nameEl.textContent = ''; nameEl.classList.remove('fp-grad-text'); nameEl.classList.add('has-logo');
                nameEl.appendChild(FP.logos.img(lg, function () { nameEl.textContent = s.name; nameEl.classList.remove('has-logo'); if (grad) nameEl.classList.add('fp-grad-text'); }));
                nameEl.appendChild(el('span', 'fp-lg-sr', s.name));
            });
            head.appendChild(back); head.appendChild(nameEl);
            box.appendChild(head);
            var bar = el('div', 'fp-ctabs'); bar.setAttribute('role', 'tablist');
            tabs.forEach(function (t) {
                var b = el('button', 'fp-ctab' + (t === tab ? ' is-active' : ''), t); b.type = 'button'; b.setAttribute('role', 'tab'); b.setAttribute('aria-selected', t === tab ? 'true' : 'false'); b.setAttribute('data-fp', 'tab');
                b.addEventListener('click', function () { if (t === tab) return; tab = t; pendingY = 0; render(true); });
                bar.appendChild(b);
            });
            box.appendChild(bar);
            if (tabsScroll) requestAnimationFrame(function () { bar.scrollLeft = tabsScroll; });
            var body = el('div', 'fp-ctab-body'), hero = null;
            if (tab === 'Início') { hero = el('div', 'fp-hero'); fillHero(hero, null, ctx); body.appendChild(hero); body.appendChild(renderContinue(ctx)); }
            var heroDone = false;
            sectionsFor(s, tab).forEach(function (sec) {
                body.appendChild(renderSection(sec, ctx, hero && function (m) { if (heroDone) return; if (m) heroDone = true; fillHero(hero, m, ctx); }));
            });
            box.appendChild(body); page.appendChild(box);
        }
        render(false);
        function stopRestore() { pendingY = 0; }
        ['wheel', 'touchstart', 'keydown', 'mousedown'].forEach(function (ev) { w.addEventListener(ev, stopRestore, { passive: true, once: true }); });
        // o VLC do app guardou o progresso: refaz a fila Continuar a ver
        library = FP.on('library', function () {
            var old = [].filter.call(page.querySelectorAll('.fp-row'), function (r) { var t = r.querySelector('.fp-row-title'); return t && t.textContent === 'Continuar a ver'; })[0];
            if (old) old.replaceWith(renderContinue(ctx));
        });
        return {
            el: page,
            destroy: function () { alive = false; if (FP.app === 'mac' && FP.topSvc) FP.topSvc(null); ['wheel', 'touchstart', 'keydown', 'mousedown'].forEach(function (ev) { w.removeEventListener(ev, stopRestore); }); if (library) library(); cleanups.splice(0).forEach(function (f) { f(); }); rs.removeProperty('--svc-bg0'); rs.removeProperty('--svc-bg1'); }
        };
    });
})(window);
