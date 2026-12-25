// Barra de cima (cápsula de vidro), barra de baixo do celular, menu e pequenos utilitários de interface (segurar para o menu do Continuar a ver).
(function (w) {
    'use strict';
    var FP = w.FP, el = FP.el, root = document.documentElement;
    var H = w.webkit && w.webkit.messageHandlers && w.webkit.messageHandlers.gfmac;
    function sendMac(cmd) { try { if (H) H.postMessage({ cmd: cmd }); } catch (e) {} }

    // ícones próprios do menu: traço de 1.75px, pontas redondas
    var LINE = {
        home: 'M4 11.2l8-6.7 8 6.7M6 9.6V18a2 2 0 0 0 2 2h2.5v-5.5h3V20H16a2 2 0 0 0 2-2V9.6',
        search: 'M11 4.5a6.5 6.5 0 1 0 0 13 6.5 6.5 0 0 0 0-13zM20 20l-4.2-4.2',
        check: 'M5 12.5l4.5 4.5L19 7.5',
        fs: 'M4 9V6.5A2.5 2.5 0 0 1 6.5 4H9M15 4h2.5A2.5 2.5 0 0 1 20 6.5V9M20 15v2.5a2.5 2.5 0 0 1-2.5 2.5H15M9 20H6.5A2.5 2.5 0 0 1 4 17.5V15',
        settings: 'M4 7h8M18 7h2M4 17h2M12 17h8M15 4.5a2.5 2.5 0 1 1 0 5 2.5 2.5 0 0 1 0-5zM9 14.5a2.5 2.5 0 1 1 0 5 2.5 2.5 0 0 1 0-5z',
        addons: 'M5.8 4h2.4A1.8 1.8 0 0 1 10 5.8v2.4A1.8 1.8 0 0 1 8.2 10H5.8A1.8 1.8 0 0 1 4 8.2V5.8A1.8 1.8 0 0 1 5.8 4zM5.8 14h2.4a1.8 1.8 0 0 1 1.8 1.8v2.4A1.8 1.8 0 0 1 8.2 20H5.8A1.8 1.8 0 0 1 4 18.2v-2.4A1.8 1.8 0 0 1 5.8 14zM15.8 4h2.4A1.8 1.8 0 0 1 20 5.8v2.4a1.8 1.8 0 0 1-1.8 1.8h-2.4A1.8 1.8 0 0 1 14 8.2V5.8A1.8 1.8 0 0 1 15.8 4zM17 14v6M14 17h6',
        refresh: 'M19.5 12a7.5 7.5 0 1 1-2.2-5.3M19.5 4.5v4h-4',
        download: 'M12 4v11M7 11l5 5 5-5M5 20h14',
        clock: 'M12 4.5a7.5 7.5 0 1 0 0 15 7.5 7.5 0 0 0 0-15zM12 8.2V12l2.6 1.6',
        logout: 'M14 4.5h2.5A2.5 2.5 0 0 1 19 7v10a2.5 2.5 0 0 1-2.5 2.5H14M10 8l-4 4 4 4M6 12h9',
        go: 'M9 6l6 6-6 6',
        close: 'M6 6l12 12M18 6L6 18',
        list: 'M8 6h12M8 12h12M8 18h12M4 6h.01M4 12h.01M4 18h.01',
        play: 'M8 5.5l10 6.5-10 6.5z',
        user: 'M12 4.5a3.5 3.5 0 1 0 0 7 3.5 3.5 0 0 0 0-7zM5 20a7 7 0 0 1 14 0',
        keyboard: 'M5 6h14a2 2 0 0 1 2 2v8a2 2 0 0 1-2 2H5a2 2 0 0 1-2-2V8a2 2 0 0 1 2-2zM7 10h.01M11 10h.01M15 10h.01M7 14h10',
        globe: 'M12 4a8 8 0 1 0 0 16 8 8 0 0 0 0-16zM4 12h16M12 4c2.2 2.2 3.2 4.9 3.2 8S14.2 17.8 12 20c-2.2-2.2-3.2-4.9-3.2-8S9.8 6.2 12 4z',
        zoom: 'M11 4a7 7 0 1 0 0 14 7 7 0 0 0 0-14zM20 20l-4-4M11 8v6M8 11h6',
        eye: 'M2.5 12S6 5.5 12 5.5 21.5 12 21.5 12 18 18.5 12 18.5 2.5 12 2.5 12zM12 9.5a2.5 2.5 0 1 0 0 5 2.5 2.5 0 0 0 0-5z',
        gamepad: 'M7 8h10a4 4 0 0 1 4 4v1.5a3 3 0 0 1-5.2 2L14.5 14h-5l-1.3 1.5A3 3 0 0 1 3 13.5V12a4 4 0 0 1 4-4zM8 11v3M6.5 12.5h3M16 11.5h.01M18 13.5h.01',
        subs: 'M5 5h14a2 2 0 0 1 2 2v10a2 2 0 0 1-2 2H5a2 2 0 0 1-2-2V7a2 2 0 0 1 2-2zM7 12h3M13 12h4M7 15.5h6M16 15.5h1',
        size: 'M4 18l4.5-12L13 18M5.7 14h5.6M16 11h4M18 11v7',
        palette: 'M12 4a8 8 0 1 0 0 16c1.4 0 2-1 1.5-2-.6-1.2.2-2.5 1.6-2.5H17a3 3 0 0 0 3-3C20 7.5 16.4 4 12 4zM8 11h.01M11 8h.01M15 9h.01',
        layers: 'M12 4l8 4-8 4-8-4 8-4zM4 12l8 4 8-4M4 16l8 4 8-4',
        outline: 'M6 4h12a2 2 0 0 1 2 2v12a2 2 0 0 1-2 2H6a2 2 0 0 1-2-2V6a2 2 0 0 1 2-2zM9 15l3-6 3 6',
        film: 'M5 4h14a1 1 0 0 1 1 1v14a1 1 0 0 1-1 1H5a1 1 0 0 1-1-1V5a1 1 0 0 1 1-1zM8 4v16M16 4v16M4 9h4M16 9h4M4 15h4M16 15h4',
        audio: 'M4 10v4h3.5L12 18V6L7.5 10H4zM15.5 9a4 4 0 0 1 0 6M18 6.5a8 8 0 0 1 0 11',
        waves: 'M3 12h2M7 8v8M11 5v14M15 8v8M19 10v4',
        seek: 'M5 7l6 5-6 5V7zM13 7l6 5-6 5V7z',
        seekshort: 'M7 7l5 5-5 5M13 7l5 5-5 5',
        bg: 'M12 4a8 8 0 1 0 0 16 8 8 0 0 0 0-16zM10 9l5 3-5 3V9z',
        next: 'M6 6l8 6-8 6V6zM18 6v12',
        timer: 'M12 6a7.5 7.5 0 1 0 0 15 7.5 7.5 0 0 0 0-15zM12 10v4M9.5 3h5M18 6.5l1.2-1.2',
        invite: 'M10 4.5a3.5 3.5 0 1 0 0 7 3.5 3.5 0 0 0 0-7zM3.5 20a6.5 6.5 0 0 1 13 0M19 8v6M16 11h6',
        external: 'M10 5H6.5A2.5 2.5 0 0 0 4 7.5v10A2.5 2.5 0 0 0 6.5 20h10a2.5 2.5 0 0 0 2.5-2.5V14M14 4h6v6M20 4l-9 9'
    };
    FP.line = function (name, size) {
        var ns = 'http://www.w3.org/2000/svg', sv = document.createElementNS(ns, 'svg'), pa = document.createElementNS(ns, 'path');
        sv.setAttribute('viewBox', '0 0 24 24'); sv.setAttribute('aria-hidden', 'true'); if (size) { sv.setAttribute('width', size); sv.setAttribute('height', size); }
        pa.setAttribute('d', LINE[name]); pa.setAttribute('fill', 'none'); pa.setAttribute('stroke', 'currentColor'); pa.setAttribute('stroke-width', '1.75'); pa.setAttribute('stroke-linecap', 'round'); pa.setAttribute('stroke-linejoin', 'round');
        sv.appendChild(pa); return sv;
    };

    FP.longPress = function (node, fn) {
        var timer = null, x = 0, y = 0;
        function cancel() { clearTimeout(timer); timer = null; }
        node.addEventListener('pointerdown', function (e) {
            if (e.button) return; x = e.clientX; y = e.clientY; cancel();
            timer = setTimeout(function () { timer = null; if (navigator.vibrate) try { navigator.vibrate(15); } catch (er) {} fn(); }, 500);
        });
        node.addEventListener('pointermove', function (e) { if (timer && Math.abs(e.clientX - x) + Math.abs(e.clientY - y) > 12) cancel(); });
        ['pointerup', 'pointercancel', 'pointerleave'].forEach(function (ev) { node.addEventListener(ev, cancel); });
        node.addEventListener('contextmenu', function (e) { e.preventDefault(); });
    };

    // menu do Continuar a ver (segurar um cartão)
    FP.continueMenu = function (item, card) {
        var old = document.getElementById('fp-cw-menu'); if (old) old.remove();
        var rootEl = el('div', 'fp-sheet'); rootEl.id = 'fp-cw-menu';
        function close() { rootEl.classList.add('is-closing'); setTimeout(function () { rootEl.remove(); }, 180); }
        rootEl.addEventListener('click', function (e) { if (e.target === rootEl) close(); });
        var c = el('div', 'fp-sheet-card fp-cw-card'); c.setAttribute('role', 'dialog');
        var head = el('div', 'fp-sheet-head'), tt = el('div', 'fp-sheet-titles');
        tt.appendChild(el('div', 'fp-sheet-title', FP.nm({ id: item._id, name: item.name }) || FP.t('Título'))); tt.appendChild(el('div', 'fp-sheet-sub', FP.t('Continuar a ver'))); head.appendChild(tt);
        var x = el('button', 'fp-sheet-close', '✕'); x.type = 'button'; x.setAttribute('aria-label', FP.t('Fechar')); x.addEventListener('click', close); head.appendChild(x); c.appendChild(head);
        var list = el('div', 'fp-sheet-list');
        var rm = el('button', 'fp-sheet-item fp-cw-remove'); rm.type = 'button'; rm.setAttribute('data-fp', 'cw-remove');
        rm.appendChild(el('span', 'fp-sheet-q', FP.t('Remover de Continuar a ver'))); rm.appendChild(el('span', 'fp-sheet-d', FP.t('A linha do tempo volta para o início.')));
        rm.addEventListener('click', function () { FP.store.rewind(item._id).catch(function () {}); close(); });
        list.appendChild(rm);
        var cancel = el('button', 'fp-sheet-item fp-cw-cancel'); cancel.type = 'button'; cancel.appendChild(el('span', 'fp-sheet-q', FP.t('Cancelar'))); cancel.addEventListener('click', close); list.appendChild(cancel);
        c.appendChild(list); rootEl.appendChild(c); document.body.appendChild(rootEl);
    };

    // ---------- barra de cima ----------
    // ícone do ecrã inteiro (traço próprio, 24x24)
    function icon(name, size) {
        var s = document.createElementNS('http://www.w3.org/2000/svg', 'svg');
        s.setAttribute('viewBox', '0 0 24 24'); s.setAttribute('width', size); s.setAttribute('height', size); s.setAttribute('aria-hidden', 'true');
        s.innerHTML = '<path d="M4 9V4h5M15 4h5v5M20 15v5h-5M9 20H4v-5" fill="none" stroke="currentColor" stroke-width="2" stroke-linecap="round" stroke-linejoin="round"/>'; return s;
    }
    // "Atualizar" do menu: apaga as cópias guardadas, revalida o essencial e recarrega
    FP.update = function () {
        if (w.__fpUpdating) return;
        w.__fpUpdating = true;
        try {
            var N = (w.FramePlayNative || w.GabiFlixNative);
            // apps com o aviso desenhado pela página (ui/js/aviso.js): depois de recarregar, a resposta aparece lá, mesmo que a versão tenha sido adiada
            if (N && typeof N.updateCheck === 'function') sessionStorage.setItem('fp.upd.manual', '1');
            else if (N && typeof N.checkUpdate === 'function' && /GabiFlixApp\//.test(navigator.userAgent) && (!/GabiFlixApp\/mac/.test(navigator.userAgent) || FP.win)) N.checkUpdate();
        } catch (e) {}
        var o = el('div', 'fp-updating'); o.setAttribute('role', 'status');
        var box = el('div', 'fp-updating-box'); box.appendChild(el('span', 'fp-updating-spin')); box.appendChild(el('span', null, FP.t('A atualizar o FramePlay…'))); o.appendChild(box); document.body.appendChild(o);
        var tasks = [];
        if ('serviceWorker' in navigator) tasks.push(navigator.serviceWorker.getRegistrations().then(function (r) { return Promise.all(r.map(function (x) { return x.unregister(); })); }).catch(function () {}));
        if (w.caches && caches.keys) tasks.push(caches.keys().then(function (k) { return Promise.all(k.map(function (x) { return caches.delete(x); })); }).catch(function () {}));
        ['index.html', '../index.html'].forEach(function (f) { tasks.push(fetch(f, { cache: 'no-cache' }).catch(function () {})); });
        var done = false;
        function go() { if (done) return; done = true; location.replace(location.pathname + '?u=' + Date.now() + location.hash); }
        Promise.all(tasks).then(go, go);
        setTimeout(go, 8000);
    };
    var top, nfTitle, titleEl, logoBox, backBtn, menuPop, bnav, searchBar, homeBtn, svcSlot, svcNode = null;
    // Mac: "Pesquisar" no cabeçalho do Início vira o próprio campo (o mesmo FP.searchInput e o mesmo motor de v-search.js); inline = campo ativo no cabeçalho
    var inline = false, inlineSearched = false, inlineTimer = 0;
    // os ícones da barra de navegação são os de traço do menu; o separador escolhido fica com o traço mais grosso
    var NAV = { home: 'home', search: 'search', clock: 'clock', gear: 'settings' };
    function setIcon(a, n, on, size) {
        var cur = a.querySelector('svg');
        if (!cur) { cur = FP.line(NAV[n], size); a.insertBefore(cur, a.firstChild); }
        cur.firstChild.setAttribute('stroke-width', on ? '2.1' : '1.75');
    }
    function applySvc() {
        if (!svcSlot) return;
        svcSlot.replaceChildren(); if (svcNode) { svcSlot.appendChild(svcNode); }
        svcSlot.hidden = !svcNode;
    }
    // página de um serviço (Mac): o logótipo (ou o nome) do serviço vai para o topo; null tira-o
    FP.topSvc = function (node) { svcNode = node || null; applySvc(); };
    function build() {
        top = el('nav', 'fp-top'); top.hidden = true;
        logoBox = el('div', 'fp-logo');
        var img = el('img', 'fp-logo-img'); if (FP.app !== 'mac') { img.src = '../images/symbol.png'; img.alt = ''; img.width = 35; img.height = 35; img.style.opacity = 1; }   // Mac: sem o cubo antigo (o nome «Frame»+«Play» está no botão do Início)
        titleEl = el('span', 'fp-logo-title', FP.t('Início'));
        // o nome «Frame»+«Play» do Início (mesmas classes, v-inicio.js/inicio.css): só aparece no topo compacto do telemóvel (aspeto.css), no lugar do cubo
        var wm = el('span', 'fp-ini-wm fp-logo-wm'); wm.setAttribute('aria-hidden', 'true'); wm.setAttribute('translate', 'no'); wm.appendChild(el('span', 'fp-ini-wm-a', 'Frame')); wm.appendChild(el('span', 'fp-ini-wm-b', 'Play'));
        logoBox.appendChild(img); logoBox.appendChild(wm); logoBox.appendChild(titleEl);
        backBtn = el('button', 'fp-top-btn fp-top-back'); backBtn.type = 'button'; backBtn.setAttribute('aria-label', FP.t('Voltar')); backBtn.appendChild(FP.svg(FP.ICON.back, 24)); // sem rede, «voltar» na raiz das transferências não tem para onde ir senão a «Quem está a ver?» (tudo o resto volta para aqui)
        backBtn.addEventListener('click', function () { if (FP.offline && location.hash === '#/transferencias') FP.router.go('#/perfis'); else FP.router.back(); });
        (function () { var ns = 'http://www.w3.org/2000/svg', sv = document.createElementNS(ns, 'svg'), pa = document.createElementNS(ns, 'path'); sv.setAttribute('viewBox', '0 0 512 512'); sv.setAttribute('class', 'fp-nf-back'); sv.setAttribute('aria-hidden', 'true'); pa.setAttribute('d', 'M328 112 184 255.999l144 144'); pa.setAttribute('fill', 'none'); pa.setAttribute('stroke', 'currentColor'); pa.setAttribute('stroke-width', '48'); pa.setAttribute('stroke-linecap', 'round'); pa.setAttribute('stroke-linejoin', 'round'); sv.appendChild(pa); backBtn.appendChild(sv); })();
        nfTitle = el('h2', 'fp-nf-title', FP.t('Página não encontrada!')); nfTitle.hidden = true;
        searchBar = el('div', 'fp-search-bar');
        var sin = el('input', 'fp-search-input'); sin.type = 'text'; sin.setAttribute('autocomplete', 'off'); sin.setAttribute('autocorrect', 'off'); sin.spellcheck = false; sin.placeholder = FP.t('Pesquisa ou cola o link'); sin.setAttribute('aria-label', FP.t('Pesquisar')); sin.setAttribute('data-fp', 'search-input');
        sin.addEventListener('keydown', function (e) { if (e.key === 'Enter') { e.preventDefault(); FP.searchGo(sin.value); } });
        if (FP.app === 'mac') searchBar.appendChild(FP.line('search', 18));   // Mac: o ícone do campo largo (o mesmo do Início)
        searchBar.appendChild(sin); FP.searchInput = sin;
        if (FP.app === 'mac') { sin.setAttribute('aria-keyshortcuts', FP.aria('Meta+F')); var kf = el('kbd', 'fp-kbd fp-search-kbd', FP.kbd('\u2318F')); kf.setAttribute('aria-hidden', 'true'); searchBar.appendChild(kf); }   // Mac: a dica do atalho (some ao focar ou escrever; css/mac.css)
        var space = el('div', 'fp-top-space');
        var fs = el('button', 'fp-top-btn fp-top-fs'); fs.type = 'button'; fs.setAttribute('aria-label', FP.t('Ecrã inteiro')); fs.title = FP.t('Ecrã inteiro'); fs.appendChild(icon('fs', 24)); fs.addEventListener('click', function () { if (FP.app === 'mac') sendMac('fullscreen'); else try { if (document.fullscreenElement) document.exitFullscreen(); else document.documentElement.requestFullscreen(); } catch (e) {} });
        var menu = el('button', 'fp-top-btn fp-top-menu'); menu.type = 'button'; menu.setAttribute('aria-label', FP.t('Menu')); menu.setAttribute('aria-expanded', 'false'); menu.appendChild(el('i', 'fp-burger'));
        menuPop = el('div', 'fp-menu'); menuPop.hidden = true; menuPop.setAttribute('role', 'menu');
        function closeMenu() { top.classList.remove('is-menu-open'); menuPop.hidden = true; menu.setAttribute('aria-expanded', 'false'); menu.classList.remove('is-open'); document.removeEventListener('click', away, true); document.removeEventListener('keydown', onKey, true); }
        // toque/clique fora fecha o menu sem accionar o que estava por baixo
        function away(e) { if (!menuPop.contains(e.target) && !menu.contains(e.target)) { e.preventDefault(); e.stopPropagation(); closeMenu(); } }
        function onKey(e) { if (e.key === 'Escape') { e.preventDefault(); e.stopPropagation(); closeMenu(); try { menu.focus(); } catch (er) {} } }
        FP.closeMenu = function () { if (menuPop.hidden) return false; closeMenu(); return true; };
        w.addEventListener('hashchange', closeMenu);
        menu.addEventListener('click', function (e) {
            if (!menuPop.hidden) { closeMenu(); return; }
            FP.menuV(menuPop, closeMenu);
            top.classList.add('is-menu-open'); menuPop.hidden = false; menu.setAttribute('aria-expanded', 'true'); menu.classList.add('is-open'); document.addEventListener('click', away, true); document.addEventListener('keydown', onKey, true);
            if (e.detail === 0) { var f = menuPop.querySelector('[role=menuitem]'); if (f) f.focus(); }
        });
        // Mac: sem barra lateral; o cubo da app fica no topo, à esquerda (leva ao Início), e na página de um serviço o logótipo dele vem a seguir, depois de um separador
        homeBtn = el('button', 'fp-top-home'); homeBtn.type = 'button'; homeBtn.setAttribute('aria-label', FP.t('Início')); homeBtn.title = FP.t('Início'); homeBtn.setAttribute('data-fp', 'top-home'); homeBtn.hidden = true;
        // Mac: o nome «Frame»+«Play» (as mesmas classes do Início) no lugar do cubo antigo; leva ao Início
        var hw = el('span', 'fp-ini-wm fp-top-wm'); hw.setAttribute('aria-hidden', 'true'); hw.setAttribute('translate', 'no'); hw.appendChild(el('span', 'fp-ini-wm-a', 'Frame')); hw.appendChild(el('span', 'fp-ini-wm-b', 'Play')); homeBtn.appendChild(hw);
        homeBtn.addEventListener('click', function () { if (location.hash === '#/' || location.hash === '' || location.hash === '#') { try { w.scrollTo(0, 0); } catch (e) {} } else FP.router.go('#/'); });
        svcSlot = el('span', 'fp-top-svc'); svcSlot.hidden = true; applySvc();
        top.appendChild(backBtn); top.appendChild(nfTitle); top.appendChild(homeBtn); top.appendChild(logoBox); top.appendChild(svcSlot); top.appendChild(searchBar); top.appendChild(space); if (FP.app === 'mac' || (!FP.app && !FP.phone())) top.appendChild(fs); top.appendChild(menu); top.appendChild(menuPop);
        // Início do Mac: o cabeçalho diz "Pesquisar" (abre a pesquisa)
        function openSearch() { if (FP.app === 'mac') enterInline(); else FP.router.go('#/search'); }
        logoBox.addEventListener('click', function () { if (logoBox.classList.contains('is-search')) openSearch(); });
        logoBox.addEventListener('keydown', function (e) { if ((e.key === 'Enter' || e.key === ' ') && logoBox.classList.contains('is-search')) { e.preventDefault(); openSearch(); } });
        function setInline(on) { inline = on; if (on) root.setAttribute('data-fp-inline', '1'); else { root.removeAttribute('data-fp-inline'); inlineSearched = false; clearTimeout(inlineTimer); } }
        function enterInline() { if (!inline) { setInline(true); sin.value = ''; } try { sin.focus(); } catch (er) {} }
        // sair: o campo esvazia e volta a dizer "Pesquisar"; se já estava nos resultados, volta ao Início (sem nova entrada no histórico)
        function exitInline() {
            if (!inline) return; var onSearch = /^#\/search(\?|$)/.test(location.hash);
            setInline(false); sin.value = ''; try { sin.blur(); } catch (er) {}
            if (onSearch) { root.setAttribute('data-fp-leaving', '1'); location.replace('#/'); }   // o campo some já (sem um quadro da pílula centrada até a rota mudar)
        }
        function liveGo() {
            if (!inline) return; var v = sin.value, h = '#/search' + (v.trim() ? '?' + new URLSearchParams({ search: v }).toString() : '');
            if (/^#\/search(\?|$)/.test(location.hash)) { if (location.hash !== h) { history.replaceState(history.state, '', h); FP.router.refresh(); } }
            else if (v.trim()) location.hash = h;
        }
        sin.addEventListener('input', function (e) { if (!inline || e.isComposing) return; clearTimeout(inlineTimer); inlineTimer = setTimeout(liveGo, 220); });
        sin.addEventListener('compositionend', function () { if (inline) { clearTimeout(inlineTimer); inlineTimer = setTimeout(liveGo, 220); } });
        sin.addEventListener('blur', function () { if (inline && !sin.value) setTimeout(function () { if (inline && !sin.value && document.activeElement !== sin) exitInline(); }, 0); });
        // Esc (tecla real ou o que o Voltar da app dispara): sai do campo antes de tudo o resto
        document.addEventListener('keydown', function (e) { if (e.key === 'Escape' && inline) { e.preventDefault(); e.stopPropagation(); exitInline(); } }, true);
        FP._inlineRoute = function (route) {
            if (!inline) return;
            if (route === 'search') inlineSearched = true;
            else if (!(route === 'home' && !inlineSearched)) setInline(false);
        };
        // arrastar a janela do Mac pelo cabeçalho; duplo clique = zoom
        document.addEventListener('mousedown', function (e) {
            if (e.button !== 0 || !H || !(top.contains(e.target) || e.target.closest('.fp-vd-top')) || e.target.closest('button,a,input,label,[role=button],[role=tab]')) return;   // a faixa de cima arrasta a janela (também a dos separadores do serviço)
            sendMac(e.detail >= 2 ? 'zoom' : 'drag');
        }, true);

        bnav = el('nav', 'fp-bnav'); bnav.hidden = true; bnav.setAttribute('aria-label', FP.t('Navegação'));
        [['home', FP.t('Início'), '#/'], ['clock', FP.t('Mais tarde'), '#/library'], ['search', FP.t('Pesquisar'), '#/search']].forEach(function (t) {
            var a = el('a', 'fp-tab' + (t[2] === '#/' ? ' selected' : '')); a.href = t[2]; a.setAttribute('data-fp', 'tab-' + t[0]);
            a.appendChild(FP.line(NAV[t[0]])); a.appendChild(el('span', 'fp-tab-label', t[1]));
            a.addEventListener('click', function (e) { e.preventDefault(); FP.router.go(t[2]); });
            bnav.appendChild(a);
        });
        var side = el('div', 'fp-side'); side.hidden = true;
        if (!FP.app) {
            // navegador: barra vertical só com ícones (Início, Mais tarde, Pesquisar, Definições)
            side.className = 'fp-side fp-side-web'; side.setAttribute('aria-label', FP.t('Navegação'));
            [['home', FP.t('Início'), '#/'], ['clock', FP.t('Mais tarde'), '#/library'], ['search', FP.t('Pesquisar'), '#/search'], ['gear', FP.t('Definições'), '#/settings']].forEach(function (t) {
                var a = el('a', 'fp-side-link' + (t[2] === '#/' ? ' selected' : '')); a.href = t[2]; a.title = t[1]; a.setAttribute('data-fp', 'side-' + t[0]); a.tabIndex = -1;
                a.appendChild(FP.line(NAV[t[0]], 30.8));
                a.addEventListener('click', function (e) { e.preventDefault(); FP.router.go(t[2]); });
                a.classList.toggle('selected', false); side.appendChild(a);
            });
        }   // Mac: já não há barra lateral (o cubo e a navegação estão no topo e no menu)
        document.body.insertBefore(top, document.body.firstChild); document.body.appendChild(bnav); document.body.appendChild(side);
        FP._side = side;
    }
    // troca de língua: deita fora a barra, o menu e a navegação (ficam com os textos antigos) para o próximo FP.shell os refazer
    FP.shellReset = function () { if (!top) return; try { top.remove(); bnav.remove(); FP._side.remove(); } catch (e) {} top = null; };
    // chamado pelo router a cada rota
    FP.shell = function (route, signedIn) {
        if (!top) build();
        root.removeAttribute('data-fp-leaving');
        top.hidden = route === 'login' || route === 'perfis';
        var nf = route === 'notfound'; top.classList.toggle('is-nf', nf); nfTitle.hidden = !nf;
        var home = route === 'home' || route === '' || route === 'servico';
        var mac = !FP.phone();
        root.setAttribute('data-fp-route', route || 'home');
        top.classList.toggle('is-home', home);
        top.classList.toggle('is-detail', route === 'detail');
        var cfg = route === 'settings', lib = route === 'library', srch = route === 'search', adn = route === 'addons', dl = route === 'transferencias', trl = route === 'trailers';
        if (trl && !mac) top.hidden = true;   // telemóvel: os trailers ocupam o ecrã todo (sai-se pela barra de baixo ou com «Voltar»)
        var wideApp = FP.app === 'mac' || (FP.app === 'android' && mac);   // Mac e tablet Android: o mesmo topo (voltar + nome «FramePlay» que leva ao Início); a barra lateral do tablet não tem ligações
        backBtn.hidden = home || (wideApp ? false : ((cfg && mac) || lib || srch || adn || trl));   // Mac: a seta de voltar em todas as páginas internas, como o topo compacto do telemóvel
        logoBox.hidden = !(home || cfg || lib || srch || adn || dl || trl) || (FP.app === 'mac' && mac && route === 'servico');
        var showHome = wideApp && route !== 'login' && route !== 'perfis';
        homeBtn.hidden = !showHome; svcSlot.hidden = !(svcNode && route === 'servico');
        if (route !== 'servico' && svcNode) { svcNode = null; applySvc(); }
        if (FP._inlineRoute) FP._inlineRoute(route === '' ? 'home' : route);
        var isSearch = (home && mac && route !== 'servico' && !!FP.app) || (srch && inline && FP.app === 'mac');
        logoBox.classList.toggle('is-search', isSearch);
        titleEl.hidden = route === 'servico' || (srch && !isSearch);
        if (isSearch) { logoBox.setAttribute('role', 'button'); logoBox.tabIndex = 0; logoBox.setAttribute('aria-label', FP.t('Pesquisar')); titleEl.textContent = FP.t('Pesquisar'); }
        else { logoBox.removeAttribute('role'); logoBox.removeAttribute('tabindex'); logoBox.removeAttribute('aria-label'); titleEl.textContent = cfg ? FP.t('Definições') : lib ? FP.t('Mais tarde') : adn ? 'Addons' : trl ? 'Trailers' : dl ? FP.t('Transferências') : FP.t('Início'); }
        // sem rede só há as transferências e os perfis: separadores que voltariam ao mesmo sítio não se mostram
        bnav.hidden = route === 'login' || route === 'perfis' || mac || !!FP.offline || !(home || lib || srch || adn || trl || route === 'transferencias');
        // Pesquisar e Mais tarde: o Tab vai do campo/lista aos filtros e aos cartões (os botões do cabeçalho e da barra de baixo não entram na sequência)
        [].forEach.call(document.querySelectorAll('.fp-top-btn, .fp-tab'), function (b) { if (lib || srch || adn) b.tabIndex = -1; else b.removeAttribute('tabindex'); });
        var cur = route === 'transferencias' || adn || trl ? '' : lib ? 'clock' : srch ? 'search' : 'home';
        [].forEach.call(bnav.querySelectorAll('.fp-tab'), function (a) { var n = a.getAttribute('data-fp').slice(4), on = n === cur; a.classList.toggle('selected', on); setIcon(a, n, on, 23.8); });
        FP._side.hidden = route === 'login' || route === 'perfis' || nf || !mac || !!FP.app;
        var scur = adn ? '' : cfg ? 'gear' : lib ? 'clock' : srch ? 'search' : 'home';
        [].forEach.call(FP._side.querySelectorAll('.fp-side-link'), function (a) { var n = a.getAttribute('data-fp').slice(5), on = n === scur; a.classList.toggle('selected', on); setIcon(a, n, on, 30.8); });
    };
})(window);
