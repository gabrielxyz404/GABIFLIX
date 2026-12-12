// Catálogo de um serviço (mesmo desenho e mesmos dados do app atual): abas, destaque, Continuar a ver, Top 10, em alta e uma fila por género.
(function (w) {
    'use strict';
    var FP = w.FP, el = FP.el;

    var BG = { netflix: ['#000000', '#4a0710'], disney: ['#000000', '#0a1d52'], prime: ['#000000', '#0b3b55'], hbo: ['#000000', '#2c0b4f'], appletv: ['#000000', '#2d2d31'], paramount: ['#000000', '#0a1d52'], globoplay: ['#0b2a12', '#4d3d05'], clarovideo: ['#000000', '#4f2205'], cinemateca: ['#0b0906', '#3b3020'] };
    var GRAD = { globoplay: ['#f5c518', '#3ecf6b'] };
    var TABS = {
        netflix: ['Início', 'Filmes', 'Séries', 'Em alta'],
        disney: ['Início', 'Filmes', 'Séries', 'Disney', 'Pixar', 'Marvel', 'Star Wars', 'National Geographic'],
        prime: ['Início', 'Filmes', 'Séries'], hbo: ['Início', 'Filmes', 'Séries'], appletv: ['Início', 'Filmes', 'Séries'], paramount: ['Início', 'Filmes', 'Séries'],
        globoplay: ['Início', 'Filmes', 'Séries'], clarovideo: ['Início', 'Filmes', 'Séries'],
        cinemateca: ['Início', 'Nos cinemas', 'Clássicos', 'Filmes', 'Séries']
    };
    var DISNEY_BRANDS = [['Disney', 'disney'], ['Pixar', 'pixar'], ['Marvel', 'marvel'], ['Star Wars', 'starwars'], ['National Geographic', 'natgeo']];
    var SERVICE_IDS = ['netflix', 'disney', 'prime', 'hbo', 'appletv', 'paramount', 'globoplay', 'clarovideo'];
    var ROW_MAX = 30, GENRES_MAX = 99, GRID_BATCH = 60;
    // Géneros: cada título dos catálogos completos traz "g": [números] (tools/build-catalogs.mjs, GENRE_IDS); os mesmos números e nomes estão na TV (TvGenres.java).
    // O JustWatch junta "Ação e aventura", "Thriller e mistério" e "Música e musical" num só género, por isso o nome é o mesmo.
    var GENRE_NAMES = ['Ação e aventura', 'Animação', 'Comédia', 'Crime', 'Documentário', 'Drama', 'Família', 'Fantasia', 'História', 'Terror', 'Música e musical', 'Reality show', 'Romance', 'Ficção científica', 'Desporto', 'Thriller e mistério', 'Guerra', 'Western'];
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
                    { title: 'Nos cinemas e lançamentos', file: 'cine-cinemas' },
                    { title: 'Clássicos', file: 'cine-classicos' },
                    { title: 'Filmes fora dos streamings', file: 'cine-movie' },
                    { title: 'Séries fora dos streamings', file: 'cine-series' }
                ];
                case 'Nos cinemas': return [{ title: 'Nos cinemas e lançamentos', file: 'cine-cinemas', grid: true }];
                case 'Clássicos': return [{ title: 'Clássicos', file: 'cine-classicos', grid: true }];
                case 'Filmes': return [{ title: 'Filmes fora dos streamings', file: 'cine-movie', grid: true, byGenre: true }];
                case 'Séries': return [{ title: 'Séries fora dos streamings', file: 'cine-series', grid: true, byGenre: true }];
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
            case 'Filmes': return [{ title: 'Todos os filmes', file: s.id + '-movie', grid: true, byGenre: true }];
            case 'Séries': return [{ title: 'Todas as séries', file: s.id + '-series', grid: true, byGenre: true }];
            case 'Em alta': return [
                { title: 'Top 10 filmes hoje no Brasil', file: 'netflix-top10-br-movie', numbered: true },
                { title: 'Top 10 séries hoje no Brasil', file: 'netflix-top10-br-series', numbered: true },
                { title: 'Top 10 filmes hoje em Portugal', file: 'netflix-top10-pt-movie', numbered: true },
                { title: 'Top 10 séries hoje em Portugal', file: 'netflix-top10-pt-series', numbered: true }
            ];
            default: return [];
        }
    }

    // ---------- peças ----------
    var restore = null;   // ao voltar de um título: devolve a aba, a posição da lista e o género escolhido (só na memória: ao entrar de novo no serviço abre em "Todos")
    var curSel = null;    // géneros escolhidos na página aberta, por ficheiro: { 'netflix-movie': 2 }
    function open(m, svc, tab) {
        restore = { svc: svc, tab: tab, y: w.scrollY, sel: curSel };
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
    // ---------- fundo ambiente (desenho «Vidro») ----------
    // duas manchas de cor desfocadas por trás de tudo: uma na cor do serviço e outra na cor dominante do fundo do destaque (lida de uma miniatura de 24x14 px, uma vez por imagem);
    // sem leitura possível (CORS) a segunda usa um tom quente neutro
    var AMB = {};
    function paintAmb(c, how) {
        var r = document.documentElement;
        r.style.setProperty('--vd-img', c); r.setAttribute('data-amb', how);
    }
    function ambFallback() { paintAmb('hsl(22 46% 56%)', 'neutro'); }
    function ambFrom(img, key) {
        if (AMB[key]) return paintAmb(AMB[key], 'imagem');
        try {
            var cv = document.createElement('canvas'); cv.width = 24; cv.height = 14;
            var cx = cv.getContext('2d', { willReadFrequently: true }); cx.drawImage(img, 0, 0, 24, 14);
            var d = cx.getImageData(0, 0, 24, 14).data, R = 0, G = 0, B = 0, W = 0;
            for (var i = 0; i < d.length; i += 4) {
                var mx = Math.max(d[i], d[i + 1], d[i + 2]), mn = Math.min(d[i], d[i + 1], d[i + 2]), wgt = (mx - mn) + 8;
                if (mx < 24) wgt *= 0.15;   // os pretos puros quase não contam
                R += d[i] * wgt; G += d[i + 1] * wgt; B += d[i + 2] * wgt; W += wgt;
            }
            R /= W; G /= W; B /= W;
            var mx2 = Math.max(R, G, B), mn2 = Math.min(R, G, B), dd = mx2 - mn2, h = 0;
            if (dd) { h = mx2 === R ? ((G - B) / dd) % 6 : mx2 === G ? (B - R) / dd + 2 : (R - G) / dd + 4; h *= 60; if (h < 0) h += 360; }
            var sat = mx2 ? dd / mx2 : 0;
            AMB[key] = 'hsl(' + Math.round(h) + ' ' + Math.round(Math.min(70, Math.max(28, sat * 100)) ) + '% 54%)';
            paintAmb(AMB[key], 'imagem');
        } catch (e) { ambFallback(); }
    }
    var ICO_PLUS = 'M12 5v14M5 12h14', ICO_CHECK = 'M5 12.5l4.5 4.5L19 7.5', ICO_INFO = 'M12 3.5a8.5 8.5 0 1 0 0 17 8.5 8.5 0 0 0 0-17zM12 11v5M12 8h.01';
    // "Mais tarde": põe o título na lista (ou tira, se já lá está): o mesmo gesto e os mesmos rótulos da ficha; no telemóvel só o ícone, no Mac ícone e texto
    function laterBtn(m, ctx) {
        var b = el('button', 'fp-hero-btn is-later'); b.type = 'button'; b.setAttribute('data-fp', 'hero-later');
        var ic = null, tx = el('span', 'fp-hero-btn-t');
        function paint() {
            var on = FP.store.inLibrary(m.id);
            b.classList.toggle('is-on', on); b.setAttribute('aria-pressed', on ? 'true' : 'false');
            var label = on ? 'Na lista' : 'Mais tarde';
            tx.textContent = label; b.setAttribute('aria-label', label); b.title = label;
            var nic = FP.svg(on ? ICO_CHECK : ICO_PLUS, 18, false, 2);
            if (ic) b.replaceChild(nic, ic); else b.insertBefore(nic, tx);
            ic = nic;
        }
        b.appendChild(tx); paint();
        b.addEventListener('click', function () { FP.store.setInLibrary({ id: m.id, type: m.type, name: m.name, poster: m.poster }, !FP.store.inLibrary(m.id)).catch(function () {}); });
        ctx.cleanups.push(FP.on('library', paint));
        return b;
    }
    // cartão do desenho «Vidro»: imagem larga real de cantos arredondados, nome e tipo/ano por baixo
    function cardEl(m, i, ctx) {
        var b = el('button', 'fp-vd-card'); b.type = 'button'; b.setAttribute('aria-label', m.name || 'Título'); b.setAttribute('data-fp', 'poster'); b.setAttribute('data-id', m.id);
        var im = el('div', 'fp-vd-card-img'), img = el('img'); img.alt = ''; img.loading = 'lazy'; img.decoding = 'async'; img.draggable = false;
        img.onload = function () { b.classList.add('img-ready'); };
        img.onerror = function () { var alt = m.poster; if (alt && img.src !== alt) { img.src = alt; } else { img.remove(); b.classList.add('no-img'); } };
        img.src = m.background || m.poster || '';
        im.appendChild(img); im.appendChild(el('span', 'fp-vd-card-n', String(i + 1))); b.appendChild(im);
        b.appendChild(el('div', 'fp-vd-card-t', m.name || ''));
        b.appendChild(el('div', 'fp-vd-card-s', [m.type === 'series' ? 'Série' : 'Filme', m.releaseInfo].filter(Boolean).join(' · ')));
        b.addEventListener('click', function () { open(m, ctx.s.id, ctx.tab); });
        return b;
    }
    function fillHero(hero, m, ctx) {
        hero.innerHTML = '';
        if (m) {
            var bg = el('img', 'fp-hero-bg'); bg.alt = ''; bg.draggable = false;
            var src = m.background || FP.backdrop(m.id) || '', cors = true;
            bg.onerror = function () {
                // o servidor da imagem pode não aceitar o pedido com CORS (preciso para ler a cor): tenta sem, e a mancha usa o tom neutro
                if (cors) { cors = false; bg.removeAttribute('crossorigin'); ambFallback(); bg.src = src; } else bg.remove();
            };
            bg.onload = function () { bg.classList.add('is-ready'); if (cors) ambFrom(bg, src); };
            bg.setAttribute('fetchpriority', 'high'); bg.decoding = 'async'; bg.crossOrigin = 'anonymous';
            if (!src) ambFallback();
            bg.src = src;
            hero.appendChild(bg);
        }
        // painel de vidro por cima da imagem: selos, título, metadados e botões
        var inner = el('div', 'fp-hero-inner');
        var badges = el('div', 'fp-hero-badges');
        badges.appendChild(el('span', 'fp-hero-tag', 'Em destaque'));
        if (m && (m.type === 'movie' || m.type === 'series')) badges.appendChild(el('span', 'fp-hero-badge', m.type === 'series' ? 'Série' : 'Filme'));
        inner.appendChild(badges);
        var len = m ? String(m.name || '').length : 0;
        inner.appendChild(el('div', 'fp-hero-title' + (len > 34 ? ' is-xl' : len > 20 ? ' is-long' : ''), m ? m.name : (m === false ? 'Destaque indisponível' : 'A carregar…')));
        if (m) {
            var gn = (m.g || []).slice(0, 2).map(function (i) { return GENRE_NAMES[i]; }).filter(Boolean);
            var meta = [m.releaseInfo, m.type === 'series' ? 'Série' : 'Filme'].concat(gn).filter(Boolean).join(' · ');
            if (meta) inner.appendChild(el('div', 'fp-hero-meta', meta));
        }
        var actions = el('div', 'fp-hero-actions');
        var play = el('button', 'fp-hero-btn is-primary'); play.type = 'button'; play.appendChild(FP.svg('M7 4.5v15l13-7.5z', 14, true)); play.appendChild(el('span', null, 'Ver'));
        play.setAttribute('data-fp', 'hero-play');
        var info = el('button', 'fp-hero-btn is-info'); info.type = 'button'; info.setAttribute('aria-label', 'Detalhes'); info.title = 'Detalhes'; info.setAttribute('data-fp', 'hero-info');
        info.appendChild(FP.svg(ICO_INFO, 18, false, 2)); info.appendChild(el('span', 'fp-hero-btn-t', 'Detalhes'));
        if (m) { play.addEventListener('click', function () { open(m, ctx.s.id, ctx.tab); }); info.addEventListener('click', function () { open(m, ctx.s.id, ctx.tab); }); } else play.disabled = info.disabled = true;
        actions.appendChild(play);
        if (m) actions.appendChild(laterBtn(m, ctx));
        actions.appendChild(info);
        inner.appendChild(actions); hero.appendChild(inner);
    }
    function fillGrid(track, list, sec, ctx) {
        var cur = list, shown = 0, sentinel = el('div', 'fp-grid-more'), io = null;
        function more() {
            var frag = document.createDocumentFragment();
            cur.slice(shown, shown + GRID_BATCH).forEach(function (m) { frag.appendChild(posterEl(m, sec.numbered, ctx)); });
            shown = Math.min(cur.length, shown + GRID_BATCH);
            track.appendChild(frag);
            if (shown >= cur.length) { sentinel.remove(); if (io) io.disconnect(); }
            else if (track.parentNode) {
                track.parentNode.appendChild(sentinel);
                // o observador só avisa quando o marcador entra ou sai; se, depois de mais uma leva, ele ainda está dentro da margem (janelas largas: a leva tem ~7 filas),
                // não havia novo aviso e a grelha ficava a meio (180 de 1300 no Mac). Voltar a observá-lo pede o estado atual: se ainda está perto, vem a leva seguinte.
                if (io) { io.unobserve(sentinel); io.observe(sentinel); }
            }
        }
        function start() {
            io = 'IntersectionObserver' in window ? new IntersectionObserver(function (es) { if (es.some(function (e) { return e.isIntersecting; })) more(); }, { rootMargin: '1200px 0px' }) : null;
            more();
            if (io && shown < cur.length) io.observe(sentinel); else if (!io) while (shown < cur.length) more();
            if (restore && restore.y) { var guard = 0; while (shown < cur.length && track.scrollHeight < restore.y + 1500 && guard++ < 40) more(); }
        }
        start();
        ctx.cleanups.push(function () { if (io) io.disconnect(); });
        // troca a lista (filtro por género): a grelha é a mesma, só mudam as capas
        return { set: function (l) {
            if (io) { io.disconnect(); io = null; }
            sentinel.remove();
            if (ctx.vis) [].forEach.call(track.children, function (n) { ctx.vis.unwatch(n); });
            track.textContent = '';
            cur = l; shown = 0;
            start();
        } };
    }

    // ---------- filtro por género (separadores Filmes e Séries) ----------
    // O seletor fica ao lado do título da grelha. A lista é a do próprio ficheiro: só aparecem os géneros que existem neste serviço e neste tipo, por ordem alfabética
    // (a ordem não muda de um serviço para o outro, e cada género mostra quantos títulos tem). Filtra-se aqui, sem pedir nada à rede. Sem "g" nos dados, não aparece.
    function genrePicker(head, titleEl, track, row, list, sec, gr, ctx) {
        var counts = [], opts = [];
        list.forEach(function (m) { if (m.g) m.g.forEach(function (i) { counts[i] = (counts[i] || 0) + 1; }); });
        GENRE_NAMES.forEach(function (n, i) { if (counts[i]) opts.push({ i: i, name: n, n: counts[i] }); });
        if (!opts.length) return;
        opts.sort(function (a, b) { return a.name.localeCompare(b.name, 'pt'); });
        var sel = curSel && curSel[sec.file] != null && counts[curSel[sec.file]] ? curSel[sec.file] : null;
        var wrap = el('span', 'fp-genre-wrap'), btn = el('button', 'fp-genre-btn'), lbl = el('span', 'fp-genre-lbl', 'Género');
        btn.type = 'button'; btn.setAttribute('data-fp', 'genre-btn'); btn.setAttribute('aria-haspopup', 'listbox'); btn.setAttribute('aria-expanded', 'false');
        btn.appendChild(lbl); btn.appendChild(FP.svg('M6 9l6 6 6-6', 14, false, 2.4));
        wrap.appendChild(btn); head.appendChild(wrap);
        var msg = null, pop = null, scrim = null, closeTimer = 0, nameOf = function (i) { return GENRE_NAMES[i] || 'Género'; };

        function apply(i) {
            sel = i;
            if (curSel) { if (i == null) delete curSel[sec.file]; else curSel[sec.file] = i; }
            var l = i == null ? list : list.filter(function (m) { return m.g && m.g.indexOf(i) >= 0; });
            titleEl.textContent = i == null ? sec.title : sec.title + ' › ' + nameOf(i);
            titleEl.title = titleEl.textContent;
            lbl.textContent = i == null ? 'Género' : nameOf(i);
            btn.classList.toggle('is-set', i != null);
            btn.setAttribute('aria-label', 'Filtrar por género: ' + (i == null ? 'todos' : nameOf(i)));
            gr.set(l);
            track.hidden = !l.length;
            if (!l.length) { if (!msg) { msg = el('div', 'fp-row-msg', 'Nenhum título deste género.'); msg.setAttribute('role', 'status'); } track.after(msg); }
            else if (msg) { msg.remove(); }
        }
        function closeNow() {
            clearTimeout(closeTimer);
            if (pop) { pop.remove(); pop = null; }
            if (scrim) { scrim.remove(); scrim = null; }
            btn.setAttribute('aria-expanded', 'false'); btn.classList.remove('is-open');
            document.removeEventListener('keydown', onKey, true); document.removeEventListener('click', away, true); w.removeEventListener('resize', closeNow); w.removeEventListener('scroll', onScroll);
        }
        function close(refocus) {
            if (!pop) return;
            var p = pop, sc = scrim;
            document.removeEventListener('keydown', onKey, true); document.removeEventListener('click', away, true);
            p.classList.add('is-closing'); if (sc) sc.classList.add('is-closing');
            btn.setAttribute('aria-expanded', 'false'); btn.classList.remove('is-open');
            if (refocus) { try { btn.focus({ preventScroll: true }); } catch (e) { btn.focus(); } }
            closeTimer = setTimeout(closeNow, 140);
        }
        function away(e) { if (pop && !pop.contains(e.target) && !btn.contains(e.target)) { e.preventDefault(); e.stopPropagation(); close(false); } }   // toque fora fecha sem accionar o que estava por baixo
        function onScroll() { if (pop && !pop.classList.contains('is-sheet')) close(false); }
        function optsEls() { return pop ? [].slice.call(pop.querySelectorAll('.fp-genre-opt')) : []; }
        function onKey(e) {
            if (!pop) return;
            if (e.key === 'Escape') { e.preventDefault(); e.stopPropagation(); close(true); return; }
            var os = optsEls(), at = os.indexOf(document.activeElement), n = -1;
            if (e.key === 'ArrowDown') n = at < 0 ? 0 : (at + 1) % os.length;
            else if (e.key === 'ArrowUp') n = at <= 0 ? os.length - 1 : at - 1;
            else if (e.key === 'Home') n = 0;
            else if (e.key === 'End') n = os.length - 1;
            else if (e.key === 'Tab') { close(false); return; }
            else if (e.key.length === 1 && !e.ctrlKey && !e.metaKey && !e.altKey) {   // escrever a primeira letra salta para o género
                var ch = e.key.toLowerCase().normalize('NFD').replace(/[̀-ͯ]/g, ''), from = at + 1;
                for (var k = 0; k < os.length; k++) { var o = os[(from + k) % os.length]; if (o.textContent.toLowerCase().normalize('NFD').replace(/[̀-ͯ]/g, '').charAt(0) === ch) { n = (from + k) % os.length; break; } }
            }
            if (n >= 0) { e.preventDefault(); e.stopPropagation(); os[n].focus(); }
        }
        function open() {
            if (pop) { close(true); return; }
            var phone = FP.phone();
            pop = el('div', 'fp-genre-pop' + (phone ? ' is-sheet' : ''));
            pop.style.setProperty('--gf-brand', ctx.s.color);
            if (phone) {
                scrim = el('div', 'fp-genre-scrim'); document.body.appendChild(scrim);
                var handle = el('div', 'fp-genre-handle'); pop.appendChild(handle);
                pop.appendChild(el('div', 'fp-genre-head', 'Género'));
                var y0 = null;   // arrastar o puxador para baixo fecha a folha
                pop.addEventListener('pointerdown', function (e) { if (e.target.closest('.fp-genre-handle,.fp-genre-head')) y0 = e.clientY; });
                pop.addEventListener('pointermove', function (e) { if (y0 != null && e.clientY - y0 > 0) pop.style.transform = 'translateY(' + (e.clientY - y0) + 'px)'; });
                var end = function (e) { if (y0 == null) return; var d = e.clientY - y0; y0 = null; pop.style.transform = ''; if (d > 70) close(true); };
                pop.addEventListener('pointerup', end); pop.addEventListener('pointercancel', end);
            }
            var box = el('div', 'fp-genre-list'); box.setAttribute('role', 'listbox'); box.setAttribute('aria-label', 'Género');
            [{ i: null, name: sec.title, n: list.length }].concat(opts).forEach(function (o, k) {
                var on = (o.i == null ? sel == null : sel === o.i), b = el('button', 'fp-genre-opt' + (k === 0 ? ' is-all' : '') + (on ? ' is-on' : ''));
                b.type = 'button'; b.setAttribute('role', 'option'); b.setAttribute('aria-selected', on ? 'true' : 'false'); b.tabIndex = on ? 0 : -1; b.setAttribute('data-fp', 'genre-opt'); b.setAttribute('data-g', o.i == null ? '' : String(o.i));
                b.appendChild(el('span', 'fp-genre-name', o.name)); b.appendChild(el('span', 'fp-genre-n', String(o.n))); var ck = FP.svg('M5 12.5l4.5 4.5L19 7.5', 16, false, 2.6); ck.setAttribute('class', 'fp-genre-ck'); b.appendChild(ck);
                b.addEventListener('click', function () { if (o.i !== sel) apply(o.i); close(true); });
                box.appendChild(b);
            });
            pop.appendChild(box);
            if (phone) document.body.appendChild(pop); else wrap.appendChild(pop);
            btn.setAttribute('aria-expanded', 'true'); btn.classList.add('is-open');
            document.addEventListener('keydown', onKey, true); document.addEventListener('click', away, true); w.addEventListener('resize', closeNow); w.addEventListener('scroll', onScroll, { passive: true });
            var cur = pop.querySelector('.fp-genre-opt.is-on') || pop.querySelector('.fp-genre-opt');
            try { cur.focus({ preventScroll: true }); } catch (e) { cur.focus(); }   // o foco vai para o género escolhido (sem fazer a página saltar)
        }
        btn.addEventListener('click', function () { open(); });
        btn.addEventListener('keydown', function (e) { if (e.key === 'ArrowDown' && !pop) { e.preventDefault(); open(); } });
        head.addEventListener('fp-genre', function (e) { apply(e.detail == null ? null : Number(e.detail)); });   // gancho das provas
        ctx.cleanups.push(closeNow);
        if (sel != null) apply(sel);
        requestAnimationFrame(function () { btn.classList.add('is-in'); });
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
        var row = el('section', 'fp-row' + (sec.top10 ? ' fp-row-top10 fp-row-cards' : '')), titleEl = el('h2', 'fp-row-title', sec.title), head = null;
        if (sec.byGenre) { head = el('div', 'fp-grid-head'); head.appendChild(titleEl); row.appendChild(head); } else row.appendChild(titleEl);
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
            if (sec.grid) { var gr = fillGrid(track, list, sec, ctx); if (head) genrePicker(head, titleEl, track, row, list, sec, gr, ctx); }
            else {
                var frag = document.createDocumentFragment();
                list.slice(0, sec.top10 ? 10 : (sec.numbered ? 100 : ROW_MAX)).forEach(function (m, i) {
                    if ((sec.numbered || sec.top10) && !m.order) m = Object.assign({}, m, { order: i + 1 });
                    if (sec.top10) { frag.appendChild(cardEl(m, i, ctx)); return; }
                    frag.appendChild(posterEl(m, sec.numbered, ctx));
                });
                track.appendChild(frag);
            }
            // o destaque nunca é um título sem imagem: passa ao seguinte que tenha fundo ou cartaz
            if (onFirst) { var cand = null; for (var ci = 0; ci < list.length && !cand; ci++) if (list[ci].background || FP.backdrop(list[ci].id)) cand = list[ci]; onFirst(cand || false); }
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
            e.stopImmediatePropagation(); restore = { svc: ctx.s.id, tab: ctx.tab, y: w.scrollY, sel: curSel }; FP.resume(it);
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
        // telemóvel: a cápsula do topo é de vidro tingido com a cor do serviço, semi-opaca (64 %): o conteúdo que rola por baixo ainda se adivinha e o logótipo lê-se sobre cartazes carregados
        (function () { var h = String(bg[1]).replace('#', ''), n = parseInt(h.length === 3 ? h.replace(/./g, '$&$&') : h, 16); rs.setProperty('--svc-cap', 'rgba(' + (n >> 16 & 255) + ',' + (n >> 8 & 255) + ',' + (n & 255) + ',.64)'); })();
        rs.setProperty('--vd-svc', s.color); ambFallback();   // até a imagem do destaque chegar (ou se falhar)
        var page = el('main', 'fp-svcpage'); page.id = 'fp-svcpage';
        var tab = restore && restore.svc === s.id ? restore.tab : 'Início', pendingY = restore && restore.svc === s.id ? restore.y : 0;
        var sel = restore && restore.svc === s.id && restore.sel ? restore.sel : {};
        curSel = sel;
        restore = null;
        var cleanups = [], alive = true, library = null, gen = 0, ctx = null;
        // Mac e telemóvel: o logótipo do serviço (ou o nome, se não houver pasta de logótipos) vai para o topo, ao lado do cubo da app; a seta de voltar sai (Esc, gfBack e o Voltar do sistema continuam; o navegador largo mantém o cabeçalho de sempre)
        if (FP.topSvc) {
            var tn = el('span', 'fp-svc-top-name', s.name);
            FP.logos.when(s.id, function (lg) {
                if (!lg || !alive) return;
                tn.textContent = ''; tn.classList.add('has-logo');
                var lgImg = FP.logos.img(lg, function () { tn.textContent = s.name; tn.classList.remove('has-logo'); });
                // tamanho pelo peso visual, não por uma altura única: os desenhos mais quadrados (Paramount+, HBO, Claro) ganham altura e os mais compridos (Netflix, Prime, Globoplay) largura, até ~45 % da cápsula, sempre dentro da altura da cápsula (sem tocar no cubo nem no ☰)
                function sizeLg() {
                    var a = lg.a || 1, mac = w.innerWidth > 700, L = mac ? 44 : 38, hMax = mac ? 52 : 46, capW = w.innerWidth - 25.2;
                    var h = Math.min(L * Math.sqrt(3.48 / a), hMax, 0.45 * capW / a); h = Math.max(h, 20);
                    lgImg.style.height = h.toFixed(1) + 'px'; lgImg.style.width = (h * a).toFixed(1) + 'px';
                }
                sizeLg(); w.addEventListener('resize', sizeLg); cleanups.push(function () { w.removeEventListener('resize', sizeLg); });
                tn.appendChild(lgImg);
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
            var topBox = el('div', 'fp-vd-top'); topBox.appendChild(head);
            // cabeçalho do desenho (telemóvel): quadrado com a inicial, «Serviço» e o nome, botão redondo de pesquisa
            var vh = el('header', 'fp-vd-head'), mark = el('div', 'fp-vd-mark', (s.name || '?').charAt(0)); mark.setAttribute('aria-hidden', 'true'); mark.style.color = s.color;
            var vt = el('div', 'fp-vd-head-t'); vt.appendChild(el('div', 'fp-vd-head-k', 'Serviço')); vt.appendChild(el('div', 'fp-vd-head-n', s.name));
            var vs = el('a', 'fp-vd-search'); vs.href = '#/search'; vs.setAttribute('aria-label', 'Pesquisar'); vs.appendChild(FP.svg('M11 4a7 7 0 1 0 0 14 7 7 0 0 0 0-14zM20 20l-3.5-3.5', 19, false, 1.8));
            vh.appendChild(mark); vh.appendChild(vt); vh.appendChild(vs); topBox.insertBefore(vh, head);
            var bar = el('div', 'fp-ctabs'); bar.setAttribute('role', 'tablist');
            tabs.forEach(function (t) {
                var b = el('button', 'fp-ctab' + (t === tab ? ' is-active' : ''), t); b.type = 'button'; b.setAttribute('role', 'tab'); b.setAttribute('aria-selected', t === tab ? 'true' : 'false'); b.setAttribute('data-fp', 'tab');
                b.addEventListener('click', function () { if (t === tab) return; tab = t; pendingY = 0; render(true); });
                bar.appendChild(b);
            });
            // Mac: o nome do serviço dentro do controlo de vidro, antes dos separadores; e o campo de pesquisa à direita
            var bn = el('span', 'fp-vd-bar-name', s.name); bn.style.color = s.color; bar.insertBefore(bn, bar.firstChild);
            topBox.appendChild(bar);
            var sl = el('label', 'fp-vd-field'); sl.appendChild(FP.svg('M11 4a7 7 0 1 0 0 14 7 7 0 0 0 0-14zM20 20l-3.5-3.5', 15, false, 1.8));
            var si = el('input'); si.type = 'text'; si.placeholder = 'Pesquisar'; si.setAttribute('aria-label', 'Pesquisar'); si.setAttribute('autocomplete', 'off'); si.spellcheck = false;
            si.addEventListener('keydown', function (e) { if (e.key === 'Enter') FP.router.go('#/search' + (si.value.trim() ? '?' + new URLSearchParams({ search: si.value }).toString() : '')); });
            sl.appendChild(si); topBox.appendChild(sl); box.appendChild(topBox);
            if (tabsScroll) requestAnimationFrame(function () { bar.scrollLeft = tabsScroll; });
            var body = el('div', 'fp-ctab-body'), hero = null;
            if (tab === 'Início') { hero = el('div', 'fp-hero'); fillHero(hero, null, ctx); body.appendChild(hero); }   // o «Continuar a ver» fica só no Início da app, não nas páginas de serviço
            var heroDone = false;
            sectionsFor(s, tab).forEach(function (sec) {
                body.appendChild(renderSection(sec, ctx, hero && function (m) { if (heroDone) return; if (m) heroDone = true; fillHero(hero, m, ctx); }));
            });
            box.appendChild(body); page.appendChild(box);
        }
        render(false);
        function stopRestore() { pendingY = 0; }
        ['wheel', 'touchstart', 'keydown', 'mousedown'].forEach(function (ev) { w.addEventListener(ev, stopRestore, { passive: true, once: true }); });
        return {
            el: page,
            destroy: function () { alive = false; if (curSel === sel) curSel = null; if (FP.topSvc) FP.topSvc(null); ['wheel', 'touchstart', 'keydown', 'mousedown'].forEach(function (ev) { w.removeEventListener(ev, stopRestore); }); if (library) library(); cleanups.splice(0).forEach(function (f) { f(); }); rs.removeProperty('--svc-bg0'); rs.removeProperty('--svc-bg1'); rs.removeProperty('--vd-img'); rs.removeProperty('--vd-svc'); document.documentElement.removeAttribute('data-amb'); }
        };
    });
})(window);
