// Variantes de desenho do menu ☰ (A "painel com mosaicos", B "lateral"), activas com ?menu=a|b (ou localStorage fp.menuv). Por omissão fica o desenho já aprovado.
(function (w) {
    'use strict';
    var FP = w.FP, el = FP.el;
    var m = /[?&]menu=(a|b|off)\b/.exec(location.search);
    if (m) FP.ls[m[1] === 'off' ? 'del' : 'set']('fp.menuv', m[1]);
    FP.VAR = (FP.ls.get('fp.menuv') || '').replace(/[^ab]/g, '');
    if (FP.VAR) document.documentElement.setAttribute('data-fp-var', FP.VAR);

    function counts() {
        var S = FP.store, c = 0, l = 0;
        try { c = S.continueItems().length; Object.keys(S.lib || {}).forEach(function (k) { if (S.inLibrary(k)) l++; }); } catch (e) {}
        return { c: c, l: l };
    }
    function chip(ic, n, label) { var b = el('span', 'fp-mv-chip'); b.appendChild(FP.line(ic, 14)); b.appendChild(el('b', '', String(n))); b.appendChild(document.createTextNode(' ' + label)); return b; }
    function avatar(si) { var av = el('div', 'fp-menu-avatar'); av.classList.toggle('is-anon', !si); return av; }
    function logout(close, cls) {
        var si = FP.api.signedIn(), b = el('button', cls); b.type = 'button'; b.setAttribute('data-fp', 'logout'); b.setAttribute('role', 'menuitem');
        b.appendChild(FP.line('logout', 16)); b.appendChild(document.createTextNode(si ? 'Terminar sessão' : 'Iniciar sessão'));
        b.addEventListener('click', function () { close(); if (FP.api.signedIn()) { FP.api.logout(); FP.store.lib = null; FP.store.addons = null; } FP.router.go('#/login'); });
        return b;
    }
    function items(close) {
        var l = [];
        if (FP.app === 'mac') l.push({ id: 'menu-library', ic: 'clock', t: 'Mais Tarde', d: 'A tua lista para ver depois', fn: function () { FP.handoff('#/library'); } });
        l.push({ id: 'menu-settings', ic: 'settings', t: 'Definições', d: 'Idioma, legendas e leitor', fn: function () { FP.router.go('#/settings'); } });
        l.push({ id: 'menu-addons', ic: 'addons', t: 'Addons', d: 'Fontes de filmes e séries', fn: function () { FP.handoff('#/addons'); } });
        l.push({ id: 'menu-update', ic: 'refresh', t: 'Atualizar', d: 'Procurar a versão mais recente', fn: function () { FP.update(); } });
        return l;
    }

    FP.menuV = function (V, pop, close) {
        pop.replaceChildren(); pop.className = 'fp-menu fp-mv-' + V;
        var si = FP.api.signedIn(), mail = si ? (FP.api.email() || 'Conta') : 'Utilizador anónimo', n = counts(), list = items(close);
        function go(it) { return function () { close(); it.fn(); }; }
        if (V === 'a') {
            pop.appendChild(el('div', 'fp-mv-handle'));
            var head = el('div', 'fp-mv-a-head'), det = el('div', 'fp-mv-a-det');
            head.appendChild(avatar(si)); det.appendChild(el('div', 'fp-mv-a-hello', si ? 'Olá' : 'Bem-vindo')); det.appendChild(el('div', 'fp-mv-a-mail', mail));
            var chips = el('div', 'fp-mv-chips'); chips.appendChild(chip('play', n.c, 'a continuar')); chips.appendChild(chip('list', n.l, 'na lista')); det.appendChild(chips);
            head.appendChild(det); pop.appendChild(head);
            var grid = el('div', 'fp-mv-tiles' + (list.length === 4 ? ' is-4' : ''));
            list.forEach(function (it) {
                var t = el('button', 'fp-mv-tile'); t.type = 'button'; t.setAttribute('role', 'menuitem'); t.setAttribute('data-fp', it.id);
                var ic = el('span', 'fp-mv-tile-ic'); ic.appendChild(FP.line(it.ic)); t.appendChild(ic); t.appendChild(el('span', 'fp-mv-tile-t', it.t)); t.addEventListener('click', go(it)); grid.appendChild(t);
            });
            pop.appendChild(grid); pop.appendChild(logout(close, 'fp-mv-a-logout'));
            // arrastar o puxador para baixo fecha a folha (telemóvel)
            var y0 = null;
            pop.addEventListener('pointerdown', function (e) { if (e.target.closest('.fp-mv-handle,.fp-mv-a-head')) y0 = e.clientY; });
            pop.addEventListener('pointermove', function (e) { if (y0 != null && e.clientY - y0 > 0) pop.style.transform = 'translateY(' + (e.clientY - y0) + 'px)'; });
            var end = function (e) { if (y0 == null) return; var d = e.clientY - y0; y0 = null; if (d > 80) close(); pop.style.transform = ''; };
            pop.addEventListener('pointerup', end); pop.addEventListener('pointercancel', end);
        } else {
            var x = el('button', 'fp-mv-b-x'); x.type = 'button'; x.setAttribute('aria-label', 'Fechar'); x.appendChild(FP.line('close', 22)); x.addEventListener('click', close); pop.appendChild(x);
            var acc = el('div', 'fp-mv-b-acc'); acc.appendChild(avatar(si));
            var d = el('div', 'fp-mv-b-det'); d.appendChild(el('div', 'fp-mv-b-mail', mail)); var ch = el('div', 'fp-mv-chips'); ch.appendChild(chip('play', n.c, 'a continuar')); ch.appendChild(chip('list', n.l, 'na lista')); d.appendChild(ch);
            acc.appendChild(d); pop.appendChild(acc);
            var ul = el('div', 'fp-mv-b-list');
            list.forEach(function (it) {
                var b = el('button', 'fp-mv-b-item'); b.type = 'button'; b.setAttribute('role', 'menuitem'); b.setAttribute('data-fp', it.id);
                var ic = el('span', 'fp-mv-b-ic'); ic.appendChild(FP.line(it.ic)); b.appendChild(ic);
                var tx = el('span', 'fp-mv-b-tx'); tx.appendChild(el('span', 'fp-mv-b-t', it.t)); tx.appendChild(el('span', 'fp-mv-b-d', it.d)); b.appendChild(tx);
                var g = FP.line('go'); g.setAttribute('class', 'fp-mv-b-go'); b.appendChild(g); b.addEventListener('click', go(it)); ul.appendChild(b);
            });
            pop.appendChild(ul); pop.appendChild(logout(close, 'fp-mv-b-logout'));
        }
    };
})(window);
