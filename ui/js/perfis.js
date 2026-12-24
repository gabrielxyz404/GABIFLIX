// Perfis da conta (até 5, como a Netflix): nome, avatar e línguas por perfil; a biblioteca (Mais tarde, Continuar a ver, vistos) é por perfil e os addons são da conta.
// O perfil em uso vive na janela (sessionStorage 'fp.perfil'): uma janela nova mostra sempre «Quem está a ver?»; recarregar a página não.
// Línguas: a da app aplica-se ao escolher (FP.setLang), a do áudio e a das legendas ficam em FP.settings (audioLang, subLang), como as lia o resto da app.
(function (w) {
    'use strict';
    var FP = w.FP, el = FP.el, MAX = 5, KEY = 'fp.perfil', CACHE = 'fp.perfis';
    var list = FP.ls.getJSON(CACHE, null), cur = '', loaded = false, loading = null;
    try { cur = sessionStorage.getItem(KEY) || ''; } catch (e) {}
    if (!Array.isArray(list)) list = [];

    // ---------- avatares: 12 desenhos nossos (cabeça de uma forma simples, corpo redondo, olhos; os 6 últimos sorriem) ----------
    var COLORS = [['#e50914', '#ff6b6b'], ['#2563eb', '#60a5fa'], ['#16a34a', '#86efac'], ['#f59e0b', '#fde68a'], ['#9333ea', '#d8b4fe'], ['#0d9488', '#99f6e4'],
        ['#db2777', '#f9a8d4'], ['#ea580c', '#fdba74'], ['#4f46e5', '#a5b4fc'], ['#65a30d', '#d9f99d'], ['#0284c7', '#7dd3fc'], ['#475569', '#cbd5e1']];
    function head(shape, b) {
        return [
            '<circle cx="100" cy="90" r="46" fill="' + b + '"/>',
            '<rect x="52" y="46" width="96" height="96" rx="30" fill="' + b + '"/>',
            '<polygon points="100,36 154,132 46,132" fill="' + b + '"/>',
            '<circle cx="100" cy="92" r="46" fill="none" stroke="' + b + '" stroke-width="18"/>',
            '<path d="M56 134Q100 12 144 134Z" fill="' + b + '"/>',
            '<rect x="58" y="48" width="84" height="84" rx="10" transform="rotate(45 100 90)" fill="' + b + '"/>'
        ][shape];
    }
    FP.avatarIds = []; for (var n = 1; n <= 12; n++) FP.avatarIds.push('a' + n);
    function svgOf(id) {
        var i = Math.max(0, Math.min(11, (parseInt(String(id).slice(1), 10) || 1) - 1)), c = COLORS[i], a = c[0], b = c[1], sh = i % 6, ey = sh === 2 ? 110 : 94;
        var mouth = i >= 6 ? '<path d="M86 ' + (ey + 16) + 'Q100 ' + (ey + 28) + ' 114 ' + (ey + 16) + '" fill="none" stroke="' + a + '" stroke-width="6" stroke-linecap="round"/>' : '';
        return '<svg viewBox="0 0 200 200" width="100%" height="100%" aria-hidden="true" focusable="false"><rect width="200" height="200" fill="' + a + '"/>' + head(sh, b) +
            '<rect x="40" y="146" width="120" height="74" rx="36" fill="' + b + '"/><circle cx="84" cy="' + ey + '" r="7" fill="' + a + '"/><circle cx="116" cy="' + ey + '" r="7" fill="' + a + '"/>' + mouth + '</svg>';
    }
    // devolve um <span class="fp-pf-av"> com o desenho (o tamanho vem do CSS do sítio onde está)
    FP.avatar = function (id, cls) { var s = el('span', 'fp-pf-av' + (cls ? ' ' + cls : '')); s.setAttribute('data-avatar', id); s.innerHTML = svgOf(id); return s; };

    // ---------- estado ----------
    function save() { FP.ls.setJSON(CACHE, list); }
    function find(id) { for (var i = 0; i < list.length; i++) if (list[i].id === id) return list[i]; return null; }
    var P = FP.profiles = {
        MAX: MAX,
        list: function () { return list.slice(); },
        id: function () { return cur; },
        current: function () { return cur ? find(cur) : null; },
        loaded: function () { return loaded; },
        // lê os perfis da conta; um perfil escolhido que já não existe (apagado noutro aparelho) deixa de estar em uso
        load: function (force) {
            if (loading && !force) return loading;
            loading = FP.api.profiles().then(function (r) {
                list = (r && r.profiles) || []; loaded = true; save(); loading = null;
                if (cur && !find(cur)) { P.clear(); FP.emit('profile-gone'); }
                FP.emit('profiles'); return list;
            }, function (e) { loading = null; throw e; });
            return loading;
        },
        reset: function () { list = []; cur = ''; loaded = false; loading = null; FP.ls.del(CACHE); try { sessionStorage.removeItem(KEY); } catch (e) {} },
        clear: function () { cur = ''; try { sessionStorage.removeItem(KEY); } catch (e) {} if (FP.store) FP.store.switchProfile(); },
        // aplica as línguas do perfil (app, áudio, legendas)
        apply: function (p) {
            FP.settings.set('audioLang', p.audioLang || ''); FP.settings.set('subLang', p.subLang || '');
            if (FP.langPref() !== (p.appLang || 'auto')) FP.setLang(p.appLang || 'auto');
        },
        // escolhe o perfil: línguas aplicadas já, biblioteca do perfil carregada (cópia local primeiro)
        select: function (id) {
            var p = find(id); if (!p) return Promise.reject(new Error('perfil'));
            cur = id; try { sessionStorage.setItem(KEY, id); } catch (e) {}
            P.apply(p);
            var done = FP.store.switchProfile();
            FP.emit('profile', p);
            return done;
        },
        create: function (d) {
            return FP.api.profileCreate(d).then(function (p) { list.push(p); save(); FP.emit('profiles'); return p; });
        },
        update: function (id, patch) {
            return FP.api.profileUpdate(id, patch).then(function (p) {
                for (var i = 0; i < list.length; i++) if (list[i].id === id) list[i] = p;
                save(); if (id === cur) P.apply(p);
                FP.emit('profiles'); if (id === cur) FP.emit('profile', p); return p;
            });
        },
        // a língua do áudio que vale: a do perfil em uso (a conta manda); sem perfil, a deste aparelho
        audioLang: function () { var p = P.current(); return String((p ? p.audioLang : FP.settings.get('audioLang')) || ''); },
        // Definições > «Língua do áudio preferida»: vale já e é gravada no perfil em uso; se a gravação falhar volta o valor antigo (e a promessa falha)
        saveAudio: function (code) {
            var p = P.current(), old = P.audioLang();
            FP.settings.set('audioLang', code);
            if (!p) return Promise.resolve();
            p.audioLang = code; save();
            return FP.api.profileUpdate(p.id, { audioLang: code }).catch(function (e) {
                var q = find(p.id);
                if (q && q.audioLang === code) { q.audioLang = old; save(); if (p.id === cur) FP.settings.set('audioLang', old); }
                throw e;
            });
        },
        // muda uma preferência do perfil em uso (Definições > Interface): a app já a aplicou, só falta guardá-la na conta
        savePref: function (patch) {
            var p = P.current(); if (!p) return Promise.resolve();
            Object.keys(patch).forEach(function (k) { p[k] = patch[k]; }); save();
            return FP.api.profileUpdate(p.id, patch).catch(function () {});
        },
        remove: function (id) {
            return FP.api.profileDelete(id).then(function () {
                list = list.filter(function (p) { return p.id !== id; }); save();
                var was = id === cur; if (was) P.clear();
                FP.emit('profiles'); return was;
            });
        }
    };
    FP.on('signedout', function () { P.reset(); });

    // ---------- folha de escolha do avatar ----------
    FP.avatarSheet = function (selected, onPick) {
        var old = document.getElementById('fp-pf-sheet'); if (old) old.remove();
        var root = el('div', 'fp-pf-modal'); root.id = 'fp-pf-sheet'; root.setAttribute('data-fp', 'pf-avatars');
        var card = el('div', 'fp-pf-modal-card'); card.setAttribute('role', 'dialog'); card.setAttribute('aria-modal', 'true'); card.setAttribute('aria-label', FP.t('Escolher imagem'));
        card.appendChild(el('div', 'fp-pf-modal-t', FP.t('Escolher imagem')));
        var g = el('div', 'fp-pf-avgrid'), first = null;
        FP.avatarIds.forEach(function (id) {
            var b = el('button', 'fp-pf-avbtn' + (id === selected ? ' is-on' : '')); b.type = 'button'; b.setAttribute('data-fp', 'avatar-' + id); b.setAttribute('aria-label', FP.t('Imagem {n}', { n: id.slice(1) })); b.setAttribute('aria-pressed', id === selected ? 'true' : 'false');
            b.appendChild(FP.avatar(id)); b.addEventListener('click', function () { close(); onPick(id); }); g.appendChild(b); if (!first || id === selected) first = b;
        });
        card.appendChild(g);
        function close() { document.removeEventListener('keydown', key, true); root.remove(); }
        function key(e) { if (e.key === 'Escape') { e.preventDefault(); e.stopPropagation(); close(); } }
        root.addEventListener('click', function (e) { if (e.target === root) close(); });
        document.addEventListener('keydown', key, true);
        root.appendChild(card); document.body.appendChild(root); try { first.focus({ preventScroll: true }); } catch (e) {}
        return close;
    };
    // confirmação simples (Apagar): devolve o fecho
    FP.confirmBox = function (text, okLabel, onOk, id, other) {
        var old = document.getElementById('fp-pf-confirm'); if (old) old.remove();
        var root = el('div', 'fp-pf-modal'); root.id = 'fp-pf-confirm'; root.setAttribute('data-fp', id || 'confirm');
        var card = el('div', 'fp-pf-modal-card is-small'); card.setAttribute('role', 'alertdialog'); card.setAttribute('aria-modal', 'true');
        var t = el('div', 'fp-pf-modal-t', text); t.id = 'fp-pf-confirm-t'; card.setAttribute('aria-labelledby', t.id); card.appendChild(t);
        var row = el('div', 'fp-pf-modal-row'), no = el('button', 'fp-pf-btn', FP.t('Cancelar')), yes = el('button', 'fp-pf-btn is-danger', okLabel);
        no.type = 'button'; yes.type = 'button'; yes.setAttribute('data-fp', 'confirm-ok'); no.setAttribute('data-fp', 'confirm-cancel');
        function close() { document.removeEventListener('keydown', key, true); root.remove(); }
        function key(e) { if (e.key === 'Escape') { e.preventDefault(); e.stopPropagation(); close(); } }
        no.addEventListener('click', close); yes.addEventListener('click', function () { close(); onOk(); });
        root.addEventListener('click', function (e) { if (e.target === root) close(); });
        document.addEventListener('keydown', key, true);
        row.appendChild(no);
        if (other) { var mid = el('button', 'fp-pf-btn', other.label); mid.type = 'button'; mid.setAttribute('data-fp', 'confirm-other'); mid.addEventListener('click', function () { close(); other.fn(); }); row.appendChild(mid); }
        row.appendChild(yes); card.appendChild(row); root.appendChild(card); document.body.appendChild(root); try { no.focus({ preventScroll: true }); } catch (e) {}
    };

    // ---------- «Quem está a ver?» ----------
    function after() { var h = P.after; P.after = ''; return h && !/^#\/(perfis|login)/.test(h) ? h : '#/'; }
    FP.router.add('perfis', function () {
        var page = el('main', 'fp-pf-page'), box = el('div', 'fp-pf-box'), alive = true;
        var wm = el('div', 'fp-ini-wm fp-pf-wm'); wm.setAttribute('aria-hidden', 'true'); wm.setAttribute('translate', 'no'); wm.appendChild(el('span', 'fp-ini-wm-a', 'Frame')); wm.appendChild(el('span', 'fp-ini-wm-b', 'Play'));
        page.appendChild(wm); page.appendChild(box);
        function foot() {
            var out = el('button', 'fp-pf-link', FP.t('Terminar sessão')); out.type = 'button'; out.setAttribute('data-fp', 'pf-logout');
            out.addEventListener('click', function () { FP.api.logout(); FP.store.lib = null; FP.store.addons = null; FP.router.go('#/login'); });
            return out;
        }
        function choose(id, btn) {
            btn.disabled = true;
            P.select(id).then(function () { if (alive) FP.router.go(after()); }, function () { btn.disabled = false; });
        }
        function grid() {
            box.replaceChildren(); box.appendChild(el('h1', 'fp-pf-h', FP.t('Quem está a ver?')));
            var g = el('div', 'fp-pf-grid'); g.setAttribute('role', 'list'); g.setAttribute('data-n', String(list.length));
            list.forEach(function (p) {
                var b = el('button', 'fp-pf-card'); b.type = 'button'; b.setAttribute('role', 'listitem'); b.setAttribute('data-fp', 'pf-' + p.id); b.setAttribute('aria-label', p.name);
                b.appendChild(FP.avatar(p.avatar)); b.appendChild(el('span', 'fp-pf-name', p.name));
                b.addEventListener('click', function () { choose(p.id, b); }); g.appendChild(b);
            });
            box.appendChild(g); box.appendChild(foot());
            var f = g.querySelector(cur ? '[data-fp="pf-' + cur + '"]' : '.fp-pf-card') || g.querySelector('.fp-pf-card'); if (f) try { f.focus({ preventScroll: true }); } catch (e) {}
        }
        // a conta ainda não tem perfis: só criar o primeiro (nome e avatar)
        function first() {
            box.replaceChildren(); box.appendChild(el('h1', 'fp-pf-h', FP.t('Cria o primeiro perfil')));
            var av = 'a1', ab = el('button', 'fp-pf-bigav'); ab.type = 'button'; ab.setAttribute('data-fp', 'pf-pick-avatar'); ab.setAttribute('aria-label', FP.t('Escolher imagem'));
            function paint() { ab.replaceChildren(FP.avatar(av), el('span', 'fp-pf-bigav-l', FP.t('Escolher imagem'))); }
            paint(); ab.addEventListener('click', function () { FP.avatarSheet(av, function (id) { av = id; paint(); ab.focus(); }); });
            var inp = el('input', 'fp-pf-input'); inp.type = 'text'; inp.maxLength = 20; inp.placeholder = FP.t('Nome'); inp.setAttribute('aria-label', FP.t('Nome')); inp.setAttribute('data-fp', 'pf-name'); inp.autocomplete = 'off';
            var err = el('div', 'fp-pf-err'); err.setAttribute('role', 'alert'); err.hidden = true;
            var go = el('button', 'fp-pf-btn is-main', FP.t('Criar perfil')); go.type = 'button'; go.setAttribute('data-fp', 'pf-create');
            function make() {
                var nm = inp.value.replace(/\s+/g, ' ').trim(); err.hidden = true;
                if (!nm) { err.textContent = FP.t('Escreve um nome.'); err.hidden = false; inp.focus(); return; }
                go.disabled = true;
                P.create({ name: nm, avatar: av, appLang: FP.langPref() }).then(function (p) { return P.select(p.id); }).then(function () { if (alive) FP.router.go(after()); },
                    function () { go.disabled = false; err.textContent = FP.t('Sem ligação. Tenta outra vez.'); err.hidden = false; });
            }
            go.addEventListener('click', make); inp.addEventListener('keydown', function (e) { if (e.key === 'Enter') { e.preventDefault(); make(); } });
            var form = el('div', 'fp-pf-form'); form.appendChild(ab); form.appendChild(inp); form.appendChild(err); form.appendChild(go);
            box.appendChild(form); box.appendChild(foot());
        }
        function fail() {
            if (list.length) { grid(); return; }   // sem rede mas com a cópia dos perfis da última vez
            box.replaceChildren(); box.appendChild(el('h1', 'fp-pf-h', FP.t('Quem está a ver?'))); box.appendChild(el('p', 'fp-pf-sub', FP.t('Sem ligação. Tenta outra vez.')));
            var r = el('button', 'fp-pf-btn is-main', FP.t('Tentar de novo')); r.type = 'button'; r.setAttribute('data-fp', 'pf-retry'); r.addEventListener('click', start); box.appendChild(r); box.appendChild(foot());
        }
        function start() {
            if (!loaded && !list.length) { box.replaceChildren(el('div', 'fp-pf-spin')); }
            P.load(true).then(function () { if (!alive) return; if (list.length) grid(); else first(); }, function () { if (alive) fail(); });
        }
        if ((loaded || FP.offline) && list.length) grid(); else start();
        if (loaded) P.load(true).then(function () { if (alive && box.querySelector('.fp-pf-grid') && list.length !== box.querySelectorAll('.fp-pf-card').length) grid(); }, function () {});
        return { el: page, route: 'perfis', destroy: function () { alive = false; } };
    });
})(window);
