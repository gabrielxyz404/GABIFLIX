// Definições do FramePlay: a conta (e-mail, terminar sessão), o zoom da interface e, na app Android, o Teste de legendas.
// O zoom vive em scale.js (FP.settings); não há mais opções: as que existiam e nenhum leitor lia saíram.
(function (w) {
    'use strict';
    var FP = w.FP, el = FP.el;

    var ZOOM = { k: 'interfaceScale', label: 'Zoom da interface', desc: 'Aumenta ou diminui tudo o que vês no ecrã.', opts: [[75, '75%'], [100, '100%'], [125, '125%'], [150, '150%'], [175, '175%']] };

    // ---------- controlo: zoom em botões lado a lado ----------
    function seg(row) {
        var g = el('div', 'fp-set-seg'); g.setAttribute('role', 'radiogroup'); g.setAttribute('data-fp', 'set-' + row.k);
        function paint() { var cur = FP.normScale ? FP.normScale(FP.settings.get(row.k)) : FP.settings.get(row.k); [].forEach.call(g.children, function (c) { var on = String(c.dataset.v) === String(cur); c.classList.toggle('is-on', on); c.setAttribute('aria-checked', on ? 'true' : 'false'); }); }
        row.opts.forEach(function (o) { var b = el('button', 'fp-set-seg-b', o[1]); b.type = 'button'; b.setAttribute('role', 'radio'); b.dataset.v = o[0]; b.addEventListener('click', function () { FP.settings.set(row.k, o[0]); paint(); }); g.appendChild(b); });
        paint(); return g;
    }

    // ---------- conta ----------
    function account() {
        var c = el('div', 'fp-set-account'), av = el('div', 'fp-menu-avatar'), d = el('div', 'fp-set-acc-d'), si = FP.api.signedIn();
        av.classList.toggle('is-anon', !si);
        d.appendChild(el('div', 'fp-menu-mail', si ? (FP.api.email() || 'Conta') : 'Utilizador anónimo'));
        var out = el('button', 'fp-menu-logout'); out.type = 'button'; out.setAttribute('data-fp', 'set-logout'); out.appendChild(FP.line('logout')); out.appendChild(document.createTextNode(si ? 'Terminar sessão' : 'Iniciar sessão'));
        out.addEventListener('click', function () { if (FP.api.signedIn()) { FP.api.logout(); FP.store.lib = null; FP.store.addons = null; } FP.router.go('#/login'); });
        d.appendChild(out);
        if (si && FP.api.hasReserve()) {   // discreto: só enquanto houver sessão de reserva do Stremio
            var rc = el('button', 'fp-intro-skip fp-set-recopy', 'Copiar de novo do Stremio'); rc.type = 'button'; rc.setAttribute('data-fp', 'set-recopy');
            rc.style.cssText = 'align-self:flex-start;margin:4px 0 0;padding:6px 0;font-size:13px;color:#9a9aa5;text-align:left';
            var st = el('div', 'lg-line'); st.setAttribute('data-fp', 'set-recopy-st'); st.setAttribute('role', 'status'); st.style.cssText = 'font-size:13px;color:#9a9aa5';
            rc.addEventListener('click', function () {
                if (rc.disabled) return; rc.disabled = true; st.textContent = 'A copiar…';
                FP.api.recopy(function (t) { st.textContent = t; }).then(function (r) { FP.store.lib = null; FP.store.addons = null; st.textContent = 'Copiado: ' + r.addons + ' addons e ' + r.items + ' itens.'; rc.disabled = false; }, function (e) { st.textContent = e.message; rc.disabled = false; });
            });
            d.appendChild(rc); d.appendChild(st);
        }
        c.appendChild(av); c.appendChild(d); return c;
    }
    // versão do app no fim da conta; 7 toques seguidos abrem o modo escondido "Teste de legendas" (só no app Android, onde existe a ponte nativa)
    function versionLine() {
        var m = /GabiFlixApp\/([\w.\-]+)/.exec(navigator.userAgent), v = el('div', 'fp-sa-d', 'FramePlay' + (m ? ' ' + m[1] : '')), n = 0, t0 = 0;
        v.setAttribute('data-fp', 'set-version'); v.style.cssText = 'text-align:center;padding:18px 0;user-select:none;touch-action:manipulation';
        v.addEventListener('pointerup', function () {
            var now = Date.now(); if (now - t0 > 3000) n = 0; t0 = now; n++;
            if (n < 7) return; n = 0; openSubtitleTest();
        });
        return v;
    }
    // abre o "Teste de legendas" da app Android (a ponte nativa só existe lá: telemóvel e TV)
    function hasSubtitleTest() { var N = (w.FramePlayNative || w.GabiFlixNative); return !!(N && typeof N.openSubtitleTest === 'function'); }
    function openSubtitleTest() { if (hasSubtitleTest()) (w.FramePlayNative || w.GabiFlixNative).openSubtitleTest(FP.api.authKey ? FP.api.authKey() : ''); }
    // cartão visível do Teste de legendas, no separador Leitor (só dentro da app Android)
    function subtitleTestCard() {
        var g = el('div', 'fp-sa-grid'), c = el('button', 'fp-sa-card fp-sa-act'), ic = el('span', 'fp-sa-ic');
        g.style.marginTop = '14px'; c.type = 'button'; c.setAttribute('data-fp', 'set-subtest'); c.style.touchAction = 'manipulation';
        ic.appendChild(FP.line('subs')); c.appendChild(ic); c.appendChild(el('span', 'fp-sa-t', 'Teste de legendas')); c.appendChild(el('span', 'fp-sa-d', 'Mede a sincronização automática das legendas em vários títulos.'));
        c.addEventListener('click', openSubtitleTest); g.appendChild(c); return g;
    }

    // "Tradução no aparelho" (telemóvel e Mac; a TV nunca traduz): quando não há legenda em português, traduz a inglesa no próprio aparelho, em segundo plano
    function translateCard() {
        var mac = /GabiFlixApp\/mac/.test(navigator.userAgent), g = el('div', 'fp-sa-grid'), c = el('div', 'fp-sa-card'), top = el('div', 'fp-sa-top'), ic = el('span', 'fp-sa-ic'), cw = el('div', 'fp-sa-ctl'), sg = el('div', 'fp-set-seg');
        g.style.marginTop = '14px'; sg.setAttribute('role', 'radiogroup'); sg.setAttribute('data-fp', 'set-traducaoAparelho');
        ic.appendChild(FP.line('subs')); top.appendChild(ic); c.appendChild(top); c.appendChild(el('div', 'fp-sa-t', 'Tradução no aparelho'));
        c.appendChild(el('div', 'fp-sa-d', mac ? 'Quando um título não tem legenda em português, traduz a inglesa neste Mac com o tradutor da Apple (português do Brasil), em segundo plano. Só se usa como último recurso.'
            : 'Quando um título não tem legenda em português, traduz a inglesa neste telemóvel, em segundo plano. Na primeira vez descarrega um modelo de 36 MB. Só se usa como último recurso.'));
        function paint() { var on = FP.settings.get('traducaoAparelho') !== false; [].forEach.call(sg.children, function (b) { var is = (b.dataset.v === '1') === on; b.classList.toggle('is-on', is); b.setAttribute('aria-checked', is ? 'true' : 'false'); }); }
        [['1', 'Ligada'], ['0', 'Desligada']].forEach(function (o) { var b = el('button', 'fp-set-seg-b', o[1]); b.type = 'button'; b.setAttribute('role', 'radio'); b.dataset.v = o[0]; b.addEventListener('click', function () { FP.settings.set('traducaoAparelho', o[0] === '1'); paint(); }); sg.appendChild(b); });
        paint(); cw.appendChild(sg); c.appendChild(cw); g.appendChild(c); return g;
    }

    // ---------- página: pílulas em cima e cartões grandes ----------
    function sections() {
        var s = [{ id: 'conta', title: 'Conta' }, { id: 'interface', title: 'Interface' }];
        if (hasSubtitleTest() || FP.hasNative()) s.push({ id: 'leitor', title: 'Leitor' });
        return s;
    }
    function zoomCard() {
        var g = el('div', 'fp-sa-grid'), c = el('div', 'fp-sa-card'), top = el('div', 'fp-sa-top'), ic = el('span', 'fp-sa-ic'), cw = el('div', 'fp-sa-ctl');
        ic.appendChild(FP.line('zoom')); top.appendChild(ic); c.appendChild(top); c.appendChild(el('div', 'fp-sa-t', ZOOM.label)); c.appendChild(el('div', 'fp-sa-d', ZOOM.desc));
        cw.appendChild(seg(ZOOM)); c.appendChild(cw); g.appendChild(c); return g;
    }
    FP.router.add('settings', function () {
        var page = el('div', 'fp-set fp-sa'), tabs = el('div', 'fp-sa-tabs'), body = el('div', 'fp-sa-body'), list = sections();
        tabs.setAttribute('role', 'tablist');
        function show(id) {
            if (!list.some(function (x) { return x.id === id; })) id = 'conta';
            [].forEach.call(tabs.children, function (t) { var on = t.dataset.id === id; t.classList.toggle('is-on', on); t.setAttribute('aria-selected', on ? 'true' : 'false'); });
            body.replaceChildren();
            if (id === 'conta') { var g = el('div', 'fp-sa-grid'), c = el('div', 'fp-sa-card fp-sa-wide'); c.appendChild(account()); g.appendChild(c); body.appendChild(g); body.appendChild(versionLine()); }
            else if (id === 'interface') body.appendChild(zoomCard());
            else if (id === 'leitor') { if (FP.hasNative()) body.appendChild(translateCard()); if (hasSubtitleTest()) body.appendChild(subtitleTestCard()); }
        }
        list.forEach(function (s) { var t = el('button', 'fp-sa-tab', s.title); t.type = 'button'; t.setAttribute('role', 'tab'); t.dataset.id = s.id; t.setAttribute('data-fp', 'tab-' + s.id); t.addEventListener('click', function () { show(s.id); }); tabs.appendChild(t); });
        page.appendChild(tabs); page.appendChild(body); show((/[?&]sec=(\w+)/.exec(location.hash) || [])[1] || 'conta');
        return { el: page, destroy: function () {} };
    });
})(window);
