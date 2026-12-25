// Definições do FramePlay: no telemóvel, uma lista por grupos com páginas próprias para as escolhas; no tablet e no computador, os grupos à esquerda e o conteúdo à direita.
// Só há linhas para o que funciona neste aparelho (a app de cada um diz o que tem pela ponte nativa).
(function (w) {
    'use strict';
    var FP = w.FP, el = FP.el;

    var ZOOMS = [[75, '75%'], [100, '100%'], [125, '125%'], [150, '150%'], [175, '175%']];
    function native() { return w.FramePlayNative || w.GabiFlixNative; }

    // versão do app no fim da conta; 7 toques seguidos abrem o modo escondido "Teste de legendas" (só no app Android, onde existe a ponte nativa)
    function versionLine() {
        var num = appVersion(), v = el('div', 'fp-sa-d', 'FramePlay' + (num ? ' ' + num : '')), n = 0, t0 = 0;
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
            sh.addEventListener('click', function () { navigator.share({ text: FP.t('O teu código do FramePlay: {c}. Na app, escolhe «Código de convite».', { c: value }) }).catch(function () {}); });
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
        see.addEventListener('click', function () { see.hidden = true; codeBox(box, mine, FP.t('Na app, escolhe «Código de convite».')); var sh = box.querySelector('[data-fp=convite-partilhar]'); if (sh) sh.remove(); });
        c.appendChild(see); c.appendChild(box); return g;
    }
    function invitesView(body, goBack) {
        var wrap = el('div', 'fp-sa-grid'), card = el('div', 'fp-sa-card fp-sa-wide'), f = el('div', 'fp-pfs-ed'); wrap.setAttribute('data-fp', 'convites'); wrap.appendChild(card); card.appendChild(f);
        // no telemóvel o título e o «voltar» são os do cabeçalho
        if (goBack) { var back = el('button', 'fp-pfs-back', '‹ ' + FP.t('Conta')); back.type = 'button'; back.setAttribute('data-fp', 'convites-voltar'); back.addEventListener('click', goBack); f.appendChild(back); f.appendChild(el('div', 'fp-sa-t', FP.t('Convites'))); }
        f.appendChild(el('div', 'fp-sa-d', FP.t('Cada código é a conta de uma pessoa: cria-a no primeiro uso (até 30 dias) e serve para entrar em todos os aparelhos dela.')));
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

    // "Língua do áudio preferida": as fontes com essa língua aparecem primeiro na escolha de fontes e «Tocar a melhor» prefere-as. É a do perfil em uso (gravada na conta; o leitor usa a mesma)
    var AUDIO_LANGS = [['', 'Qualquer'], ['pt', 'Português'], ['en', 'Inglês'], ['de', 'Alemão'], ['es', 'Espanhol'], ['fr', 'Francês'], ['it', 'Italiano']];
    // ---------- Perfis (N de 5): lista, adicionar, editar e apagar. Só aqui se gerem os perfis ----------
    var SUB_LANGS = [['', 'Qualquer'], ['pt', 'Português'], ['en', 'Inglês'], ['de', 'Alemão'], ['es', 'Espanhol'], ['fr', 'Francês'], ['it', 'Italiano']];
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
            var l3 = el('div'); l3.appendChild(el('div', 'fp-pfs-lab', FP.t('Legendas'))); l3.appendChild(segOf('pf-subs', SUB_LANGS.map(function (o) { return [o[0], FP.t(o[0] ? o[1] : 'Automática')]; }), d.subLang, function (v) { d.subLang = v; }, FP.t('Legendas'))); f.appendChild(l3);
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


    // ---------- peças ----------
    function chevron() { var c = el('span', 'fp-df-chev', '›'); c.setAttribute('aria-hidden', 'true'); return c; }
    // uma linha: texto (e nota por baixo), valor à direita e «›»; com o.on (true/false) é um interruptor
    function row(label, o) {
        o = o || {};
        var b = el('button', 'fp-df-row'); b.type = 'button'; if (o.fp) b.setAttribute('data-fp', o.fp);
        var t = el('span', 'fp-df-t'); t.appendChild(el('span', 'fp-df-l', label)); if (o.sub) t.appendChild(el('small', null, o.sub)); b.appendChild(t);
        var v = el('span', 'fp-df-v', o.value == null ? '' : o.value); b.appendChild(v); b.value_ = v;
        if (o.on != null) {
            var on = !!o.on, sw = el('span', 'fp-df-sw'); sw.setAttribute('aria-hidden', 'true'); sw.appendChild(el('i')); b.appendChild(sw);
            b.setAttribute('role', 'switch'); b.setAttribute('aria-checked', String(on));
            b.addEventListener('click', function () { on = !on; b.setAttribute('aria-checked', String(on)); o.fn(on); });
        } else {
            if (o.chev !== false) b.appendChild(chevron());
            if (o.fn) b.addEventListener('click', o.fn);
        }
        return b;
    }
    function group(title, rows, note) {
        var g = el('section', 'fp-df-g'), c = el('div', 'fp-df-card');
        if (title) g.appendChild(el('h2', null, title));
        rows.forEach(function (r) { if (r) c.appendChild(r); });
        if (!c.children.length) return null;
        g.appendChild(c); if (note) g.appendChild(el('p', 'fp-df-note', note));
        return g;
    }
    // escolha de uma entre várias: uma linha por opção, com o visto na escolhida
    function choices(fp, label, opts, now, pick) {
        var g = group(null, opts.map(function (o) {
            var b = el('button', 'fp-df-row fp-df-opt'); b.type = 'button'; b.setAttribute('role', 'radio'); b.dataset.v = o[0]; b.setAttribute('data-fp', o[2]);
            var t = el('span', 'fp-df-t', o[1]); if (o[3]) t.setAttribute('lang', o[3]); b.appendChild(t);
            var ok = el('span', 'fp-df-ok'); ok.setAttribute('aria-hidden', 'true'); b.appendChild(ok);
            b.addEventListener('click', function () { if (b.dataset.v === String(now())) return; pick(o[0]); paint(); });
            return b;
        })), card = g.querySelector('.fp-df-card');
        card.setAttribute('role', 'radiogroup'); card.setAttribute('aria-label', label); card.setAttribute('data-fp', fp);
        function paint() { var cur = String(now()); [].forEach.call(card.children, function (b) { var on = b.dataset.v === cur; b.classList.toggle('is-on', on); b.setAttribute('aria-checked', String(on)); }); }
        paint(); return g;
    }
    function go(sec) { FP.router.go('#/settings' + (sec ? '?sec=' + sec : '')); }
    function langLabel(code, none) { var f = code && AUDIO_LANGS.filter(function (o) { return o[0] === code; })[0]; return FP.t(f ? f[1] : none); }
    function subOpts(prefix) { return AUDIO_LANGS.map(function (o) { return [o[0], FP.t(o[0] ? o[1] : 'Automática'), prefix + (o[0] || 'none')]; }); }
    function audioNow() { return FP.profiles ? FP.profiles.audioLang() : FP.settings.get('audioLang') || ''; }
    function subNow() { var p = FP.profiles && FP.profiles.current(); return String((p ? p.subLang : FP.settings.get('subLang')) || ''); }
    function zoomNow() { var z = FP.settings.get('interfaceScale'); return FP.normScale ? FP.normScale(z) : z; }
    function appVersion() { var m = (FP.win ? /GabiFlixApp\/mac\/([\d.]+)/ : /GabiFlixApp\/(?:mac\/)?([\d.]+)/).exec(navigator.userAgent); return m ? m[1] : ''; }

    // as novidades da versão instalada: o mesmo ficheiro que vai no aviso de versão nova (novidades/<app>/<versão>.txt); sem ele não há linha
    function news() {
        var v = appVersion(), app = FP.win ? 'windows' : FP.app;
        if (!app || !v) return Promise.resolve([]);
        return fetch('../novidades/' + app + '/' + v + '.txt', { cache: 'no-cache' }).then(function (r) { return r.ok ? r.text() : ''; }).then(function (text) {
            function of(l) { return text.split('\n').filter(function (x) { return x.indexOf(l + ':') === 0; }).map(function (x) { return x.slice(l.length + 1).trim(); }).slice(0, 3); }
            var own = of(FP.lang()); return own.length ? own : of('en');
        }).catch(function () { return []; });
    }

    // ---------- conta ----------
    function me() {
        var p = FP.profiles && FP.profiles.current(), c = el('div', 'fp-set-account'), av = el('div', 'fp-menu-avatar'), d = el('div', 'fp-df-t');
        if (p) { av.classList.add('is-prof'); av.appendChild(FP.avatar(p.avatar)); d.appendChild(el('b', null, p.name)); }
        d.appendChild(el('div', 'fp-menu-mail', FP.api.label() || FP.t('Conta')));
        c.appendChild(av); c.appendChild(d);
        if (FP.profiles) { var b = el('button', 'fp-df-link', FP.t('Trocar de perfil')); b.type = 'button'; b.setAttribute('data-fp', 'set-troca'); b.addEventListener('click', function () { FP.router.go('#/perfis'); }); c.appendChild(b); }
        return c;
    }
    function logout(cls) {
        var b = el('button', cls, FP.t('Terminar sessão')); b.type = 'button'; b.setAttribute('data-fp', 'set-logout');
        b.addEventListener('click', function () { if (FP.api.signedIn()) { FP.api.logout(); FP.store.lib = null; FP.store.addons = null; } FP.router.go('#/login'); });
        return b;
    }
    // «Perfis» e, só para o dono, «Convites»; nas contas por código, o cartão «O meu código» vem por baixo
    function accountGroup(box, title) {
        var P = FP.profiles, profiles = P && row(FP.t('Perfis'), { fp: 'tab-perfis', fn: function () { go('perfis'); } });
        function count() { if (profiles && P.list().length) profiles.value_.textContent = FP.t('{n} de {m}', { n: P.list().length, m: P.MAX }); }
        var g = group(title, [profiles]); if (!g) return;
        count(); if (P) P.load().then(count, function () {});
        box.appendChild(g);
        var card = g.querySelector('.fp-df-card'), extra = el('div'), shown = null; box.appendChild(extra);
        function fill() {
            var key = FP.api.isAdmin() ? 'admin' : FP.api.isGuest() ? 'guest:' + FP.api.myCode() + ':' + FP.api.label() : '';
            if (key === shown) return;
            shown = key; extra.replaceChildren();
            var old = card.querySelector('[data-fp=set-convites]'); if (old) old.remove();
            if (key === 'admin') {
                var r = row(FP.t('Convites'), { fp: 'set-convites', fn: function () { go('convites'); } }); card.appendChild(r);
            } else if (key) { extra.appendChild(myCodeCard()); var m = box.querySelector('.fp-set-account .fp-menu-mail') || document.querySelector('.fp-set-account .fp-menu-mail'); if (m) m.textContent = FP.api.label(); }
        }
        fill();
        if (!FP.offline) FP.api.refreshUser().then(function () { if (extra.isConnected) fill(); }, function () {});
    }

    // ---------- serviços no Início: quais e por que ordem (neste aparelho, por perfil) ----------
    function servicesPage(box) {
        box.appendChild(el('p', 'fp-df-intro', FP.t('Escolhe o que aparece no Início. Arrasta para mudar a ordem.')));
        var list = FP.homeServices.all(), card = el('div', 'fp-df-card'), g = el('section', 'fp-df-g'); g.setAttribute('data-fp', 'set-servicos'); g.appendChild(card); box.appendChild(g);
        function save() { FP.homeServices.save(list); }
        function move(from, to) {
            if (to < 0 || to >= list.length || to === from) return false;
            list.splice(to, 0, list.splice(from, 1)[0]);
            var rows = card.children, node = rows[from]; card.insertBefore(node, to > from ? rows[to].nextSibling : rows[to]);
            save(); return true;
        }
        list.forEach(function (it) {
            var s = it.s, r = el('div', 'fp-df-row fp-df-svc'); r.setAttribute('data-fp', 'svc-' + s.id); r.classList.toggle('is-off', !it.on);
            var grip = el('button', 'fp-df-grip'); grip.type = 'button'; grip.setAttribute('aria-label', FP.t('Mover {s}: setas para cima e para baixo', { s: s.name })); for (var i = 0; i < 3; i++) grip.appendChild(el('i'));
            var logo = el('span', 'fp-df-logo'), name = el('span', 'fp-df-t', s.name);
            FP.logos.when(s.id, function (lg) { if (lg) logo.appendChild(FP.logos.img(lg, function () {})); });
            var sw = el('button', 'fp-df-swb'); sw.type = 'button'; sw.setAttribute('role', 'switch'); sw.setAttribute('aria-checked', String(it.on)); sw.setAttribute('aria-label', s.name);
            var knob = el('span', 'fp-df-sw'); knob.appendChild(el('i')); sw.appendChild(knob);
            sw.addEventListener('click', function () {
                if (it.on && list.filter(function (x) { return x.on; }).length === 1) { FP.toast('error', FP.t('Fica pelo menos um serviço no Início.')); return; }
                it.on = !it.on; sw.setAttribute('aria-checked', String(it.on)); r.classList.toggle('is-off', !it.on); save();
            });
            grip.addEventListener('keydown', function (e) {
                var d = e.key === 'ArrowUp' ? -1 : e.key === 'ArrowDown' ? 1 : 0; if (!d) return;
                e.preventDefault(); e.stopPropagation(); if (move(list.indexOf(it), list.indexOf(it) + d)) grip.focus();
            });
            grip.addEventListener('pointerdown', function (e) {
                e.preventDefault(); r.classList.add('is-drag');
                function over(ev) {
                    var at = list.indexOf(it), h = r.offsetHeight, box2 = r.getBoundingClientRect();
                    if (ev.clientY < box2.top - h / 2) move(at, at - 1); else if (ev.clientY > box2.bottom + h / 2) move(at, at + 1);
                }
                function end() { r.classList.remove('is-drag'); w.removeEventListener('pointermove', over); w.removeEventListener('pointerup', end); w.removeEventListener('pointercancel', end); }
                w.addEventListener('pointermove', over); w.addEventListener('pointerup', end); w.addEventListener('pointercancel', end);
            });
            r.appendChild(grip); r.appendChild(logo); r.appendChild(name); r.appendChild(sw); card.appendChild(r);
        });
    }

    // ---------- os grupos ----------
    function watchGroup(title) {
        return group(title, [
            row(FP.t('Língua do áudio'), { fp: 'tab-audio', value: langLabel(audioNow(), 'Qualquer'), fn: function () { go('audio'); } }),
            row(FP.t('Legendas'), { fp: 'tab-legendas', value: langLabel(subNow(), 'Automática'), fn: function () { go('legendas'); } })
        ]);
    }
    function lookGroup(title) {
        var pref = FP.langPref();
        return group(title, [
            row(FP.t('Língua da app'), { fp: 'tab-lingua', value: pref === 'auto' ? FP.t('Automática') : FP.langName(pref), fn: function () { go('lingua'); } }),
            row(FP.t('Tamanho da interface'), { fp: 'tab-tamanho', value: zoomNow() + '%', fn: function () { go('tamanho'); } })
        ]);
    }
    function hasDownloads() { return !!(FP.dl && FP.dl.supported()); }
    function downloadsGroup(title) {
        var wifi = FP.dl.wifiOnly(), used = FP.dl.used();
        return group(title, [
            wifi == null ? null : row(FP.t('Só por Wi-Fi'), { fp: 'set-wifi', on: wifi, fn: FP.dl.setWifiOnly }),
            row(FP.t('Transferências'), { fp: 'set-downloads', value: used, fn: function () { FP.router.go('#/transferencias'); } })
        ]);
    }
    function homeGroup(title) {
        var l = FP.homeServices.all();
        return group(title, [row(FP.t('Serviços no Início'), { fp: 'tab-servicos', value: FP.t('{n} de {m}', { n: l.filter(function (x) { return x.on; }).length, m: l.length }), fn: function () { go('servicos'); } })]);
    }
    function helpGroup(title) {
        var N = native(), rows = [];
        if (N && typeof N.report === 'function') {
            var rep = row(FP.t('Reportar um problema'), { fp: 'set-report', sub: FP.t('Envia o registo da app, sem dados da conta.'), chev: false, fn: function () {
                if (rep.disabled) return;
                rep.disabled = true; rep.value_.textContent = FP.t('A enviar…');
                w.gfReportDone = function (ok) { rep.disabled = !!ok; rep.value_.textContent = ok ? FP.t('Enviado') : FP.t('Não enviado'); };
                N.report();
            } });
            rows.push(rep);
        }
        if (hasSubtitleTest()) rows.push(row(FP.t('Teste de legendas'), { fp: 'set-subtest', sub: FP.t('Mede a sincronização automática das legendas em vários títulos.'), fn: openSubtitleTest }));
        if (N && typeof N.copyDiagnostics === 'function') {
            var diag = row(FP.t('Copiar informações do PC'), { fp: 'set-diag', chev: false, fn: function () { w.gfDiagDone = function (ok) { if (ok) diag.value_.textContent = FP.t('Copiado'); }; N.copyDiagnostics(); } });
            rows.push(diag);
        }
        return group(title, rows);
    }
    function aboutGroup(title) {
        var fresh = row(FP.t('Novidades desta versão'), { fp: 'tab-novidades', fn: function () { go('novidades'); } });
        var g = group(title, [fresh, row(FP.t('Procurar atualização'), { fp: 'set-update', value: appVersion() ? 'FramePlay ' + appVersion() : '', chev: false, fn: function () { FP.update(); } })]);
        fresh.hidden = true; news().then(function (l) { fresh.hidden = !l.length; });
        return g;
    }
    function addonsGroup(title) { return group(title, [row('Addons', { fp: 'set-addons', fn: function () { FP.router.go('#/addons'); } })]); }

    // ---------- as páginas das escolhas ----------
    var TITLES = { perfis: 'Perfis', convites: 'Convites', audio: 'Língua do áudio', legendas: 'Legendas', lingua: 'Língua da app', tamanho: 'Tamanho da interface', servicos: 'Serviços no Início', novidades: 'Novidades desta versão' };
    function detail(box, sec) {
        if (sec === 'perfis' && FP.profiles) profilesCard(box, function () {});
        else if (sec === 'convites') { if (FP.api.isAdmin()) invitesView(box, FP.form() === 'phone' ? null : function () { go('conta'); }); }
        else if (sec === 'audio') box.appendChild(choices('set-audioLang', FP.t('Língua do áudio'), AUDIO_LANGS.map(function (o) { return [o[0], FP.t(o[1]), 'audio-' + (o[0] || 'none')]; }), audioNow, function (v) {
            if (!FP.profiles) { FP.settings.set('audioLang', v); return; }
            FP.profiles.saveAudio(v).catch(function () { go('audio'); FP.router.refresh(); FP.toast('error', FP.t('Não foi possível guardar'), FP.t('Verifica a ligação e tenta de novo.')); });
        }));
        if (sec === 'audio') box.appendChild(el('p', 'fp-df-note', FP.t('Na escolha de fontes, as que têm esta língua de áudio aparecem primeiro e «Tocar a melhor» prefere-as. Só conta entre as fontes 4K e 1080p.')));
        if (sec === 'legendas') {
            box.appendChild(choices('set-subLang', FP.t('Legendas'), subOpts('sub-'), subNow, function (v) {
                FP.settings.set('subLang', v); if (FP.profiles) FP.profiles.savePref({ subLang: v });
            }));
            if (FP.hasNative()) {
                var mac = !FP.win && FP.app === 'mac';
                box.appendChild(group(FP.t('Tradução'), [row(FP.t('Tradução no aparelho'), { fp: 'set-traducaoAparelho', on: FP.settings.get('traducaoAparelho') !== false, fn: function (on) { FP.settings.set('traducaoAparelho', on); } })],
                    mac ? FP.t('Quando um título não tem legendas na tua língua, traduz a inglesa neste Mac com o tradutor da Apple (em português, o do Brasil), em segundo plano. Só se usa como último recurso.')
                    : FP.win ? FP.t('Quando um título não tem legendas na tua língua, traduz a inglesa neste PC, em segundo plano. Na primeira vez descarrega o modelo dessa língua (cerca de 36 MB). Só se usa como último recurso.')
                    : FP.t('Quando um título não tem legendas na tua língua, traduz a inglesa neste telemóvel, em segundo plano. Na primeira vez descarrega o modelo dessa língua (cerca de 36 MB). Só se usa como último recurso.')));
            }
        }
        if (sec === 'lingua') {
            box.appendChild(choices('set-lingua', FP.t('Língua da app'), [['auto', FP.t('Automática'), 'lang-auto']].concat(FP.langs.map(function (l) { return [l, FP.langName(l), 'lang-' + l, l]; })), FP.langPref,
                function (v) { FP.setLang(v); if (FP.profiles) FP.profiles.savePref({ appLang: v }); }));
            box.appendChild(el('p', 'fp-df-note', FP.t('A língua dos botões, menus e mensagens. Os títulos, as sinopses e as legendas ficam como vêm.')));
        }
        if (sec === 'tamanho') {
            box.appendChild(choices('set-interfaceScale', FP.t('Tamanho da interface'), ZOOMS.map(function (o) { return [o[0], o[1], 'zoom-' + o[0]]; }), zoomNow, function (v) { FP.settings.set('interfaceScale', v); }));
            box.appendChild(el('p', 'fp-df-note', FP.t('Aumenta ou diminui tudo o que vês no ecrã.')));
        }
        if (sec === 'servicos') servicesPage(box);
        if (sec === 'novidades') {
            var ul = el('ul', 'fp-df-news'); ul.setAttribute('data-fp', 'set-novidades'); box.appendChild(ul);
            news().then(function (l) { l.forEach(function (t) { ul.appendChild(el('li', null, t)); }); });
        }
    }

    // ---------- a página ----------
    var ICONS = {
        conta: 'M12 12a4 4 0 1 0 0-8 4 4 0 0 0 0 8zM4.5 20c1-3.6 4-5.5 7.5-5.5s6.5 1.9 7.5 5.5', ver: 'M8 5.5v13l11-6.5z', legendas: 'M4 6h16v12H4zM7 14h4M14 14h3M7 11h2M12 11h5',
        aspeto: 'M4 5h16v11H4zM9 20h6M12 16v4', transferencias: 'M12 4v10m0 0l-4-4m4 4l4-4M5 19h14', inicio: 'M4 11l8-7 8 7v8a1 1 0 0 1-1 1h-4v-6h-6v6H5a1 1 0 0 1-1-1z',
        addons: 'M5 5h6v6H5zM13 5h6v6h-6zM5 13h6v6H5zM16 13v6M13 16h6', ajuda: 'M12 4a8 8 0 1 0 0 16 8 8 0 0 0 0-16zM9.8 9.6a2.3 2.3 0 1 1 3.3 2.1c-.8.4-1.1.9-1.1 1.8M12 16.3v.1',
        sobre: 'M12 4a8 8 0 1 0 0 16 8 8 0 0 0 0-16zM12 11v5M12 8v.1'
    };
    var PARENT = { perfis: 'conta', convites: 'conta', audio: 'ver', lingua: 'aspeto', tamanho: 'aspeto', interface: 'aspeto', novidades: 'sobre', servicos: 'inicio', leitor: 'ajuda' };
    function secNow() { var m = /[?&]sec=(\w+)/.exec(location.hash); return m ? m[1] : ''; }
    function phonePage(page) {
        var sec = secNow(), col = el('div', 'fp-df-col'); page.appendChild(col);
        if (TITLES[sec]) {
            col.setAttribute('data-sec', sec);
            detail(col, sec); return; }
        col.appendChild(me());
        accountGroup(col, FP.t('Conta'));
        [watchGroup(FP.t('Ver')), lookGroup(FP.t('Aspeto')), hasDownloads() ? downloadsGroup(FP.t('Transferências')) : null, homeGroup(FP.t('Início')), addonsGroup(null), helpGroup(FP.t('Ajuda')), aboutGroup(FP.t('Sobre'))]
            .forEach(function (g) { if (g) col.appendChild(g); });
        col.appendChild(logout('fp-df-out')); col.appendChild(versionLine());
    }
    function widePage(page) {
        var sec = secNow() || 'conta', nav = el('nav', 'fp-df-nav'), list = el('div', 'fp-df-tabs'), det = el('div', 'fp-df-det'), col = el('div', 'fp-df-col');
        var on = PARENT[sec] || sec;
        var items = [['conta', 'Conta'], ['ver', 'Ver'], ['legendas', 'Legendas'], ['aspeto', 'Aspeto'], hasDownloads() ? ['transferencias', 'Transferências'] : null, ['inicio', 'Início'], ['addons', 'Addons'], helpGroup(null) ? ['ajuda', 'Ajuda'] : null, ['sobre', 'Sobre']].filter(Boolean);
        if (!items.some(function (x) { return x[0] === on; })) sec = on = 'conta';
        list.setAttribute('role', 'tablist');
        items.forEach(function (x) {
            var t = el('button', 'fp-df-tab' + (x[0] === on ? ' is-on' : '')); t.appendChild(FP.svg(ICONS[x[0]], 18, false, 1.8)); t.appendChild(el('span', null, FP.t(x[1]))); t.type = 'button'; t.setAttribute('role', 'tab'); t.setAttribute('aria-selected', String(x[0] === on)); t.dataset.id = x[0]; t.setAttribute('data-fp', 'tab-' + x[0]);
            t.addEventListener('click', function () { if (x[0] === 'addons') { FP.router.go('#/addons'); return; } go(x[0]); });
            list.appendChild(t);
        });
        nav.appendChild(list); nav.appendChild(logout('fp-df-out')); page.appendChild(nav); det.appendChild(col); page.appendChild(det);
        col.setAttribute('data-sec', sec);
        var title = TITLES[sec] || (items.filter(function (x) { return x[0] === on; })[0] || [])[1];
        col.appendChild(el('h2', 'fp-df-h', FP.t(title)));
        if (sec === 'conta') { col.appendChild(me()); accountGroup(col, null); }
        else if (sec === 'ver') col.appendChild(watchGroup(null));
        else if (sec === 'aspeto' || sec === 'interface') col.appendChild(lookGroup(null));
        else if (sec === 'transferencias') col.appendChild(downloadsGroup(null));
        else if (sec === 'inicio') servicesPage(col);
        else if (sec === 'ajuda' || sec === 'leitor') { var h = helpGroup(null); if (h) col.appendChild(h); col.appendChild(versionLine()); }
        else if (sec === 'sobre') { col.appendChild(aboutGroup(null)); col.appendChild(versionLine()); }
        else detail(col, sec);
    }
    FP.router.add('settings', function () {
        var page = el('div', 'fp-set fp-sa');
        // telemóvel, numa subpágina: o cabeçalho leva o título dela e a seta de cima volta às Definições
        function title() {
            var sec = secNow(), sub = FP.form() === 'phone' && TITLES[sec], t = document.querySelector('.fp-top .fp-logo-title');
            document.documentElement.toggleAttribute('data-fp-sub', !!sub);
            if (t) t.textContent = FP.t(sub || 'Definições');
        }
        function draw() {
            var wide = FP.form() !== 'phone';
            page.classList.toggle('is-wide', wide); page.replaceChildren();
            (wide ? widePage : phonePage)(page);
            title();
        }
        // rodar o tablet ou alargar a janela troca entre os dois desenhos
        function resize() { if ((FP.form() !== 'phone') !== page.classList.contains('is-wide')) draw(); }
        draw(); w.addEventListener('resize', resize);
        return { el: page, shown: title,
            // depois de trocar a língua o cabeçalho já não existe: aí deixa-se o router refazer tudo
            update: function () { if (!document.querySelector('.fp-top')) return false; draw(); w.scrollTo(0, 0); return true; },
            destroy: function () { w.removeEventListener('resize', resize); document.documentElement.removeAttribute('data-fp-sub'); } };
    });
})(window);
