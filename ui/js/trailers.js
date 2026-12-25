// «Trailers» (#/trailers): as novidades dos serviços com o leitor do YouTube incorporado. Telemóvel: um trailer por ecrã (deslizar encaixa no seguinte), o cartaz desfocado a encher,
// toque no vídeo = tocar/pausa (o iframe não recebe toques, senão não se deslizava por cima dele), repete ao acabar; com a poupança de dados ligada só com toque.
// Mac e janelas largas: um de cada vez (↑ ↓, roda, botões; M som; G guardar). Há UM só iframe: não muda de pai (recarregava), só de sítio, e troca de vídeo com loadVideoById.
// Começa sem som; o som escolhido fica para o seguinte. Um trailer que o YouTube recusa sai da lista sem aviso.
(function (w) {
    'use strict';
    var FP = w.FP, el = FP.el;
    var API = 'https://www.youtube.com/iframe_api', EMBED = 'https://www.youtube-nocookie.com/embed/', YT_ID = /^[A-Za-z0-9_-]{6,20}$/;
    var SERVICES = ['netflix', 'prime', 'disney', 'hbo', 'appletv', 'paramount', 'globoplay', 'clarovideo'];
    var MAX = 60, BATCH = 3;
    var ICO_PLAY = 'M7 4.5v15l13-7.5z', ICO_PLUS = 'M12 5v14M5 12h14', ICO_CHECK = 'M5 12.5l4.5 4.5L19 7.5', ICO_UP = 'M6 15l6-6 6 6', ICO_DOWN = 'M6 9l6 6 6-6',
        ICO_MUTE = 'M4 9h3.5L12 5v14l-4.5-4H4zM16 9.5l5 5M21 9.5l-5 5', ICO_SOUND = 'M4 9h3.5L12 5v14l-4.5-4H4zM15.5 9a4 4 0 0 1 0 6M18 6.5a7.5 7.5 0 0 1 0 11', ICO_INFO = 'M12 3.5a8.5 8.5 0 1 0 0 17 8.5 8.5 0 0 0 0-17zM12 11v5M12 8h.01';
    var GENRES = { Action: 'Ação e aventura', Adventure: 'Ação e aventura', Animation: 'Animação', Comedy: 'Comédia', Crime: 'Crime', Documentary: 'Documentário', Drama: 'Drama', Family: 'Família', Fantasy: 'Fantasia', Horror: 'Terror', Romance: 'Romance', 'Sci-Fi': 'Ficção científica', Thriller: 'Thriller e mistério' };
    var feeds = {}, soundOn = false;

    // ---------- conteúdo ----------
    // as filas «novos» e «estreias» de cada serviço, à vez entre serviços, filmes e séries intercalados; sem repetidos nem já vistos, com os trailers que já passaram no fim
    var SHOWN = 'fp.trl.shown', SHOWN_MAX = 300;
    function shownNow() { var o; try { o = JSON.parse(FP.ls.get(SHOWN) || '{}'); } catch (e) {} return o && typeof o === 'object' && !Array.isArray(o) ? o : {}; }
    function markShown(id) {
        var o = shownNow(), k; o[id] = Date.now(); k = Object.keys(o);
        if (k.length > SHOWN_MAX) k.sort(function (a, b) { return o[a] - o[b]; }).slice(0, k.length - SHOWN_MAX).forEach(function (x) { delete o[x]; });
        FP.ls.set(SHOWN, JSON.stringify(o));
    }
    function candidates(files, lib) {
        var shown = shownNow(), seen = {}, q = { movie: [], series: [] }, out = [];
        Object.keys(lib).forEach(function (id) { if (FP.surpresaRegra.seen(lib[id] && lib[id].state)) seen[id] = 1; });
        var rows = files.map(function (f) {
            var by = {}; ((f && f.filas) || []).forEach(function (r) { by[r.id] = r.metas || []; });
            var a = by.estreias || [], b = by.novos || [], l = [];
            for (var i = 0; i < Math.max(a.length, b.length); i++) { if (a[i]) l.push(a[i]); if (b[i]) l.push(b[i]); }
            // cada vez que se abre a app a ordem é outra; os trailers que já passaram vão para o fim (o mais antigo primeiro)
            return l.map(function (m) { return { m: m, k: shown[m.id] || Math.random() }; }).sort(function (x, y) { return x.k - y.k; }).map(function (x) { return x.m; });
        });
        for (var i = 0, more = true; more; i++) {
            more = false;
            rows.forEach(function (l, k) {
                var m = l[i]; if (!m) return; more = true;
                if (!m.id || !m.name || seen[m.id] || (m.type !== 'movie' && m.type !== 'series')) return;
                seen[m.id] = 1; q[m.type].push({ c: m, svc: SERVICES[k] });
            });
        }
        ['movie', 'series'].forEach(function (t) { q[t] = q[t].filter(function (x) { return !shown[x.c.id]; }).concat(q[t].filter(function (x) { return shown[x.c.id]; }).sort(function (a, b) { return shown[a.c.id] - shown[b.c.id]; })); });
        for (var j = 0; j < Math.max(q.movie.length, q.series.length) && out.length < MAX; j++) { if (q.movie[j]) out.push(q.movie[j]); if (q.series[j]) out.push(q.series[j]); }
        return out;
    }
    function library() {
        var S = FP.store;
        if (!FP.api.signedIn() || S.libReady) return Promise.resolve(S.lib || {});
        return S.refreshLibrary();
    }
    function feedKey() { return ((FP.profiles && FP.profiles.id()) || '') + '/' + FP.lang(); }
    function start() {
        var key = feedKey();
        if (feeds[key]) return Promise.resolve(feeds[key]);
        return library().then(function (lib) {
            return Promise.all(SERVICES.map(function (s) { return FP.json(FP.DATA + s + '-filas.json?v=' + FP.dataVer).catch(function () { return null; }); })).then(function (files) {
                if (!files.some(Boolean)) throw new Error('sem filas');
                return feeds[key] || (feeds[key] = { queue: candidates(files, lib), items: [], at: 0, busy: null });
            });
        });
    }
    // o trailer que a ficha dá; na língua da app só se ela o disser
    function trailerId(m) {
        var l = m.trailerStreams || [], t = l.filter(function (x) { return x && x.lang === FP.lang(); })[0] || l[0];
        var id = (t && (t.ytId || t.yt)) || ((m.trailers || [])[0] || {}).source;
        return YT_ID.test(String(id || '')) ? String(id) : '';
    }
    // pede fichas aos poucos (BATCH de cada vez) até haver `n` títulos com trailer
    function fill(feed, n) {
        if (feed.busy) return feed.busy.then(function () { return fill(feed, n); });
        if (feed.items.length >= n || !feed.queue.length) return Promise.resolve(feed);
        var batch = feed.queue.splice(0, BATCH), failed = [];
        feed.busy = Promise.all(batch.map(function (x) {
            return FP.addons.meta(x.c.type, x.c.id).then(function (m) { return m; }, function () { failed.push(x); return null; });
        })).then(function (metas) {
            feed.busy = null;
            metas.forEach(function (m, i) {
                var yt = m && trailerId(m); if (!yt) return;
                var c = batch[i].c;
                feed.items.push({ id: c.id, type: c.type, name: c.name, en: c.en, poster: c.poster || m.poster || '', background: m.background || c.background || '', year: String(c.releaseInfo || m.releaseInfo || '').slice(0, 4), desc: String(m.description || c.description || '').trim(), genre: (m.genres || []).map(function (g) { return GENRES[g]; }).filter(Boolean)[0] || '', svc: batch[i].svc, yt: yt });
            });
            if (failed.length === batch.length) { feed.queue = failed.concat(feed.queue); throw new Error('sem fichas'); }   // sem rede: ficam para depois
        });
        return feed.busy.then(function () { return fill(feed, n); });
    }
    function drop(feed, it) { var i = feed.items.indexOf(it); if (i >= 0) feed.items.splice(i, 1); }

    // ---------- o leitor (um só) ----------
    function Player(onDead, touch) {   // touch: o telemóvel (sem controlos do YouTube, o toque é da página, repete ao acabar)
        var wrap = el('div', 'fp-trl-player'), ifr = null, yt = null, ready = false, want = null, playing = false, gone = false, nudge = 0;
        function sound() { if (soundOn) yt.unMute(); else yt.mute(); }
        function load() {
            if (!ready || !want) return;
            try { sound(); if (want.play) yt.loadVideoById(want.it.yt); else yt.cueVideoById(want.it.yt); want.loaded = true; } catch (e) {}
        }
        // janelas largas: se o vídeo não arrancar sozinho, volta a pedir; ao fim de 5 s mostra o leitor do YouTube, onde um clique da pessoa arranca sempre
        // (o nosso botão só pede por mensagem e, se o sistema exigir um clique no próprio vídeo, por exemplo a poupar bateria, o pedido não conta)
        function watch() {
            clearInterval(nudge); if (touch) return;
            var n = 0, it = want && want.it;
            nudge = setInterval(function () {
                if (gone || !want || want.it !== it || !want.play || wrap.classList.contains('is-on')) { clearInterval(nudge); return; }
                if (document.hidden) return;
                n++;
                if (ready && n < 5) { try { yt.playVideo(); } catch (e) {} }
                if (n >= 5 && ifr) { clearInterval(nudge); wrap.classList.add('is-on'); }
            }, 1000);
        }
        function make() {
            if (gone || yt || !ifr) return;
            try {
                yt = new w.YT.Player(ifr, { events: {
                    onReady: function () { ready = true; if (gone || !want) return; if (want.first) { try { sound(); if (want.play) yt.playVideo(); else yt.pauseVideo(); want.loaded = true; } catch (e) {} } else load(); },
                    onStateChange: function (e) {
                        playing = !!e && (e.data === 1 || e.data === 3);
                        if (e && e.data === 1) { wrap.classList.add('is-on'); if (want && !want.play) { try { yt.pauseVideo(); } catch (er) {} } }
                        if (e && e.data === 2 && touch && want && !want.play) wrap.classList.remove('is-on');   // parado: a nossa imagem, sem o aspeto do YouTube em pausa
                        if (e && e.data === 0) { if (touch && want && want.play) { try { yt.seekTo(0, true); yt.playVideo(); } catch (er2) {} } else wrap.classList.remove('is-on'); }
                    },
                    onError: function () {
                        if (gone || !want) return;
                        var it = want.it; want = null; wrap.classList.remove('is-on');
                        if (!ready) { try { yt.destroy(); } catch (e) {} yt = null; ifr.remove(); ifr = null; }   // recusado logo à primeira: o próximo leva um leitor novo
                        onDead(it);
                    }
                } });
            } catch (e) {}
        }
        function api() {
            if (w.YT && w.YT.Player) return make();
            var prev = w.onYouTubeIframeAPIReady;
            w.onYouTubeIframeAPIReady = function () { if (typeof prev === 'function') try { prev(); } catch (e) {} make(); };
            if (document.querySelector('script[src="' + API + '"]')) return;
            var s = document.createElement('script'); s.src = API; s.async = true; s.onerror = function () { s.remove(); };
            document.head.appendChild(s);
        }
        return {
            el: wrap,
            frame: function () { return ifr; },
            item: function () { return want && want.it; },
            // mostra o trailer deste título; play false = só parar o que estiver a tocar
            play: function (it) {
                if (gone) return;
                if (want && want.it === it) { want.play = true; watch(); if (ready) { try { yt.playVideo(); } catch (e) {} } else api(); return; }
                this.keepSound();
                wrap.classList.remove('is-on');
                want = { it: it, play: true };
                if (!ifr) {
                    want.first = true;
                    ifr = document.createElement('iframe'); ifr.className = 'fp-trl-frame'; ifr.title = FP.t('Trailer'); ifr.setAttribute('data-fp', 'trailers-frame');
                    ifr.setAttribute('allow', 'autoplay; fullscreen; picture-in-picture; encrypted-media'); ifr.setAttribute('allowfullscreen', ''); ifr.setAttribute('referrerpolicy', 'strict-origin-when-cross-origin');
                    ifr.setAttribute('sandbox', 'allow-scripts allow-same-origin');
                    var origin = /^https?:/.test(location.protocol) ? '&origin=' + encodeURIComponent(location.origin) : '';
                    ifr.src = EMBED + it.yt + '?autoplay=1&playsinline=1&rel=0&modestbranding=1&iv_load_policy=3&enablejsapi=1' + (soundOn ? '' : '&mute=1') + (touch ? '&controls=0' : '') + origin;
                    if (touch) ifr.tabIndex = -1;
                    wrap.appendChild(ifr); api();
                } else { want.first = false; if (ready) load(); else api(); }
                watch();
            },
            pause: function () { if (want) want.play = false; if (ready) { try { yt.pauseVideo(); } catch (e) {} } },
            stopped: function () { return !!want && !want.play; },
            isPlaying: function () { return !!(want && want.play && playing); },
            keepSound: function () { if (ready && playing) { try { soundOn = !yt.isMuted(); } catch (e) {} } },   // o que a pessoa escolheu no próprio leitor vale para o seguinte
            toggleSound: function () { this.keepSound(); soundOn = !soundOn; if (ready) { try { sound(); } catch (e) {} } },
            hide: function () { this.pause(); want = null; wrap.classList.remove('is-on'); },
            destroy: function () { this.keepSound(); gone = true; clearInterval(nudge); try { if (yt && yt.destroy) yt.destroy(); } catch (e) {} wrap.remove(); }
        };
    }

    // ---------- peças ----------
    function button(cls, fp, path, label, iconOnly) {
        var b = el('button', 'fp-trl-btn ' + cls); b.type = 'button'; b.setAttribute('data-fp', fp);
        function set(p, l) { b.textContent = ''; b.appendChild(FP.svg(p, 18, p === ICO_PLAY, 1.8)); if (!iconOnly) b.appendChild(el('span', null, l)); b.setAttribute('aria-label', l); }
        set(path, label); b.set = set; return b;
    }
    function newIn(it) {
        var s = FP.service(it.svc), p = el('p', 'fp-trl-new'), t = FP.t('Novo em {a}', { a: '\u0001' }).split('\u0001');
        var n = el('b', null, s.name); n.style.color = s.fg;
        p.appendChild(document.createTextNode(t[0])); p.appendChild(n); if (t[1]) p.appendChild(document.createTextNode(t[1]));
        return p;
    }
    function thumb(it) { return FP.img('https://i.ytimg.com/vi/' + it.yt + '/hqdefault.jpg', false, it.background); }
    function paintLater(b, it) { var on = FP.store.inLibrary(it.id); b.classList.toggle('is-on', on); b.setAttribute('aria-pressed', on ? 'true' : 'false'); b.set(on ? ICO_CHECK : ICO_PLUS, on ? FP.t('Guardado') : FP.t('Mais tarde')); }
    function save(it) { FP.store.setInLibrary({ id: it.id, type: it.type, name: it.name, poster: it.poster }, !FP.store.inLibrary(it.id)).catch(function () {}); }
    function openTitle(it) { FP.openTitle({ id: it.id, type: it.type, name: it.name, en: it.en, poster: it.poster, background: it.background, releaseInfo: it.year }, it.svc); }
    function status(page, text, retry) {
        var m = el('div', 'fp-trl-msg'); m.setAttribute('role', 'status'); m.appendChild(el('p', null, text));
        if (retry) { var b = button('is-main', 'trailers-retry', ICO_PLAY, FP.t('Tentar de novo')); b.firstChild.remove(); b.addEventListener('click', retry); m.appendChild(b); }
        page.replaceChildren(m);
    }
    function metered() { var c = navigator.connection; return !!c && !!c.saveData; }   // só com a poupança de dados do telemóvel ligada (nos dados móveis toca sozinho, a pedido)

    // ---------- telemóvel: um trailer por ecrã ----------
    // o fundo: o cartaz pequeno desenhado UMA vez, já desfocado, numa tela minúscula (sem filtro CSS a recalcular enquanto se desliza)
    function blurBg(cv, src) {
        if (!src) return;
        var im = new Image();
        im.onload = function () {
            var W = 72, H = 128, c = cv.getContext('2d'); if (!c) return;
            cv.width = W; cv.height = H;
            function cover(x, cw, ch) { var k = Math.max(cw / im.width, ch / im.height) * 1.2; x.drawImage(im, (cw - im.width * k) / 2, (ch - im.height * k) / 2, im.width * k, im.height * k); }
            if ('filter' in c) { c.filter = 'blur(4px) saturate(1.3)'; cover(c, W, H); }
            else { var t = document.createElement('canvas'); t.width = 12; t.height = 21; cover(t.getContext('2d'), 12, 21); c.drawImage(t, 0, 0, W, H); }   // sem filtro no canvas: encolher e esticar
            cv.classList.add('is-ready');
        };
        im.src = src;
    }
    function synopsis(it) {
        var p = FP.lang() === 'pt' ? FP.data.ptDesc(it.id) : FP.data.loc(it.type, it.id).then(function (r) { return r && r.description; });
        return p.then(function (d) { return d || it.desc; }, function () { return it.desc; });
    }
    function feedView(page, feed, cleanups) {
        var list = el('div', 'fp-trl-feed'), rows = [], cur = -1, timer = 0, dead = false, away = false, start = feed.at || 0;
        var player = Player(function (it) {
            var i = feed.items.indexOf(it); if (i < 0) return;
            var h = rows[i].el.offsetHeight, before = i < cur;
            drop(feed, it); rows[i].el.remove(); rows.splice(i, 1); cur = -1;
            if (before) list.scrollTop -= h;
            settle(); more();
        }, true);
        list.appendChild(player.el);
        function paintSounds() { rows.forEach(function (r) { r.snd.set(soundOn ? ICO_SOUND : ICO_MUTE, FP.t('Som')); r.snd.setAttribute('aria-pressed', soundOn ? 'true' : 'false'); }); }
        function row(it) {
            var box = el('article', 'fp-trl-row'); box.setAttribute('data-fp', 'trailers-row'); box.setAttribute('data-title', it.id);
            var bg = el('canvas', 'fp-trl-bg'); bg.width = bg.height = 1; bg.setAttribute('aria-hidden', 'true');
            var video = el('button', 'fp-trl-video'); video.type = 'button'; video.setAttribute('aria-label', FP.t('Trailer de {n}', { n: FP.nm(it) })); video.appendChild(el('span', 'fp-trl-go')).appendChild(FP.svg(ICO_PLAY, 24, true));
            var below = el('div', 'fp-trl-below'), info = el('div', 'fp-trl-info'), acts = el('div', 'fp-trl-acts');
            var name = el('button', 'fp-trl-name'); name.type = 'button'; name.setAttribute('data-fp', 'trailers-nome'); name.appendChild(el('span', 'fp-trl-t', FP.nm(it)));
            var meta = el('p', 'fp-trl-m'), svc = FP.service(it.svc), sn = el('b', null, svc.name); sn.style.color = svc.fg;
            meta.appendChild(sn); if (it.year) meta.appendChild(document.createTextNode(' · ' + it.year));
            var desc = el('p', 'fp-trl-desc');
            info.appendChild(name); info.appendChild(meta); info.appendChild(desc);
            var later = button('is-later', 'trailers-tarde', ICO_PLUS, FP.t('Mais tarde')), snd = button('is-sound', 'trailers-som', soundOn ? ICO_SOUND : ICO_MUTE, FP.t('Som')), ficha = button('is-info', 'trailers-ficha', ICO_INFO, FP.t('Ficha'));
            acts.appendChild(later); acts.appendChild(snd); acts.appendChild(ficha);
            below.appendChild(info); below.appendChild(acts);
            box.appendChild(bg); box.appendChild(el('div', 'fp-trl-shade')); box.appendChild(el('div', 'fp-trl-space')); box.appendChild(video); box.appendChild(below);
            var r = { el: box, video: video, it: it, later: later, snd: snd, bg: bg, desc: desc, full: false };
            video.addEventListener('click', function () {
                var i = rows.indexOf(r); if (i !== cur) select(i);
                away = false;
                var stop = player.item() === it && player.isPlaying(); box.classList.toggle('is-paused', stop);
                if (stop) player.pause(); else player.play(it);
            });
            name.addEventListener('click', function () { openTitle(it); }); ficha.addEventListener('click', function () { openTitle(it); });
            later.addEventListener('click', function () { save(it); });
            snd.addEventListener('click', function () { player.toggleSound(); paintSounds(); });
            paintLater(later, it);
            return r;
        }
        // imagens só dos vizinhos: o anterior, este e os dois seguintes (o seguinte já lá está quando se desliza)
        function hydrate(i) {
            for (var j = Math.max(0, i - 1); j <= i + 2 && j < rows.length; j++) (function (r) {
                if (r.full) return; r.full = true;
                r.video.insertBefore(FP.img('https://i.ytimg.com/vi/' + r.it.yt + '/hqdefault.jpg', true, r.it.background), r.video.firstChild);
                blurBg(r.bg, r.it.poster || r.it.background);
                synopsis(r.it).then(function (d) { r.desc.textContent = d; });
            })(rows[j]);
        }
        function sync() { for (var i = rows.length; i < feed.items.length; i++) { var r = row(feed.items[i]); rows.push(r); list.insertBefore(r.el, player.el); } }
        function place() {
            var r = rows[cur]; if (!r) return;
            var s = player.el.style; s.top = (r.el.offsetTop + r.video.offsetTop) + 'px'; s.left = r.video.offsetLeft + 'px'; s.width = r.video.offsetWidth + 'px';
        }
        function select(i) {
            if (i < 0 || !rows[i]) return;
            if (cur >= 0 && rows[cur]) rows[cur].el.classList.remove('is-cur', 'is-paused');
            cur = i; feed.at = i; rows[i].el.classList.add('is-cur'); markShown(rows[i].it.id);
            paintSounds(); place(); hydrate(i);
        }
        function settle() {
            if (dead || document.hidden || !list.clientHeight) return;
            var best = -1, off = 1e9;
            rows.forEach(function (r, i) { var d = Math.abs(r.el.offsetTop - list.scrollTop); if (d < off) { off = d; best = i; } });
            if (best < 0 || off > list.clientHeight * 0.1) return;   // ainda a meio do deslizar
            if (best !== cur || !player.item()) {
                select(best);
                if (metered()) player.hide(); else player.play(rows[best].it);
            } else if (away) player.play(rows[best].it);
            away = false;
            if (best >= feed.items.length - 3) more();
        }
        function more() { fill(feed, feed.items.length + 4).then(function () { if (!dead) { sync(); hydrate(Math.max(cur, 0)); } }, function () {}); }
        function onScroll() {
            var r = rows[cur];
            if (r && player.item() && Math.abs(list.scrollTop - r.el.offsetTop) > list.clientHeight * 0.5) {
                if (metered()) player.hide(); else if (!away) { away = true; player.pause(); }
            }
            clearTimeout(timer); timer = setTimeout(settle, 140);
        }
        function onVis() { if (document.hidden) player.pause(); }
        function onResize() { if (cur >= 0 && rows[cur]) { list.scrollTop = rows[cur].el.offsetTop; place(); } }
        list.addEventListener('scroll', onScroll, { passive: true }); w.addEventListener('resize', onResize); document.addEventListener('visibilitychange', onVis);
        var off = FP.on('library', function () { rows.forEach(function (r) { paintLater(r.later, r.it); }); });
        cleanups.push(function () { dead = true; clearTimeout(timer); off(); w.removeEventListener('resize', onResize); document.removeEventListener('visibilitychange', onVis); player.destroy(); });
        page.replaceChildren(list); sync();
        // voltar da ficha: ao mesmo trailer, assim que a página tiver altura
        (function open() {
            if (dead) return;
            if (!list.clientHeight || !list.isConnected) { w.requestAnimationFrame(open); return; }
            var i = Math.min(start, rows.length - 1); if (i < 0) return;
            list.scrollTop = rows[i].el.offsetTop; hydrate(i);
            timer = setTimeout(settle, 120);
        })();
    }

    // ---------- Mac e janelas largas: um de cada vez ----------
    function oneView(page, feed, cleanups) {
        var dead = false, it = null, wheelAt = 0;
        var col = el('div', 'fp-trl-col'), head = el('div', 'fp-trl-head'), count = el('span', 'fp-trl-count'), stage = el('div', 'fp-trl-stage'), video = el('button', 'fp-trl-video');
        stage.tabIndex = -1; video.type = 'button'; stage.appendChild(video);
        var player = Player(function (x) { drop(feed, x); show(feed.at); });
        stage.appendChild(player.el);
        var bar = el('div', 'fp-trl-bar'), name = el('button', 'fp-trl-name'); name.type = 'button'; name.setAttribute('data-fp', 'trailers-nome');
        var later = button('is-later', 'trailers-tarde', ICO_PLUS, FP.t('Mais tarde')), snd = button('', 'trailers-som', ICO_MUTE, FP.t('Som')), info = button('', 'trailers-ficha', ICO_INFO, FP.t('Ficha'));
        var up = button('fp-trl-up', 'trailers-antes', ICO_UP, FP.t('Anterior'), true), down = button('fp-trl-down', 'trailers-depois', ICO_DOWN, FP.t('Seguinte'), true);
        bar.appendChild(name); bar.appendChild(later); bar.appendChild(snd); bar.appendChild(info);
        var hint = el('p', 'fp-trl-hint', FP.t('↑ ↓ mudar de trailer   M som   G guardar em Mais tarde'));
        var arrows = el('div', 'fp-trl-arrows'); arrows.appendChild(up); arrows.appendChild(down);
        col.appendChild(head); col.appendChild(stage); col.appendChild(bar); col.appendChild(hint);
        function paintSound() { snd.set(soundOn ? ICO_SOUND : ICO_MUTE, FP.t('Som')); snd.setAttribute('aria-pressed', soundOn ? 'true' : 'false'); }
        function show(i) {
            if (dead) return;
            if (!feed.items[i]) {
                fill(feed, i + 1).then(function () { if (feed.items.length) show(Math.min(i, feed.items.length - 1)); else status(page, FP.t('Não há nada novo para mostrar.')); }, function () { if (!it) status(page, FP.t('Não foi possível carregar.'), function () { show(i); }); });
                return;
            }
            if (!col.isConnected) page.replaceChildren(col, arrows);
            player.keepSound(); feed.at = i; it = feed.items[i]; markShown(it.id);
            head.replaceChildren(newIn(it), count); count.textContent = FP.t('{a} de {b}', { a: i + 1, b: feed.items.length + feed.queue.length });
            video.replaceChildren(thumb(it)); video.appendChild(el('span', 'fp-trl-go')).appendChild(FP.svg(ICO_PLAY, 26, true)); video.setAttribute('aria-label', FP.t('Trailer de {n}', { n: FP.nm(it) }));
            name.replaceChildren(el('span', 'fp-trl-t', FP.nm(it)), el('span', 'fp-trl-m', [it.type === 'series' ? FP.t('Série') : FP.t('Filme'), it.year, it.genre && FP.t(it.genre)].filter(Boolean).join(' · ')));
            up.disabled = i === 0; paintLater(later, it); paintSound(); player.play(it);
            fill(feed, i + 3).then(function () { if (!dead && feed.items[feed.at] === it) count.textContent = FP.t('{a} de {b}', { a: feed.at + 1, b: feed.items.length + feed.queue.length }); }, function () {});
        }
        var moving = false;
        function step(d) {
            var i = feed.at + d; if (i < 0 || moving) return;
            if (feed.items[i]) { show(i); return; }
            if (!feed.queue.length && !feed.busy) return;
            moving = true;
            fill(feed, i + 1).then(function () { moving = false; if (feed.items[i]) show(i); }, function () { moving = false; });
        }
        function toggle() { player.toggleSound(); paintSound(); }
        video.addEventListener('click', function () { if (it) player.play(it); });
        name.addEventListener('click', function () { openTitle(it); }); info.addEventListener('click', function () { openTitle(it); });
        later.addEventListener('click', function () { save(it); }); snd.addEventListener('click', toggle);
        up.addEventListener('click', function () { step(-1); }); down.addEventListener('click', function () { step(1); });
        function onKey(e) {
            if (e.metaKey || e.ctrlKey || e.altKey || !it || !col.isConnected) return;
            var t = e.target; if (t && (t.tagName === 'INPUT' || t.tagName === 'TEXTAREA' || t.isContentEditable)) return;
            if (document.querySelector('.fp-menu:not([hidden])')) return;
            var k = e.key;
            if (k === 'ArrowDown') step(1); else if (k === 'ArrowUp') step(-1); else if (k === 'm' || k === 'M') toggle(); else if (k === 'g' || k === 'G') save(it); else return;
            e.preventDefault();
        }
        function onWheel(e) {
            if (document.querySelector('.fp-menu:not([hidden])') || Math.abs(e.deltaY) < 8) return;
            e.preventDefault();
            var now = Date.now(), quiet = now - wheelAt > 250; wheelAt = now;   // um gesto do trackpad = um passo (a inércia não conta)
            if (quiet) step(e.deltaY > 0 ? 1 : -1);
        }
        // um clique no leitor leva o teclado para dentro do iframe (as setas deixavam de chegar cá): volta para a página
        var back = 0;
        function onBlur() { clearTimeout(back); back = setTimeout(function () { if (!dead && player.frame() && document.activeElement === player.frame() && !document.fullscreenElement && !document.webkitFullscreenElement) { try { w.focus(); stage.focus({ preventScroll: true }); } catch (e) {} } }, 400); }
        var hid = false;
        function onVis() {   // ao voltar à janela (ou ao entrar em ecrã inteiro no Mac, que a esconde por um instante) continua o que estava a tocar
            if (document.hidden) { hid = !player.stopped(); player.pause(); } else if (hid) { hid = false; if (it) player.play(it); }
        }
        document.addEventListener('keydown', onKey); w.addEventListener('blur', onBlur); document.addEventListener('visibilitychange', onVis); page.addEventListener('wheel', onWheel, { passive: false });
        var poll = setInterval(function () { if (!dead && player.frame() && document.activeElement === player.frame()) onBlur(); }, 1000);   // cliques seguidos dentro do leitor não repetem o «blur»
        var off = FP.on('library', function () { if (it) paintLater(later, it); });
        cleanups.push(function () { dead = true; clearInterval(poll); clearTimeout(back); off(); document.removeEventListener('keydown', onKey); w.removeEventListener('blur', onBlur); document.removeEventListener('visibilitychange', onVis); player.destroy(); });
        show(feed.at);
    }

    FP.router.add('trailers', function () {
        var page = el('main', 'fp-trl' + (FP.phone() ? ' is-tt' + (metered() ? ' is-metered' : '') : ' is-wide')); page.setAttribute('data-fp', 'trailers');
        var cleanups = [], alive = true, wide = !FP.phone();
        if (FP.offline) { setTimeout(function () { location.replace('#/'); }, 0); return { el: page }; }
        function ready(feed) { if (alive) (wide ? oneView : feedView)(page, feed, cleanups); }
        function load() {
            var cached = feeds[feedKey()];
            if (cached && cached.items.length) { ready(cached); return; }
            status(page, FP.t('A carregar…'));
            start().then(function (feed) { return fill(feed, wide ? 1 : 3); }).then(function (feed) {
                if (!alive) return;
                if (!feed.items.length) status(page, FP.t('Não há nada novo para mostrar.')); else ready(feed);
            }).catch(function () { if (alive) status(page, FP.t('Não foi possível carregar.'), load); });
        }
        load();
        return { el: page, destroy: function () { alive = false; cleanups.splice(0).forEach(function (f) { try { f(); } catch (e) {} }); } };
    });
    FP.trailers = { icon: 'M4 5h16v14H4zM10 9.5v5l4.5-2.5z' };
})(window);
