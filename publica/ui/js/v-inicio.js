// Início da edição pública: só o que os addons da pessoa dão (Continuar a ver, géneros, novidades e uma fila por catálogo). Sem catálogos nem fontes da app.
(function (w) {
    'use strict';
    var FP = w.FP, el = FP.el;
    var SEARCH = 'M11 4a7 7 0 1 0 0 14 7 7 0 0 0 0-14zM20 20l-3.5-3.5';
    var MAX_ROWS = 12, MAX_CARDS = 30;

    function logo() {
        var a = el('button', 'fp-ini-logo'); a.type = 'button'; a.setAttribute('aria-label', FP.t('FramePlay, voltar ao topo')); a.setAttribute('translate', 'no'); a.setAttribute('data-fp', 'ini-logo');
        var wm = el('span', 'fp-ini-wm'); wm.setAttribute('aria-hidden', 'true'); wm.appendChild(el('span', 'fp-ini-wm-a', 'Frame')); wm.appendChild(el('span', 'fp-ini-wm-b', 'Play'));
        a.appendChild(wm);
        a.addEventListener('click', function () { w.scrollTo(0, 0); });
        return a;
    }

    // os catálogos dos addons que se podem pedir sem escolher nada antes (sem extras obrigatórios)
    function catalogs(addons) {
        var out = [];
        (addons || []).forEach(function (a) {
            var base = FP.addons.base(a);
            if (!/^https?:/.test(base)) return;
            ((a.manifest && a.manifest.catalogs) || []).forEach(function (c) {
                if (!c || !c.type || !c.id || (c.extraRequired && c.extraRequired.length)) return;
                var extra = c.extra || [];
                if (extra.some(function (x) { return x.isRequired; })) return;
                var g = extra.filter(function (x) { return x.name === 'genre'; })[0];
                out.push({ url: base + '/catalog/' + encodeURIComponent(c.type) + '/' + encodeURIComponent(c.id), type: c.type, name: c.name || c.id, addon: FP.addons.nameOf(a), genres: (g && g.options) || [] });
            });
        });
        return out;
    }
    function typeName(t) { return t === 'movie' ? FP.t('Filmes') : t === 'series' ? FP.t('Séries') : t; }
    function year(m) { var y = String(m.releaseInfo || m.year || '').match(/\d{4}/); return y ? +y[0] : 0; }
    function fetchCatalog(c, genre) {
        return FP.fetchJSON(c.url + (genre ? '/genre=' + encodeURIComponent(genre) : '') + '.json', { timeout: 10000, credentials: 'omit' }).then(function (d) {
            return ((d && d.metas) || []).filter(function (m) { return m && m.id && m.name; }).slice(0, MAX_CARDS);
        }, function () { return []; });
    }

    function card(m, type) {
        var b = el('button', 'fp-pub-card'); b.type = 'button'; b.setAttribute('data-fp', 'pub-card'); b.setAttribute('aria-label', m.name);
        var box = el('span', 'fp-pub-poster'); box.appendChild(el('span', 'fp-pub-ph', m.name));
        if (/^https?:/.test(m.poster || '')) box.appendChild(FP.img(m.poster, false));
        b.appendChild(box); b.appendChild(el('span', 'fp-pub-name', m.name));
        b.addEventListener('click', function () { FP.openTitle({ id: m.id, type: m.type || type, name: m.name, poster: m.poster, background: m.background }); });
        return b;
    }
    function row(title, sub) {
        var sec = el('section', 'fp-ini-sec'); sec.setAttribute('aria-label', title);
        var h = el('h2', 'fp-ini-h', title); if (sub) h.appendChild(el('span', 'fp-pub-sub', sub));
        sec.appendChild(h);
        var track = el('div', 'fp-ini-track fp-pub-track'); sec.appendChild(track);
        return { sec: sec, track: track };
    }

    FP.inicio = function () {
        var mac = !FP.phone(), root = document.documentElement;
        root.setAttribute('data-fp-ini', mac ? 'mac' : 'phone');
        var page = el('main', 'fp-ini fp-pub ' + (mac ? 'fp-ini-mac' : 'fp-ini-phone')); page.setAttribute('data-fp', 'inicio');
        var cleanups = [], alive = true, run = 0, genre = '';

        // ---- topo: o mesmo da privada (menu, nome e, no Mac, a pesquisa) ----
        var top = el('header', 'fp-ini-top is-solid'); top.setAttribute('data-fp', 'ini-top');
        var menuBtn = el('button', 'fp-ini-round fp-ini-menubtn'); menuBtn.type = 'button'; menuBtn.setAttribute('aria-label', FP.t('Menu')); menuBtn.setAttribute('aria-haspopup', 'menu'); menuBtn.setAttribute('aria-expanded', 'false'); menuBtn.appendChild(FP.svg(FP.ICON.menu, 20, false, 1.8));
        var menuPop = el('div', 'fp-menu'); menuPop.hidden = true; menuPop.setAttribute('role', 'menu');
        function closeMenu() { menuPop.hidden = true; menuBtn.setAttribute('aria-expanded', 'false'); menuBtn.classList.remove('is-open'); document.removeEventListener('click', away, true); document.removeEventListener('keydown', onKey, true); }
        function away(e) { if (!menuPop.contains(e.target) && !menuBtn.contains(e.target)) { e.preventDefault(); e.stopPropagation(); closeMenu(); } }
        function onKey(e) { if (e.key === 'Escape') { e.preventDefault(); e.stopPropagation(); closeMenu(); } }
        menuBtn.addEventListener('click', function () {
            if (!menuPop.hidden) { closeMenu(); return; }
            FP.menuV(menuPop, closeMenu); menuPop.hidden = false; menuBtn.setAttribute('aria-expanded', 'true'); menuBtn.classList.add('is-open');
            document.addEventListener('click', away, true); document.addEventListener('keydown', onKey, true);
        });
        w.addEventListener('hashchange', closeMenu);
        var prevClose = FP.closeMenu;
        FP.closeMenu = function () { if (!menuPop.hidden) { closeMenu(); return true; } return prevClose ? prevClose() : false; };
        cleanups.push(function () { closeMenu(); w.removeEventListener('hashchange', closeMenu); FP.closeMenu = prevClose; });
        if (mac) {
            var find = el('a', 'fp-ini-find'); find.href = '#/search'; find.setAttribute('data-fp', 'ini-find'); find.setAttribute('aria-label', FP.t('Pesquisar filmes e séries'));
            find.appendChild(FP.svg(SEARCH, 18, false, 1.8)); find.appendChild(el('span', 'fp-ini-find-t', FP.t('Pesquisar filmes e séries')));
            top.appendChild(logo()); top.appendChild(find); top.appendChild(menuBtn); top.appendChild(menuPop);
        } else { top.appendChild(menuBtn); top.appendChild(menuPop); top.appendChild(logo()); }
        var H = w.webkit && w.webkit.messageHandlers && w.webkit.messageHandlers.gfmac;
        if (H) top.addEventListener('mousedown', function (e) { if (e.button !== 0 || e.target.closest('button,a,input,[role=button],.fp-menu')) return; try { H.postMessage({ cmd: e.detail >= 2 ? 'zoom' : 'drag' }); } catch (er) {} });
        page.appendChild(top);

        // ---- Continuar a ver ----
        var cw = row(FP.t('Continuar a ver')); cw.sec.className += ' fp-nv-cw'; cw.track.className = 'fp-ini-track fp-ini-cw'; cw.sec.hidden = true;
        function paintContinue() {
            var list = FP.store.continueItems().slice(0, 12);
            cw.track.replaceChildren();
            list.forEach(function (it) { cw.track.appendChild(FP.continueCard(it)); });
            cw.sec.hidden = !list.length;
        }
        paintContinue(); cleanups.push(FP.on('library', paintContinue));
        page.appendChild(cw.sec);

        var chips = el('div', 'fp-pub-chips'); chips.setAttribute('role', 'group'); chips.setAttribute('aria-label', FP.t('Géneros')); chips.hidden = true; page.appendChild(chips);
        var body = el('div', 'fp-pub-rows'); page.appendChild(body);

        function note(title, text, label, hash) {
            var box = el('div', 'fp-pub-empty'); box.setAttribute('data-fp', 'pub-empty');
            box.appendChild(el('h2', 'fp-pub-empty-t', title)); box.appendChild(el('p', 'fp-pub-empty-s', text));
            if (label) { var b = el('button', 'fp-pub-btn', label); b.type = 'button'; b.setAttribute('data-fp', 'pub-empty-go'); b.addEventListener('click', function () { FP.router.go(hash); }); box.appendChild(b); }
            body.replaceChildren(box);
        }

        function paintRows(cats) {
            var my = ++run, slots = [], news = row(FP.t('Novidades')), found = [], seen = {}, left = 0, got = 0;
            var use = (genre ? cats.filter(function (c) { return c.genres.indexOf(genre) >= 0; }) : cats).slice(0, MAX_ROWS);
            body.replaceChildren(); news.sec.hidden = true; body.appendChild(news.sec);
            use.forEach(function (c) {
                var r = row(c.name + ' · ' + typeName(c.type), c.addon); r.sec.hidden = true; body.appendChild(r.sec); slots.push(r); left++;
                fetchCatalog(c, genre).then(function (metas) {
                    if (!alive || my !== run) return;
                    metas.forEach(function (m) { r.track.appendChild(card(m, c.type)); });
                    r.sec.hidden = !metas.length; got += metas.length;
                    var now = new Date().getFullYear();
                    metas.forEach(function (m) { if (year(m) >= now - 1 && !seen[m.id]) { seen[m.id] = 1; found.push({ m: m, type: c.type }); } });
                    if (--left) return;
                    found.sort(function (a, b) { return year(b.m) - year(a.m); });
                    found.slice(0, MAX_CARDS).forEach(function (x) { news.track.appendChild(card(x.m, x.type)); });
                    news.sec.hidden = !found.length;
                    if (!got) note(FP.t('Sem resultados'), FP.t('Os teus addons não responderam com nenhum título.'), FP.t('Ver os addons'), '#/addons');
                });
            });
        }

        var sig = null;
        function paint() {
            var addons = FP.store.addons;
            if (!FP.api.signedIn() && !FP.API_BASE) { chips.hidden = true; note(FP.t('As contas ainda não estão abertas'), FP.t('A app não traz filmes, séries nem fontes. Junta os teus addons para começares.'), FP.t('Sobre e licenças'), '#/sobre'); return; }
            if (!FP.api.signedIn()) { chips.hidden = true; note(FP.t('Ainda não tens addons'), FP.t('Inicia sessão e junta os teus addons. A app não traz filmes, séries nem fontes.'), FP.t('Iniciar sessão'), '#/login'); return; }
            if (!addons) return;
            var key = addons.map(function (a) { return a.transportUrl; }).join('\n');
            if (key === sig) return;
            sig = key;
            var cats = catalogs(addons);
            if (!addons.length) { chips.hidden = true; note(FP.t('Ainda não tens addons'), FP.t('A app não traz filmes, séries nem fontes. Junta os teus addons para começares.'), FP.t('Juntar um addon'), '#/addons'); return; }
            if (!cats.length) { chips.hidden = true; note(FP.t('Sem catálogos'), FP.t('Os teus addons não têm catálogos para mostrar aqui. Podes usar a pesquisa ou juntar um addon com catálogos.'), FP.t('Ver os addons'), '#/addons'); return; }
            var names = [];
            cats.forEach(function (c) { c.genres.forEach(function (g) { if (names.indexOf(g) < 0 && !/^\d{4}$/.test(g)) names.push(g); }); });
            chips.replaceChildren(); chips.hidden = !names.length; genre = '';
            [''].concat(names.slice(0, 30)).forEach(function (g) {
                var b = el('button', 'fp-pub-chip' + (g ? '' : ' is-on'), g || FP.t('Tudo')); b.type = 'button'; b.setAttribute('aria-pressed', g ? 'false' : 'true');
                b.addEventListener('click', function () {
                    genre = g;
                    [].forEach.call(chips.children, function (x) { x.classList.toggle('is-on', x === b); x.setAttribute('aria-pressed', x === b ? 'true' : 'false'); });
                    paintRows(cats);
                });
                chips.appendChild(b);
            });
            paintRows(cats);
        }
        cleanups.push(FP.on('addons', paint));
        paint();
        if (FP.api.signedIn()) FP.store.addonsNow().then(function () { if (alive) paint(); }, function () { if (alive && !FP.store.addons) note(FP.t('Sem ligação'), FP.t('Não foi possível ler os teus addons.'), FP.t('Ver os addons'), '#/addons'); });

        return {
            el: page,
            destroy: function () {
                alive = false;
                cleanups.splice(0).forEach(function (f) { try { f(); } catch (e) {} });
                root.removeAttribute('data-fp-ini');
            }
        };
    };
})(window);
