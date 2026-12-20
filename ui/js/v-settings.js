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
        d.appendChild(el('div', 'fp-menu-mail', si ? (FP.api.email() || FP.t('Conta')) : FP.t('Utilizador anónimo')));
        var out = el('button', 'fp-menu-logout'); out.type = 'button'; out.setAttribute('data-fp', 'set-logout'); out.appendChild(FP.line('logout')); out.appendChild(document.createTextNode(si ? FP.t('Terminar sessão') : FP.t('Iniciar sessão')));
        out.addEventListener('click', function () { if (FP.api.signedIn()) { FP.api.logout(); FP.store.lib = null; FP.store.addons = null; } FP.router.go('#/login'); });
        d.appendChild(out); c.appendChild(av); c.appendChild(d); return c;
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
        ic.appendChild(FP.line('subs')); c.appendChild(ic); c.appendChild(el('span', 'fp-sa-t', FP.t('Teste de legendas'))); c.appendChild(el('span', 'fp-sa-d', FP.t('Mede a sincronização automática das legendas em vários títulos.')));
        c.addEventListener('click', openSubtitleTest); g.appendChild(c); return g;
    }

    // "Tradução no aparelho" (telemóvel e Mac; a TV nunca traduz): quando não há legenda em português, traduz a inglesa no próprio aparelho, em segundo plano
    function translateCard() {
        var mac = /GabiFlixApp\/mac/.test(navigator.userAgent), g = el('div', 'fp-sa-grid'), c = el('div', 'fp-sa-card'), top = el('div', 'fp-sa-top'), ic = el('span', 'fp-sa-ic'), cw = el('div', 'fp-sa-ctl'), sg = el('div', 'fp-set-seg');
        g.style.marginTop = '14px'; sg.setAttribute('role', 'radiogroup'); sg.setAttribute('data-fp', 'set-traducaoAparelho');
        ic.appendChild(FP.line('subs')); top.appendChild(ic); c.appendChild(top); c.appendChild(el('div', 'fp-sa-t', FP.t('Tradução no aparelho')));
        c.appendChild(el('div', 'fp-sa-d', mac ? FP.t('Quando um título não tem legenda em português, traduz a inglesa neste Mac com o tradutor da Apple (português do Brasil), em segundo plano. Só se usa como último recurso.')
            : FP.t('Quando um título não tem legenda em português, traduz a inglesa neste telemóvel, em segundo plano. Na primeira vez descarrega um modelo de 36 MB. Só se usa como último recurso.')));
        function paint() { var on = FP.settings.get('traducaoAparelho') !== false; [].forEach.call(sg.children, function (b) { var is = (b.dataset.v === '1') === on; b.classList.toggle('is-on', is); b.setAttribute('aria-checked', is ? 'true' : 'false'); }); }
        [['1', FP.t('Ligada')], ['0', FP.t('Desligada')]].forEach(function (o) { var b = el('button', 'fp-set-seg-b', o[1]); b.type = 'button'; b.setAttribute('role', 'radio'); b.dataset.v = o[0]; b.addEventListener('click', function () { FP.settings.set('traducaoAparelho', o[0] === '1'); paint(); }); sg.appendChild(b); });
        paint(); cw.appendChild(sg); c.appendChild(cw); g.appendChild(c); return g;
    }

    // "Língua da app": Automática (a do aparelho, se for uma das 5; senão português) ou uma das 5. Só a interface; títulos, sinopses, legendas e addons ficam como vêm
    function langCard() {
        var g = el('div', 'fp-sa-grid'), c = el('div', 'fp-sa-card'), top = el('div', 'fp-sa-top'), ic = el('span', 'fp-sa-ic'), cw = el('div', 'fp-sa-ctl'), sg = el('div', 'fp-set-seg fp-set-lang');
        g.style.marginBottom = '14px'; sg.setAttribute('role', 'radiogroup'); sg.setAttribute('data-fp', 'set-lingua');
        ic.appendChild(FP.line('settings')); top.appendChild(ic); c.appendChild(top); c.appendChild(el('div', 'fp-sa-t', FP.t('Língua da app'))); c.appendChild(el('div', 'fp-sa-d', FP.t('A língua dos botões, menus e mensagens. Os títulos, as sinopses e as legendas ficam como vêm.')));
        var cur = FP.langPref();
        [['auto', FP.t('Automática')]].concat(FP.langs.map(function (l) { return [l, FP.langName(l)]; })).forEach(function (o) {
            var b = el('button', 'fp-set-seg-b' + (o[0] === cur ? ' is-on' : ''), o[1]); b.type = 'button'; b.setAttribute('role', 'radio'); b.setAttribute('aria-checked', o[0] === cur ? 'true' : 'false'); b.dataset.v = o[0]; b.setAttribute('data-fp', 'lang-' + o[0]);
            if (o[0] !== 'auto') b.setAttribute('lang', o[0]);
            b.addEventListener('click', function () { if (o[0] !== FP.langPref()) FP.setLang(o[0]); }); sg.appendChild(b);
        });
        cw.appendChild(sg); c.appendChild(cw); g.appendChild(c); return g;
    }

    // "Língua do áudio preferida": as fontes com essa língua aparecem primeiro na escolha de fontes e «Tocar a melhor» prefere-as. Guardada neste aparelho (FP.settings.audioLang)
    var AUDIO_LANGS = [['', 'Nenhuma'], ['pt', 'Português'], ['en', 'Inglês'], ['de', 'Alemão'], ['es', 'Espanhol'], ['fr', 'Francês'], ['it', 'Italiano']];
    function audioCard() {
        var g = el('div', 'fp-sa-grid'), c = el('div', 'fp-sa-card'), top = el('div', 'fp-sa-top'), ic = el('span', 'fp-sa-ic'), cw = el('div', 'fp-sa-ctl'), sg = el('div', 'fp-set-seg fp-set-lang');
        g.style.marginTop = '14px'; sg.setAttribute('role', 'radiogroup'); sg.setAttribute('data-fp', 'set-audioLang');
        ic.appendChild(FP.line('audio')); top.appendChild(ic); c.appendChild(top); c.appendChild(el('div', 'fp-sa-t', FP.t('Língua do áudio preferida')));
        c.appendChild(el('div', 'fp-sa-d', FP.t('Na escolha de fontes, as que têm esta língua de áudio aparecem primeiro e «Tocar a melhor» prefere-as. Só conta entre as fontes 4K e 1080p.')));
        function paint() { var cur = FP.settings.get('audioLang') || ''; [].forEach.call(sg.children, function (b) { var on = b.dataset.v === cur; b.classList.toggle('is-on', on); b.setAttribute('aria-checked', on ? 'true' : 'false'); }); }
        AUDIO_LANGS.forEach(function (o) {
            var b = el('button', 'fp-set-seg-b', FP.t(o[1])); b.type = 'button'; b.setAttribute('role', 'radio'); b.dataset.v = o[0]; b.setAttribute('data-fp', 'audio-' + (o[0] || 'none'));
            b.addEventListener('click', function () { FP.settings.set('audioLang', o[0]); paint(); }); sg.appendChild(b);
        });
        paint(); cw.appendChild(sg); c.appendChild(cw); g.appendChild(c); return g;
    }

    // ---------- página: pílulas em cima e cartões grandes ----------
    function sections() {
        var s = [{ id: 'conta', title: FP.t('Conta') }, { id: 'interface', title: FP.t('Interface') }];
        if (hasSubtitleTest() || FP.hasNative()) s.push({ id: 'leitor', title: FP.t('Leitor') });
        return s;
    }
    function zoomCard() {
        var g = el('div', 'fp-sa-grid'), c = el('div', 'fp-sa-card'), top = el('div', 'fp-sa-top'), ic = el('span', 'fp-sa-ic'), cw = el('div', 'fp-sa-ctl');
        ic.appendChild(FP.line('zoom')); top.appendChild(ic); c.appendChild(top); c.appendChild(el('div', 'fp-sa-t', FP.t(ZOOM.label))); c.appendChild(el('div', 'fp-sa-d', FP.t(ZOOM.desc)));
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
            else if (id === 'interface') { body.appendChild(langCard()); body.appendChild(zoomCard()); body.appendChild(audioCard()); }
            else if (id === 'leitor') { if (FP.hasNative()) body.appendChild(translateCard()); if (hasSubtitleTest()) body.appendChild(subtitleTestCard()); }
        }
        list.forEach(function (s) { var t = el('button', 'fp-sa-tab', s.title); t.type = 'button'; t.setAttribute('role', 'tab'); t.dataset.id = s.id; t.setAttribute('data-fp', 'tab-' + s.id); t.addEventListener('click', function () { show(s.id); }); tabs.appendChild(t); });
        page.appendChild(tabs); page.appendChild(body); show((/[?&]sec=(\w+)/.exec(location.hash) || [])[1] || 'conta');
        return { el: page, destroy: function () {} };
    });
})(window);
