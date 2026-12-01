// Barra de cima (cápsula de vidro), barra de baixo do celular, menu e pequenos utilitários de interface (segurar para o menu do Continuar a ver).
(function (w) {
    'use strict';
    var FP = w.FP, el = FP.el, root = document.documentElement;
    var H = w.webkit && w.webkit.messageHandlers && w.webkit.messageHandlers.gfmac;
    function sendMac(cmd) { try { if (H) H.postMessage({ cmd: cmd }); } catch (e) {} }

    // ecrãs que ainda não existem na UI própria abrem na app atual (só nesta sessão; ao reabrir a app volta a UI própria)
    FP.handoff = function (hash) { try { sessionStorage.setItem('fp-ui-skip', '1'); } catch (e) {} location.href = '../' + hash; };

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
        tt.appendChild(el('div', 'fp-sheet-title', item.name || 'Título')); tt.appendChild(el('div', 'fp-sheet-sub', 'Continuar a ver')); head.appendChild(tt);
        var x = el('button', 'fp-sheet-close', '✕'); x.type = 'button'; x.setAttribute('aria-label', 'Fechar'); x.addEventListener('click', close); head.appendChild(x); c.appendChild(head);
        var list = el('div', 'fp-sheet-list');
        var rm = el('button', 'fp-sheet-item fp-cw-remove'); rm.type = 'button'; rm.setAttribute('data-fp', 'cw-remove');
        rm.appendChild(el('span', 'fp-sheet-q', 'Remover de Continuar a ver')); rm.appendChild(el('span', 'fp-sheet-d', 'A linha do tempo volta para o início.'));
        rm.addEventListener('click', function () { FP.store.rewind(item._id).catch(function () {}); close(); });
        list.appendChild(rm);
        var cancel = el('button', 'fp-sheet-item fp-cw-cancel'); cancel.type = 'button'; cancel.appendChild(el('span', 'fp-sheet-q', 'Cancelar')); cancel.addEventListener('click', close); list.appendChild(cancel);
        c.appendChild(list); rootEl.appendChild(c); document.body.appendChild(rootEl);
    };

    // ---------- barra de cima ----------
    // ícones de 512x512 (Ionicons, MIT)
    var ICON_SVG = {
        home: '<path d="M260.393 99a7.98 7.98 0 0 0-5.55-2.25c-2.072 0-4.063.81-5.55 2.25L64.49 275.49a8 8 0 0 0-1.851 2.64c-.429 1-.651 2.07-.649 3.17V447a32.13 32.13 0 0 0 9.41 22.68 32.1 32.1 0 0 0 22.691 9.42h96.501c4.27 0 8.366-1.71 11.385-4.73a16.07 16.07 0 0 0 4.715-11.38V326.5a8.07 8.07 0 0 1 2.35-5.66 8.07 8.07 0 0 1 5.651-2.34h80.301c2.12.01 4.151.85 5.65 2.34a8.07 8.07 0 0 1 2.35 5.66v136.49c-.002 2.13.412 4.22 1.22 6.16a15.9 15.9 0 0 0 3.49 5.23 15.9 15.9 0 0 0 5.226 3.5c1.954.81 4.049 1.22 6.164 1.22H415.5c8.5-.01 16.66-3.39 22.68-9.42 6.02-6.02 9.4-14.18 9.41-22.68V281.3c0-1.1-.22-2.17-.64-3.17a7.9 7.9 0 0 0-1.86-2.64z" fill="currentColor"/>',
        clock: '<path d="M256 64C150 64 64 150 64 256s86 192 192 192 192-86 192-192S362 64 256 64Z" fill="none" stroke="currentColor" stroke-miterlimit="10" stroke-width="32"/><path d="M256 128v144h96" fill="none" stroke="currentColor" stroke-linecap="round" stroke-linejoin="round" stroke-width="32"/>',
        search: '<path d="M221.095 64A156.94 156.94 0 0 0 115.7 104.71a156.97 156.97 0 0 0-50.755 100.94 157 157 0 0 0 30.177 108.88 157.02 157.02 0 0 0 95.476 60.41c38.22 7.58 77.897.69 111.315-19.36a156.943 156.943 0 0 0 61.152-201.75 157 157 0 0 0-81.841-77.89A156.9 156.9 0 0 0 221.095 64Z" fill="none" stroke="currentColor" stroke-miterlimit="10" stroke-width="32"/><path d="m338.297 338.3 109.7 109.7" fill="none" stroke="currentColor" stroke-linecap="round" stroke-miterlimit="10" stroke-width="32"/>',
        fs: '<path d="M4 9V4h5M15 4h5v5M20 15v5h-5M9 20H4v-5" fill="none" stroke="currentColor" stroke-width="2" stroke-linecap="round" stroke-linejoin="round"/>'
    };
    function icon(name, size) {
        var s = document.createElementNS('http://www.w3.org/2000/svg', 'svg');
        s.setAttribute('viewBox', name === 'fs' ? '0 0 24 24' : '0 0 512 512'); s.setAttribute('width', size); s.setAttribute('height', size); s.setAttribute('aria-hidden', 'true');
        s.innerHTML = ICON_SVG[name]; return s;
    }
    var top, titleEl, logoBox, backBtn, menuPop, bnav;
    function build() {
        top = el('nav', 'fp-top'); top.hidden = true;
        logoBox = el('div', 'fp-logo');
        var img = el('img', 'fp-logo-img'); img.src = '../images/symbol.png'; img.alt = ''; img.width = 35; img.height = 35; img.style.opacity = 1;
        titleEl = el('span', 'fp-logo-title', 'Início');
        logoBox.appendChild(img); logoBox.appendChild(titleEl);
        backBtn = el('button', 'fp-top-btn fp-top-back'); backBtn.type = 'button'; backBtn.setAttribute('aria-label', 'Voltar'); backBtn.appendChild(FP.svg(FP.ICON.back, 24)); backBtn.addEventListener('click', FP.router.back);
        var space = el('div', 'fp-top-space');
        var fs = el('button', 'fp-top-btn fp-top-fs'); fs.type = 'button'; fs.setAttribute('aria-label', 'Ecrã inteiro'); fs.title = 'Ecrã inteiro'; fs.appendChild(icon('fs', 24)); fs.addEventListener('click', function () { sendMac('fullscreen'); });
        var menu = el('button', 'fp-top-btn fp-top-menu'); menu.type = 'button'; menu.setAttribute('aria-label', 'Menu'); menu.setAttribute('aria-expanded', 'false'); menu.appendChild(el('i', 'fp-burger'));
        menuPop = el('div', 'fp-menu'); menuPop.hidden = true; menuPop.setAttribute('role', 'menu');
        menuPop.appendChild(el('div', 'fp-menu-mail'));
        function item(label, fn, attr) { var b = el('button', 'fp-menu-item', label); b.type = 'button'; b.setAttribute('role', 'menuitem'); if (attr) b.setAttribute('data-fp', attr); b.addEventListener('click', function () { close(); fn(); }); menuPop.appendChild(b); }
        item('Mais Tarde', function () { FP.handoff('#/library'); }, 'menu-library');
        item('Definições', function () { FP.handoff('#/settings'); }, 'menu-settings');
        item('Addons', function () { FP.handoff('#/addons'); }, 'menu-addons');
        item('Terminar sessão', function () { FP.api.logout(); FP.store.lib = null; FP.store.addons = null; FP.router.go('#/login'); }, 'logout');
        item('Voltar à versão anterior', function () { FP.ls.del('fp-ui'); location.replace('../'); }, 'menu-old');
        function close() { menuPop.hidden = true; menu.setAttribute('aria-expanded', 'false'); document.removeEventListener('click', away, true); }
        function away(e) { if (!menuPop.contains(e.target) && !menu.contains(e.target)) close(); }
        menu.addEventListener('click', function () {
            if (!menuPop.hidden) { close(); return; }
            menuPop.firstChild.textContent = FP.api.email() || 'Conta'; menuPop.hidden = false; menu.setAttribute('aria-expanded', 'true'); document.addEventListener('click', away, true);
        });
        top.appendChild(backBtn); top.appendChild(logoBox); top.appendChild(space); if (FP.app === 'mac') top.appendChild(fs); top.appendChild(menu); top.appendChild(menuPop);
        // Início do Mac: o cabeçalho diz "Pesquisar" (abre a pesquisa)
        logoBox.addEventListener('click', function () { if (logoBox.classList.contains('is-search')) FP.handoff('#/search'); });
        logoBox.addEventListener('keydown', function (e) { if ((e.key === 'Enter' || e.key === ' ') && logoBox.classList.contains('is-search')) { e.preventDefault(); FP.handoff('#/search'); } });
        // arrastar a janela do Mac pelo cabeçalho; duplo clique = zoom
        document.addEventListener('mousedown', function (e) {
            if (e.button !== 0 || !H || !top.contains(e.target) || e.target.closest('button,a,[role=button]')) return;
            sendMac(e.detail >= 2 ? 'zoom' : 'drag');
        }, true);

        bnav = el('nav', 'fp-bnav'); bnav.hidden = true; bnav.setAttribute('aria-label', 'Navegação');
        [['home', 'Início', '#/'], ['clock', 'Mais Tarde', '#/library'], ['search', 'Pesquisar', '#/search']].forEach(function (t) {
            var a = el('a', 'fp-tab' + (t[2] === '#/' ? ' selected' : '')); a.href = t[2]; a.setAttribute('data-fp', 'tab-' + t[0]);
            a.appendChild(icon(t[0], 24)); a.appendChild(el('span', 'fp-tab-label', t[1]));
            if (t[2] !== '#/') a.addEventListener('click', function (e) { e.preventDefault(); FP.handoff(t[2]); });
            bnav.appendChild(a);
        });
        var side = el('div', 'fp-side'); side.hidden = true;
        var sl = el('img', 'fp-side-logo'); sl.src = '../images/symbol.png'; sl.alt = ''; sl.style.opacity = 1; side.appendChild(sl); side.appendChild(el('span', 'fp-side-name', 'FramePlay'));
        side.addEventListener('click', function () { FP.router.go('#/'); });
        document.body.appendChild(top); document.body.appendChild(bnav); document.body.appendChild(side);
        FP._side = side;
    }
    // chamado pelo router a cada rota
    FP.shell = function (route, signedIn) {
        if (!top) build();
        top.hidden = !signedIn || route === 'login';
        var home = route === 'home' || route === '';
        var mac = !FP.phone();
        root.setAttribute('data-fp-route', route || 'home');
        top.classList.toggle('is-home', home);
        top.classList.toggle('is-detail', route === 'detail');
        backBtn.hidden = home && !(false);
        logoBox.hidden = !home;
        logoBox.classList.toggle('is-search', home && mac);
        if (home && mac) { logoBox.setAttribute('role', 'button'); logoBox.tabIndex = 0; logoBox.setAttribute('aria-label', 'Pesquisar'); titleEl.textContent = 'Pesquisar'; }
        else { logoBox.removeAttribute('role'); logoBox.removeAttribute('tabindex'); logoBox.removeAttribute('aria-label'); titleEl.textContent = 'Início'; }
        bnav.hidden = !signedIn || route === 'login' || mac || !(home);
        FP._side.hidden = !signedIn || route === 'login' || !mac;
    };
})(window);
