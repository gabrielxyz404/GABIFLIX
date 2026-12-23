// Menu ☰ (desenho próprio do FramePlay, "painel com mosaicos"): folha que sobe de baixo no telemóvel, cartão ancorado ao botão no Mac e no navegador.
(function (w) {
    'use strict';
    var FP = w.FP, el = FP.el;
    function counts() {
        var S = FP.store, c = 0, l = 0;
        try { c = S.continueItems().length; Object.keys(S.lib || {}).forEach(function (k) { if (S.inLibrary(k)) l++; }); } catch (e) {}
        return { c: c, l: l };
    }
    function chip(ic, n, label) { var b = el('span', 'fp-mv-chip'); b.appendChild(FP.line(ic, 14)); b.appendChild(el('b', '', String(n))); b.appendChild(document.createTextNode(' ' + label)); return b; }
    function avatar(si) {
        var av = el('div', 'fp-menu-avatar'), pr = si && FP.profiles && FP.profiles.current();
        if (pr) { av.classList.add('is-prof'); av.appendChild(FP.avatar(pr.avatar)); } else av.classList.toggle('is-anon', !si);
        return av;
    }
    function logout(close, cls) {
        var si = FP.api.signedIn(), b = el('button', cls); b.type = 'button'; b.setAttribute('data-fp', 'logout'); b.setAttribute('role', 'menuitem');
        b.appendChild(FP.line('logout', 16)); b.appendChild(document.createTextNode(si ? FP.t('Terminar sessão') : FP.t('Iniciar sessão')));
        b.addEventListener('click', function () { close(); if (FP.api.signedIn()) { FP.api.logout(); FP.store.lib = null; FP.store.addons = null; } FP.router.go('#/login'); });
        return b;
    }
    function items(close) {
        var l = [];
        if (FP.app === 'mac' || (FP.app === 'android' && !FP.phone())) l.push({ id: 'menu-library', ic: 'clock', t: FP.t('Mais tarde'), k: '\u23182', d: FP.t('A tua lista para ver depois'), fn: function () { FP.router.go('#/library'); } });
        if (FP.phone() && FP.trailers && !FP.offline) l.push({ id: 'menu-trailers', ic: 'trailers', t: 'Trailers', d: '', fn: function () { FP.router.go('#/trailers'); } });
        l.push({ id: 'menu-settings', ic: 'settings', t: FP.t('Definições'), k: '\u2318,', d: FP.t('Idioma, legendas e leitor'), fn: function () { FP.router.go('#/settings'); } });
        if (FP.dl && FP.dl.supported()) l.push({ id: 'menu-downloads', ic: 'download', t: FP.t('Transferências'), d: '', fn: function () { FP.router.go('#/transferencias'); } });
        l.push({ id: 'menu-addons', ic: 'addons', t: 'Addons', k: '\u23184', d: FP.t('Fontes de filmes e séries'), fn: function () { FP.router.go('#/addons'); } });
        l.push({ id: 'menu-update', ic: 'refresh', t: FP.t('Atualizar'), d: FP.t('Procurar a versão mais recente'), fn: function () { FP.update(); } });
        return l;
    }

    FP.menuV = function (pop, close) {
        pop.replaceChildren(); pop.className = 'fp-menu fp-mv-a';
        var si = FP.api.signedIn(), mail = si ? (FP.api.email() || FP.t('Conta')) : FP.t('Utilizador anónimo'), n = counts(), list = items(close);
        function go(it) { return function () { close(); it.fn(); }; }
        {
            pop.appendChild(el('div', 'fp-mv-handle'));
            var head = el('div', 'fp-mv-a-head'), det = el('div', 'fp-mv-a-det');
            var pr = si && FP.profiles && FP.profiles.current(), others = el('div', 'fp-mv-others'), ab = null;
            if (pr) {
                // o avatar do perfil em uso abre a fila dos outros perfis; tocar num troca de perfil na hora
                ab = el('button', 'fp-mv-a-av'); ab.type = 'button'; ab.setAttribute('data-fp', 'menu-profile'); ab.setAttribute('aria-expanded', 'false'); ab.setAttribute('aria-label', FP.t('Trocar de perfil')); ab.appendChild(avatar(si)); head.appendChild(ab);
                det.appendChild(el('div', 'fp-mv-a-name', pr.name)); det.appendChild(el('div', 'fp-mv-a-mail', mail));
                others.hidden = true; others.setAttribute('data-fp', 'menu-others');
                FP.profiles.list().filter(function (p) { return p.id !== pr.id; }).forEach(function (p) {
                    var o = el('button', 'fp-mv-o'); o.type = 'button'; o.setAttribute('data-fp', 'menu-o-' + p.id); o.setAttribute('aria-label', p.name); o.appendChild(FP.avatar(p.avatar)); o.appendChild(el('span', 'n', p.name));
                    o.addEventListener('click', function () { close(); FP.profiles.select(p.id).then(function () { FP.router.refresh(); }, function () {}); });
                    others.appendChild(o);
                });
                if (!others.children.length) { ab.disabled = true; ab.classList.add('is-solo'); }
                ab.addEventListener('click', function () { others.hidden = !others.hidden; ab.setAttribute('aria-expanded', others.hidden ? 'false' : 'true'); });
            } else { head.appendChild(avatar(si)); det.appendChild(el('div', 'fp-mv-a-mail', mail)); }
            var chips = el('div', 'fp-mv-chips'); chips.appendChild(chip('play', n.c, FP.t('a continuar'))); chips.appendChild(chip('list', n.l, FP.t('em Mais tarde')));
            var dl = FP.dl && FP.dl.supported() ? FP.dl.items().filter(function (i) { return i.state === 'a_baixar' || i.state === 'fila'; }).length : 0;
            if (dl) chips.appendChild(chip('download', dl, FP.t('a transferir')));
            det.appendChild(chips);
            head.appendChild(det); pop.appendChild(head); if (pr) pop.appendChild(others);
            var grid = el('div', 'fp-mv-tiles' + (list.length === 4 ? ' is-4' : ''));
            list.forEach(function (it) {
                var t = el('button', 'fp-mv-tile'); t.type = 'button'; t.setAttribute('role', 'menuitem'); t.setAttribute('data-fp', it.id);
                var ic = el('span', 'fp-mv-tile-ic'); ic.appendChild(it.ic === 'trailers' ? FP.svg(FP.trailers.icon, 24, false, 1.8) : FP.line(it.ic)); t.appendChild(ic); t.appendChild(el('span', 'fp-mv-tile-t', it.t));
                if (FP.app === 'mac' && it.k) { var kb = el('kbd', 'fp-kbd fp-mv-kbd', FP.kbd(it.k)); kb.setAttribute('aria-hidden', 'true'); t.appendChild(kb); t.setAttribute('aria-keyshortcuts', FP.aria(it.k === '\u2318,' ? 'Meta+,' : 'Meta+' + it.k.slice(1))); }   // Mac: o atalho do menu da barra do macOS, à vista
                t.addEventListener('click', go(it)); grid.appendChild(t);
            });
            pop.appendChild(grid); pop.appendChild(logout(close, 'fp-mv-a-logout'));
            // arrastar o puxador para baixo fecha a folha (telemóvel)
            var y0 = null;
            pop.addEventListener('pointerdown', function (e) { if (e.target.closest('.fp-mv-handle,.fp-mv-a-head')) y0 = e.clientY; });
            pop.addEventListener('pointermove', function (e) { if (y0 != null && e.clientY - y0 > 0) pop.style.transform = 'translateY(' + (e.clientY - y0) + 'px)'; });
            var end = function (e) { if (y0 == null) return; var d = e.clientY - y0; y0 = null; if (d > 80) close(); pop.style.transform = ''; };
            pop.addEventListener('pointerup', end); pop.addEventListener('pointercancel', end);
        }
    };
})(window);
