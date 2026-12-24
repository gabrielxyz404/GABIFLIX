// Mais tarde (#/library): os títulos guardados e ainda por ver.
(function (w) {
    'use strict';
    var FP = w.FP, el = FP.el, doc = document;
    var K_ORDEM = 'fp.mt.o', K_FICHAS = 'fp.newep';
    var DIA = 864e5, HORA = 36e5, MAX_FICHAS = 40, DIAS_NOVO = 21;
    var ORDENS = [['recent', 'Juntados há pouco'], ['az', 'A–Z'], ['year', 'Ano']];
    var FILTROS = [['all', 'Tudo'], ['movie', 'Filmes'], ['series', 'Séries']];

    function estado(it) { return it.state || {}; }
    function visto(it) {
        var s = estado(it);
        return it.type === 'series' ? s.flaggedWatched > 0 : s.flaggedWatched > 0 || (s.timesWatched > 0 && !s.timeOffset);
    }
    function guardados() {
        var lib = FP.store.lib || {};
        return Object.keys(lib).map(function (id) { return lib[id]; }).filter(function (it) { return !it.removed && !it.temp && (it.type === 'movie' || it.type === 'series') && !visto(it); });
    }
    function nomeDe(it) { return FP.nm({ id: it._id, name: it.name }) || it.name || FP.t('Título'); }
    function chaveNome(it) { return nomeDe(it).replace(/^[^\p{L}\p{N}]+/u, ''); }
    function iniciais(n) {
        var p = n.replace(/[^\p{L}\p{N} ]/gu, ' ').trim().split(/\s+/);
        return ((p[0] || '?').charAt(0) + (p[1] ? p[1].charAt(0) : '')).toUpperCase();
    }

    // ---------- o que se sabe de cada ficha (ano e episódios recentes), guardado um dia ----------
    var fichas = null, aPedir = {};
    function lerFichas() { if (!fichas) fichas = FP.ls.getJSON(K_FICHAS, {}) || {}; return fichas; }
    function guardarFichas() {
        var f = lerFichas(), k = Object.keys(f).sort(function (a, b) { return f[a].t - f[b].t; });
        while (k.length > 300) delete f[k.shift()];
        FP.ls.setJSON(K_FICHAS, f);
    }
    function fresca(x) { return x && Date.now() - x.t < (x.falhou ? HORA : DIA); }
    function resumo(m) {
        var y = String(m.releaseInfo || m.year || '').match(/\d{4}/), r = { t: Date.now(), y: y ? +y[0] : 0 };
        var l = (m.videos || []).filter(function (v) { return v && v.id; }).slice()
            .sort(function (a, b) { return (a.season || 0) - (b.season || 0) || (a.episode || a.number || 0) - (b.episode || b.number || 0); });
        if (!l.length || l.length > 2000) return r;
        var hoje = FP.today(), desde = new Date(Date.parse(hoje) - DIAS_NOVO * DIA).toISOString().slice(0, 10);
        var novos = [];
        l.forEach(function (v, i) {
            var d = String(v.released || v.firstAired || '').slice(0, 10);
            if (v.season !== 0 && d && d >= desde && d <= hoje) novos.push(i);
        });
        if (novos.length) { r.ids = l.map(function (v) { return v.id; }); r.n = novos; }
        return r;
    }
    function episodioNovo(it) {
        var x = lerFichas()[it._id], s = estado(it);
        if (it.type !== 'series' || !x || !x.n) return false;
        var m = /:(\d+):[^:]+$/.exec(s.watched || ''), depois = m ? +m[1] : 0, j = x.ids.indexOf(s.video_id);
        if (!m && !(s.timeOffset > 0) && j < 0) return false;   // nem começada nem com vistos
        // a meio de um episódio, só os que vêm depois; no que ainda não começou, esse já conta
        if (j >= 0) depois = Math.max(depois, s.timeOffset >= FP.continuar.MIN_RESUME_MS ? j + 1 : j);
        return x.n.some(function (i) { return i >= depois; });
    }

    function vista() {
        var pagina = el('main', 'fm'); pagina.setAttribute('data-fp', 'library');
        var vivo = true, filtro = 'all', ordem = 'recent', aEscolher = false, escolhidos = {}, cartoes = new Map();
        var folha = null, barraSel = null, caixaAnular = null, relogio = 0, falhou = false, naFila = [], activos = 0, pedidas = 0;

        function doEndereco() {
            var q = location.hash.indexOf('?'), p = new URLSearchParams(q < 0 ? '' : location.hash.slice(q + 1));
            var f = p.get('f'), o = p.get('o') || FP.ls.get(K_ORDEM);
            filtro = f === 'movie' || f === 'series' ? f : 'all';
            ordem = o === 'az' || o === 'year' ? o : 'recent';
        }
        function paraEndereco() {
            var p = new URLSearchParams();
            if (filtro !== 'all') p.set('f', filtro);
            if (ordem !== 'recent') p.set('o', ordem);
            var s = p.toString();
            history.replaceState(history.state, '', location.pathname + location.search + '#/library' + (s ? '?' + s : ''));
        }

        function botao(cls, texto, icone, dfp, accao) {
            var b = el('button', cls); b.type = 'button';
            if (dfp) b.setAttribute('data-fp', dfp);
            if (icone) b.appendChild(FP.line(icone, 20));
            if (texto) b.appendChild(el('span', null, texto));
            if (accao) b.addEventListener('click', accao);
            return b;
        }

        // ---------- cabeçalho ----------
        var cabeca = el('div', 'fm-cabeca'), chips = el('div', 'fm-chips'); chips.setAttribute('role', 'group'); chips.setAttribute('aria-label', FP.t('Filtrar'));
        var chipB = FILTROS.map(function (x) {
            var b = botao('fm-chip', FP.t(x[1]), null, 'mt-chip-' + x[0], function () { filtro = x[0]; paraEndereco(); pintar(); });
            var n = el('b'); b.appendChild(n); chips.appendChild(b);
            return { b: b, n: n, id: x[0] };
        });
        var ferramentas = el('div', 'fm-ferramentas');
        var ordemB = botao('fm-f', '', 'sort', 'mt-sort', escolherOrdem); var ordemT = el('span'); ordemB.appendChild(ordemT); ordemB.setAttribute('aria-haspopup', 'dialog');
        var escolherB = botao('fm-f', FP.t('Selecionar'), 'select', 'mt-select', function () { modoEscolha(!aEscolher); });
        var todosB = botao('fm-f', FP.t('Selecionar tudo'), 'check', 'mt-select-all', function () {
            var v = mostrados(), tudo = v.every(function (it) { return escolhidos[it._id]; });
            escolhidos = {};
            if (!tudo) v.forEach(function (it) { escolhidos[it._id] = true; });
            pintar();
        });
        ferramentas.appendChild(ordemB); ferramentas.appendChild(todosB); ferramentas.appendChild(escolherB);
        cabeca.appendChild(chips); cabeca.appendChild(ferramentas);
        var corpo = el('div', 'fm-corpo'), grelha = el('div', 'fm-grelha');
        pagina.appendChild(cabeca); pagina.appendChild(corpo);

        function abrirFolha(titulo) {
            var f = FP.folha({ titulo: titulo, classe: 'is-curta', aoFechar: function () { if (folha === f) folha = null; } });
            folha = f;
            return f;
        }
        function linha(f, texto, icone, dfp, accao) {
            var b = botao('fx-linha', texto, icone, dfp, function () { f.fechar(); accao(); });
            f.caixa.appendChild(b);
            return b;
        }
        function escolherOrdem() {
            var f = abrirFolha(FP.t('Ordenar'));
            ORDENS.forEach(function (o) {
                var on = o[0] === ordem;
                var b = linha(f, FP.t(o[1]), on ? 'check' : null, 'mt-mi-' + o[0], function () { ordem = o[0]; FP.ls.set(K_ORDEM, ordem); paraEndereco(); pintar(); ordemB.focus({ preventScroll: true }); });
                if (!on) b.insertBefore(el('i', 'fm-sem-icone'), b.firstChild);
                b.setAttribute('aria-pressed', on ? 'true' : 'false');
                if (on) b.setAttribute('data-foco', '');
            });
        }

        function ordenar(l) {
            var f = lerFichas(), loc = FP.locale ? FP.locale() : 'pt-PT';
            function ano(it) { return (f[it._id] && f[it._id].y) || 0; }
            function az(a, b) { return chaveNome(a).localeCompare(chaveNome(b), loc, { sensitivity: 'base', numeric: true }); }
            return l.sort(ordem === 'az' ? az : ordem === 'year' ? function (a, b) { return ano(b) - ano(a) || az(a, b); }
                : function (a, b) { return String(b._ctime || '').localeCompare(String(a._ctime || '')) || az(a, b); });
        }
        function mostrados() { return ordenar(guardados().filter(function (it) { return filtro === 'all' || it.type === filtro; })); }

        // ---------- acções ----------
        function abrir(it) { FP.openTitle({ id: it._id, type: it.type, name: it.name, poster: it.poster }); }
        function fecharAnular() { clearTimeout(relogio); if (caixaAnular) caixaAnular.remove(); caixaAnular = null; }
        function falhaGravar() {
            if (FP.toast) FP.toast('error', FP.t('Não foi possível guardar'), FP.t('Verifica a ligação e tenta de novo.'));
            fecharAnular();
            FP.store.refreshLibrary().catch(function () {});
        }
        function oferecerAnular(texto, desfazer) {
            fecharAnular();
            var c = caixaAnular = el('div', 'fp-mt-undo'); c.setAttribute('data-fp', 'mt-undo'); c.setAttribute('role', 'status');
            c.appendChild(el('span', null, texto));
            var b = botao('fp-mt-undo-b', FP.t('Anular'), null, 'mt-undo-btn', function () { fecharAnular(); desfazer().catch(falhaGravar); });
            c.appendChild(b); pagina.appendChild(c);
            function contar() { clearTimeout(relogio); relogio = setTimeout(function () { if (c.contains(doc.activeElement)) contar(); else fecharAnular(); }, 7000); }
            contar();
        }
        function fazer(accao, ids) {
            if (!ids.length) return;
            var antes = ids.map(function (id) { return JSON.parse(JSON.stringify(FP.store.item(id))); }), feito, texto, um = ids.length === 1;
            // o foco passa para o título que fica no lugar do que sai
            var v = mostrados(), pos = v.map(function (it) { return it._id; }).indexOf(ids[0]), temFoco = pagina.contains(doc.activeElement) || doc.activeElement === doc.body;
            if (accao === 'seen') { feito = FP.store.libSeenOut(ids).done; texto = um ? FP.t('Marcado como visto') : FP.t('{n} marcados como vistos', { n: ids.length }); }
            else { feito = FP.store.libSetRemovedMany(ids, true); texto = um ? FP.t('Removido de Mais tarde') : FP.t('{n} removidos de Mais tarde', { n: ids.length }); }
            modoEscolha(false);
            pintar();
            if (temFoco) {
                var resto = mostrados(), alvo = resto[Math.min(Math.max(pos, 0), resto.length - 1)];
                var n = alvo ? cartoes.get(alvo._id).ligacao : corpo.querySelector('button');
                if (n) n.focus({ preventScroll: true });
            }
            oferecerAnular(texto, function () { return FP.store.libRestoreMany(antes); });
            feito.catch(falhaGravar);
        }
        function menuDe(it) {
            var f = abrirFolha(nomeDe(it));
            linha(f, FP.t('Abrir'), 'go', 'mt-mi-open', function () { abrir(it); }).setAttribute('data-foco', '');
            linha(f, FP.t('Marcar como visto'), 'eye', 'mt-mi-seen', function () { fazer('seen', [it._id]); });
            linha(f, FP.t('Selecionar vários'), 'select', 'mt-mi-select', function () { escolhidos = {}; escolhidos[it._id] = true; modoEscolha(true, true); });
            linha(f, FP.t('Remover'), 'trash', 'mt-mi-remove', function () { fazer('del', [it._id]); });
        }

        // ---------- selecionar ----------
        function modoEscolha(sim, guardar) {
            aEscolher = sim;
            if (!guardar) escolhidos = {};
            pagina.classList.toggle('is-escolha', sim);
            if (sim && !barraSel) {
                fecharAnular();
                barraSel = el('div', 'fm-selbar'); barraSel.setAttribute('data-fp', 'mt-selbar'); barraSel.setAttribute('role', 'toolbar'); barraSel.setAttribute('aria-label', FP.t('Seleção'));
                var n = el('span', 'fm-sel-n'); n.setAttribute('role', 'status'); barraSel.appendChild(n);
                barraSel.appendChild(botao('fm-f', FP.t('Visto'), 'eye', 'mt-sel-seen', function () { fazer('seen', marcados()); }));
                barraSel.appendChild(botao('fm-f', FP.t('Remover'), 'trash', 'mt-sel-del', function () { fazer('del', marcados()); }));
                var x = botao('fm-f is-ic', '', 'close', 'mt-sel-close', function () { modoEscolha(false); escolherB.focus(); });
                x.setAttribute('aria-label', FP.t('Sair da seleção')); barraSel.appendChild(x);
                pagina.appendChild(barraSel);
            } else if (!sim && barraSel) { barraSel.remove(); barraSel = null; }
            pintar();
        }
        function marcados() { return mostrados().filter(function (it) { return escolhidos[it._id]; }).map(function (it) { return it._id; }); }
        function alternar(id) { if (escolhidos[id]) delete escolhidos[id]; else escolhidos[id] = true; pintar(); }

        // ---------- cartões ----------
        function cartao(id) {
            var c = el('article', 'fm-t'); c.setAttribute('data-fp', 'mt-row'); c.setAttribute('data-id', id);
            var k = { el: c, poster: null };
            var a = k.ligacao = el('a', 'fm-t-a');
            var capa = k.capa = el('span', 'fm-capa');
            capa.appendChild(k.ini = el('span', 'fm-ini'));
            capa.appendChild(k.tag = el('span', 'fm-novo', FP.t('Novo ep.'))); k.tag.setAttribute('data-fp', 'mt-tag-new'); k.tag.hidden = true;
            capa.appendChild(k.marca = el('span', 'fm-marca')); k.marca.appendChild(FP.line('check', 16)); k.marca.setAttribute('aria-hidden', 'true');
            a.appendChild(capa);
            a.appendChild(k.nome = el('span', 'fm-nome'));
            a.appendChild(k.meta = el('span', 'fm-meta'));
            a.appendChild(k.prog = el('span', 'fm-prog'));
            c.appendChild(a);
            var longa = false;
            k.mais = botao('fm-mais', '', 'more', 'mt-more', function () { menuDe(k.it); });
            c.appendChild(k.mais);
            var rapidos = el('span', 'fm-rapidos');
            k.qv = botao('fm-q', '', 'eye', 'mt-q-seen', function () { fazer('seen', [id]); });
            k.qd = botao('fm-q', '', 'trash', 'mt-q-del', function () { fazer('del', [id]); });
            rapidos.appendChild(k.qv); rapidos.appendChild(k.qd); c.appendChild(rapidos);
            var rato = true;
            a.addEventListener('pointerdown', function (e) { rato = e.pointerType === 'mouse'; longa = false; });
            FP.longPress(a, function (e) { if (aEscolher || e.pointerType === 'mouse') return; longa = true; menuDe(k.it); });
            a.addEventListener('contextmenu', function () { if (!aEscolher && rato) menuDe(k.it); });
            a.addEventListener('dragstart', function (e) { e.preventDefault(); });
            a.addEventListener('click', function (e) {
                if (longa) { longa = false; e.preventDefault(); return; }
                if (aEscolher) { e.preventDefault(); alternar(id); return; }
                if (e.metaKey || e.ctrlKey || e.shiftKey || e.button) return;
                e.preventDefault(); abrir(k.it);
            });
            a.addEventListener('keydown', function (e) { if (aEscolher && e.key === ' ') { e.preventDefault(); alternar(id); } });
            return k;
        }
        function porTexto(n, t) { if (n.textContent !== t) n.textContent = t; }
        function actualizar(k, it) {
            k.it = it;
            var nome = nomeDe(it), x = lerFichas()[it._id];
            k.el.setAttribute('data-type', it.type);
            k.ligacao.href = '#/detail/' + encodeURIComponent(it.type) + '/' + encodeURIComponent(it._id);
            porTexto(k.nome, nome); k.nome.title = nome; porTexto(k.ini, iniciais(nome));
            porTexto(k.meta, [it.type === 'series' ? FP.t('Série') : FP.t('Filme'), x && x.y || ''].filter(Boolean).join(' · '));
            // a capa só se volta a pedir se mudar
            if (k.poster !== it.poster) {
                k.poster = it.poster;
                var velha = k.capa.querySelector('img'); if (velha) velha.remove();
                if (/^(https?:|data:image\/)/i.test(it.poster || '')) {
                    var img = doc.createElement('img'); img.alt = ''; img.loading = 'lazy'; img.decoding = 'async'; img.referrerPolicy = 'no-referrer';
                    img.onload = function () { img.classList.add('is-ready'); };
                    img.onerror = function () { img.remove(); };
                    img.src = it.poster; k.capa.insertBefore(img, k.tag);
                }
            }
            var p = it.type === 'series' ? FP.store.progressOf(it) : null;
            if (it.type === 'series' && !p && (estado(it).watched || estado(it).video_id)) FP.store.wantVideos(it._id, it.type);
            porTexto(k.prog, p ? FP.t('T{t} · {a} de {b} vistos', { t: p.season, a: p.seen, b: p.total }) : '');
            k.prog.hidden = it.type !== 'series';
            k.tag.hidden = !episodioNovo(it);
            var on = !!escolhidos[it._id];
            k.el.classList.toggle('is-on', on);
            if (aEscolher) { k.ligacao.setAttribute('role', 'checkbox'); k.ligacao.setAttribute('aria-checked', on ? 'true' : 'false'); }
            else { k.ligacao.removeAttribute('role'); k.ligacao.removeAttribute('aria-checked'); }
            k.mais.setAttribute('aria-label', FP.t('Mais ações: {nome}', { nome: nome }));
            k.qv.setAttribute('aria-label', FP.t('Marcar como visto') + ': ' + nome); k.qv.title = FP.t('Marcar como visto');
            k.qd.setAttribute('aria-label', FP.t('Remover') + ': ' + nome); k.qd.title = FP.t('Remover');
        }

        // ---------- fichas, duas de cada vez ----------
        function pedirFichas(l) {
            var f = lerFichas();
            l.slice().sort(function (a, b) { return (a.type === 'series' ? 0 : 1) - (b.type === 'series' ? 0 : 1); }).forEach(function (it) {
                if (pedidas >= MAX_FICHAS || fresca(f[it._id]) || aPedir[it._id]) return;
                // um filme com o ano já sabido não precisa de mais nada
                if (it.type === 'movie' && f[it._id] && f[it._id].y) return;
                aPedir[it._id] = true; pedidas++; naFila.push(it);
            });
            puxar();
        }
        function puxar() {
            while (vivo && activos < 2 && naFila.length) (function (it) {
                activos++;
                FP.addons.meta(it.type, it._id).then(function (m) { lerFichas()[it._id] = resumo(m || {}); },
                    function () { var v = lerFichas()[it._id]; lerFichas()[it._id] = Object.assign({}, v, { t: Date.now(), falhou: true }); })
                    .then(function () {
                        activos--; delete aPedir[it._id]; guardarFichas();
                        var k = cartoes.get(it._id); if (vivo && k) actualizar(k, k.it);
                        puxar();
                    });
            })(naFila.shift());
            if (!vivo) { naFila.forEach(function (it) { delete aPedir[it.id || it._id]; }); naFila = []; }
        }

        // ---------- desenhar ----------
        function caixaVazia(dfp, titulo, texto, rotulo, dfpB, accao) {
            var d = el('div', 'fm-vazio'); d.setAttribute('data-fp', dfp);
            var ic = el('span', 'fm-vazio-ic'); ic.appendChild(FP.line('clock', 34)); d.appendChild(ic);
            d.appendChild(el('h2', null, titulo)); d.appendChild(el('p', null, texto));
            d.appendChild(botao('fm-b', rotulo, null, dfpB, accao));
            return d;
        }
        function por(n) { if (corpo.firstChild !== n || corpo.childNodes.length > 1) corpo.replaceChildren(n); }
        function pintar() {
            if (!vivo) return;
            var lib = FP.store.lib, esperar = lib === null || (!FP.store.libReady && !Object.keys(lib).length);
            var todos = esperar ? [] : guardados(), v = esperar ? [] : mostrados();
            // sem nada guardado, filtros, ordem e «Selecionar» não servem para nada
            cabeca.hidden = !esperar && !todos.length;
            chipB.forEach(function (x) {
                porTexto(x.n, esperar ? '' : String(todos.filter(function (it) { return x.id === 'all' || it.type === x.id; }).length));
                x.b.setAttribute('aria-pressed', filtro === x.id ? 'true' : 'false');
            });
            porTexto(ordemT, FP.t(ORDENS.filter(function (o) { return o[0] === ordem; })[0][1]));
            ordemB.disabled = !todos.length; escolherB.disabled = !v.length;
            escolherB.lastChild.textContent = aEscolher ? FP.t('Concluir') : FP.t('Selecionar');
            escolherB.setAttribute('aria-pressed', aEscolher ? 'true' : 'false');
            todosB.hidden = !aEscolher;
            if (esperar) {
                if (falhou) { por(caixaVazia('mt-error', FP.t('Sem ligação'), FP.t('Não foi possível ler a tua lista.'), FP.t('Tentar de novo'), 'mt-retry', carregar)); return; }
                var esq = el('div', 'fm-grelha'); esq.setAttribute('aria-label', FP.t('A carregar…'));
                for (var i = 0; i < 9; i++) { var o = el('div', 'fm-t is-osso'); o.appendChild(el('span', 'fm-capa')); o.appendChild(el('span', 'fm-nome')); o.appendChild(el('span', 'fm-meta')); esq.appendChild(o); }
                por(esq); return;
            }
            if (aEscolher && !v.length) { modoEscolha(false); return; }
            var novos = new Map();
            v.forEach(function (it) { var k = cartoes.get(it._id) || cartao(it._id); actualizar(k, it); novos.set(it._id, k); });
            cartoes.forEach(function (k, id) { if (!novos.has(id)) k.el.remove(); });
            cartoes = novos;
            if (barraSel) {
                var n = marcados().length;
                porTexto(barraSel.firstChild, n === 1 ? FP.t('1 selecionado') : FP.t('{n} selecionados', { n: n }));
                [].forEach.call(barraSel.querySelectorAll('[data-fp=mt-sel-seen], [data-fp=mt-sel-del]'), function (b) { b.disabled = !n; });
                porTexto(todosB.lastChild, n === v.length ? FP.t('Limpar seleção') : FP.t('Selecionar tudo'));
            }
            if (!todos.length) { por(caixaVazia('mt-empty', FP.t('Guarda para ver mais tarde'), FP.t('Na ficha de um filme ou de uma série, toca em «Mais tarde». Fica aqui até o veres.'), FP.t('Procurar um título'), 'mt-cta', function () { FP.router.go('#/search'); })); return; }
            if (!v.length) { por(caixaVazia('mt-empty-filter', FP.t('Nada com este filtro'), filtro === 'movie' ? FP.t('Não tens filmes guardados.') : FP.t('Não tens séries guardadas.'), FP.t('Limpar filtros'), 'mt-clear', function () { filtro = 'all'; paraEndereco(); pintar(); chipB[0].b.focus(); })); return; }
            var foco = doc.activeElement;
            v.forEach(function (it, i) { var n = cartoes.get(it._id).el; if (grelha.children[i] !== n) grelha.insertBefore(n, grelha.children[i] || null); });
            por(grelha);
            if (foco && foco !== doc.activeElement && grelha.contains(foco)) foco.focus({ preventScroll: true });
            pedirFichas(v);
        }
        function carregar() {
            falhou = false; pintar();
            FP.store.refreshLibrary().then(function () { FP.store.libReady = true; if (vivo) pintar(); }, function () { falhou = true; if (vivo) pintar(); });
        }
        function tecla(e) {
            if (e.key === 'Escape' && aEscolher && !folha && !e.defaultPrevented) { e.preventDefault(); modoEscolha(false); escolherB.focus(); }
        }

        doEndereco(); paraEndereco();
        var largar = FP.on('library', function () { pintar(); });
        doc.addEventListener('keydown', tecla);
        carregar();
        return {
            el: pagina,
            update: function () { doEndereco(); pintar(); return true; },
            destroy: function () {
                vivo = false; largar(); doc.removeEventListener('keydown', tecla); fecharAnular();
                puxar();
                if (folha) folha.fechar(true);
            }
        };
    }
    FP.router.add('library', vista);
})(window);
