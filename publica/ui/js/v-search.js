// Pesquisa (#/search?search=<termo>): nos catálogos de pesquisa dos addons da pessoa. A barra de escrever é da shell.js.
(function (w) {
    'use strict';
    var FP = w.FP, el = FP.el, doc = w.document;
    var CHAVE = 'search_history', CHAVE_FILTRO = 'gf-search-filter', MAX_GUARDADAS = 200, A_VISTA = 10, PAGINA = 15, TOPO = 40;
    var GENEROS = ['Ação', 'Comédia', 'Drama', 'Terror', 'Ficção científica', 'Animação'];
    var FORA = /(^|[^a-z0-9])(reactions?|reacts?|blind wave|abridged|fan film|fan edit|trailers?|teasers?|making of|behind the scenes)($|[^a-z0-9])/;
    var ARTIGOS = /^(a|o|as|os|um|uma|the|an|el|la|le|les|los|las|l|der|die|das) (?=.)/;

    function semAcentos(t) { return FP.data && FP.data.norm ? FP.data.norm(t) : String(t || '').toLowerCase().normalize('NFD').replace(/[\u0300-\u036f]/g, ''); }
    function chaveDoNome(t) { return semAcentos(t).replace(/[^a-z0-9\u00c0-\uffff]+/g, ' ').trim().replace(ARTIGOS, ''); }
    function termoDoEndereco() {
        var h = w.location.hash, q = h.indexOf('?');
        return q < 0 ? '' : (new URLSearchParams(h.slice(q + 1)).get('search') || '').trim();
    }
    // «nome 2022» ou «2022 nome»: para ordenar, o nome e o ano contam à parte
    function separarAno(t) {
        var m = /^(.*\S)\s+((?:19|20)\d\d)$/.exec(t);
        if (m) return { nome: m[1], ano: m[2] };
        m = /^((?:19|20)\d\d)\s+(\S.*)$/.exec(t);
        return m ? { nome: m[2], ano: m[1] } : { nome: t, ano: '' };
    }

    // ====================== pesquisas recentes ======================
    function uid() {
        var p = FP.ls.getJSON('profile', null);
        return (p && p.auth && p.auth.user && p.auth.user._id) || FP.ls.get('fp.uid') || '';
    }
    function historico() {
        var h = FP.ls.getJSON(CHAVE, null);
        return h && h.uid === uid() && h.items && typeof h.items === 'object' ? h.items : {};
    }
    function porData(items) { return Object.keys(items).sort(function (a, b) { return items[a] < items[b] ? 1 : items[a] > items[b] ? -1 : 0; }); }
    function guardar(items) { FP.ls.setJSON(CHAVE, { uid: uid(), items: items }); }
    function lembrar(termo) {
        if (!termo) return;
        var items = historico();
        items[termo] = new Date().toISOString();
        porData(items).slice(MAX_GUARDADAS).forEach(function (k) { delete items[k]; });
        guardar(items);
    }

    // ====================== catálogos ======================
    function catalogos(addons) {
        var out = [];
        (addons || []).forEach(function (a) {
            var base = FP.addons.base(a), m = a.manifest || {};
            var tem = (m.resources || []).some(function (r) { return r === 'catalog' || (r && r.name === 'catalog'); });
            if (!/^https?:\/\//i.test(base) || !tem) return;
            (m.catalogs || []).forEach(function (c) {
                if (!c || !c.id || !c.type || c.type === 'channel' || c.type === 'tv') return;
                var extra = c.extra || [], nomes = extra.map(function (e) { return e.name; }).concat(c.extraSupported || []);
                var exige = extra.filter(function (e) { return e.isRequired; }).map(function (e) { return e.name; }).concat(c.extraRequired || []);
                if (nomes.indexOf('search') < 0 || exige.some(function (n) { return n !== 'search'; })) return;
                out.push({ base: base + '/catalog/' + encodeURIComponent(c.type) + '/' + encodeURIComponent(c.id) + '/', tipo: c.type, salta: nomes.indexOf('skip') >= 0 });
            });
        });
        return out;
    }
    function anoDe(m) { var x = /(19|20)\d\d/.exec(String(m.releaseInfo || m.year || m.released || '')); return x ? x[0] : ''; }

    // junta as listas dos catálogos (1.º de cada, depois o 2.º…), limpa e ordena
    function juntar(listas, termo, semCapa) {
        var pedido = separarAno(termo), alvo = chaveDoNome(pedido.nome), inteiro = chaveDoNome(termo);
        var porId = {}, todos = [], mais = listas.reduce(function (n, l) { return Math.max(n, l.itens.length); }, 0);
        for (var i = 0; i < mais; i++) listas.forEach(function (l) {
            var m = l.itens[i];
            if (!m || !m.id) return;
            var x = porId[m.id];
            if (x) { x.pop += 1 / (i + 1); return; }
            var nome = String(m.name || '');
            x = porId[m.id] = { id: String(m.id), tipo: m.type || l.tipo, meta: m, nome: nome, mostrar: FP.nm(m) || nome, chave: chaveDoNome(nome), ano: anoDe(m), capa: m.poster || '', pop: 1 / (i + 1), ordem: todos.length };
            todos.push(x);
        });
        todos = todos.filter(function (x) { return !FORA.test(semAcentos(x.nome)) && (x.ano || x.capa); });
        var iguais = {};
        todos.forEach(function (x) { var k = x.chave + '|' + x.ano; (iguais[k] = iguais[k] || []).push(x); });
        todos = todos.filter(function (x) {
            var g = iguais[x.chave + '|' + x.ano];
            if (g.length < 2) return true;
            var comCapa = g.filter(function (y) { return y.capa; });
            return comCapa.length ? !!x.capa : x === g[0];
        });
        var repetidos = {};
        todos.forEach(function (x) { var k = semAcentos(x.mostrar); repetidos[k] = (repetidos[k] || 0) + 1; });
        todos.forEach(function (x) { if (repetidos[semAcentos(x.mostrar)] > 1 && x.ano) x.mostrar += ' (' + x.ano + ')'; });
        function grupo(x) {
            var igual = x.chave === alvo || x.chave === inteiro;
            if (igual && (!pedido.ano || x.ano === pedido.ano || x.chave === inteiro)) return 0;
            if (pedido.ano && x.ano === pedido.ano) return 1;
            return igual ? 2 : 3;
        }
        return todos.sort(function (a, b) {
            return (semCapa[a.id] ? 1 : 0) - (semCapa[b.id] ? 1 : 0) || grupo(a) - grupo(b) || b.pop - a.pop || a.ordem - b.ordem;
        });
    }

    // ====================== a vista ======================
    function vista() {
        var main = el('main', 'fq'); main.setAttribute('data-fp', 'search');
        var filtros = el('div', 'fq-filtros'), corpo = el('div', 'fq-corpo');
        var estado = el('p', 'fq-estado'); estado.setAttribute('role', 'status');
        var grelha = el('div', 'fq-grelha');
        var vazio = el('div', 'fq-inicio');
        main.appendChild(filtros); main.appendChild(vazio); main.appendChild(corpo);
        corpo.appendChild(grelha); corpo.appendChild(estado);

        var termo = null, vivo = true, volta = 0, ctl = null, listas = [], aPedir = 0, semCatalogos = false;
        var nos = new Map(), semCapa = {}, relogioCapa = 0, relogioGuardar = 0;
        var filtro = '';
        try { filtro = w.sessionStorage.getItem(CHAVE_FILTRO) || ''; } catch (e) {}

        var botoes = [['movie', 'Filmes'], ['series', 'Séries']].map(function (f) {
            var b = el('button', 'fq-filtro', FP.t(f[1])); b.type = 'button'; b.setAttribute('data-fp', 'search-filter-' + f[0]);
            b.addEventListener('click', function () {
                filtro = filtro === f[0] ? '' : f[0];
                try { w.sessionStorage.setItem(CHAVE_FILTRO, filtro); } catch (e) {}
                w.scrollTo(0, 0); pintar();
            });
            filtros.appendChild(b);
            return { b: b, tipo: f[0] };
        });

        // ---------- sem termo: recentes e géneros ----------
        function ficha(texto, dfp, termoDe) {
            var b = el('button', 'fq-ficha', texto); b.type = 'button'; b.setAttribute('data-fp', dfp);
            b.addEventListener('click', function () { lembrar(dfp === 'search-recent' ? termoDe : ''); FP.searchGo(termoDe); });
            return b;
        }
        function generos(caixa) {
            var s = el('section', 'fq-sec');
            s.appendChild(el('h2', 'fq-h', FP.t('Géneros')));
            var l = el('div', 'fq-fichas');
            GENEROS.forEach(function (g) { l.appendChild(ficha(FP.t(g), 'search-genre', g)); });
            s.appendChild(l); caixa.appendChild(s);
        }
        function pintarInicio(focar) {
            vazio.textContent = '';
            var items = historico(), recentes = porData(items).slice(0, A_VISTA);
            if (recentes.length) {
                var s = el('section', 'fq-sec'), cab = el('div', 'fq-cab');
                cab.appendChild(el('h2', 'fq-h', FP.t('Pesquisas recentes')));
                var limpar = el('button', 'fq-limpar', FP.t('Limpar')); limpar.type = 'button'; limpar.setAttribute('data-fp', 'search-clear');
                limpar.addEventListener('click', function () { guardar({}); pintarInicio(); if (FP.searchInput) FP.searchInput.focus(); });
                cab.appendChild(limpar); s.appendChild(cab);
                var l = el('ul', 'fq-recentes');
                recentes.forEach(function (t, i) {
                    var li = el('li'), b = ficha('', 'search-recent', t), x = el('button', 'fq-tirar');
                    b.className = 'fq-recente';
                    b.appendChild(FP.line('clock', 18)); b.appendChild(el('span', null, t));
                    x.type = 'button'; x.setAttribute('data-fp', 'search-recent-del'); x.setAttribute('aria-label', FP.t('Apagar «{t}»', { t: t })); x.appendChild(FP.line('close', 18));
                    x.addEventListener('click', function () {
                        var h = historico(); delete h[t]; guardar(h); pintarInicio(i);
                    });
                    li.appendChild(b); li.appendChild(x); l.appendChild(li);
                });
                s.appendChild(l); vazio.appendChild(s);
            } else {
                var c = el('div', 'fq-convite');
                c.appendChild(FP.line('search', 32));
                c.appendChild(el('p', null, FP.t('Pesquise filmes e séries')));
                vazio.appendChild(c);
            }
            generos(vazio);
            if (typeof focar === 'number') {
                var alvos = vazio.querySelectorAll('[data-fp="search-recent-del"]');
                var alvo = alvos[Math.min(focar, alvos.length - 1)] || vazio.querySelector('button');
                if (alvo) alvo.focus({ preventScroll: true });
            }
        }

        // ---------- resultados ----------
        function cartao(x) {
            var a = nos.get(x.id);
            if (!a) {
                a = el('a', 'fp-s-item'); a.setAttribute('data-fp', 'search-item');
                var capa = el('span', 'fq-capa'), nome = el('span', 'fq-nome'), dentro = el('span', 'fq-sem', x.mostrar);
                capa.appendChild(dentro);
                if (x.capa) {
                    var img = el('img'); img.alt = ''; img.setAttribute('loading', 'lazy'); img.setAttribute('decoding', 'async');
                    img.addEventListener('load', function () { dentro.hidden = true; });
                    img.addEventListener('error', function () {
                        img.remove(); semCapa[x.id] = true;
                        clearTimeout(relogioCapa); relogioCapa = setTimeout(pintar, 500);
                    });
                    img.src = x.capa; capa.appendChild(img);
                }
                a.appendChild(capa); a.appendChild(nome);
                a.addEventListener('click', function () {
                    lembrar(termo);
                    if (FP.hint) FP.hint[x.id] = a._meta;
                    FP.origin = null;
                });
                nos.set(x.id, a);
            }
            a._meta = Object.assign({}, x.meta, { id: x.id, type: x.tipo });
            a.href = '#/detail/' + encodeURIComponent(x.tipo) + '/' + encodeURIComponent(x.id);
            a.setAttribute('aria-label', x.mostrar);
            a.lastChild.textContent = x.mostrar;
            a.firstChild.firstChild.textContent = x.mostrar;
            return a;
        }
        function esqueletos(sim) {
            var l = grelha.querySelectorAll('.fq-osso');
            if (!sim) { [].forEach.call(l, function (n) { n.remove(); }); return; }
            if (l.length) return;
            for (var i = 0; i < 9; i++) {
                var o = el('span', 'fq-osso'); o.setAttribute('data-fp', 'search-loading'); o.setAttribute('aria-hidden', 'true');
                grelha.appendChild(o);
            }
        }
        function pintar() {
            if (!vivo) return;
            botoes.forEach(function (f) { f.b.setAttribute('aria-pressed', filtro === f.tipo ? 'true' : 'false'); });
            filtros.hidden = !termo;
            vazio.hidden = !!termo;
            corpo.hidden = !termo;
            if (!termo) return;
            var l = juntar(listas, termo, semCapa);
            if (filtro) l = l.filter(function (x) { return x.tipo === filtro; });
            var aCarregar = aPedir > 0;
            filtros.hidden = !termo || semCatalogos;
            var certos = {};
            var ancora = grelha.firstChild;
            l.forEach(function (x) {
                var a = cartao(x);
                certos[x.id] = true;
                if (a !== ancora) grelha.insertBefore(a, ancora); else ancora = a.nextSibling;
            });
            nos.forEach(function (a, id) { if (!certos[id] && a.parentNode) a.remove(); });
            esqueletos(!l.length && aCarregar);
            var nada = !l.length && !aCarregar;
            estado.textContent = '';
            estado.className = 'fq-estado' + (nada ? ' is-nada' : '');
            if (nada && semCatalogos) {
                estado.appendChild(el('strong', null, FP.t('Os teus addons não têm pesquisa')));
                estado.appendChild(el('span', null, FP.t('Junta um addon com pesquisa para procurares filmes e séries.')));
                var ir = el('button', 'fq-ir', FP.t('Abrir Addons')); ir.type = 'button'; ir.setAttribute('data-fp', 'search-addons');
                ir.addEventListener('click', function () { FP.router.go('#/addons'); });
                estado.appendChild(ir);
            } else if (nada) {
                estado.appendChild(el('strong', null, filtro === 'movie' ? FP.t('Nenhum filme encontrado.') : filtro === 'series' ? FP.t('Nenhuma série encontrada.') : FP.t('Nenhum resultado encontrado.')));
                estado.appendChild(el('span', null, filtro ? FP.t('Desliga o filtro ou experimenta outro nome.') : FP.t('Experimenta outro nome, menos palavras ou o título original.')));
            } else if (l.length) estado.appendChild(el('span', 'fq-so-leitor', l.length === 1 ? FP.t('1 resultado') : FP.t('{n} resultados', { n: l.length })));
        }

        function pedir(cat, i, meu) {
            var caminho = cat.base + 'search=' + encodeURIComponent(termo);
            var opcoes = { timeout: 10000, credentials: 'omit', signal: ctl && ctl.signal };
            function ler(extra) { return FP.fetchJSON(caminho + extra + '.json', opcoes).then(function (d) { return (d && d.metas || []).filter(Boolean); }); }
            function chegou(itens) { if (vivo && meu === volta) { listas[i] = { tipo: cat.tipo, itens: itens.slice(0, TOPO) }; pintar(); } }
            aPedir++;
            ler('').then(function (p) {
                chegou(p);
                if (!cat.salta || p.length < PAGINA) return;
                return ler('&skip=' + p.length).then(function (s) { chegou(p.concat(s)); });
            }).catch(function () {}).then(function () { if (vivo && meu === volta) { aPedir--; pintar(); } });
        }
        function procurar(novo) {
            if (novo === termo) return;
            termo = novo;
            var meu = ++volta;
            if (ctl) ctl.abort();
            ctl = typeof w.AbortController === 'function' ? new w.AbortController() : null;
            clearTimeout(relogioGuardar); clearTimeout(relogioCapa);
            listas = []; aPedir = 0; semCatalogos = false;
            nos.clear(); grelha.textContent = '';
            if (!termo) { pintarInicio(); pintar(); return; }
            // um termo que fica parado uns segundos conta como pesquisado
            relogioGuardar = setTimeout(function () { if (vivo && meu === volta) lembrar(termo); }, 2500);
            aPedir = 1;
            pintar();
            FP.store.addonsNow().then(function (addons) {
                if (!vivo || meu !== volta) return;
                var c = catalogos(addons);
                aPedir = 0;
                semCatalogos = !c.length;
                listas = c.map(function (x) { return { tipo: x.tipo, itens: [] }; });
                c.forEach(function (x, i) { pedir(x, i, meu); });
                pintar();
            }).catch(function () { if (vivo && meu === volta) { aPedir = 0; pintar(); } });
        }

        // resultados enquanto se escreve (no Mac já é a barra que o faz)
        var ligado = null, relogioEscrita = 0;
        function escreveu() {
            clearTimeout(relogioEscrita);
            relogioEscrita = setTimeout(function () {
                if (!vivo || !ligado) return;
                var q = ligado.value.trim(), h = '#/search' + (q ? '?' + new URLSearchParams({ search: q }).toString() : '');
                if (h !== w.location.hash) w.location.replace(h);
            }, 300);
        }
        function campo() {
            var i = FP.searchInput;
            if (!i) return;
            if (FP.app !== 'mac') { ligado = i; i.addEventListener('input', escreveu); }
            if (i.value.trim() !== termo) i.value = termo;
            if (!termo || !(w.matchMedia && w.matchMedia('(pointer: coarse)').matches)) i.focus({ preventScroll: true });
        }
        procurar(termoDoEndereco());
        if (FP.api.signedIn() && !uid() && FP.api.getUser) FP.api.getUser().then(function (u) {
            var id = u && (u._id || (u.user && u.user._id));
            if (!id) return;
            FP.ls.set('fp.uid', id);
            if (vivo && !termo) pintarInicio();
        }).catch(function () {});

        return {
            el: main,
            update: function () { procurar(termoDoEndereco()); return true; },
            shown: campo,
            destroy: function () {
                vivo = false; volta++;
                if (ctl) ctl.abort();
                clearTimeout(relogioGuardar); clearTimeout(relogioCapa); clearTimeout(relogioEscrita);
                if (ligado) ligado.removeEventListener('input', escreveu);
            }
        };
    }

    FP.searchGo = function (q) {
        q = String(q || '').trim();
        FP.router.go('#/search' + (q ? '?' + new URLSearchParams({ search: q }).toString() : ''));
    };
    FP.searchWarm = function () { if (FP.data && FP.data.index) FP.data.index(); };
    FP.router.add('search', vista);
})(window);
