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
        d.appendChild(el('div', 'fp-menu-mail', si ? (FP.api.label() || FP.t('Conta')) : FP.t('Utilizador anónimo')));
        var out = el('button', 'fp-menu-logout'); out.type = 'button'; out.setAttribute('data-fp', 'set-logout'); out.appendChild(FP.line('logout')); out.appendChild(document.createTextNode(si ? FP.t('Terminar sessão') : FP.t('Iniciar sessão')));
        out.addEventListener('click', function () { if (FP.api.signedIn()) { FP.api.logout(); FP.store.lib = null; FP.store.addons = null; } FP.router.go('#/login'); });
        d.appendChild(out); c.appendChild(av); c.appendChild(d); return c;
    }
    // versão do app no fim da conta; 7 toques seguidos abrem o modo escondido "Teste de legendas" (só no app Android, onde existe a ponte nativa)
    function versionLine() {
        var m = (FP.win ? /GabiFlixApp\/mac\/([\d.]+)/ : /GabiFlixApp\/([\w.\-]+)/).exec(navigator.userAgent), v = el('div', 'fp-sa-d', 'FramePlay' + (m ? ' ' + m[1] : '')), n = 0, t0 = 0;
        v.setAttribute('data-fp', 'set-version'); v.style.cssText = 'text-align:center;padding:18px 0;user-select:none;touch-action:manipulation';
        v.addEventListener('pointerup', function () {
            var now = Date.now(); if (now - t0 > 3000) n = 0; t0 = now; n++;
            if (n < 7) return; n = 0; openSubtitleTest();
        });
        return v;
    }
    // Windows: uma linha discreta que copia as informações do PC (versão, gráfica, HDR, memória) para colar num pedido de ajuda
    function diagnosticsLine() {
        var N = w.FramePlayNative, b = el('button', 'fp-sa-d', FP.t('Copiar informações do PC'));
        b.type = 'button'; b.setAttribute('data-fp', 'set-diag'); b.hidden = !(N && typeof N.copyDiagnostics === 'function');
        b.style.cssText = 'display:block;margin:-10px auto 14px;padding:6px 10px;background:none;border:0;cursor:pointer;text-decoration:underline';
        w.gfDiagDone = function (ok) { if (ok) b.textContent = FP.t('Copiado'); };
        b.addEventListener('click', function () { N.copyDiagnostics(); });
        return b;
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

    // «Fundo preto puro»: é do ecrã deste aparelho (não do perfil); vale já (css/base.css) e o index.html aplica-o antes do primeiro desenho
    function amoledCard() {
        var g = el('div', 'fp-sa-grid'), c = el('div', 'fp-sa-card'), top = el('div', 'fp-sa-top'), ic = el('span', 'fp-sa-ic'), cw = el('div', 'fp-sa-ctl'), sg = el('div', 'fp-set-seg'), root = document.documentElement;
        g.style.marginTop = '14px'; sg.setAttribute('role', 'radiogroup'); sg.setAttribute('data-fp', 'set-amoled');
        ic.appendChild(FP.line('eye')); top.appendChild(ic); c.appendChild(top); c.appendChild(el('div', 'fp-sa-t', FP.t('Fundo preto puro'))); c.appendChild(el('div', 'fp-sa-d', FP.t('Fundo totalmente preto: mais contraste e menos bateria nos ecrãs OLED. Só neste aparelho.')));
        function paint() { var on = root.hasAttribute('data-fp-amoled'); [].forEach.call(sg.children, function (b) { var is = (b.dataset.v === '1') === on; b.classList.toggle('is-on', is); b.setAttribute('aria-checked', is ? 'true' : 'false'); }); }
        [['1', FP.t('Ligado')], ['0', FP.t('Desligado')]].forEach(function (o) { var b = el('button', 'fp-set-seg-b', o[1]); b.type = 'button'; b.setAttribute('role', 'radio'); b.dataset.v = o[0]; b.setAttribute('data-fp', 'amoled-' + o[0]); b.addEventListener('click', function () { FP.ls.set('fp.amoled', o[0]); root.toggleAttribute('data-fp-amoled', o[0] === '1'); paint(); }); sg.appendChild(b); });
        paint(); cw.appendChild(sg); c.appendChild(cw); g.appendChild(c); return g;
    }

    // as Transferências já não têm separador em baixo: entram pelo menu ☰ e por aqui (só onde há transferências)
    function downloadsCard() {
        var g = el('div', 'fp-sa-grid'), c = el('button', 'fp-sa-card fp-sa-act'), ic = el('span', 'fp-sa-ic');
        g.style.marginTop = '14px'; c.type = 'button'; c.setAttribute('data-fp', 'set-downloads');
        ic.appendChild(FP.line('download')); c.appendChild(ic); c.appendChild(el('span', 'fp-sa-t', FP.t('Transferências'))); c.appendChild(el('span', 'fp-sa-d', FP.t('Vê o que transferiste para ver sem internet.')));
        c.addEventListener('click', function () { FP.router.go('#/transferencias'); }); g.appendChild(c); return g;
    }

<<<<<<< HEAD
    // "Tradução no aparelho" (telemóvel, Mac e Windows; a TV nunca traduz): quando não há legendas na língua do perfil, traduz a inglesa no próprio aparelho, em segundo plano
=======
    // ---------- Convites (só o dono): criar um código, mostrá-lo uma vez, ver o estado e cancelar ----------
    function inviteRow(open) {
        var g = el('div', 'fp-sa-grid'), c = el('button', 'fp-sa-card fp-sa-act'), ic = el('span', 'fp-sa-ic');
        g.style.marginTop = '14px'; c.type = 'button'; c.setAttribute('data-fp', 'set-convites');
        ic.appendChild(FP.line('invite')); c.appendChild(ic); c.appendChild(el('span', 'fp-sa-t', FP.t('Convites'))); c.appendChild(el('span', 'fp-sa-d', FP.t('Dá um código a um amigo: é a conta dele.')));
        c.addEventListener('click', open); g.appendChild(c); return g;
    }
    function copyText(text) {
        function old() {
            var t = el('textarea'); t.value = text; t.setAttribute('readonly', ''); t.style.cssText = 'position:fixed;opacity:0;top:0;left:0';
            document.body.appendChild(t); t.select(); var ok = false; try { ok = document.execCommand('copy'); } catch (e) {} t.remove();
            return ok ? Promise.resolve() : Promise.reject(new Error('copiar'));
        }
        return navigator.clipboard && navigator.clipboard.writeText ? navigator.clipboard.writeText(text).catch(old) : old();
    }
    function inviteState(i) {
        var day = function (d) { return FP.fmtDate(d); };
        if (i.state === 'inuse') return FP.t('Em uso desde {d}', { d: day(i.used) });
        if (i.state === 'blocked') return FP.t('Bloqueado em {d}', { d: day(i.blocked) });
        if (i.state === 'cancelled') return FP.t('Cancelado em {d}', { d: day(i.cancelled) });
        if (i.state === 'expired') return FP.t('Expirou em {d}', { d: day(i.expires) });
        return FP.t('Por usar até {d}', { d: day(i.expires) });
    }
    // o código em grande, com «Copiar» (e «Partilhar» onde o navegador a tem)
    function codeBox(box, value, note) {
        box.replaceChildren(); box.hidden = false;
        var code = el('div', 'fp-inv-code', value); code.setAttribute('data-fp', 'convite-codigo'); code.setAttribute('translate', 'no'); box.appendChild(code);
        box.appendChild(el('div', 'fp-sa-d', note));
        var acts = el('div', 'fp-pfs-acts'), cp = el('button', 'fp-pf-btn', FP.t('Copiar')); cp.type = 'button'; cp.setAttribute('data-fp', 'convite-copiar');
        cp.addEventListener('click', function () { copyText(value).then(function () { cp.textContent = FP.t('Copiado'); }, function () { FP.toast('error', FP.t('Não foi possível copiar')); }); });
        acts.appendChild(cp);
        if (navigator.share) {   // partilha do sistema, onde o navegador a tem; senão fica só o «Copiar»
            var sh = el('button', 'fp-pf-btn', FP.t('Partilhar')); sh.type = 'button'; sh.setAttribute('data-fp', 'convite-partilhar');
            sh.addEventListener('click', function () { navigator.share({ text: FP.t('O teu código do FramePlay: {c}. Na app, toca em «Tenho um código».', { c: value }) }).catch(function () {}); });
            acts.appendChild(sh);
        }
        box.appendChild(acts);
    }
    // contas por código: «O meu código» (para entrar na TV ou noutro aparelho). Só existe no aparelho; o servidor não o sabe.
    function myCodeCard() {
        var g = el('div', 'fp-sa-grid'), c = el('div', 'fp-sa-card fp-sa-wide'), mine = FP.api.myCode(); g.style.marginTop = '14px'; g.setAttribute('data-fp', 'meu-codigo'); g.appendChild(c);
        c.appendChild(el('div', 'fp-sa-t', FP.t('O meu código')));
        if (!mine) { c.appendChild(el('div', 'fp-sa-d', FP.t('Este aparelho não tem o teu código. Pede um novo a quem to deu.'))); return g; }
        c.appendChild(el('div', 'fp-sa-d', FP.t('É a chave da tua conta: serve para entrar na TV ou noutro aparelho. Guarda-o e não o partilhes.')));
        var box = el('div', 'fp-inv-new'); box.hidden = true; box.style.marginTop = '12px';
        var see = el('button', 'fp-pf-btn', FP.t('Ver código')); see.type = 'button'; see.setAttribute('data-fp', 'meu-codigo-ver'); see.style.marginTop = '12px';
        see.addEventListener('click', function () { see.hidden = true; codeBox(box, mine, FP.t('Na app, toca em «Tenho um código».')); var sh = box.querySelector('[data-fp=convite-partilhar]'); if (sh) sh.remove(); });
        c.appendChild(see); c.appendChild(box); return g;
    }
    function invitesView(body, goBack) {
        var wrap = el('div', 'fp-sa-grid'), card = el('div', 'fp-sa-card fp-sa-wide'), f = el('div', 'fp-pfs-ed'); wrap.setAttribute('data-fp', 'convites'); wrap.appendChild(card); card.appendChild(f);
        var back = el('button', 'fp-pfs-back', '‹ ' + FP.t('Conta')); back.type = 'button'; back.setAttribute('data-fp', 'convites-voltar'); back.addEventListener('click', goBack); f.appendChild(back);
        f.appendChild(el('div', 'fp-sa-t', FP.t('Convites'))); f.appendChild(el('div', 'fp-sa-d', FP.t('Cada código é a conta de uma pessoa: cria-a no primeiro uso (até 30 dias) e serve para entrar em todos os aparelhos dela.')));
        var nl = el('div'), lab = el('label', 'fp-pfs-lab', FP.t('Nome da pessoa (opcional)')), inp = el('input', 'fp-pf-input'); lab.htmlFor = inp.id = 'fp-inv-note'; lab.style.display = 'block';
        inp.type = 'text'; inp.maxLength = 40; inp.autocomplete = 'off'; inp.placeholder = FP.t('A pessoa vê este nome'); inp.setAttribute('data-fp', 'convite-nota'); nl.appendChild(lab); nl.appendChild(inp); f.appendChild(nl);
        var go = el('button', 'fp-pf-btn is-main', FP.t('Criar código')); go.type = 'button'; go.setAttribute('data-fp', 'convite-criar'); f.appendChild(go);
        var err = el('div', 'fp-pf-err'); err.setAttribute('role', 'alert'); err.hidden = true; f.appendChild(err);
        var shown = el('div', 'fp-inv-new'); shown.setAttribute('role', 'status'); shown.hidden = true; f.appendChild(shown);
        var list = el('div', 'fp-pfs-list'); f.appendChild(list);
        var fresh = '';   // id do código que está à vista
        function fail(e) { err.textContent = e && e.api && e.api.code === 15 ? FP.t('Já tens 20 códigos por usar. Cancela um para criar outro.') : FP.t('Sem ligação. Tenta outra vez.'); err.hidden = false; }
        function show(id, value) {
            fresh = id; codeBox(shown, value, FP.t('Guarda-o agora: por segurança não volta a aparecer.'));
            try { shown.scrollIntoView({ block: 'nearest' }); } catch (e) {}
        }
        function act(promise) { err.hidden = true; return promise.then(function (r) { load(); return r; }, function (e) { fail(e); load(); }); }
        function hideIf(id) { if (fresh === id) shown.hidden = true; }
        function btn(label, id, cls, fn) { var b = el('button', 'fp-pf-btn' + (cls ? ' ' + cls : ''), label); b.type = 'button'; b.setAttribute('data-fp', id); b.addEventListener('click', fn); return b; }
        function rename(row, i) {
            var box = el('div', 'fp-inv-rename'), t = el('input', 'fp-pf-input'); t.type = 'text'; t.maxLength = 40; t.value = i.note; t.autocomplete = 'off'; t.setAttribute('aria-label', FP.t('Nome')); t.setAttribute('data-fp', 'convite-nome');
            function save() { act(FP.api.inviteRename(i.id, t.value.trim())); }
            t.addEventListener('keydown', function (e) { if (e.key === 'Enter') { e.preventDefault(); save(); } });
            box.appendChild(t); box.appendChild(btn(FP.t('Guardar'), 'convite-guardar', '', save)); row.replaceChild(box, row.querySelector('.fp-inv-acts')); t.focus();
        }
        function paint(r) {
            list.replaceChildren();
            var all = (r && r.invites) || [];
            if (!all.length) list.appendChild(el('div', 'fp-sa-d', FP.t('Ainda não criaste nenhum código.')));
            all.forEach(function (i) {
                var row = el('div', 'fp-inv-row'), d = el('div', 'fp-inv-d'), name = i.note || FP.t('Sem nome'); row.setAttribute('data-fp', 'convite-' + i.id); row.setAttribute('data-state', i.state);
                d.appendChild(el('div', 'fp-pfs-name', name));
                var sub = el('div', 'fp-pfs-r'), hint = el('span', '', i.hint + '··-····-····'); hint.setAttribute('translate', 'no'); sub.appendChild(hint); sub.appendChild(el('span', '', inviteState(i))); d.appendChild(sub); row.appendChild(d);
                var acts = el('div', 'fp-inv-acts');
                if (i.state !== 'cancelled' && i.state !== 'expired') acts.appendChild(btn(FP.t('Mudar nome'), 'convite-nomear-' + i.id, '', function () { rename(row, i); }));
                if (i.state === 'active') acts.appendChild(btn(FP.t('Cancelar'), 'convite-cancelar-' + i.id, 'fp-pfs-del', function () {
                    FP.confirmBox(FP.t('Cancelar o convite «{n}»? O código deixa de funcionar.', { n: name }), FP.t('Cancelar convite'), function () { hideIf(i.id); act(FP.api.inviteCancel(i.id)); }, 'convite-confirmar');
                }));
                if (i.state === 'inuse' || i.state === 'blocked') acts.appendChild(btn(FP.t('Novo código'), 'convite-novo-' + i.id, '', function () {
                    function renew(end) { err.hidden = true; FP.api.inviteRenew(i.id, end).then(function (r) { show(r.id, r.code); load(); }, function (e) { fail(e); load(); }); }
                    if (i.state === 'blocked') FP.confirmBox(FP.t('Gerar um código novo para «{n}»? A conta volta a ter acesso.', { n: name }), FP.t('Novo código'), function () { renew(false); }, 'convite-confirmar');
                    else FP.confirmBox(FP.t('Gerar um código novo para «{n}»? O antigo deixa de funcionar. Terminar também as sessões abertas?', { n: name }), FP.t('Terminar sessões'), function () { renew(true); }, 'convite-confirmar',
                        { label: FP.t('Manter sessões'), fn: function () { renew(false); } });
                }));
                if (i.state === 'inuse') acts.appendChild(btn(FP.t('Bloquear'), 'convite-bloquear-' + i.id, 'fp-pfs-del', function () {
                    FP.confirmBox(FP.t('Bloquear «{n}»? As sessões terminam e o código deixa de entrar. Os dados não se apagam.', { n: name }), FP.t('Bloquear'), function () { hideIf(i.id); act(FP.api.inviteBlock(i.id)); }, 'convite-confirmar');
                }));
                if (acts.children.length) row.appendChild(acts);
                list.appendChild(row);
            });
        }
        function load() { FP.api.inviteList().then(paint, fail); }
        function make() {
            if (go.disabled) return;
            go.disabled = true; err.hidden = true;
            FP.api.inviteCreate(inp.value.trim()).then(function (r) { go.disabled = false; inp.value = ''; show(r.id, r.code); load(); }, function (e) { go.disabled = false; fail(e); });
        }
        go.addEventListener('click', make); inp.addEventListener('keydown', function (e) { if (e.key === 'Enter') { e.preventDefault(); make(); } });
        body.replaceChildren(wrap); load();
    }

    // "Tradução no aparelho" (telemóvel e Mac; a TV nunca traduz): quando não há legenda em português, traduz a inglesa no próprio aparelho, em segundo plano
>>>>>>> origin/main
    function translateCard() {
        var mac = !FP.win && /GabiFlixApp\/mac/.test(navigator.userAgent), g = el('div', 'fp-sa-grid'), c = el('div', 'fp-sa-card'), top = el('div', 'fp-sa-top'), ic = el('span', 'fp-sa-ic'), cw = el('div', 'fp-sa-ctl'), sg = el('div', 'fp-set-seg');
        g.style.marginTop = '14px'; sg.setAttribute('role', 'radiogroup'); sg.setAttribute('data-fp', 'set-traducaoAparelho');
        ic.appendChild(FP.line('subs')); top.appendChild(ic); c.appendChild(top); c.appendChild(el('div', 'fp-sa-t', FP.t('Tradução no aparelho')));
        c.appendChild(el('div', 'fp-sa-d', mac ? FP.t('Quando um título não tem legendas na tua língua, traduz a inglesa neste Mac com o tradutor da Apple (em português, o do Brasil), em segundo plano. Só se usa como último recurso.')
            : FP.win ? FP.t('Quando um título não tem legendas na tua língua, traduz a inglesa neste PC, em segundo plano. Na primeira vez descarrega o modelo dessa língua (cerca de 36 MB). Só se usa como último recurso.')
            : FP.t('Quando um título não tem legendas na tua língua, traduz a inglesa neste telemóvel, em segundo plano. Na primeira vez descarrega o modelo dessa língua (cerca de 36 MB). Só se usa como último recurso.')));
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
            b.addEventListener('click', function () { if (o[0] !== FP.langPref()) { FP.setLang(o[0]); if (FP.profiles) FP.profiles.savePref({ appLang: o[0] }); } }); sg.appendChild(b);
        });
        cw.appendChild(sg); c.appendChild(cw); g.appendChild(c); return g;
    }

    // "Língua do áudio preferida": as fontes com essa língua aparecem primeiro na escolha de fontes e «Tocar a melhor» prefere-as. É a do perfil em uso (gravada na conta; o leitor usa a mesma)
    var AUDIO_LANGS = [['', 'Nenhuma'], ['pt', 'Português'], ['en', 'Inglês'], ['de', 'Alemão'], ['es', 'Espanhol'], ['fr', 'Francês'], ['it', 'Italiano']];
    function audioCard() {
        var g = el('div', 'fp-sa-grid'), c = el('div', 'fp-sa-card'), top = el('div', 'fp-sa-top'), ic = el('span', 'fp-sa-ic'), cw = el('div', 'fp-sa-ctl'), sg = el('div', 'fp-set-seg fp-set-lang');
        g.style.marginTop = '14px'; sg.setAttribute('role', 'radiogroup'); sg.setAttribute('data-fp', 'set-audioLang');
        ic.appendChild(FP.line('audio')); top.appendChild(ic); c.appendChild(top); c.appendChild(el('div', 'fp-sa-t', FP.t('Língua do áudio preferida')));
        c.appendChild(el('div', 'fp-sa-d', FP.t('Na escolha de fontes, as que têm esta língua de áudio aparecem primeiro e «Tocar a melhor» prefere-as. Só conta entre as fontes 4K e 1080p.')));
        function now() { return FP.profiles ? FP.profiles.audioLang() : FP.settings.get('audioLang') || ''; }
        function paint() { var cur = now(); [].forEach.call(sg.children, function (b) { var on = b.dataset.v === cur; b.classList.toggle('is-on', on); b.setAttribute('aria-checked', on ? 'true' : 'false'); }); }
        AUDIO_LANGS.forEach(function (o) {
            var b = el('button', 'fp-set-seg-b', FP.t(o[1])); b.type = 'button'; b.setAttribute('role', 'radio'); b.dataset.v = o[0]; b.setAttribute('data-fp', 'audio-' + (o[0] || 'none'));
            b.addEventListener('click', function () {
                if (o[0] === now()) return;
                if (!FP.profiles) { FP.settings.set('audioLang', o[0]); paint(); return; }
                FP.profiles.saveAudio(o[0]).catch(function () { paint(); if (FP.toast) FP.toast('error', FP.t('Não foi possível guardar'), FP.t('Verifica a ligação e tenta de novo.')); });
                paint();
            }); sg.appendChild(b);
        });
        paint(); cw.appendChild(sg); c.appendChild(cw); g.appendChild(c); return g;
    }


    // ---------- Perfis (N de 5): lista, adicionar, editar e apagar. Só aqui se gerem os perfis ----------
    var SUB_LANGS = [['', 'Nenhuma'], ['pt', 'Português'], ['en', 'Inglês'], ['de', 'Alemão'], ['es', 'Espanhol'], ['fr', 'Francês'], ['it', 'Italiano']];
    function segOf(name, opts, cur, onPick, label) {
        var g = el('div', 'fp-set-seg fp-set-lang'); g.setAttribute('role', 'radiogroup'); g.setAttribute('aria-label', label); g.setAttribute('data-fp', name);
        opts.forEach(function (o) {
            var b = el('button', 'fp-set-seg-b' + (o[0] === cur ? ' is-on' : ''), o[1]); b.type = 'button'; b.setAttribute('role', 'radio'); b.setAttribute('aria-checked', o[0] === cur ? 'true' : 'false'); b.dataset.v = o[0]; b.setAttribute('data-fp', name + '-' + (o[0] || 'none'));
            b.addEventListener('click', function () { cur = o[0]; [].forEach.call(g.children, function (c) { var on = c.dataset.v === cur; c.classList.toggle('is-on', on); c.setAttribute('aria-checked', on ? 'true' : 'false'); }); onPick(o[0]); }); g.appendChild(b);
        });
        return g;
    }
    function profilesCard(body, setTitle) {
        var P = FP.profiles, wrap = el('div', 'fp-sa-grid'), card = el('div', 'fp-sa-card fp-sa-wide'); wrap.appendChild(card); wrap.setAttribute('data-fp', 'set-perfis');
        function title() { setTitle(FP.t('Perfis ({n} de {m})', { n: P.list().length, m: P.MAX })); }
        function listView() {
            title(); card.replaceChildren();
            var l = el('div', 'fp-pfs-list');
            P.list().forEach(function (p) {
                var r = el('button', 'fp-pfs-row'); r.type = 'button'; r.setAttribute('data-fp', 'perfil-' + p.id); r.setAttribute('aria-label', p.name);
                r.appendChild(FP.avatar(p.avatar)); r.appendChild(el('span', 'fp-pfs-name', p.name));
                r.appendChild(el('span', 'fp-pfs-r', (p.id === P.id() ? FP.t('Em uso') + ' · ' : '') + FP.t('Editar') + ' ›')); r.addEventListener('click', function () { editor(p); }); l.appendChild(r);
            });
            if (P.list().length < P.MAX) {
                var a = el('button', 'fp-pfs-row fp-pfs-add'); a.type = 'button'; a.setAttribute('data-fp', 'perfil-novo');
                var plus = FP.avatar('a1'); plus.removeAttribute('data-avatar'); plus.textContent = '+'; a.appendChild(plus); a.appendChild(el('span', 'fp-pfs-name', FP.t('Adicionar perfil'))); a.addEventListener('click', function () { editor(null); }); l.appendChild(a);
            }
            card.appendChild(l);
        }
        function editor(p) {
            var isNew = !p, d = p ? { name: p.name, avatar: p.avatar, appLang: p.appLang, audioLang: p.audioLang, subLang: p.subLang } : { name: '', avatar: freeAvatar(), appLang: FP.langPref(), audioLang: '', subLang: 'pt' };
            card.replaceChildren();
            var f = el('div', 'fp-pfs-ed'), back = el('button', 'fp-pfs-back', '‹ ' + FP.t('Perfis')); back.type = 'button'; back.setAttribute('data-fp', 'perfil-voltar'); back.addEventListener('click', listView); f.appendChild(back);
            var ab = el('button', 'fp-pf-bigav'); ab.type = 'button'; ab.setAttribute('data-fp', 'pf-pick-avatar');
            function paint() { ab.replaceChildren(FP.avatar(d.avatar), el('span', 'fp-pf-bigav-l', FP.t('Escolher imagem'))); }
            paint(); ab.addEventListener('click', function () { FP.avatarSheet(d.avatar, function (id) { d.avatar = id; paint(); ab.focus(); }); }); f.appendChild(ab);
            var nl = el('div'); nl.appendChild(el('div', 'fp-pfs-lab', FP.t('Nome')));
            var inp = el('input', 'fp-pf-input'); inp.type = 'text'; inp.maxLength = 20; inp.value = d.name; inp.setAttribute('data-fp', 'pf-name'); inp.setAttribute('aria-label', FP.t('Nome')); inp.autocomplete = 'off'; nl.appendChild(inp); f.appendChild(nl);
            var err = el('div', 'fp-pf-err'); err.setAttribute('role', 'alert'); err.hidden = true;
            var l1 = el('div'); l1.appendChild(el('div', 'fp-pfs-lab', FP.t('Língua da app'))); l1.appendChild(segOf('pf-app', [['auto', FP.t('Automática')]].concat(FP.langs.map(function (x) { return [x, FP.langName(x)]; })), d.appLang, function (v) { d.appLang = v; }, FP.t('Língua da app'))); f.appendChild(l1);
            var l2 = el('div'); l2.appendChild(el('div', 'fp-pfs-lab', FP.t('Língua do áudio'))); l2.appendChild(segOf('pf-audio', SUB_LANGS.map(function (o) { return [o[0], FP.t(o[1])]; }), d.audioLang, function (v) { d.audioLang = v; }, FP.t('Língua do áudio'))); f.appendChild(l2);
            var l3 = el('div'); l3.appendChild(el('div', 'fp-pfs-lab', FP.t('Legendas'))); l3.appendChild(segOf('pf-subs', SUB_LANGS.map(function (o) { return [o[0], FP.t(o[1])]; }), d.subLang, function (v) { d.subLang = v; }, FP.t('Legendas'))); f.appendChild(l3);
            f.appendChild(err);
            var acts = el('div', 'fp-pfs-acts'), ok = el('button', 'fp-pf-btn is-main', isNew ? FP.t('Criar perfil') : FP.t('Guardar')); ok.type = 'button'; ok.setAttribute('data-fp', 'pf-save');
            ok.addEventListener('click', function () {
                var nm = inp.value.replace(/\s+/g, ' ').trim(); err.hidden = true;
                if (!nm) { err.textContent = FP.t('Escreve um nome.'); err.hidden = false; inp.focus(); return; }
                d.name = nm; ok.disabled = true;
                (isNew ? P.create(d) : P.update(p.id, d)).then(listView, function (e) { ok.disabled = false; err.textContent = e && e.api && e.api.code === 10 ? FP.t('Já tens 5 perfis.') : FP.t('Sem ligação. Tenta outra vez.'); err.hidden = false; });
            });
            acts.appendChild(ok); f.appendChild(acts);
            if (!isNew) {
                var del = el('button', 'fp-pf-btn fp-pfs-del', FP.t('Apagar perfil')); del.type = 'button'; del.setAttribute('data-fp', 'pf-delete');
                del.addEventListener('click', function () {
                    FP.confirmBox(FP.t('Apagar o perfil {n}? A lista e o histórico deste perfil perdem-se.', { n: p.name }), FP.t('Apagar'), function () {
                        P.remove(p.id).then(function (was) { if (was) FP.router.go('#/perfis'); else listView(); }, function () { err.textContent = FP.t('Sem ligação. Tenta outra vez.'); err.hidden = false; });
                    }, 'pf-confirm-delete');
                }); acts.appendChild(del);
            }
            card.appendChild(f);
        }
        function freeAvatar() { var used = P.list().map(function (x) { return x.avatar; }); return FP.avatarIds.filter(function (a) { return used.indexOf(a) < 0; })[0] || 'a1'; }
        listView(); body.appendChild(wrap);
        P.load().then(function () { if (card.querySelector('.fp-pfs-list')) listView(); }, function () {});
    }

    // ---------- página: pílulas em cima e cartões grandes ----------
    function sections() {
        var s = [{ id: 'conta', title: FP.t('Conta') }];
        if (FP.api.signedIn() && FP.profiles) s.push({ id: 'perfis', title: FP.t('Perfis ({n} de {m})', { n: FP.profiles.list().length, m: FP.profiles.MAX }) });
        s.push({ id: 'interface', title: FP.t('Interface') });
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
            if (id === 'conta') { var g = el('div', 'fp-sa-grid'), c = el('div', 'fp-sa-card fp-sa-wide'); c.appendChild(account()); g.appendChild(c); body.appendChild(g); accountSlot(); if (FP.dl && FP.dl.supported()) body.appendChild(downloadsCard()); body.appendChild(versionLine()); if (FP.win) body.appendChild(diagnosticsLine()); }
            else if (id === 'perfis') { profilesCard(body, function (t) { var tb = tabs.querySelector('[data-id=perfis]'); if (tb) tb.textContent = t; }); }
            else if (id === 'interface') { body.appendChild(langCard()); body.appendChild(zoomCard()); body.appendChild(amoledCard()); body.appendChild(audioCard()); }
            else if (id === 'leitor') { if (FP.hasNative()) body.appendChild(translateCard()); if (hasSubtitleTest()) body.appendChild(subtitleTestCard()); }
        }
        // «Convites» (só o dono) ou «O meu código» (contas por código): mostra-se logo pelo que ficou guardado e confirma-se com a conta
        function accountSlot() {
            if (!FP.api.signedIn()) return;
            var slot = el('div'), shown = null; body.appendChild(slot);
            function fill() {
                var key = FP.api.isAdmin() ? 'admin' : FP.api.isGuest() ? 'guest:' + FP.api.myCode() + ':' + FP.api.label() : '';
                if (key === shown) return;
                shown = key; slot.replaceChildren();
                if (key === 'admin') slot.appendChild(inviteRow(function () { invitesView(body, function () { show('conta'); }); }));
                else if (key) { slot.appendChild(myCodeCard()); var m = body.querySelector('.fp-set-account .fp-menu-mail'); if (m) m.textContent = FP.api.label(); }
            }
            fill();
            if (!FP.offline) FP.api.refreshUser().then(function () { if (slot.isConnected) fill(); }, function () {});
        }
        list.forEach(function (s) { var t = el('button', 'fp-sa-tab', s.title); t.type = 'button'; t.setAttribute('role', 'tab'); t.dataset.id = s.id; t.setAttribute('data-fp', 'tab-' + s.id); t.addEventListener('click', function () { show(s.id); }); tabs.appendChild(t); });
        page.appendChild(tabs); page.appendChild(body); show((/[?&]sec=(\w+)/.exec(location.hash) || [])[1] || 'conta');
        return { el: page, destroy: function () {} };
    });
})(window);
