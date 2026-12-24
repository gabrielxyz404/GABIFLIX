// Moldura das páginas (FP.shell): barra de cima, barra de baixo no telemóvel e navegação lateral no navegador largo.
// Aqui ficam também os ícones (FP.line), a pressão longa (FP.longPress) e as folhas/diálogos partilhados (FP.folha).
(function (w) {
    'use strict';
    var FP = w.FP, el = FP.el, doc = document, raiz = doc.documentElement;

    // ====================== ícones de traço (grelha de 24, pontas redondas) ======================
    var I = {
        home: 'M4 11.2 12 4.5l8 6.7M6 10v9.5h4.2v-5h3.6v5H18V10',
        search: 'M10.8 4.5a6.3 6.3 0 1 0 0 12.6 6.3 6.3 0 0 0 0-12.6zM15.4 15.4 20 20',
        clock: 'M12 3.8a8.2 8.2 0 1 0 0 16.4 8.2 8.2 0 0 0 0-16.4zM12 7.8V12l3 2',
        check: 'M5 12.6 9.4 17 19 7.4',
        fs: 'M4.5 9V4.5H9M15 4.5h4.5V9M19.5 15v4.5H15M9 19.5H4.5V15',
        settings: 'M10.3 4h3.4l.5 2.2 1.9 1.1 2.1-.7 1.7 3-1.6 1.4v2l1.6 1.4-1.7 3-2.1-.7-1.9 1.1-.5 2.2h-3.4l-.5-2.2-1.9-1.1-2.1.7-1.7-3 1.6-1.4v-2L4.1 9.6l1.7-3 2.1.7 1.9-1.1zM12 9.5a2.5 2.5 0 1 0 0 5 2.5 2.5 0 0 0 0-5z',
        addons: 'M4.5 4.5h6v6h-6zM4.5 13.5h6v6h-6zM13.5 13.5h6v6h-6zM16.5 4v7M13 7.5h7',
        refresh: 'M19 12a7 7 0 1 1-2.1-5M19 4.5V8h-3.5',
        download: 'M12 4.5v10M7.5 10.5 12 15l4.5-4.5M5 19.5h14',
        logout: 'M14 4.5H6v15h8M10.5 12H20M16.5 8.5 20 12l-3.5 3.5',
        go: 'M5 12h13M13 6.5l5.5 5.5-5.5 5.5',
        close: 'M6.5 6.5l11 11M17.5 6.5l-11 11',
        list: 'M9 6.5h11M9 12h11M9 17.5h11M4.5 6.5h.01M4.5 12h.01M4.5 17.5h.01',
        play: 'M8 5.5v13l10.5-6.5z',
        user: 'M12 4.5a3.8 3.8 0 1 0 0 7.6 3.8 3.8 0 0 0 0-7.6zM5 19.5c.8-3.3 3.6-5 7-5s6.2 1.7 7 5',
        keyboard: 'M3.5 7h17v10h-17zM7 10.5h.01M10.5 10.5h.01M14 10.5h.01M17 10.5h.01M8 13.8h8',
        globe: 'M12 3.8a8.2 8.2 0 1 0 0 16.4 8.2 8.2 0 0 0 0-16.4zM4 12h16M12 4c2.4 2.2 3.4 5 3.4 8s-1 5.8-3.4 8c-2.4-2.2-3.4-5-3.4-8s1-5.8 3.4-8z',
        zoom: 'M10.8 4.5a6.3 6.3 0 1 0 0 12.6 6.3 6.3 0 0 0 0-12.6zM15.4 15.4 20 20M10.8 8v5.6M8 10.8h5.6',
        eye: 'M3 12s3.2-6 9-6 9 6 9 6-3.2 6-9 6-9-6-9-6zM12 9.4a2.6 2.6 0 1 0 0 5.2 2.6 2.6 0 0 0 0-5.2z',
        gamepad: 'M8 8h8a5 5 0 0 1 4.9 6l-.5 2.4a2 2 0 0 1-3.4 1L15 15.5H9l-2 1.9a2 2 0 0 1-3.4-1L3.1 14A5 5 0 0 1 8 8zM8 10.5v3M6.5 12h3M16 12h.01',
        subs: 'M4 5.5h16v13H4zM7 14.5h4M14 14.5h3M7 11h2.5M12 11h5',
        size: 'M4 18 9 6l5 12M6 14h6M15.5 18l2.3-6 2.2 6M16.2 16.2h3.2',
        palette: 'M12 4a8 8 0 1 0 0 16c1.3 0 1.8-.8 1.8-1.6 0-1.2-1-1.4-1-2.4 0-.8.7-1.5 1.6-1.5H17a3 3 0 0 0 3-3c0-4.100-3.600-7.500-8-7.500zM7.5 11h.01M10 7.8h.01M14.5 7.8h.01',
        layers: 'M12 4.5 20 9l-8 4.5L4 9zM4 13.5 12 18l8-4.5',
        outline: 'M5 5h14v14H5zM9 9h6v6H9z',
        film: 'M4 5h16v14H4zM8 5v14M16 5v14M4 9.5h4M4 14.5h4M16 9.5h4M16 14.5h4',
        audio: 'M4.5 9.5H8l4.5-4v13l-4.5-4H4.5zM16 9a4.5 4.5 0 0 1 0 6M18.5 6.5a8 8 0 0 1 0 11',
        waves: 'M4 10v4M8 6.5v11M12 9v6M16 4.5v15M20 10v4',
        seek: 'M12 5a7 7 0 1 1-6.6 4.7M5 4.5v5h5',
        seekshort: 'M12 5a7 7 0 1 0 6.6 4.7M19 4.5v5h-5',
        bg: 'M4 5h16v14H4zM6.5 13.5h11v3h-11z',
        next: 'M6 5.5v13l9-6.5zM18 5.5v13',
        timer: 'M12 6.5a7 7 0 1 0 0 14 7 7 0 0 0 0-14zM12 10v3.5M9.5 3.5h5',
        external: 'M13.5 5H19v5.5M19 5l-8 8M18 14v5H5V6h5',
        menu: 'M4.5 7h15M4.5 12h15M4.5 17h10',
        back: 'M14.5 5.5 8 12l6.5 6.5',
        plus: 'M12 5.5v13M5.5 12h13',
        up: 'M6.5 14.5 12 9l5.5 5.5',
        down: 'M6.5 9.5 12 15l5.5-5.5',
        trash: 'M5 7h14M9.5 7V4.5h5V7M7 7l.8 12.5h8.4L17 7M10 10.5V16M14 10.5V16',
        sliders: 'M4 8h10M18 8h2M16 6v4M4 16h3M11 16h9M9 14v4',
        lock: 'M6.5 10.5h11v9h-11zM8.5 10.5V8a3.5 3.5 0 0 1 7 0v2.5',
        select: 'M4.5 4.5h15v15h-15zM8 12.3l2.8 2.8L16 9.5',
        sort: 'M7 5v14M4 16l3 3 3-3M13 7h7M13 12h5M13 17h3',
        more: 'M12 6h.01M12 12h.01M12 18h.01',
        pulse: 'M3.5 12h4l2.5-6 4 12 2.5-6h4'
    };
    FP.line = function (nome, tam) {
        var s = FP.svg(I[nome] || I.list, tam || 22, false, nome === 'more' ? 3 : 1.8);
        s.setAttribute('focusable', 'false');
        return s;
    };

    FP.openExternal = function (url) { if (/^https?:\/\//i.test(url || '')) w.open(url, '_blank', 'noopener,noreferrer'); };

    // ====================== pressão longa ======================
    FP.longPress = function (no, fn) {
        var t = 0, x = 0, y = 0;
        function parar() { clearTimeout(t); t = 0; }
        no.addEventListener('pointerdown', function (e) {
            if (e.button > 0) return;
            x = e.clientX; y = e.clientY; parar();
            t = setTimeout(function () { t = 0; fn(e); }, 500);
        });
        no.addEventListener('pointermove', function (e) { if (t && Math.abs(e.clientX - x) + Math.abs(e.clientY - y) > 10) parar(); });
        ['pointerup', 'pointercancel', 'pointerleave'].forEach(function (n) { no.addEventListener(n, parar); });
        no.addEventListener('contextmenu', function (e) { e.preventDefault(); });
        no.style.webkitTouchCallout = 'none'; no.style.webkitUserSelect = 'none'; no.style.userSelect = 'none';
    };

    // ====================== folhas e diálogos ======================
    // FP.folha({ titulo, classe, aoFechar, puxador }) -> { raiz, caixa, fechar }. Fecham com Escape e toque fora, prendem o foco e devolvem-no.
    var abertas = [];
    function focaveis(n) {
        return [].filter.call(n.querySelectorAll('button, [href], input, select, textarea, [tabindex]'), function (x) { return !x.disabled && x.tabIndex >= 0 && x.offsetParent !== null; });
    }
    FP.folha = function (o) {
        o = o || {};
        var antes = doc.activeElement, raizF = el('div', 'fx-veu' + (o.classe ? ' ' + o.classe : '')), caixa = el('div', 'fx-folha'), nascida = Date.now(), aberta = true;
        caixa.setAttribute('role', o.papel || 'dialog'); caixa.setAttribute('aria-modal', 'true'); caixa.tabIndex = -1;
        if (o.titulo) {
            var h = el('h2', 'fx-folha-t', o.titulo); h.id = 'fx-t' + nascida + abertas.length;
            caixa.setAttribute('aria-labelledby', h.id);
        }
        var pux = el('span', 'fx-puxador'); pux.setAttribute('aria-hidden', 'true'); caixa.appendChild(pux);
        if (h) caixa.appendChild(h);
        raizF.appendChild(caixa);
        function tecla(e) {
            if (abertas[abertas.length - 1] !== api) return;
            if (e.key === 'Escape') { e.preventDefault(); e.stopPropagation(); fechar(); return; }
            if (e.key !== 'Tab') return;
            var f = focaveis(caixa), i = f.indexOf(doc.activeElement);
            if (!f.length) { e.preventDefault(); return; }
            if (e.shiftKey && i <= 0) { e.preventDefault(); f[f.length - 1].focus(); }
            else if (!e.shiftKey && (i < 0 || i === f.length - 1)) { e.preventDefault(); f[0].focus(); }
        }
        function fechar(semFoco) {
            if (!aberta) return;
            aberta = false;
            abertas.splice(abertas.indexOf(api), 1);
            doc.removeEventListener('keydown', tecla, true); w.removeEventListener('hashchange', sair);
            raizF.remove();
            if (semFoco !== true && antes && antes.isConnected && antes.focus) antes.focus({ preventScroll: true });
            if (o.aoFechar) o.aoFechar();
        }
        function sair() { fechar(true); }
        var api = { raiz: raizF, caixa: caixa, fechar: fechar };
        abertas.push(api);
        raizF.addEventListener('click', function (e) { if (e.target === raizF && Date.now() - nascida > 300) fechar(); });
        arrastar(caixa, pux, fechar);
        doc.addEventListener('keydown', tecla, true); w.addEventListener('hashchange', sair);
        doc.body.appendChild(raizF);
        setTimeout(function () {
            if (!aberta || caixa.contains(doc.activeElement)) return;
            var f = caixa.querySelector('[data-foco]') || caixa;
            f.focus({ preventScroll: true });
        }, 0);
        return api;
    };
    // arrastar o puxador para baixo fecha (telemóvel)
    function arrastar(caixa, pux, fechar) {
        var y0 = null, dy = 0;
        pux.addEventListener('pointerdown', function (e) { y0 = e.clientY; dy = 0; if (pux.setPointerCapture) try { pux.setPointerCapture(e.pointerId); } catch (er) {} });
        pux.addEventListener('pointermove', function (e) { if (y0 === null) return; dy = Math.max(0, e.clientY - y0); caixa.style.transform = 'translateY(' + dy + 'px)'; });
        function fim() { if (y0 === null) return; y0 = null; if (dy > 60) fechar(); else caixa.style.transform = ''; }
        pux.addEventListener('pointerup', fim); pux.addEventListener('pointercancel', fim);
    }
    FP.arrastar = arrastar;

    FP.continueMenu = function (item) {
        var f = FP.folha({ titulo: FP.nm({ id: item._id, name: item.name }) || FP.t('Continuar a ver'), classe: 'is-curta' });
        function botao(texto, icone, dfp, accao) {
            var b = el('button', 'fx-linha'); b.type = 'button'; b.setAttribute('data-fp', dfp);
            b.appendChild(FP.line(icone)); b.appendChild(el('span', null, texto));
            b.addEventListener('click', function () { f.fechar(); if (accao) accao(); });
            f.caixa.appendChild(b);
            return b;
        }
        botao(FP.t('Remover de Continuar a ver'), 'trash', 'cw-remove', function () { FP.store.rewind(item._id).catch(function () {}); }).setAttribute('data-foco', '');
        botao(FP.t('Cancelar'), 'close', 'cw-cancel');
    };

    // ====================== barras ======================
    var TITULOS = { home: 'Início', settings: 'Definições', library: 'Mais tarde', addons: 'Addons', trailers: 'Trailers', search: 'Pesquisar', sobre: 'Sobre e licenças' };
    var COM_ABAS = { home: 1, library: 1, search: 1, addons: 1, trailers: 1 };
    var SEM_TAB = { library: 1, search: 1, addons: 1 };
    var ABAS = [['home', '#/', 'home', 'Início'], ['clock', '#/library', 'library', 'Mais tarde'], ['search', '#/search', 'search', 'Pesquisar']];
    var LADO = ABAS.concat([['settings', '#/settings', 'settings', 'Definições']]);
    var ui = null, rotaActual = '', comSessao = false, relogio = 0;

    function ponte() { return w.webkit && w.webkit.messageHandlers && w.webkit.messageHandlers.gfmac; }
    function mandar(cmd) { var h = ponte(); if (h) try { h.postMessage({ cmd: cmd }); } catch (e) {} }

    function redondo(cls, rotulo, icone, dfp) {
        var b = el('button', 'fx-red ' + cls); b.type = 'button'; b.setAttribute('aria-label', rotulo); b.title = rotulo; b.setAttribute('data-fp', dfp);
        b.appendChild(FP.line(icone));
        return b;
    }
    function ligacao(cls, dfp, hash, icone, texto) {
        var a = el('button', cls); a.type = 'button'; a.setAttribute('data-fp', dfp);
        a.appendChild(FP.line(icone)); a.appendChild(el('span', null, FP.t(texto)));
        a.addEventListener('click', function () { if (location.hash === hash || (hash === '#/' && !location.hash)) w.scrollTo(0, 0); else FP.router.go(hash); });
        return a;
    }

    // ---------- menu da barra ----------
    function fecharMenu() {
        if (!ui || !ui.menu || ui.menu.hidden) return false;
        ui.menu.hidden = true;
        ui.botaoMenu.setAttribute('aria-expanded', 'false');
        doc.removeEventListener('click', fora, true); doc.removeEventListener('keydown', teclaMenu, true);
        return true;
    }
    function fora(e) { if (ui && !ui.menu.contains(e.target) && !ui.botaoMenu.contains(e.target)) { e.preventDefault(); e.stopPropagation(); fecharMenu(); } }
    function teclaMenu(e) { if (e.key === 'Escape') { e.preventDefault(); e.stopPropagation(); fecharMenu(); } }
    function abrirMenu() {
        if (fecharMenu()) return;
        FP.menuV(ui.menu, fecharMenu);
        ui.menu.hidden = false;
        ui.botaoMenu.setAttribute('aria-expanded', 'true');
        doc.addEventListener('click', fora, true); doc.addEventListener('keydown', teclaMenu, true);
    }
    FP.closeMenu = fecharMenu;
    w.addEventListener('hashchange', fecharMenu);

    // ---------- pesquisa ----------
    function termo() { var q = location.hash.indexOf('?'); return q < 0 ? '' : new URLSearchParams(location.hash.slice(q + 1)).get('search') || ''; }
    function naPesquisa() { return /^#\/search(\?|$)/.test(location.hash); }
    // Mac: procura enquanto se escreve; já na pesquisa troca o endereço sem encher o histórico
    function procurarAoEscrever(texto) {
        var h = '#/search' + (texto ? '?' + new URLSearchParams({ search: texto }).toString() : '');
        if (!naPesquisa()) { if (texto) FP.searchGo(texto); }
        else if (h !== location.hash) location.replace(h);
    }
    function sairDaPesquisa() { clearTimeout(relogio); if (FP.searchInput) { FP.searchInput.value = ''; FP.searchInput.blur(); } if (naPesquisa()) FP.router.go('#/'); }
    function campo(largo) {
        var caixa = el('form', 'fx-procura'); caixa.setAttribute('role', 'search');
        caixa.appendChild(FP.line('search', 18));
        var i = el('input', 'fx-procura-in fp-search-input'); i.type = 'search'; i.placeholder = FP.t('Pesquisar filmes e séries'); i.autocomplete = 'off'; i.spellcheck = false;
        i.setAttribute('aria-label', FP.t('Pesquisar filmes e séries')); i.setAttribute('data-fp', 'search-input'); i.setAttribute('enterkeyhint', 'search');
        caixa.appendChild(i);
        var mac = FP.app === 'mac', escreveu = false;
        if (mac) {
            var k = el('kbd', 'fx-kbd', FP.kbd('\u2318F')); k.setAttribute('aria-hidden', 'true'); caixa.appendChild(k);
            i.setAttribute('aria-keyshortcuts', FP.aria('Meta+F'));
        }
        caixa.addEventListener('submit', function (e) { e.preventDefault(); clearTimeout(relogio); var q = i.value.trim(); if (q) { FP.searchGo(q); if (!largo) i.blur(); } });
        i.addEventListener('keydown', function (e) {
            if (e.key === 'Escape' && mac) { e.preventDefault(); e.stopPropagation(); sairDaPesquisa(); }
        });
        if (mac) {
            i.addEventListener('input', function () { escreveu = true; clearTimeout(relogio); relogio = setTimeout(function () { procurarAoEscrever(i.value.trim()); }, 250); });
            // sair do campo vazio (depois de ter apagado o que se escreveu) fecha a pesquisa
            i.addEventListener('blur', function (e) {
                var para = e.relatedTarget, vista = doc.getElementById('view');
                if (escreveu && !i.value.trim() && naPesquisa() && !(para && vista && vista.contains(para))) sairDaPesquisa();
                escreveu = false;
            });
        }
        FP.searchInput = i;
        return caixa;
    }
    doc.addEventListener('keydown', function (e) {
        if (FP.app !== 'mac' || !(e.metaKey || e.ctrlKey) || e.altKey || String(e.key).toLowerCase() !== 'f' || !FP.searchInput || !FP.searchInput.isConnected) return;
        e.preventDefault(); FP.searchInput.focus(); FP.searchInput.select();
    });

    // ---------- montagem ----------
    function construir() {
        var largo = !FP.phone();
        var u = { largo: largo, topo: el('header', 'fx-topo'), abas: null, lado: null };
        u.topo.setAttribute('data-fp', 'barra');
        u.voltar = redondo('fx-voltar', FP.t('Voltar'), 'back', 'voltar');
        u.voltar.addEventListener('click', function () { FP.router.back(); });
        u.botaoMenu = redondo('fx-botao-menu', FP.t('Menu'), 'menu', 'menu-btn');
        u.botaoMenu.setAttribute('aria-haspopup', 'menu'); u.botaoMenu.setAttribute('aria-expanded', 'false');
        u.botaoMenu.addEventListener('click', abrirMenu);
        u.menu = el('div', 'fp-menu'); u.menu.hidden = true; u.menu.setAttribute('role', 'menu');
        u.titulo = el('h1', 'fx-titulo');
        u.procura = campo(largo);
        u.topo.appendChild(u.voltar);
        if (largo) {
            u.nome = el('button', 'fx-nome'); u.nome.type = 'button'; u.nome.setAttribute('data-fp', 'nome'); u.nome.setAttribute('translate', 'no');
            u.nome.setAttribute('aria-label', 'FramePlay, ' + FP.t('Início'));
            u.nome.appendChild(el('span', null, 'Frame')); u.nome.appendChild(el('b', null, 'Play'));
            u.nome.addEventListener('click', function () { FP.router.go('#/'); });
            // nome e título na mesma linha de base
            var marca = el('div', 'fx-marca'); marca.appendChild(u.nome); marca.appendChild(u.titulo); u.topo.appendChild(marca);
            u.topo.appendChild(u.procura);
            if (FP.app === 'mac' || (!FP.app && doc.fullscreenEnabled)) {
                u.ecra = redondo('fx-ecra', FP.t('Ecrã inteiro'), 'fs', 'ecra-inteiro');
                u.ecra.addEventListener('click', function () {
                    if (FP.app === 'mac') { mandar('fullscreen'); return; }
                    var p = doc.fullscreenElement ? doc.exitFullscreen() : raiz.requestFullscreen();
                    if (p && p.catch) p.catch(function () {});
                });
                u.topo.appendChild(u.ecra);
            }
        } else { u.topo.appendChild(u.titulo); u.topo.appendChild(u.procura); }
        u.topo.appendChild(u.botaoMenu);
        u.topo.appendChild(u.menu);
        // Mac: a barra é a da janela (arrastar e, com duplo clique, ampliar)
        u.topo.addEventListener('mousedown', function (e) {
            if (e.button !== 0 || !ponte() || e.target.closest('button, a, input, form, .fp-menu')) return;
            mandar(e.detail >= 2 ? 'zoom' : 'drag');
        });
        if (!largo) {
            u.abas = el('nav', 'fx-abas'); u.abas.setAttribute('aria-label', FP.t('Navegação'));
            ABAS.forEach(function (a) { var b = ligacao('fx-aba', 'tab-' + a[0], a[1], a[0], a[3]); b._rota = a[2]; u.abas.appendChild(b); });
        } else if (!FP.app) {
            u.lado = el('nav', 'fx-lado'); u.lado.setAttribute('aria-label', FP.t('Navegação'));
            LADO.forEach(function (a) { var b = ligacao('fx-lado-b', 'side-' + a[0], a[1], a[0], a[3]); b._rota = a[2]; u.lado.appendChild(b); });
        }
        var ref = doc.getElementById('view');
        if (u.lado) ref.parentNode.insertBefore(u.lado, ref);
        ref.parentNode.insertBefore(u.topo, ref);
        if (u.abas) ref.parentNode.appendChild(u.abas);
        return u;
    }
    function desfazer() {
        if (!ui) return;
        fecharMenu();
        [ui.topo, ui.abas, ui.lado].forEach(function (n) { if (n) n.remove(); });
        ui = null; FP.searchInput = null;
        raiz.removeAttribute('data-fp-side'); raiz.removeAttribute('data-fp-barra');
    }
    FP.shellReset = desfazer;

    function rolar() { if (ui) ui.topo.classList.toggle('is-solida', (w.scrollY || 0) > 4); }
    w.addEventListener('scroll', rolar, { passive: true });
    w.addEventListener('resize', function () { if (ui && ui.largo === FP.phone()) { desfazer(); FP.shell(rotaActual, comSessao); } });

    FP.shell = function (rota, sessao) {
        rotaActual = rota; comSessao = sessao;
        if (rota === 'login' || rota === 'perfis') { desfazer(); return; }
        if (!ui) ui = construir();
        fecharMenu();
        var largo = ui.largo, inicio = rota === 'home';
        var chave = rota === 'settings' && location.hash.indexOf('#/sobre') === 0 ? 'sobre' : rota;
        // o Início desenha o seu próprio topo
        ui.topo.hidden = inicio;
        ui.topo.setAttribute('data-rota', chave);
        var titulo = rota === 'notfound' ? FP.t('Página não encontrada!') : TITULOS[chave] ? FP.t(TITULOS[chave]) : '';
        ui.titulo.textContent = titulo; ui.titulo.hidden = !titulo;
        ui.voltar.hidden = inicio || (!largo && !!COM_ABAS[rota]);
        var comCampo = largo || rota === 'search';
        ui.procura.hidden = !comCampo;
        if (!largo) ui.titulo.classList.toggle('fx-so-leitor', rota === 'search');
        if (FP.searchInput && doc.activeElement !== FP.searchInput) FP.searchInput.value = rota === 'search' ? termo() : '';
        if (ui.abas) ui.abas.hidden = !COM_ABAS[rota];
        [ui.abas, ui.lado].forEach(function (nav) {
            if (nav) [].forEach.call(nav.children, function (b) {
                var on = b._rota === rota && chave === rota;
                b.classList.toggle('is-on', on);
                if (on) b.setAttribute('aria-current', 'page'); else b.removeAttribute('aria-current');
            });
        });
        // nestas páginas o Tab anda só pelo conteúdo
        [ui.topo, ui.abas, ui.lado].forEach(function (n) {
            if (n) [].forEach.call(n.querySelectorAll('button'), function (b) { if (!ui.menu.contains(b)) b.tabIndex = SEM_TAB[rota] ? -1 : 0; });
        });
        if (ui.lado) raiz.setAttribute('data-fp-side', ''); else raiz.removeAttribute('data-fp-side');
        raiz.setAttribute('data-fp-barra', chave);
        rolar();
    };
})(window);
