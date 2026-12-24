// O menu (FP.menuV): quem está a usar, duas contagens e as entradas. No telemóvel sobe de baixo; no computador abre junto ao botão.
(function (w) {
    'use strict';
    var FP = w.FP, el = FP.el, doc = document;
    var porTeclado = false;
    doc.addEventListener('keydown', function () { porTeclado = true; }, true);
    doc.addEventListener('pointerdown', function () { porTeclado = false; }, true);

    function ir(hash) { if (location.hash === hash) w.scrollTo(0, 0); else FP.router.go(hash); }

    function entradas(caixa) { return [].filter.call(caixa.querySelectorAll('[role=menuitem]'), function (b) { return b.offsetParent !== null; }); }

    // teclado: setas entre entradas, Escape devolve o foco ao botão. Na janela, para correr antes de quem fecha o menu
    function teclado(caixa, botao) {
        function tecla(e) {
            if (caixa.hidden) { solta(); return; }
            if (e.key === 'Escape') { setTimeout(function () { if (botao && botao.isConnected) botao.focus(); }, 0); return; }
            var l = entradas(caixa), i = l.indexOf(doc.activeElement), n = -1;
            if (e.key === 'ArrowDown') n = (i + 1) % l.length;
            else if (e.key === 'ArrowUp') n = i <= 0 ? l.length - 1 : i - 1;
            else if (e.key === 'Home') n = 0;
            else if (e.key === 'End') n = l.length - 1;
            if (n >= 0 && l[n]) { e.preventDefault(); l[n].focus(); }
        }
        var obs = new MutationObserver(function () { if (caixa.hidden) solta(); });
        function solta() { w.removeEventListener('keydown', tecla, true); obs.disconnect(); caixa._solta = null; }
        if (caixa._solta) caixa._solta();
        caixa._solta = solta;
        w.addEventListener('keydown', tecla, true);
        // o menu só fica visível depois de preenchido: observa-se a seguir
        setTimeout(function () { if (caixa._solta === solta && !caixa.hidden) obs.observe(caixa, { attributes: true, attributeFilter: ['hidden'] }); }, 0);
    }

    FP.menuV = function (caixa, fechar) {
        var botao = doc.activeElement, comTeclas = porTeclado;
        caixa.textContent = '';
        caixa.setAttribute('aria-label', FP.t('Menu'));
        caixa.setAttribute('data-fp', 'menu');
        // a barra que aloja o menu passa para a frente enquanto ele está aberto (ver barra.css)
        if (caixa.parentNode) caixa.parentNode.classList.add('fx-com-menu');

        var pux = el('span', 'fx-puxador'); pux.setAttribute('aria-hidden', 'true'); caixa.appendChild(pux);
        if (FP.arrastar) FP.arrastar(caixa, pux, function () { caixa.style.transform = ''; fechar(); });
        caixa.style.transform = '';

        var actual = (FP.profiles && FP.profiles.current()) || { id: '', name: FP.t('Eu'), avatar: 'a1' };
        var outros = FP.profiles ? FP.profiles.list().filter(function (p) { return p.id !== actual.id; }) : [];
        var cab = el('div', 'fx-m-cab');
        var av = el(outros.length ? 'button' : 'span', 'fx-m-av');
        if (FP.avatar) av.appendChild(FP.avatar(actual.avatar));
        var quem = el('div', 'fx-m-quem');
        quem.appendChild(el('strong', null, actual.name));
        quem.appendChild(el('span', null, FP.api.local && FP.api.local() ? FP.api.label() : (FP.api.email() || FP.t('Conta'))));
        cab.appendChild(av); cab.appendChild(quem); caixa.appendChild(cab);
        if (outros.length) {
            var lista = el('div', 'fx-m-outros'); lista.hidden = true; lista.setAttribute('data-fp', 'menu-others');
            av.type = 'button'; av.setAttribute('role', 'menuitem'); av.setAttribute('data-fp', 'menu-profile'); av.setAttribute('aria-label', FP.t('Trocar de perfil')); av.setAttribute('aria-expanded', 'false');
            av.appendChild(el('span', 'fx-m-troca')).appendChild(FP.line('down', 14));
            av.addEventListener('click', function () {
                lista.hidden = !lista.hidden;
                av.setAttribute('aria-expanded', lista.hidden ? 'false' : 'true');
            });
            outros.forEach(function (p) {
                var b = el('button', 'fx-m-outro'); b.type = 'button'; b.setAttribute('role', 'menuitem'); b.setAttribute('data-fp', 'menu-o-' + p.id);
                if (FP.avatar) b.appendChild(FP.avatar(p.avatar));
                b.appendChild(el('span', null, p.name));
                b.addEventListener('click', function () {
                    fechar();
                    FP.profiles.select(p.id).then(function () { FP.router.refresh(); }, function () {});
                });
                lista.appendChild(b);
            });
            caixa.appendChild(lista);
        }

        var nums = el('div', 'fx-m-nums');
        var lib = FP.store.lib || {};
        function conta(n, texto, dfp) {
            var d = el('div', 'fx-m-num'); d.setAttribute('data-fp', dfp);
            d.appendChild(el('b', null, String(n))); d.appendChild(el('span', null, texto));
            nums.appendChild(d);
        }
        conta(FP.store.continueItems().length, FP.t('a continuar'), 'menu-n-continuar');
        conta(Object.keys(lib).filter(function (id) { var it = lib[id]; return FP.store.inLibrary(id) && (it.type === 'movie' || it.type === 'series') && !jaVisto(it); }).length, FP.t('em Mais tarde'), 'menu-n-lista');
        caixa.appendChild(nums);

        function entrada(dfp, icone, texto, atalho, accao) {
            var b = el('button', 'fx-linha'); b.type = 'button'; b.setAttribute('role', 'menuitem'); b.setAttribute('data-fp', dfp);
            b.appendChild(FP.line(icone)); b.appendChild(el('span', null, texto));
            if (atalho && FP.app === 'mac') {
                var k = el('kbd', 'fx-kbd', FP.kbd(atalho)); k.setAttribute('aria-hidden', 'true'); b.appendChild(k);
                b.setAttribute('aria-keyshortcuts', FP.aria(atalho.replace('\u2318', 'Meta+')));
            }
            b.addEventListener('click', function () { fechar(); accao(); });
            caixa.appendChild(b);
            return b;
        }
        var forma = FP.form();
        if (FP.app === 'mac' || forma === 'tablet') entrada('menu-library', 'clock', FP.t('Mais tarde'), '\u23182', function () { ir('#/library'); });
        if (FP.phone() && FP.trailers) entrada('menu-trailers', 'film', 'Trailers', '', function () { ir('#/trailers'); });
        entrada('menu-settings', 'settings', FP.t('Definições'), '\u2318,', function () { ir('#/settings'); });
        entrada('menu-addons', 'addons', 'Addons', '\u23184', function () { ir('#/addons'); });

        var local = !!(FP.api.local && FP.api.local());
        caixa.appendChild(el('div', 'fx-m-risco')).setAttribute('role', 'separator');
        entrada('logout', local ? 'refresh' : 'logout', local ? FP.t('Sincronizar com uma conta') : FP.t('Terminar sessão'), '', function () {
            if (!local) { FP.api.logout(); FP.store.lib = null; FP.store.addons = null; }
            FP.router.go('#/login');
        });

        teclado(caixa, botao);
        if (comTeclas) setTimeout(function () { var l = entradas(caixa); if (l[0] && !caixa.hidden) l[0].focus(); }, 0);
    };

    function jaVisto(it) {
        var s = it.state || {};
        return it.type === 'series' ? s.flaggedWatched > 0 : s.flaggedWatched > 0 || (s.timesWatched > 0 && !s.timeOffset);
    }
})(window);
