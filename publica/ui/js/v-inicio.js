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

    function typeName(t) { return t === 'movie' ? FP.t('Filmes') : t === 'series' ? FP.t('Séries') : t; }
    function year(m) { var y = String(m.releaseInfo || m.year || '').match(/\d{4}/); return y ? +y[0] : 0; }
    // ---------- destaque: um título por catálogo, muda por dia e não repete (as regras de tools/build-destaques.mjs, no aparelho) ----------
    var DAYS = 14, POOL = 20, HIST = 'fp.pub.destaques';
    function pick(list, past, today, taken) {
        var ok = list.filter(function (x, i) { return x && x.id && x.name && (x.background || x.poster) && !taken[x.id] && list.findIndex(function (y) { return y && y.id === x.id; }) === i; });
        var kept = ok.filter(function (x) { return past[x.id] === today; })[0]; if (kept) return kept;
        var pool = ok.slice(0, POOL);
        return pool.filter(function (x) { return !past[x.id]; })[0] || pool.slice().sort(function (a, b) { return past[a.id] < past[b.id] ? -1 : past[a.id] > past[b.id] ? 1 : 0; })[0] || null;
    }
    function choose(cats, lists) {
        var today = FP.today(), min = new Date(Date.parse(today) - DAYS * 864e5).toISOString().slice(0, 10), hist = FP.ls.getJSON(HIST, {}), taken = {}, out = [], novo = {};
        cats.forEach(function (c, i) {
            var past = {}, h = hist[c.url] || {};
            Object.keys(h).forEach(function (id) { if (h[id] > min) past[id] = h[id]; });
            var m = out.length < 5 ? pick(lists[i], past, today, taken) : null;
            if (m) { out.push({ m: m, cat: c }); taken[m.id] = 1; past[m.id] = today; }
            novo[c.url] = past;
        });
        FP.ls.setJSON(HIST, novo);
        return out;
    }
    function hero(slides) {
        var box = el('section', 'fp-ini-hero fp-pub-hero'); box.setAttribute('aria-label', FP.t('Destaque')); box.setAttribute('data-fp', 'ini-hero');
        var stage = el('div', 'fp-ini-stage'), pager = el('div', 'fp-ini-pager'), idx = 0, timer = 0, offLater = null;
        box.appendChild(stage); if (slides.length > 1) box.appendChild(pager);
        var dots = slides.map(function (s, i) { var d = el('button', 'fp-ini-pg'); d.type = 'button'; d.setAttribute('aria-label', FP.t('Destaque') + ' ' + (i + 1) + ': ' + s.m.name); d.addEventListener('click', function () { show(i); restart(); }); pager.appendChild(d); return d; });
        function show(i) {
            idx = i; var s = slides[i], m = s.m;
            if (offLater) offLater();
            var sl = el('div', 'fp-ini-slide'), bg = el('img', 'fp-ini-bg'); bg.alt = ''; bg.decoding = 'async'; bg.onerror = function () { bg.remove(); };
            bg.src = m.background || m.poster; sl.appendChild(bg);
            var panel = el('div', 'fp-ini-panel'), badges = el('div', 'fp-ini-badges');
            badges.appendChild(el('span', 'fp-ini-tag', s.cat.name)); badges.appendChild(el('span', 'fp-ini-badge', m.type === 'series' ? FP.t('Série') : FP.t('Filme'))); panel.appendChild(badges);
            var title = el('h2', 'fp-ini-title' + (m.name.length > 34 ? ' is-xl' : m.name.length > 20 ? ' is-long' : ''), m.name); panel.appendChild(title);
            var meta = [m.releaseInfo || m.year].concat((m.genres || []).slice(0, 2).map(FP.genre)).filter(Boolean).join(' · '); if (meta) panel.appendChild(el('div', 'fp-ini-meta', meta));
            var act = el('div', 'fp-ini-actions');
            var play = el('button', 'fp-ini-btn is-primary'); play.type = 'button'; play.setAttribute('data-fp', 'hero-play'); play.appendChild(FP.svg('M7 4.5v15l13-7.5z', 14, true)); play.appendChild(el('span', null, FP.t('Ver')));
            var later = el('button', 'fp-ini-btn is-later'); later.type = 'button'; later.setAttribute('data-fp', 'hero-later');
            function paint() {
                var on = FP.store.inLibrary(m.id), label = on ? FP.t('Em Mais tarde') : FP.t('Mais tarde');
                later.textContent = ''; later.appendChild(FP.svg(on ? 'M5 12.5l4.5 4.5L19 7.5' : 'M12 5v14M5 12h14', 18, false, 2)); later.appendChild(el('span', 'fp-pub-later-t', label));
                later.classList.toggle('is-on', on); later.setAttribute('aria-pressed', on ? 'true' : 'false');
            }
            later.addEventListener('click', function () { FP.store.setInLibrary({ id: m.id, type: m.type, name: m.name, poster: m.poster }, !FP.store.inLibrary(m.id)).catch(function () {}); });
            paint(); offLater = FP.on('library', paint);
            function open() { FP.openTitle(m); }
            play.addEventListener('click', open); title.addEventListener('click', open);
            act.appendChild(play); act.appendChild(later); panel.appendChild(act); sl.appendChild(panel);
            stage.replaceChildren(sl);
            dots.forEach(function (d, k) { d.classList.toggle('is-on', k === i); });
        }
        function restart() { clearInterval(timer); if (slides.length > 1) timer = setInterval(function () { if (!document.hidden && box.isConnected) show((idx + 1) % slides.length); }, 8000); }
        show(0); restart();
        box._stop = function () { clearInterval(timer); if (offLater) offLater(); };
        return box;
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
        var page = el('main', 'fp-ini fp-pub is-nohero ' + (mac ? 'fp-ini-mac' : 'fp-ini-phone')); page.setAttribute('data-fp', 'inicio');
        var cleanups = [], alive = true, run = 0, genre = '', big = null;

        // ---- topo: o mesmo da privada (menu, nome e, no Mac, a pesquisa) ----
        var top = el('header', 'fp-ini-top is-solid'); top.setAttribute('data-fp', 'ini-top');
        var menuBtn = el('button', 'fp-ini-round fp-ini-menubtn'); menuBtn.type = 'button'; menuBtn.setAttribute('aria-label', FP.t('Menu')); menuBtn.setAttribute('aria-haspopup', 'menu'); menuBtn.setAttribute('aria-expanded', 'false'); menuBtn.setAttribute('data-fp', 'menu-btn'); menuBtn.appendChild(FP.line('menu'));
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
        // a «Surpresa» (botão no Mac, cartão no telemóvel), só quando há catálogos
        var sur = null;
        page.appendChild(cw.sec);
        function extras(has) {
            if (sur) { if (sur._off) sur._off(); sur.remove(); sur = null; }
            if (!has || !FP.surpresa) return;
            sur = FP.surpresa.entry(mac);
            if (mac) top.insertBefore(sur, top.querySelector('.fp-ini-find'));
            else page.insertBefore(sur, cw.sec);
        }
        function clearHero() { if (big) { big._stop(); big.remove(); big = null; } page.classList.add('is-nohero'); top.classList.add('is-solid'); }
        function paintHero(cats) {
            Promise.all(cats.map(function (c) { return FP.pub.fetch(c, ''); })).then(function (lists) {
                if (!alive) return;
                clearHero();
                var slides = choose(cats, lists);
                extras(lists.some(function (l) { return l.length; }));
                if (!slides.length) return;
                // um catálogo sem imagem de fundo: pede-se a ficha para a ir buscar (sem ela fica o cartaz)
                Promise.all(slides.map(function (s) { return s.m.background ? null : FP.addons.meta(s.m.type, s.m.id).then(function (f) { if (f && f.background) s.m = Object.assign({}, s.m, { background: f.background }); }, function () {}); })).then(function () {
                    if (!alive) return;
                    clearHero(); big = hero(slides); page.insertBefore(big, page.firstChild); page.classList.remove('is-nohero'); solid();
                });
            });
        }
        function solid() { top.classList.toggle('is-solid', !big || (w.scrollY || 0) > 24); }
        w.addEventListener('scroll', solid, { passive: true });
        cleanups.push(function () { w.removeEventListener('scroll', solid); if (big) big._stop(); if (sur && sur._off) sur._off(); });
        if (mac) { var tb = el('button', 'fp-sur-pill is-trailers'); tb.type = 'button'; tb.hidden = true; tb.setAttribute('data-fp', 'ini-trailers'); tb.appendChild(FP.svg(FP.pubTrailers.icon, 18, false, 1.8)); tb.appendChild(el('span', null, 'Trailers')); tb.addEventListener('click', function () { FP.router.go('#/trailers'); }); top.insertBefore(tb, top.querySelector('.fp-ini-find')); }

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
                FP.pub.fetch(c, genre).then(function (metas) {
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

        // sem addons: o que é um addon, como se junta e um campo para colar o endereço (sem sugerir fontes)
        function welcome() {
            var box = el('div', 'fp-pub-empty'); box.setAttribute('data-fp', 'pub-empty');
            box.appendChild(el('h2', 'fp-pub-empty-t', FP.t('Ainda não tens addons')));
            box.appendChild(el('p', 'fp-pub-empty-s', FP.t('Um addon é um serviço à parte, feito por terceiros, que dá à app catálogos, fichas, fontes ou legendas. A app não traz nenhum.')));
            var steps = el('form', 'fp-pub-steps');
            ['Copia o endereço do addon (termina em manifest.json).', 'Cola-o aqui em baixo e toca em «Juntar».'].forEach(function (t, i) { var p = el('div', 'fp-pub-step'); p.appendChild(el('b', null, String(i + 1))); p.appendChild(el('span', null, FP.t(t))); steps.appendChild(p); });
            var input = el('input', 'fp-pub-input'); input.type = 'url'; input.placeholder = 'https://…/manifest.json'; input.setAttribute('aria-label', FP.t('Endereço do addon')); input.setAttribute('data-fp', 'pub-addon-url'); input.autocomplete = 'off'; input.spellcheck = false;
            var b = el('button', 'fp-pub-btn', FP.t('Juntar')); b.type = 'submit'; b.setAttribute('data-fp', 'pub-empty-go');
            steps.appendChild(input); steps.appendChild(b);
            steps.addEventListener('submit', function (e) { e.preventDefault(); var u = input.value.trim(); FP.router.go(u ? '#/addons?addon=' + encodeURIComponent(u) : '#/addons'); });
            box.appendChild(steps);
            if (FP.api.local()) box.appendChild(el('p', 'fp-pub-local', FP.t('Os teus addons, a lista e o progresso ficam neste aparelho. Não precisas de conta.')));
            body.replaceChildren(box);
        }

        var sig = null;
        function paint() {
            var addons = FP.store.addons;
            if (!addons) return;
            var key = addons.map(function (a) { return a.transportUrl; }).join('\n');
            if (key === sig) return;
            sig = key;
            var cats = FP.pub.catalogs();
            FP.pub.probe().then(function (yes) { var t = top.querySelector('.is-trailers'); if (alive && t) t.hidden = !yes; });
            if (!addons.length) { chips.hidden = true; clearHero(); extras(false); welcome(); return; }
            if (!cats.length) { chips.hidden = true; clearHero(); extras(false); note(FP.t('Sem catálogos'), FP.t('Os teus addons não têm catálogos para mostrar aqui. Podes usar a pesquisa ou juntar um addon com catálogos.'), FP.t('Ver os addons'), '#/addons'); return; }
            var names = [];
            cats.forEach(function (c) { c.genres.forEach(function (g) { if (names.indexOf(g) < 0 && !/^\d{4}$/.test(g)) names.push(g); }); });
            chips.replaceChildren(); chips.hidden = !names.length; genre = '';
            [''].concat(names.slice(0, 30)).forEach(function (g) {
                var b = el('button', 'fp-pub-chip' + (g ? '' : ' is-on'), g ? FP.genre(g) : FP.t('Tudo')); b.type = 'button'; b.setAttribute('aria-pressed', g ? 'false' : 'true');
                b.addEventListener('click', function () {
                    genre = g;
                    [].forEach.call(chips.children, function (x) { x.classList.toggle('is-on', x === b); x.setAttribute('aria-pressed', x === b ? 'true' : 'false'); });
                    paintRows(cats);
                });
                chips.appendChild(b);
            });
            paintHero(cats); paintRows(cats);
        }
        cleanups.push(FP.on('addons', paint));
        paint();
        FP.store.addonsNow().then(function () { if (alive) paint(); }, function () { if (alive && !FP.store.addons) note(FP.t('Sem ligação'), FP.t('Não foi possível ler os teus addons.'), FP.t('Ver os addons'), '#/addons'); });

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
