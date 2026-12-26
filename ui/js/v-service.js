// Catálogo de um serviço (mesmo desenho e mesmos dados do app atual): abas, destaque, Top 10 e filas temáticas sem títulos repetidos (data/<serviço>-filas.json).
(function (w) {
    'use strict';
    var FP = w.FP, el = FP.el;

    var BG = { netflix: ['#000000', '#4a0710'], disney: ['#000000', '#0a1d52'], prime: ['#000000', '#0b3b55'], hbo: ['#000000', '#2c0b4f'], appletv: ['#000000', '#2d2d31'], paramount: ['#000000', '#0a1d52'], globoplay: ['#0b2a12', '#4d3d05'], clarovideo: ['#000000', '#4f2205'], cinemateca: ['#0b0906', '#3b3020'] };
    var GRAD = { globoplay: ['#f5c518', '#3ecf6b'] };
    var TABS = {
        netflix: ['Início', 'Filmes', 'Séries'],
        disney: ['Início', 'Filmes', 'Séries', 'Disney', 'Pixar', 'Marvel', 'Star Wars', 'National Geographic'],
        prime: ['Início', 'Filmes', 'Séries'], hbo: ['Início', 'Filmes', 'Séries'], appletv: ['Início', 'Filmes', 'Séries'], paramount: ['Início', 'Filmes', 'Séries'],
        globoplay: ['Início', 'Filmes', 'Séries'], clarovideo: ['Início', 'Filmes', 'Séries'],
        cinemateca: ['Início', 'Nos cinemas', 'Clássicos', 'Filmes', 'Séries']
    };
    var DISNEY_BRANDS = [['Disney', 'disney'], ['Pixar', 'pixar'], ['Marvel', 'marvel'], ['Star Wars', 'starwars'], ['National Geographic', 'natgeo']];
    function brandId(name) { for (var i = 0; i < DISNEY_BRANDS.length; i++) if (DISNEY_BRANDS[i][0] === name) return DISNEY_BRANDS[i][1]; return ''; }
    var SERVICE_IDS = ['netflix', 'disney', 'prime', 'hbo', 'appletv', 'paramount', 'globoplay', 'clarovideo'];
    var ROW_MAX = 30, GRID_BATCH = 60;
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
    // Início do serviço: data/<serviço>-filas.json (tools/build-filas.mjs), já por ordem e sem repetidos. Se faltar, monta-se com o que houver, também sem repetidos.
    var filas = {};
    function filasData(svc) {
        if (!filas[svc]) {
            filas[svc] = FP.json(FP.DATA + svc + '-filas.json?v=' + FP.dataVer).then(function (d) {
                if (!d || !d.filas || !d.filas.length) throw new Error('filas vazias');
                return d;
            }).catch(function (e) {
                if (e && e.timeout) throw e;
                return filasRecuo(svc);
            });
            filas[svc].catch(function () { delete filas[svc]; });
        }
        return filas[svc];
    }
    var FILA_MIN = 8;
    function filasRecuo(svc) {
        function lista(file) { return loadCatalog({ file: file }).catch(function () { return []; }); }
        var nf = svc === 'netflix', brands = svc === 'disney' ? DISNEY_BRANDS : [];
        return Promise.all([homeData(svc), nf ? lista('netflix-top10-br-movie') : [], nf ? lista('netflix-top10-br-series') : []].concat(brands.map(function (b) { return lista('disney-' + b[1]); }))).then(function (r) {
            var h = r[0], seen = {}, out = [];
            function add(title, list, top10, id) {
                var metas = [];
                for (var i = 0; i < (list || []).length && metas.length < (top10 ? 10 : ROW_MAX); i++) if (!seen[list[i].id]) { seen[list[i].id] = 1; metas.push(list[i]); }
                if (metas.length >= FILA_MIN) out.push({ id: id, title: title, top10: top10, metas: metas });
                else metas.forEach(function (m) { delete seen[m.id]; });
            }
            if (nf && r[1].length) { add('Top 10 filmes hoje', r[1], true, 'top10-movie'); add('Top 10 séries hoje', r[2], true, 'top10-series'); }
            else add('Top 10 hoje', h.top10, true, 'top10');
            brands.forEach(function (b, i) { add(b[0], r[3 + i], false, 'marca-' + b[1]); });
            add('Filmes brasileiros', h.brMovie, false, 'br-filmes');
            add('Séries brasileiras', h.brSeries, false, 'br-series');
            (h.genres || []).forEach(function (g) { add(g.title, g.metas, false, 'g-' + g.code); });
            if (!(h.genres || []).length) { add('Filmes', h.movie, false, 'filmes'); add('Séries', h.series, false, 'series'); }
            return { filas: out };
        });
    }
    function loadCatalog(sec) {
        if (sec.list) return Promise.resolve(sec.list);
        if (sec.timeline) return marvelTimeline();
        var key = sec.file || '';
        if (!cache[key]) {
            cache[key] = metas(FP.DATA + sec.file + '.json?v=' + FP.dataVer).then(function (m) { return withExtra(sec.file, m); });
            cache[key].catch(function () { delete cache[key]; });
        }
        return cache[key];
    }
    // Marvel: a linha do tempo vem de data/marvel-anos.json (a ordem da história, do livro oficial): para cada entrada procura-se o título em todo o catálogo da Marvel, pelo código IMDb e, se faltar, pelo título original; só entram os que existem, pela ordem do ficheiro (o ano que se mostra é o de lançamento do catálogo, em «_anoH»)
    function ynorm(t) { return String(t || '').toLowerCase().replace("marvel's", '').replace(/&/g, 'and').replace(/[^a-z0-9]+/g, ''); }
    var yearsP = null;
    function marvelTimeline() {
        if (!yearsP) yearsP = Promise.all([FP.json(FP.DATA + 'marvel-anos.json?v=' + FP.dataVer), loadCatalog({ file: 'disney-marvel' }), loadCatalog({ file: 'disney-marvel-cronologia' }).catch(function () { return []; })]).then(function (r) {
            var byId = {}, byName = {};
            r[2].concat(r[1]).forEach(function (m) { if (!byId[m.id]) byId[m.id] = m; var k = ynorm(m._orig); if (k && !byName[k]) byName[k] = m; });
            var out = [];
            ((r[0] && r[0].anos) || []).forEach(function (a) { var m = (a[2] && byId[a[2]]) || byName[ynorm(a[0])]; if (m) out.push(Object.assign({}, m, (m._year || m.releaseInfo) ? { _anoH: String(m._year || m.releaseInfo).slice(0, 4) } : {})); });
            return out;
        }).catch(function () { yearsP = null; return []; });
        return yearsP;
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
    function sectionsFor(s, tab, sub) {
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
                    // uma lista de cada vez, escolhida no seletor Filmes | Séries (antes eram duas grelhas empilhadas e as séries ficavam lá em baixo, depois de toda a grelha dos filmes)
                    var secs = [sub === 'Séries' ? { title: 'Séries', file: f + '-series', grid: true } : { title: 'Filmes', file: f + '-movie', grid: true }];
                    // Marvel: linha do tempo («Pela ordem da história», os mesmos dados e ordem da antiga «Ordem cronológica») e, por baixo, Tudo | Filmes | Séries (Tudo = o catálogo completo da marca)
                    if (tab === 'Marvel') { if (sub === 'Tudo') secs = [{ title: 'Tudo', file: f, grid: true }]; secs.forEach(function (x) { x.noTitle = true; }); secs.unshift(   /* o seletor já diz o que se vê: sem título por cima da grelha (fica só para leitores de ecrã) */{ title: 'Pela ordem da história', file: 'disney-marvel-cronologia', numbered: true, timeline: true }); }
                    return secs;
                }
            }
        }
        switch (tab) {
            case 'Início': return [{ filas: s.id }];
            case 'Filmes': return [{ title: 'Todos os filmes', file: s.id + '-movie', grid: true, byGenre: true }];
            case 'Séries': return [{ title: 'Todas as séries', file: s.id + '-series', grid: true, byGenre: true }];
            default: return [];
        }
    }

    // ---------- peças ----------
    var restore = null;   // ao voltar de um título: devolve a aba, a posição da lista e o género escolhido (só na memória: ao entrar de novo no serviço abre em "Todos")
    var curSub = null;    // devolve o Filmes/Séries das marcas da página aberta
    // o sítio da página onde se está ou, se ela ainda está a repor o sítio de antes (abrir e voltar depressa), esse: senão guardava-se um sítio a meio do caminho
    var curY = null;
    function sitio() { return (curY && curY()) || w.scrollY; }
    function restoreSub() { return curSub ? curSub() : 'Filmes'; }
    var curSel = null;    // géneros escolhidos na página aberta, por ficheiro: { 'netflix-movie': 2 }
    function open(m, svc, tab) {
        restore = { svc: svc, tab: tab, sub: restoreSub(), y: sitio(), sel: curSel };
        FP.openTitle(m, svc);
    }
    // ahead = capa de uma fila horizontal: o pedido da imagem fica adiado até armRow() a ver chegar (ver abaixo); sem isso, é o carregamento preguiçoso do navegador que decide
    function posterEl(m, numbered, ctx, ahead) {
        var b = el('button', 'fp-poster is-filled'); b.type = 'button'; b.setAttribute('aria-label', m.name || FP.t('Título')); b.setAttribute('data-fp', 'poster'); b.setAttribute('data-id', m.id); if (m.type) b.setAttribute('data-type', m.type);
        var img = el('img'); img.alt = ''; img.loading = ahead ? 'eager' : 'lazy'; img.decoding = 'async';
        img.onload = function () { b.classList.add('img-ready'); if (ctx.vis) ctx.vis.unwatch(b); if (ahead && img.decode) img.decode().catch(function () {}); };   // descodificada antes de entrar no ecrã: a rolagem não paga a descodificação
        img.onerror = function () { img.remove(); b.classList.add('no-img'); if (ctx.vis) ctx.vis.unwatch(b); };
        var src = m.poster;
        src = FP.leve(src);
        if (src) { if (ahead) img.setAttribute('data-src', src); else img.src = src; if (ctx.vis) ctx.vis.watch(b); } else b.classList.add('no-img');
        b.appendChild(img);
        b.appendChild(el('span', 'fp-poster-name', m.name || ''));
        if (numbered && m.order) b.appendChild(el('span', 'fp-order', String(m.order)));
        b.addEventListener('click', function () { open(m, ctx.s.id, ctx.tab); });
        return b;
    }
    // Capas das filas horizontais: o carregamento preguiçoso nativo só pede a imagem quando a capa já aparece dentro da fila (a margem dele não passa pelo recorte da própria fila), por isso numa rolagem rápida
    // cada capa nova entrava vazia, a imagem era pedida, descodificada e desenhada já com a fila a andar (a «trava» de capas em capas e o atraso do cartaz). Aqui cada fila observa as suas capas com a PRÓPRIA FILA
    // como raiz e uma margem de ARM_AHEAD px para os dois lados: o pedido e a descodificação fazem-se antes de a capa entrar. Só começa quando a fila está perto do ecrã na vertical (não pede as filas lá de baixo).
    var ARM_AHEAD = 900, ARM_NEAR = 800;
    function armRow(track, ctx) {
        var imgs = [].slice.call(track.querySelectorAll('img[data-src]'));
        function go(im) { var u = im.getAttribute('data-src'); im.removeAttribute('data-src'); if (u) im.src = u; }
        if (!('IntersectionObserver' in w)) { imgs.forEach(go); return; }
        var near = null, ahead = null;
        near = new IntersectionObserver(function (es) {
            if (!es.some(function (e) { return e.isIntersecting; })) return;
            near.disconnect(); near = null;
            ahead = new IntersectionObserver(function (xs) { xs.forEach(function (x) { if (!x.isIntersecting) return; ahead.unobserve(x.target); var im = x.target.querySelector('img[data-src]'); if (im) go(im); }); }, { root: track, rootMargin: '0px ' + ARM_AHEAD + 'px 0px ' + ARM_AHEAD + 'px' });
            imgs.forEach(function (im) { ahead.observe(im.parentNode); });
        }, { rootMargin: ARM_NEAR + 'px 0px ' + ARM_NEAR + 'px 0px' });
        near.observe(track);
        ctx.cleanups.push(function () { if (near) near.disconnect(); if (ahead) ahead.disconnect(); });
    }
    // ---------- fundo (desenho «Vidro», versão final) ----------
    // a cor da página vem do SERVIÇO: um tom muito escuro e sóbrio com a cor presente, o mesmo do topo ao fundo (sem faixa no topo); só um brilho suave da cor do serviço que se funde no mesmo tom.
    // os serviços que não estão na tabela derivam o tom da cor do serviço
    var BASE = { netflix: '#1A0709', disney: '#07102A', prime: '#061A24', hbo: '#120A26', appletv: '#121214', paramount: '#071433', globoplay: '#10150A', clarovideo: '#1A0F06', cinemateca: '#16110B' };
    function hexHsl(hex) {
        var c = /^#?([0-9a-f]{6})$/i.exec(hex || ''); if (!c) return { h: 24, s: 0.3 };
        var r = parseInt(c[1].slice(0, 2), 16) / 255, g = parseInt(c[1].slice(2, 4), 16) / 255, b = parseInt(c[1].slice(4), 16) / 255;
        var mx = Math.max(r, g, b), mn = Math.min(r, g, b), d = mx - mn, h = 0;
        if (d) { h = mx === r ? ((g - b) / d) % 6 : mx === g ? (b - r) / d + 2 : (r - g) / d + 4; h *= 60; if (h < 0) h += 360; }
        return { h: h, s: mx ? d / mx : 0 };
    }
    function paintBase(s, tab) {
        var r = document.documentElement, base = BASE[s.id], mv = s.id === 'disney' && tab === 'Marvel';
        if (mv) base = '#13060a'; r.toggleAttribute('data-fp-marca', mv); if (mv) r.setAttribute('data-fp-marca', 'marvel');   // Marvel: tema vermelho (fundo preto avermelhado; o resto em service.css)
        if (!base) { var hs = hexHsl(s.color), sat = Math.round(Math.min(0.62, Math.max(0.3, hs.s * 0.6)) * 100); base = 'hsl(' + Math.round(hs.h) + ' ' + sat + '% 8.5%)'; }
        // ao entrar, a cor assenta de uma vez: animar propriedades herdadas na raiz refazia o estilo da página inteira a cada quadro durante 0,6 s, quando as filas aparecem
        if (r.getAttribute('data-amb') !== 'servico') { r.style.transition = 'none'; requestAnimationFrame(function () { requestAnimationFrame(function () { r.style.transition = ''; }); }); }
        r.style.setProperty('--vd-base', base); var sc = mv ? '#7f0c13' : s.color; r.style.setProperty('--vd-svc', sc); r.style.setProperty('--vd-img', sc); r.setAttribute('data-amb', 'servico');
        r.setAttribute('data-fp-svc', s.id);
    }
    // tema da página (css/servico-a.css): o atributo no documento escolhe o ambiente; na Marvel fica o tema vermelho de sempre
    var ICO_PLUS = 'M12 5v14M5 12h14', ICO_CHECK = 'M5 12.5l4.5 4.5L19 7.5', ICO_INFO = 'M12 3.5a8.5 8.5 0 1 0 0 17 8.5 8.5 0 0 0 0-17zM12 11v5M12 8h.01';
    // "Mais tarde": põe o título na lista (ou tira, se já lá está): o mesmo gesto e os mesmos rótulos da ficha; no telemóvel só o ícone, no Mac ícone e texto
    function laterBtn(m, ctx) {
        var b = el('button', 'fp-hero-btn is-later'); b.type = 'button'; b.setAttribute('data-fp', 'hero-later');
        var ic = null, tx = el('span', 'fp-hero-btn-t');
        function paint() {
            var on = FP.store.inLibrary(m.id);
            b.classList.toggle('is-on', on); b.setAttribute('aria-pressed', on ? 'true' : 'false');
            var label = on ? FP.t('Em Mais tarde') : FP.t('Mais tarde');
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
    // Vidro do destaque no telemóvel: o desfoque do fundo em tempo real (backdrop-filter) refaz-se a cada quadro enquanto a página rola e pesava na rolagem. Como a imagem e o painel rolam juntos,
    // o desfoque é sempre o mesmo: desenha-se uma vez num canvas pequeno (imagem na mesma posição e escala do destaque, desfocada, com a película do painel) e o painel usa-o como fundo.
    var GLASS_K = 0.5, GLASS_BLUR = 22, GLASS_TINT = 'rgba(20, 12, 16, 0.55)';
    function glassOk() {
        var mac = document.documentElement.getAttribute('data-fp-app') === 'mac';
        try { return !mac && w.innerWidth <= 700 && 'filter' in w.CanvasRenderingContext2D.prototype; } catch (e) { return false; }
    }
    function bakeGlass(hero, bg, inner, ctx) {
        if (inner.classList.contains('fp-glass-live') || !glassOk()) return;
        var cv = inner.querySelector('.fp-hero-glass') || el('canvas', 'fp-hero-glass'); cv.setAttribute('aria-hidden', 'true');
        function draw() {
            try {
                if (!bg.naturalWidth || !hero.isConnected) return;
                var hr = hero.getBoundingClientRect(), ir = inner.getBoundingClientRect(); if (!hr.width || !ir.width) return;
                var k = GLASS_K, pad = Math.ceil(GLASS_BLUR * 2.5);   // margem à volta do painel: o desfoque também lê o que está fora dele
                var cw = Math.max(1, Math.round(ir.width * k)), ch = Math.max(1, Math.round(ir.height * k));
                var iw = bg.naturalWidth, ih = bg.naturalHeight, sc = Math.max(hr.width / iw, hr.height / ih);   // object-fit: cover; object-position: 60% 25%
                var ox = (hr.width - iw * sc) * 0.6, oy = (hr.height - ih * sc) * 0.25;
                var big = document.createElement('canvas'); big.width = Math.round(cw + 2 * pad * k); big.height = Math.round(ch + 2 * pad * k);
                var g = big.getContext('2d'); g.filter = 'blur(' + (GLASS_BLUR * k) + 'px) saturate(1.25)';
                var px = ir.left - hr.left - pad, py = ir.top - hr.top - pad;
                g.drawImage(bg, 0, 0, iw, ih, (ox - px) * k, (oy - py) * k, iw * sc * k, ih * sc * k);
                cv.width = cw; cv.height = ch; var c2 = cv.getContext('2d');
                c2.drawImage(big, pad * k, pad * k, cw, ch, 0, 0, cw, ch);
                c2.fillStyle = GLASS_TINT; c2.fillRect(0, 0, cw, ch);
                if (!cv.parentNode) inner.insertBefore(cv, inner.firstChild);
                inner.classList.add('is-baked');
            } catch (e) { inner.classList.add('fp-glass-live'); inner.classList.remove('is-baked'); if (cv.parentNode) cv.remove(); }
        }
        draw();
        if ('ResizeObserver' in w) { var last = 0, ro = new ResizeObserver(function () { var t = inner.offsetWidth * 1000 + inner.offsetHeight; if (t !== last) { last = t; draw(); } }); ro.observe(inner); ro.observe(hero); ctx.cleanups.push(function () { ro.disconnect(); }); }
    }
    // telemóvel «sem ar de IA»: texto direto sobre a imagem (degradê cozido em CSS), sem painel de vidro nem canvas
    function flatUi() { return w.innerWidth <= 700 && document.documentElement.getAttribute('data-fp-app') !== 'mac'; }
    // os títulos que rodam no destaque: os cinco primeiros da lista que têm imagem larga (sem repetir)
    function destaques(list) {
        var out = [], seen = {}, boas = list.filter(function (m) { return m && !m.fr; });   // fr: nenhuma foto deste título está nítida (tools/fotos-destaque.py); só entra se não houver outros
        if (boas.length >= 3) list = boas;
        for (var i = 0; i < list.length && out.length < 5; i++) { var m = list[i]; if (!m || seen[m.id] || !(m.background || FP.backdrop(m.id))) continue; seen[m.id] = 1; out.push(m); }
        return out;
    }
    // o destaque roda de 8 em 8 s, só enquanto se vê e sem ninguém a mexer nele; no telemóvel também se desliza com o dedo. A troca espera pela imagem nova: a antiga fica por baixo até lá
    function rodaHero(hero, list, ctx) {
        var i = 0, timer = 0, visto = true, toque = null, pedido = 0, prontas = {}, feitas = {}, anda = null, calmo = w.matchMedia && w.matchMedia('(prefers-reduced-motion: reduce)').matches;
        function parado() {
            var ae = document.activeElement;
            return document.hidden || !visto || toque || !!hero.querySelector('.fp-hero-actions:hover') && w.matchMedia('(hover: hover)').matches || (ae && hero.contains(ae) && ae.matches(':focus-visible'));
        }
        function arma() { clearTimeout(timer); if (!calmo && ctx.alive()) timer = setTimeout(function () { if (parado()) arma(); else vai(i + 1); }, 8000); }
        // cada foto transfere-se e descodifica-se uma só vez, e é esse mesmo elemento que vai para o ecrã: assim o nome e a foto mudam no mesmo instante
        function foto(m) {
            return prontas[m.id] || (prontas[m.id] = new Promise(function (sim, nao) {
                var im = el('img', 'fp-hero-bg'); im.alt = ''; im.draggable = false; im.decoding = 'async';
                im.onload = function () { (im.decode ? im.decode() : Promise.resolve()).then(ja, ja); function ja() { feitas[m.id] = im; sim(im); } };
                var de = FP.grande(m.background || FP.backdrop(m.id)), alt = [de, FP.backdrop(m.id)], hd = FP.fotoDe(m); im.onerror = function () { var a = alt.shift(); while (a && im.getAttribute('src') === FP.leve(a)) a = alt.shift(); if (a) { im.src = a; FP.foca(im, m, a); } else nao(); }; im.src = hd || FP.leve(de); FP.foca(im, m, hd);
            }));
        }
        // as vizinhas (a seguinte e a anterior) ficam prontas antes de alguém deslizar
        function prepara() { if (!ctx.alive() || list.length < 2) return; var nada = function () {}; foto(list[(i + 1) % list.length]).then(function () { if (ctx.alive()) foto(list[(i - 1 + list.length) % list.length]).catch(nada); }, nada); }
        // telemóvel: a foto e o nome de cada título andam sempre juntos, como uma folha; ao deslizar seguem o dedo, e a troca sozinha faz o mesmo movimento
        function folha() { return [].slice.call(hero.querySelectorAll('.fp-hero-bg, .fp-hero-inner')).filter(function (e) { return !e._lado; }); }
        function poe(els, x) { els.forEach(function (e) { e.style.transform = x ? 'translate3d(' + x + 'px,0,0)' : ''; }); }
        function monta(n, dir) {
            var im = feitas[list[n].id], tmp = el('div'); if (!im) return null;
            fillHero(tmp, list[n], ctx, '', im); im.style.transition = 'none';
            var els = [im, tmp.querySelector('.fp-hero-inner')]; hero.classList.add('is-troca');
            els.forEach(function (e) { e._lado = 1; }); poe(els, dir * hero.offsetWidth); els.forEach(function (e) { hero.appendChild(e); });
            return { n: n, dir: dir, els: els };
        }
        function desmonta(v) { if (v) v.els.forEach(function (e) { e._lado = 0; e.remove(); }); }
        function leva(els, de, para, ms) { poe(els, para); if (!calmo && els[0].animate) els.forEach(function (e) { e.animate([{ transform: 'translate3d(' + de + 'px,0,0)' }, { transform: 'translate3d(' + para + 'px,0,0)' }], { duration: ms, easing: 'cubic-bezier(0.22, 0.7, 0.2, 1)' }); }); }
        // acaba já o movimento que estiver a meio (alguém voltou a tocar)
        function acaba() { if (anda) { var f = anda; anda = null; clearTimeout(f.t); f.fim(); } }
        function passa(n, dir, dx, v) {
            acaba(); v = v || monta(n, dir); if (!v) return;
            var W = hero.offsetWidth, sai = folha(), ms = calmo ? 0 : Math.max(160, 340 * (1 - Math.abs(dx) / W)); i = n;
            sai.forEach(function (e) { if (e.classList.contains('fp-hero-bg')) e.classList.add('is-velha'); });
            leva(sai, dx, -dir * W, ms); leva(v.els, dir * W + dx, 0, ms);
            anda = { fim: function () { sai.forEach(function (e) { e.remove(); e.style.transform = ''; }); v.els.forEach(function (e) { e._lado = 0; }); arma(); prepara(); } };
            anda.t = setTimeout(acaba, ms + 20);
        }
        function vai(n, sentido) {
            if (!ctx.alive()) return;
            var eu = ++pedido, m, limite; n = (n + list.length) % list.length; m = list[n];
            limite = setTimeout(function () { if (eu === pedido) { pedido++; arma(); } }, 6000);
            foto(m).then(function (im) {
                clearTimeout(limite); if (eu !== pedido || !ctx.alive() || !hero.isConnected) return;
                if (flatUi()) { if (n === i) arma(); else passa(n, sentido || 1, 0); return; }
                var velha = hero.querySelector('.fp-hero-bg:not(.is-velha)'); i = n; if (velha === im) { arma(); return; }
                fillHero(hero, m, ctx, '', im);
                if (velha) { velha.classList.add('is-ready', 'is-velha'); hero.insertBefore(velha, hero.firstChild); setTimeout(function () { if (velha.classList.contains('is-velha')) velha.remove(); }, 700); }
                arma(); prepara();
            }, function () {   // sem imagem: sai da roda
                clearTimeout(limite); var k = list.indexOf(m); if (k >= 0 && k !== i) { list.splice(k, 1); if (k < i) i--; }
                if (eu === pedido && list.length > 1) arma();
            });
        }
        var lado = null;   // a folha vizinha, montada enquanto o dedo desliza
        function larga(fica) {
            var t = toque; toque = null; if (!t || !t.anda) return null;
            if (fica) { var v = lado; lado = null; leva(folha(), t.dx, 0, 220); if (v) { leva(v.els, v.dir * hero.offsetWidth + t.dx, v.dir * hero.offsetWidth, 220); setTimeout(function () { desmonta(v); }, 230); } arma(); }
            return t;
        }
        hero.addEventListener('touchstart', function (e) { acaba(); toque = e.touches.length === 1 ? { x: e.touches[0].clientX, y: e.touches[0].clientY, dx: 0, h: Date.now() } : null; }, { passive: true });
        hero.addEventListener('touchmove', function (e) {
            var t = toque, c = e.touches[0]; if (!t || !c || !flatUi() || list.length < 2) return;
            var dx = c.clientX - t.x, dy = c.clientY - t.y;
            if (!t.anda) { if (Math.abs(dx) < 8 || Math.abs(dx) < 1.3 * Math.abs(dy)) return; t.anda = true; pedido++; clearTimeout(timer); }
            var dir = dx < 0 ? 1 : -1, W = hero.offsetWidth;
            if (!lado || lado.dir !== dir) { desmonta(lado); lado = monta((i + dir + list.length) % list.length, dir); }
            t.dx = lado ? dx : dx * 0.25;   // a foto do lado ainda não chegou: a folha só cede um pouco
            poe(folha(), t.dx); if (lado) poe(lado.els, dir * W + t.dx);
        }, { passive: true });
        hero.addEventListener('touchend', function (e) {
            var t = toque, c = e.changedTouches[0]; if (!t || !c) { toque = null; return; }
            var dx = c.clientX - t.x, dy = c.clientY - t.y, dir = dx < 0 ? 1 : -1, W = hero.offsetWidth, forte = Math.abs(dx) > W * 0.22 || (Math.abs(dx) > 30 && Math.abs(dx) / Math.max(1, Date.now() - t.h) > 0.35);
            if (!(forte && Math.abs(dx) > 1.3 * Math.abs(dy)) || list.length < 2) { larga(true); toque = null; return; }
            clearTimeout(timer); var v = lado && lado.dir === dir ? lado : null, n = (i + dir + list.length) % list.length;
            if (v) { toque = null; lado = null; pedido++; passa(n, dir, t.dx, v); } else { larga(true); toque = null; vai(n, dir); }
        }, { passive: true });
        hero.addEventListener('touchcancel', function () { larga(true); toque = null; }, { passive: true });
        if ('IntersectionObserver' in w) { var io = new IntersectionObserver(function (es) { visto = es[es.length - 1].isIntersecting; }, { threshold: 0.35 }); io.observe(hero); ctx.cleanups.push(function () { io.disconnect(); }); }
        ctx.cleanups.push(function () { clearTimeout(timer); });
        arma();
        var primeira = hero.querySelector('.fp-hero-bg');   // só depois de a primeira foto estar no ecrã, para não lhe tirar rede
        if (primeira && !primeira.complete) { primeira.addEventListener('load', prepara, { once: true }); primeira.addEventListener('error', prepara, { once: true }); } else prepara();
    }
    function fillHero(hero, m, ctx, label, pronta) {
        hero.replaceChildren(); hero.classList.toggle('is-troca', !!pronta);
        var flat = flatUi();
        var motif = el('div', 'fp-hero-motif'); motif.setAttribute('aria-hidden', 'true'); hero.appendChild(motif);
        var inner = null;
        if (pronta) { pronta.classList.remove('is-ready', 'is-velha'); hero.appendChild(pronta); void pronta.offsetWidth; pronta.classList.add('is-ready'); }
        else if (m) {
            var bg = el('img', 'fp-hero-bg'); bg.alt = ''; bg.draggable = false;
            var hd = FP.fotoDe(m), de = FP.grande(m.background || FP.backdrop(m.id) || ''), alt = [de, FP.backdrop(m.id)], src = hd || FP.leve(de);
            bg.onerror = function () { var a = alt.shift(); while (a && bg.getAttribute('src') === FP.leve(a)) a = alt.shift(); if (a) { FP.foca(bg, m, ''); bg.src = FP.leve(a); } else bg.remove(); }; FP.foca(bg, m, hd);
            bg.onload = function () { bg.classList.add('is-ready'); if (inner && !flat) bakeGlass(hero, bg, inner, ctx); };
            bg.setAttribute('fetchpriority', 'high'); bg.decoding = 'async';
            bg.src = src;
            hero.appendChild(bg);
        }
        // painel de vidro por cima da imagem: selos, título, metadados e botões
        inner = el('div', 'fp-hero-inner');
        if (flat) inner.classList.add('is-flat'); else inner.classList.add('is-flatm');   // telemóvel: is-flat; Mac e navegador largo: is-flatm (texto direto sobre a imagem, sem painel de vidro; css/mac.css)
        var badges = el('div', 'fp-hero-badges');
        badges.appendChild(el('span', 'fp-hero-tag', label || FP.t('Em destaque')));
        inner.appendChild(badges);
        var len = m ? String(m.name || '').length : 0;
        inner.appendChild(el('div', 'fp-hero-title' + (len > 34 ? ' is-xl' : len > 20 ? ' is-long' : ''), m ? m.name : (m === false ? FP.t('Destaque indisponível') : FP.t('A carregar…'))));
        if (m) {
            var gn = (m.g || []).slice(0, 2).map(function (i) { return FP.t(GENRE_NAMES[i]); }).filter(Boolean);
            var meta = [m.type === 'series' ? FP.t('Série') : FP.t('Filme'), m.releaseInfo].concat(gn).filter(Boolean).join(' · ');
            if (meta) inner.appendChild(el('div', 'fp-hero-meta', meta));
        }
        var actions = el('div', 'fp-hero-actions');
        var play = el('button', 'fp-hero-btn is-primary'); play.type = 'button'; play.appendChild(FP.svg('M7 4.5v15l13-7.5z', 14, true)); play.appendChild(el('span', null, FP.t('Ver')));
        play.setAttribute('data-fp', 'hero-play');
        var info = el('button', 'fp-hero-btn is-info'); info.type = 'button'; info.setAttribute('aria-label', FP.t('Detalhes')); info.title = FP.t('Detalhes'); info.setAttribute('data-fp', 'hero-info');
        info.appendChild(FP.svg(ICO_INFO, 18, false, 2)); info.appendChild(el('span', 'fp-hero-btn-t', FP.t('Detalhes')));
        if (m) { play.addEventListener('click', function () { open(m, ctx.s.id, ctx.tab); }); info.addEventListener('click', function () { open(m, ctx.s.id, ctx.tab); }); } else play.disabled = info.disabled = true;
        actions.appendChild(play);
        if (m) actions.appendChild(laterBtn(m, ctx));
        actions.appendChild(info);
        inner.appendChild(actions); hero.appendChild(inner);
        if (pronta && !flat) bakeGlass(hero, pronta, inner, ctx);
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
            var volta = curY ? curY() : 0;
            if (volta && shown < cur.length) {   // ao voltar de uma ficha: quantas capas fazem falta calcula-se de uma vez (uma só leitura de altura; antes era uma por leva, até 40 layouts seguidos)
                var h = track.scrollHeight, per = h > 0 ? h / shown : Math.max(120, w.innerWidth * 0.45), want = Math.ceil((volta + 1500) / per);
                while (shown < cur.length && shown < want) more();
            }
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
        GENRE_NAMES.forEach(function (n, i) { if (counts[i]) opts.push({ i: i, name: FP.t(n), n: counts[i] }); });
        if (!opts.length) return;
        opts.sort(function (a, b) { return a.name.localeCompare(b.name, FP.lang()); });
        var sel = curSel && curSel[sec.file] != null && counts[curSel[sec.file]] ? curSel[sec.file] : null;
        var wrap = el('span', 'fp-genre-wrap'), btn = el('button', 'fp-genre-btn'), lbl = el('span', 'fp-genre-lbl', FP.t('Género'));
        btn.type = 'button'; btn.setAttribute('data-fp', 'genre-btn'); btn.setAttribute('aria-haspopup', 'listbox'); btn.setAttribute('aria-expanded', 'false');
        btn.appendChild(lbl); btn.appendChild(FP.svg('M6 9l6 6 6-6', 14, false, 2.4));
        wrap.appendChild(btn); head.appendChild(wrap);
        var msg = null, pop = null, scrim = null, closeTimer = 0, nameOf = function (i) { return GENRE_NAMES[i] ? FP.t(GENRE_NAMES[i]) : FP.t('Género'); };

        function apply(i) {
            sel = i;
            if (curSel) { if (i == null) delete curSel[sec.file]; else curSel[sec.file] = i; }
            var l = i == null ? list : list.filter(function (m) { return m.g && m.g.indexOf(i) >= 0; });
            titleEl.textContent = i == null ? FP.t(sec.title) : FP.t(sec.title) + ' › ' + nameOf(i);
            titleEl.title = titleEl.textContent;
            lbl.textContent = i == null ? FP.t('Género') : nameOf(i);
            btn.classList.toggle('is-set', i != null);
            btn.setAttribute('aria-label', FP.t('Filtrar por género: {g}', { g: i == null ? FP.t('todos') : nameOf(i) }));
            gr.set(l);
            track.hidden = !l.length;
            if (!l.length) { if (!msg) { msg = el('div', 'fp-row-msg', FP.t('Nenhum título deste género.')); msg.setAttribute('role', 'status'); } track.after(msg); }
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
                pop.appendChild(el('div', 'fp-genre-head', FP.t('Género')));
                var y0 = null;   // arrastar o puxador para baixo fecha a folha
                pop.addEventListener('pointerdown', function (e) { if (e.target.closest('.fp-genre-handle,.fp-genre-head')) y0 = e.clientY; });
                pop.addEventListener('pointermove', function (e) { if (y0 != null && e.clientY - y0 > 0) pop.style.transform = 'translateY(' + (e.clientY - y0) + 'px)'; });
                var end = function (e) { if (y0 == null) return; var d = e.clientY - y0; y0 = null; pop.style.transform = ''; if (d > 70) close(true); };
                pop.addEventListener('pointerup', end); pop.addEventListener('pointercancel', end);
            }
            var box = el('div', 'fp-genre-list'); box.setAttribute('role', 'listbox'); box.setAttribute('aria-label', FP.t('Género'));
            [{ i: null, name: FP.t(sec.title), n: list.length }].concat(opts).forEach(function (o, k) {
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
    // as filas da Início do serviço: um só ficheiro, as primeiras desenhadas logo e as outras quando chegam perto
    var FILAS_LOGO = 3;
    function renderFilas(sec, ctx, hero) {
        var box = el('div', 'fp-genres fp-filas');
        for (var i = 0; i < 2; i++) {   // espaços reservados enquanto o ficheiro chega
            var ph = el('section', 'fp-row'), tr = el('div', 'fp-row-track');
            ph.appendChild(el('h2', 'fp-row-title', '\u00a0'));
            for (var k = 0; k < 8; k++) { var p = el('div', 'fp-poster'); tr.appendChild(p); if (ctx.vis) ctx.vis.watch(p); }
            ph.appendChild(tr); box.appendChild(ph);
        }
        ctx.busy++;
        filasData(sec.filas).then(function (d) {
            ctx.busy--;
            if (!ctx.alive()) return;
            box.textContent = '';
            if (hero && d.destaque) { var dq = destaques([d.destaque].concat((d.filas[0] || {}).metas || [])); hero(dq[0] || d.destaque, '', dq); }
            d.filas.forEach(function (f, i) {
                var fs = { title: f.title, a: f.a, list: f.metas, top10: f.top10 || /^top10/.test(f.id), id: f.id };
                box.appendChild(renderSection(fs, ctx, hero && !d.destaque && i === 0 ? hero : null, i >= FILAS_LOGO));
            });
            if (!d.filas.length) { box.appendChild(el('div', 'fp-row-msg', FP.t('Nenhum título encontrado.'))); if (hero) hero(false); }
            ctx.settle();
        }).catch(function () {
            ctx.busy--;
            if (!ctx.alive()) return;
            box.textContent = '';
            var msg = el('div', 'fp-row-msg'); msg.appendChild(document.createTextNode(FP.t('Não foi possível carregar.') + ' '));
            var retry = el('button', 'fp-link', FP.t('Tentar de novo')); retry.type = 'button';
            retry.addEventListener('click', function () { box.replaceWith(renderFilas(sec, ctx, hero)); });
            msg.appendChild(retry); box.appendChild(msg); if (hero) hero(false);
        });
        return box;
    }
    function renderSection(sec, ctx, onFirst, lazy) {
        var row = el('section', 'fp-row' + (sec.top10 ? ' fp-row-top10' : '')), titleEl = el('h2', 'fp-row-title' + (sec.noTitle ? ' fp-lg-sr' : ''), FP.t(sec.title, sec.a ? { a: sec.a } : null)), head = null;
        if (sec.id) row.setAttribute('data-fila', sec.id);
        if (sec.byGenre) { head = el('div', 'fp-grid-head'); head.appendChild(titleEl); row.appendChild(head); } else row.appendChild(titleEl);
        var track = el('div', sec.grid ? 'fp-poster-grid' : 'fp-row-track' + (sec.timeline ? ' fp-tl' : ''));
        row.appendChild(track); if (!sec.grid) FP.pontas(track, row);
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
            if (!list.length) { row.replaceChild(el('div', 'fp-row-msg', FP.t('Nenhum título encontrado.')), track); if (onFirst) onFirst(false); return; }
            if (sec.grid) { var gr = fillGrid(track, list, sec, ctx); if (head) genrePicker(head, titleEl, track, row, list, sec, gr, ctx); }
            else {
                var frag = document.createDocumentFragment();
                list.slice(0, sec.top10 ? 10 : (sec.numbered ? 100 : ROW_MAX)).forEach(function (m, i) {
                    if ((sec.numbered || sec.top10) && (sec.timeline || !m.order)) m = Object.assign({}, m, { order: i + 1 });   // linha do tempo: 1, 2, 3… pelo que aparece (o «order» dos dados tem saltos)
                    var p = posterEl(m, sec.numbered || sec.top10, ctx, true);
                    if (sec.top10) { var wrap = el('div', 'fp-top10-item'); wrap.appendChild(el('span', 'fp-top10-num' + (i === 0 ? ' is-one' : ''), String(i + 1))); wrap.appendChild(p); frag.appendChild(wrap); }
                    else if (sec.timeline) {   // linha do tempo: ponto (vermelho filme, azul série) e ano da história por cima do cartaz, «Filme»/«Série» por baixo
                        var tl = el('div', 'fp-tl-item'), sr = m.type === 'series';
                        var dot = el('i', 'fp-tl-dot ' + (sr ? 'is-series' : 'is-movie')); dot.setAttribute('aria-hidden', 'true');
                        var hd = el('div', 'fp-tl-head'), yr = m._anoH; hd.appendChild(dot); if (yr) hd.appendChild(el('span', 'fp-tl-year', yr));
                        tl.appendChild(hd); tl.appendChild(p); tl.appendChild(el('span', 'fp-tl-kind', sr ? FP.t('Série') : FP.t('Filme'))); frag.appendChild(tl);
                    }
                    else frag.appendChild(p);
                });
                track.appendChild(frag); armRow(track, ctx);
            }
            // o destaque nunca é um título sem imagem: passa ao seguinte que tenha fundo ou cartaz
            if (onFirst) { var cand = null; for (var ci = 0; ci < list.length && !cand; ci++) if (list[ci].background || FP.backdrop(list[ci].id)) cand = list[ci]; var dl = destaques(list); onFirst((cand && dl[0]) || cand || false, '', dl); }
            ctx.settle();
        }).catch(function () {
            fin();
            if (!ctx.alive()) return;
            var msg = el('div', 'fp-row-msg'); msg.appendChild(document.createTextNode('Não foi possível carregar. '));
            var retry = el('button', 'fp-link', FP.t('Tentar de novo')); retry.type = 'button';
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
            e.stopImmediatePropagation(); restore = { svc: ctx.s.id, tab: ctx.tab, sub: restoreSub(), y: sitio(), sel: curSel }; FP.resume(it);
        }, true);
        return b;
    }
    function renderContinue(ctx) {
        var s = ctx.s, row = el('section', 'fp-row'); row.hidden = true;
        row.appendChild(el('h2', 'fp-row-title', FP.t('Continuar a ver')));
        var track = el('div', 'fp-row-track'); row.appendChild(track); FP.pontas(track, row);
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
        var page = el('main', 'fp-svcpage'); page.id = 'fp-svcpage';
        var tab = restore && restore.svc === s.id ? restore.tab : 'Início', pendingY = restore && restore.svc === s.id ? restore.y : 0;
        var sel = restore && restore.svc === s.id && restore.sel ? restore.sel : {};
        var rsub = restore && restore.svc === s.id ? restore.sub : '';
        var sub = rsub === 'Séries' || rsub === 'Filmes' || rsub === 'Tudo' ? rsub : (tab === 'Marvel' ? 'Tudo' : 'Filmes');   // marcas do Disney+: o que o seletor mostra (Tudo só na Marvel, e é o padrão)
        curSub = function () { return sub; };
        var meuY = curY = function () { return alive ? pendingY : 0; };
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

        // fila de pílulas (telemóvel): esconde-se depois de ~24 px de deslize para baixo e volta ao primeiro deslize para cima ou no topo. Só classes: a animação é CSS (transform e opacity); aqui só se lê scrollY num rAF (listener passivo).
        var curTop = null, hid = false, acc = 0, lastY = w.scrollY, tick = 0;
        function chipsHide(v) { if (hid === v) return; hid = v; if (curTop) curTop.classList.toggle('is-chips-hidden', v); }
        function step() {
            tick = 0;
            var y = w.scrollY, d = y - lastY; lastY = y;
            if (curTop) curTop.classList.toggle('is-solid', y > 24);
            if (pendingY) { acc = 0; return; }   // a repor a posição: nada a esconder
            var max = document.documentElement.scrollHeight - w.innerHeight;
            if (y < 0 || y > max - 1) return;   // elasticidade do iOS nas pontas: não conta
            if (y <= 24) { acc = y; chipsHide(false); return; }
            if (d > 0) { acc += d; if (acc > 24) chipsHide(true); } else if (d < -0.5) { acc = 0; chipsHide(false); }
        }
        function onScroll() { if (!tick) tick = requestAnimationFrame(step); }
        w.addEventListener('scroll', onScroll, { passive: true });
        // esbatido nas pontas da fila quando ela não cabe (classes lidas pelo CSS)
        function setFade(bar) { var m = bar.scrollWidth - bar.clientWidth; bar.classList.toggle('fade-s', bar.scrollLeft > 2); bar.classList.toggle('fade-e', m > 2 && bar.scrollLeft < m - 2); }
        function fadeEnds(bar) { var t = 0; bar.addEventListener('scroll', function () { if (!t) t = requestAnimationFrame(function () { t = 0; setFade(bar); }); }, { passive: true }); }

        // seletor Filmes | Séries das marcas do Disney+, em pílulas do mesmo estilo dos separadores
        function subPicker() {
            var mv = tab === 'Marvel', g = el('div', 'fp-sub' + (mv ? ' is-seg' : '')); g.setAttribute('role', 'tablist'); g.setAttribute('aria-label', mv ? FP.t('Tudo, filmes ou séries') : FP.t('Filmes ou séries'));   // Marvel: seletor segmentado Tudo | Filmes | Séries
            (mv ? ['Tudo', 'Filmes', 'Séries'] : ['Filmes', 'Séries']).forEach(function (n) {
                var b = el('button', 'fp-sub-b' + (n === sub ? ' is-active' : ''), FP.t(n)); b.type = 'button'; b.setAttribute('role', 'tab'); b.setAttribute('aria-selected', n === sub ? 'true' : 'false'); b.setAttribute('data-fp', 'sub'); b.dataset.n = n;
                b.addEventListener('click', function () { if (n === sub) return; sub = n; pendingY = 0; if (subHost && subHost.gen === gen) renderSub(g); else render(true); });
                g.appendChild(b);
            });
            return g;
        }

        // Tudo | Filmes | Séries (Marvel) e Filmes | Séries (marcas): troca só a grelha, no lugar. Linha do tempo, título e seletor ficam (mesmos nós), a posição de rolagem mantém-se
        var subHost = null, subGen = 0, subVis = null, subCl = [];
        function renderSub(picker) {
            var host = subHost, base = ctx, sg = ++subGen;
            subCl.splice(0).forEach(function (f) { f(); }); if (subVis) subVis.stop();
            [].forEach.call(picker.children, function (b) { var on = b.dataset.n === sub; b.classList.toggle('is-active', on); b.setAttribute('aria-selected', on ? 'true' : 'false'); });
            var keepY = window.scrollY, keepH = host.body.offsetHeight; host.body.style.minHeight = keepH + 'px';   // segura a altura durante a troca: sem isto o WebKit encurta a página por um instante e a rolagem cai
            while (picker.nextSibling) host.body.removeChild(picker.nextSibling);
            subVis = FP.visWatcher();
            var c2 = Object.assign({}, base, { vis: subVis, busy: 0, cleanups: subCl, alive: function () { return base.alive() && sg === subGen; } });
            sectionsFor(s, tab, sub).forEach(function (sec) { if (!sec.numbered) host.body.appendChild(renderSection(sec, c2)); });
            if (Math.abs(window.scrollY - keepY) > 1) window.scrollTo(0, keepY);
            setTimeout(function () { if (sg === subGen) host.body.style.minHeight = ''; }, 1200);   // a grelha nova já tem altura; a página pode voltar a encolher
        }

        function brandTiles(bar) {
            var g = el('div', 'fp-marcas'); g.setAttribute('role', 'group'); g.setAttribute('aria-label', 'Disney+');
            DISNEY_BRANDS.forEach(function (br) {
                var name = br[0], bid = br[1], c = el('button', 'fp-marca', name); c.type = 'button'; c.setAttribute('data-fp', 'marca'); c.setAttribute('data-marca', bid);
                c.addEventListener('click', function () {
                    var t = [].filter.call(bar.children, function (x) { return x.getAttribute('data-tab') === name; })[0];
                    if (t) { t.click(); w.scrollTo(0, 0); }
                });
                var my = gen;
                FP.logos.brand(bid, function (lg) {
                    if (!lg || !alive || my !== gen) return;
                    var im = FP.logos.img(lg, function () { c.textContent = name; c.removeAttribute('aria-label'); });
                    im.style.setProperty('--a', String(lg.a || 1)); c.textContent = ''; c.setAttribute('aria-label', name); c.appendChild(im);
                });
                g.appendChild(c);
            });
            return g;
        }

        function render(tabSwitch) {
            var my = ++gen, vis = FP.visWatcher(), io = null, waiting = []; subHost = null; subGen++;
            paintBase(s, tab);
            // um contexto por desenho: os pedidos de um separador que já saiu não mexem no seguinte
            ctx = { s: s, tab: tab, cleanups: cleanups, settle: settle, vis: vis, busy: 0, alive: function () { return alive && my === gen; },
                defer: function (node, fn) {   // preenche quando a fila chega perto do ecrã
                    if (!('IntersectionObserver' in w)) { fn(); return; }
                    if (!io) io = new IntersectionObserver(function (es) { es.forEach(function (e) { if (!e.isIntersecting) return; io.unobserve(e.target); for (var k = 0; k < waiting.length; k++) if (waiting[k][0] === e.target) { var f = waiting[k][1]; waiting.splice(k, 1); f(); break; } }); }, { rootMargin: '1500px 0px' });
                    waiting.push([node, fn]); io.observe(node);
                } };
            var oldTabs = tabSwitch && page.querySelector('.fp-ctabs'), tabsScroll = oldTabs ? oldTabs.scrollLeft : 0;
            cleanups.splice(0).forEach(function (f) { f(); });
            cleanups.push(vis.stop, function () { if (io) io.disconnect(); waiting.length = 0; subCl.splice(0).forEach(function (f) { f(); }); if (subVis) subVis.stop(); });
            page.innerHTML = '';
            var box = el('div', 'fp-svc' + (tabSwitch ? ' is-tab-switch' : ''));
            box.style.setProperty('--gf-brand', s.color);
            box.style.setProperty('--gf-on-brand', (s.id === 'appletv' || s.id === 'globoplay' || s.id === 'cinemateca') ? '#000' : '#fff');
            if (grad) box.style.setProperty('--gf-grad', 'linear-gradient(90deg, ' + grad.join(', ') + ')');
            var head = el('div', 'fp-svc-head');
            var back = el('button', 'fp-back'); back.type = 'button'; back.setAttribute('aria-label', FP.t('Voltar')); back.appendChild(FP.svg('M15 5l-7 7 7 7', 22, false, 2.4));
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
            // topo do desenho «Cinema» (telemóvel): botão redondo de voltar, o nome do serviço em maiúsculas espaçadas na cor do serviço, botão redondo de pesquisa (os separadores vêm por baixo, na mesma caixa fixa)
            var vh = el('header', 'fp-vd-head');
            var vb = el('button', 'fp-vd-back'); vb.type = 'button'; vb.setAttribute('aria-label', FP.t('Voltar')); vb.appendChild(FP.svg('M15 18l-6-6 6-6', 20, false, 1.8)); vb.addEventListener('click', FP.router.back);
            var vt = el('div', 'fp-vd-title', s.name);
            // o logótipo real do serviço (os mesmos da fila de serviços) no lugar do texto, todos com o mesmo peso visual (FP.logos.fit: área ótica constante, no máximo 32 px de altura e metade da largura); sem logótipo, ou se o ficheiro falhar, fica o nome em texto
            FP.logos.when(s.id, function (lg) {
                if (!lg || !alive || my !== gen) return;
                var im = FP.logos.img(lg, function () { vt.textContent = s.name; vt.classList.remove('has-logo'); });
                function sizeVd() { var z = FP.logos.fit(lg, s.id, { S: 46, hMax: 32, wMax: 0.5 * w.innerWidth }); im.style.height = z.h.toFixed(1) + 'px'; im.style.width = z.w.toFixed(1) + 'px'; }
                sizeVd(); w.addEventListener('resize', sizeVd); cleanups.push(function () { w.removeEventListener('resize', sizeVd); });
                vt.textContent = ''; vt.classList.add('has-logo'); vt.appendChild(im); vt.appendChild(el('span', 'fp-lg-sr', s.name));
            });
            var vs = el('a', 'fp-vd-search'); vs.href = '#/search'; vs.setAttribute('aria-label', FP.t('Pesquisar')); vs.appendChild(FP.svg('M11 4a7 7 0 1 0 0 14 7 7 0 0 0 0-14zM20 20l-3.5-3.5', 19, false, 1.8));
            vh.appendChild(vb); vh.appendChild(vt); vh.appendChild(vs); topBox.insertBefore(vh, head);
            var bar = el('div', 'fp-ctabs' + (s.id === 'disney' && !brandId(tab) ? ' is-curta' : '')); bar.setAttribute('role', 'tablist');
            tabs.forEach(function (t) {
                var b = el('button', 'fp-ctab' + (t === tab ? ' is-active' : ''), FP.t(t)); b.type = 'button'; b.setAttribute('role', 'tab'); b.setAttribute('aria-selected', t === tab ? 'true' : 'false'); b.setAttribute('data-fp', 'tab'); b.setAttribute('data-tab', t);
                b.addEventListener('click', function () {
                    if (t === tab) return;
                    var kb = document.activeElement === b && b.matches(':focus-visible');   // com teclado, o foco volta ao separador novo (a página refaz-se por inteiro)
                    tab = t; sub = t === 'Marvel' ? 'Tudo' : (sub === 'Tudo' ? 'Filmes' : sub); pendingY = 0; render(true);
                    if (kb) { var nb = page.querySelector('.fp-ctab.is-active'); if (nb) try { nb.focus({ preventScroll: true }); } catch (e) {} }
                });
                // Disney+: nas marcas, o logótipo (se o ficheiro existir em privado/servicos/marcas/) no lugar do texto; sem ele fica o texto
                var bid = s.id === 'disney' ? brandId(t) : '';
                if (bid) FP.logos.brand(bid, function (lg) {
                    if (!lg || !alive || my !== gen) return;
                    var im = FP.logos.img(lg, function () { b.textContent = t; b.classList.remove('has-logo'); b.removeAttribute('aria-label'); });
                    var z = FP.logos.fit(lg, bid, { S: 36, hMax: 20, wMax: bid === 'pixar' ? 58 : 80 });
                    if (!FP.phone()) { var hh = { pixar: 14, disney: 26, marvel: 20 }[bid] || 22; z = { h: hh, w: Math.min(100, hh * (lg.a > 0 ? lg.a : 1)) }; }   // M8 (Mac): todos com a mesma altura (Pixar, mais largo, um pouco mais baixo para o mesmo peso)   // Pixar: wordmark largo e pesado, mais estreito para ter o mesmo tamanho ótico dos outros
                    im.style.height = z.h.toFixed(1) + 'px'; im.style.width = z.w.toFixed(1) + 'px';
                    b.textContent = ''; b.classList.add('has-logo'); b.setAttribute('aria-label', t); b.appendChild(im);
                });
                if (bid) b.classList.add('is-marca');
                bar.appendChild(b);
            });
            // Mac: o nome do serviço dentro do controlo de vidro, antes dos separadores; e o campo de pesquisa à direita
            var bn = el('span', 'fp-vd-bar-name', s.name); bn.style.color = s.color; bar.insertBefore(bn, bar.firstChild);
            // telemóvel: a seta de voltar e os separadores formam a fila de pílulas por baixo do cabeçalho com o logótipo; a fila esconde-se ao deslizar para baixo (ver onScroll); no Mac e no navegador largo a caixa não conta (display: contents)
            var chips = el('div', 'fp-vd-chips'), chipsRow = el('div', 'fp-vd-chips-row');
            chipsRow.appendChild(bar); chips.appendChild(chipsRow); topBox.appendChild(chips);
            curTop = topBox; hid = false; acc = 0; lastY = w.scrollY; topBox.classList.toggle('is-solid', lastY > 24);
            box.classList.toggle('has-hero', tab === 'Início');
            fadeEnds(bar);
            var sl = el('label', 'fp-vd-field'); sl.appendChild(FP.svg('M11 4a7 7 0 1 0 0 14 7 7 0 0 0 0-14zM20 20l-3.5-3.5', 15, false, 1.8));
            var si = el('input'); si.type = 'search'; si.name = 'q'; si.placeholder = FP.t('Pesquisar…'); si.setAttribute('aria-label', FP.t('Pesquisar')); si.setAttribute('enterkeyhint', 'search'); si.setAttribute('autocomplete', 'off'); si.spellcheck = false;
            si.addEventListener('keydown', function (e) { if (e.key === 'Enter') FP.router.go('#/search' + (si.value.trim() ? '?' + new URLSearchParams({ search: si.value }).toString() : '')); });
            sl.appendChild(si);
            if (FP.app === 'mac') { var sk = el('kbd', 'fp-kbd', FP.kbd('\u2318F')); sk.setAttribute('aria-hidden', 'true'); sl.appendChild(sk); }   // Mac: a dica do atalho, como no Início
            topBox.appendChild(sl); box.appendChild(topBox);
            requestAnimationFrame(function () {
                if (tabsScroll) bar.scrollLeft = tabsScroll;
                else { var ab = bar.querySelector('.fp-ctab.is-active'); if (ab && ab.offsetLeft + ab.offsetWidth > bar.clientWidth - 24) bar.scrollLeft = Math.max(0, ab.offsetLeft - 24); }   // o separador ativo à vista
                setFade(bar);
            });
            var body = el('div', 'fp-ctab-body'), hero = null;
            if (tab === 'Início') { hero = el('div', 'fp-hero'); fillHero(hero, null, ctx); body.appendChild(hero); if (s.id === 'disney') body.appendChild(brandTiles(bar)); }   // o «Continuar a ver» fica só no Início da app, não nas páginas de serviço
            var heroDone = false;
            var isBrand = s.id === 'disney' && !!brandId(tab), subDone = false;
            function showHero(m, label, list) { if (heroDone) return; if (m) heroDone = true; fillHero(hero, m, ctx, label || ''); if (m && list && list.length > 1) rodaHero(hero, list, ctx); }
            // o destaque é sempre da primeira fila; as outras só servem se essa falhar (antes ficava a que respondesse primeiro, e mudava de abertura para abertura)
            var reserva = null, falhou = false;
            function heroDa(n) {
                if (!hero) return null;
                if (n === 0) return function (m, l, list) { showHero(m, l, list); if (!m && !heroDone) { falhou = true; if (reserva) showHero.apply(null, reserva); } };
                return function (m, l, list) { if (!m) return; if (falhou) showHero(m, l, list); else if (!reserva) reserva = [m, l, list]; };
            }
            sectionsFor(s, tab, sub).forEach(function (sec, n) {
                if (sec.filas) { body.appendChild(renderFilas(sec, ctx, heroDa(n))); return; }
                if (isBrand && !subDone && !sec.numbered) { subDone = true; var pk = subPicker(); body.appendChild(pk); subHost = { gen: my, body: body }; }   // a «Ordem cronológica» (Marvel) fica por cima; o seletor vem antes da grelha
                body.appendChild(renderSection(sec, ctx, heroDa(n)));
            });
            box.appendChild(body); page.appendChild(box);
        }
        render(false);
        // Voltar numa marca ou noutro separador (Marvel, Pixar, Filmes…): primeiro ao «Início» do serviço, como na TV; só daí se sai para a página de onde se veio
        function voltar() {
            if (tab === tabs[0]) return false;
            var kb = document.activeElement && page.contains(document.activeElement) && document.activeElement.matches(':focus-visible');
            tab = tabs[0]; if (sub === 'Tudo') sub = 'Filmes'; pendingY = 0; render(true); w.scrollTo(0, 0);
            if (kb) { var nb = page.querySelector('.fp-ctab.is-active'); if (nb) try { nb.focus({ preventScroll: true }); } catch (e) {} }
            return true;
        }
        // só quem rola a página a pára de repor o sítio; um toque ou clique numa capa não (o sítio ainda é preciso para a volta)
        function stopRestore(e) { if (e.type === 'mousedown' && e.target !== document.documentElement) return; pendingY = 0; }
        ['wheel', 'touchmove', 'keydown', 'mousedown'].forEach(function (ev) { w.addEventListener(ev, stopRestore, { passive: true }); });
        return {
            el: page,
            back: voltar,
            destroy: function () { alive = false; curSub = null; if (curY === meuY) curY = null; document.documentElement.removeAttribute('data-fp-marca'); w.removeEventListener('scroll', onScroll); if (tick) cancelAnimationFrame(tick); curTop = null; if (curSel === sel) curSel = null; if (FP.topSvc) FP.topSvc(null); ['wheel', 'touchmove', 'keydown', 'mousedown'].forEach(function (ev) { w.removeEventListener(ev, stopRestore); }); if (library) library(); cleanups.splice(0).forEach(function (f) { f(); }); rs.removeProperty('--svc-bg0'); rs.removeProperty('--svc-bg1'); rs.removeProperty('--vd-img'); rs.removeProperty('--vd-svc'); rs.removeProperty('--vd-base'); document.documentElement.removeAttribute('data-amb'); document.documentElement.removeAttribute('data-fp-svc'); }
        };
    });
})(window);
