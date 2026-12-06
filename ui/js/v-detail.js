// Ficha do filme/série: imagem, informação, Ver/Continuar, Mais Tarde, episódios e a janela de fontes (abas por addon, ordem e filtros do app atual).
(function (w) {
    'use strict';
    var FP = w.FP, el = FP.el, S = FP.sources;
    var GENRES = { Action: 'Ação', Adventure: 'Aventura', Animation: 'Animação', Biography: 'Biografia', Comedy: 'Comédia', Crime: 'Crime', Documentary: 'Documentário', Drama: 'Drama', Family: 'Família', Fantasy: 'Fantasia', History: 'História', Horror: 'Terror', Music: 'Música', Musical: 'Musical', Mystery: 'Mistério', Romance: 'Romance', 'Sci-Fi': 'Ficção científica', Sport: 'Desporto', Thriller: 'Suspense', War: 'Guerra', Western: 'Western', 'Reality-TV': 'Reality show', 'Talk-Show': 'Talk show', News: 'Notícias', 'Game-Show': 'Game show', Short: 'Curta-metragem', 'Film-Noir': 'Film-noir', 'Science Fiction': 'Ficção científica', Sports: 'Desporto', Adult: 'Adulto', Superhero: 'Super-heróis', Kids: 'Infantil', Teen: 'Adolescentes', Soap: 'Novela', 'TV Movie': 'Telefilme', 'Action & Adventure': 'Ação e aventura', 'Sci-Fi & Fantasy': 'Ficção científica e fantasia', 'War & Politics': 'Guerra e política' };
    GENRES['Talk-Show'] = 'Talk-show'; GENRES['Game-Show'] = 'Concursos';
    var seasonPick = {};

    function epLabel(v) { return v && v.season != null && v.episode != null ? 'T' + v.season + ':E' + v.episode : ''; }
    function fmtRuntime(r) {
        var m = r && String(r).match(/(\d+)\s*min/);
        if (!m) return r || '';
        var n = +m[1];
        return n >= 60 ? Math.floor(n / 60) + 'h' + (n % 60 ? ' ' + (n % 60) + 'min' : '') : n + 'min';
    }
    function realName(v) {
        var t = (v.title || v.name || '').trim();
        if (!t || /^(episode|episódio|episodio|ep\.?|chapter|capítulo|capitulo|part|parte)\s*\d+$/i.test(t) || /^\d+$/.test(t)) return '';
        return t;
    }
    function fmtDate(d) { var x = new Date(d); return isNaN(x) ? '' : x.toLocaleDateString('pt-PT', { day: 'numeric', month: 'short', year: 'numeric' }); }

    FP.router.add('detail', function (p) {
        var type = p[0], id = p[1], urlVideo = p[2] || null;
        var hint = (FP.hint && FP.hint[id]) || null;
        var meta = null, ptd = null, where = null, whereDone = false, dead = false;
        var failed = false, streamsFor = {};   // episódio -> { list, done, cancel }
        var sheet = null;      // { videoId, label, tab }
        // a ficha, a sinopse e os serviços chegam quase juntos: um só desenho por tick em vez de um por resposta
        var drawQ = false;
        function redraw() { if (drawQ || dead) return; drawQ = true; Promise.resolve().then(function () { drawQ = false; if (!dead) draw(); }); }
        // ecrã largo (Mac/computador): desenho "A3+ Central"; no telemóvel a ficha é a de sempre. A condição é a do CSS (os @media são ajustados pelo zoom da interface)
        function isWide() { var sc = FP.scale || 1; return w.matchMedia('(min-width: ' + 900 * sc + 'px) and (min-height: ' + 560 * sc + 'px)').matches; }
        var wide = isWide(), wideVid = null, bgLayer = null, wImg = null, wSrc = '', wGlow = null, sim = null, simAsked = false, shownOnce = false;
        var page = el('main', 'fp-detail-page');
        var holder = el('div', 'fp-d'); page.appendChild(holder);

        // ---------- fontes ----------
        function loadStreams(videoId) {
            var e = streamsFor[videoId];
            if (e) return e;
            e = streamsFor[videoId] = { list: [], done: false, cancel: null };
            FP.store.addonsNow().then(function (addons) {
                if (dead) return;
                e.cancel = FP.addons.streams(addons, type, videoId, function (list, done) { e.list = list; e.done = done; if (sheet && sheet.videoId === videoId) renderSheet(); if (meta && (videoId === id || videoId === wideVid)) redraw(); });
            }, function () { e.done = true; if (sheet && sheet.videoId === videoId) renderSheet(); if (meta && (videoId === id || videoId === wideVid)) redraw(); });
            return e;
        }
        function openSheet(videoId, v, autoplay) {
            sheet = { autoplay: !!autoplay, since: Date.now(), videoId: videoId, tab: null, label: v && v.season != null ? epLabel(v) + (realName(v) ? ' · ' + realName(v) : '') : '', notice: '' };
            loadStreams(videoId);
            renderSheet();
            if (autoplay) setTimeout(function () { if (sheet && sheet.autoplay) renderSheet(); }, 6100);
        }
        function closeSheet() {
            var root = document.getElementById('fp-sheet');
            if (sheet && sheet.view) sheet.view.destroy();
            sheet = null;
            // sem o id a janela que fecha deixa de ser "a janela": abrir outra dentro dos 160 ms não a reutiliza (e não a vê desaparecer)
            if (root) { root.removeAttribute('id'); root.classList.add('is-closing'); setTimeout(function () { root.remove(); }, 160); }
        }
        function pick(st, vidArg) {
            if (!sheet && !vidArg) return;
            var vid = vidArg || sheet.videoId, m = fullMeta();
            if (FP.player.play(m, vid, st)) { closeSheet(); return; }
            if (FP.hasNative() && !/^https?:\/\//i.test(st.url || '') && S.external(st)) { closeSheet(); location.href = S.external(st); return; }   // YouTube / página externa: abre fora do player
            // sem player nativo (navegador): o leitor web é uma fase seguinte
            if (!sheet) openSheet(vid, null);
            sheet.notice = FP.hasNative() ? 'Esta fonte não tem um link direto que o player consiga abrir.' : 'O leitor de vídeo no browser ainda não está disponível nesta versão. Usa a app FramePlay no Mac ou no telemóvel para ver.';
            renderSheet();
        }
        // janela "Cartões por qualidade" (v-fontes.js): criada uma vez; as atualizações só encaixam as fontes novas, sem refazer nada
        function renderFontes(e) {
            var root = document.getElementById('fp-sheet');
            if (root && !root.classList.contains('fp-fs')) { root.remove(); root = null; }
            if (!root) { root = el('div', 'fp-sheet fp-fs'); root.id = 'fp-sheet'; document.body.appendChild(root); sheet.view = null; }
            if (!sheet.view) {
                var m = fullMeta(), bits = [];
                if (!sheet.label) { if (m.releaseInfo) bits.push(m.releaseInfo); if (m.type !== 'series' && m.runtime) bits.push(fmtRuntime(m.runtime)); }
                sheet.view = FP.fontesView({ root: root, title: m.name || '', sub: sheet.label || bits.join(' · '), backdrop: FP.backdrop(id, 'small') || m.background || '',
                    onPick: function (st) { pick(st); }, onClose: closeSheet, onAddons: function () { closeSheet(); FP.router.go('#/addons'); } });
            }
            sheet.view.update(e.list, e.done); sheet.view.setNotice(sheet.notice);
        }
        function renderSheet() {
            if (!sheet) return;
            var e = streamsFor[sheet.videoId] || { list: [], done: false };
            var loading = !e.done;
            if (sheet.autoplay && e.list.length && (!loading || Date.now() - sheet.since > 6000)) { sheet.autoplay = false; pick(S.ordered(e.list)[0]); return; }
            if (FP.hasNative() && !sheet.autoplay) { renderFontes(e); return; }   // cartões por qualidade (telemóvel e Mac)
            var names = S.tabs(e.list);
            if (!sheet.tab || names.indexOf(sheet.tab) < 0) sheet.tab = names[0] || null;
            var root = document.getElementById('fp-sheet'), fresh = !root;
            if (!root) {
                root = el('div', 'fp-sheet'); root.id = 'fp-sheet';
                root.addEventListener('click', function (ev) { if (ev.target === root) closeSheet(); });
                document.body.appendChild(root);
            }
            root.replaceChildren();
            var card = el('div', 'fp-sheet-card' + (fresh ? '' : ' no-anim')); card.setAttribute('role', 'dialog'); card.setAttribute('aria-label', 'Fontes'); if (fresh) card.addEventListener('animationend', function () { card.classList.add('no-anim'); });
            var head = el('div', 'fp-sheet-head'), tt = el('div', 'fp-sheet-titles');
            tt.appendChild(el('div', 'fp-sheet-title', sheet.autoplay ? 'Preparando…' : 'Escolher fonte'));
            if (sheet.label) tt.appendChild(el('div', 'fp-sheet-sub', sheet.label));
            head.appendChild(tt);
            var x = el('button', 'fp-sheet-close', '✕'); x.type = 'button'; x.setAttribute('aria-label', 'Fechar'); x.addEventListener('click', closeSheet); head.appendChild(x);
            card.appendChild(head);
            var list = el('div', 'fp-sheet-list');
            if (sheet.autoplay) { /* só o aviso de espera */ } else if (!FP.hasNative()) {
                S.ordered(e.list).forEach(function (st) {
                    var b = el('button', 'fp-sheet-item'); b.type = 'button';
                    var nm = String(st.name || (st.addon && st.addon.name) || 'Fonte').trim();
                    b.appendChild(el('span', 'fp-sheet-q', nm.replace(/\s*\n\s*/g, ' · ')));
                    var d = String(st.description || st.title || '').trim(); if (d) b.appendChild(el('span', 'fp-sheet-d', d));
                    var warn = S.isTorrent(st) ? 'Torrent: só toca com Real-Debrid no addon' : (S.heavy.test(nm + ' ' + d) ? 'O áudio pode não tocar no telemóvel' : '');
                    if (warn) { b.appendChild(el('span', 'fp-sheet-warn', warn)); if (S.isTorrent(st)) b.classList.add('is-torrent'); }
                    b.addEventListener('click', function () { pick(st); });
                    list.appendChild(b);
                });
            }
            if (sheet.notice) { var nt = el('div', 'fp-sheet-warn', sheet.notice); nt.setAttribute('role', 'status'); nt.style.padding = '.4rem .3rem'; list.appendChild(nt); }
            if (loading) { var ld = el('div', 'fp-sheet-loading'); ld.appendChild(el('span', 'fp-sheet-spin')); ld.appendChild(document.createTextNode(names.length ? 'A procurar mais fontes…' : 'A procurar fontes…')); list.appendChild(ld); }
            else if (!sheet.autoplay && !(FP.hasNative() ? names.length : e.list.length)) {
                var em = el('div', 'fp-sheet-empty'); em.appendChild(el('div', null, 'Nenhuma fonte encontrada.')); em.appendChild(el('div', 'fp-sheet-empty-sub', 'As fontes vêm dos seus addons.'));
                var go = el('button', 'fp-sheet-addons', 'Abrir Addons'); go.type = 'button'; go.addEventListener('click', function () { closeSheet(); FP.router.go('#/addons'); }); em.appendChild(go); list.appendChild(em);
            }
            card.appendChild(list); root.appendChild(card);
        }

        // ---------- ficha ----------
        function fullMeta() { return meta || hint || { id: id, type: type, name: '' }; }
        function targetEpisode(eps, lib) {
            if (urlVideo) { var u = eps.filter(function (v) { return v.id === urlVideo; })[0]; if (u) return { v: u, last: false }; }
            var last = lib && lib.state && lib.state.video_id ? eps.filter(function (v) { return v.id === lib.state.video_id; })[0] : null;
            return { v: last || eps[0] || null, last: !!last };
        }
        function seriesEpisodes(m) {
            var eps = (m.videos || []).filter(function (v) { return v.season > 0; }).sort(function (a, b) { return a.season - b.season || a.episode - b.episode; });
            return eps.length ? eps : (m.videos || []);
        }
        var ICONS = {
            list: '<path d="M8 6h12M8 12h12M8 18h12M4 6h.01M4 12h.01M4 18h.01"/>',
            plus: '<path d="M12 5v14M5 12h14"/>', check: '<path d="M5 12.5l4.5 4.5L19 7.5"/>',
            film: '<rect x="3.5" y="5" width="17" height="14" rx="2.5"/><path d="M10 9.2v5.6l4.8-2.8z" fill="currentColor" stroke="none"/>',
            eye: '<path d="M2.5 12s3.5-6.5 9.5-6.5S21.5 12 21.5 12 18 18.5 12 18.5 2.5 12 2.5 12z"/><circle cx="12" cy="12" r="3"/>',
            'eye-on': '<path d="M2.5 12s3.5-6.5 9.5-6.5S21.5 12 21.5 12 18 18.5 12 18.5 2.5 12 2.5 12z"/><circle cx="12" cy="12" r="3" fill="currentColor"/>'
        };
        function action(icon, label, onClick, on, attr) {
            var b = el('button', 'fp-d-action' + (on ? ' is-on' : '')); b.type = 'button'; if (attr) b.setAttribute('data-fp', attr);
            if (icon) b.innerHTML = '<svg viewBox="0 0 24 24" width="26" height="26" fill="none" stroke="currentColor" stroke-width="2" stroke-linecap="round" stroke-linejoin="round" aria-hidden="true">' + ICONS[icon] + '</svg>';
            else b.appendChild(el('i', 'fp-d-ic-none')).setAttribute('aria-hidden', 'true');   // sem ícone: reserva o espaço para as ações ficarem alinhadas
            b.appendChild(el('span', null, label)); b.addEventListener('click', onClick); return b;
        }
        var expanded = false;
        function watchedNow(m, isSeries, epView) {
            var lib = FP.store.item(id), st = lib && lib.state;
            if (!isSeries) return !!(st && (st.flaggedWatched > 0 || st.timesWatched > 0));
            return !!(epView && FP.store.episodeWatched(id, epView.id, m.videos));
        }
        function applyMode() {
            var h = document.documentElement;
            page.classList.toggle('is-wide', wide);
            if (wide) { h.setAttribute('data-fp-dw', '1'); h.removeAttribute('data-fp-dp'); } else { h.removeAttribute('data-fp-dw'); h.setAttribute('data-fp-dp', '1'); }
            if (bgLayer) bgLayer.hidden = !wide;
        }
        function draw() {
            applyMode();
            if (wide) drawWide(); else drawPhone();
        }

        // ---------- ficha do telemóvel: "Imersiva com separadores" ----------
        // Imagem a ~75% do ecrã, bloco centrado (serviço, título, meta, Ver), quatro ações redondas e separadores (Episódios · Sobre · Semelhantes · Elenco).
        // O DESENHO é construído uma vez e cada zona só é refeita quando os dados dela mudam (assinatura): nada pisca, as filas não perdem a rolagem e o
        // que está por cima dos separadores nunca muda de sítio (alturas reservadas; o resto entra por baixo).
        var ph = null, phSig = {}, phTab = '', ptdDone = false;
        var PH_TABS = { eps: 'Episódios', about: 'Sobre', sim: 'Semelhantes', cast: 'Elenco' };
        function phSvg(inner, size, extra) { return '<svg viewBox="0 0 24 24" width="' + size + '" height="' + size + '" fill="none" stroke="currentColor" stroke-width="2" stroke-linecap="round" stroke-linejoin="round" aria-hidden="true"' + (extra || '') + '>' + inner + '</svg>'; }
        var PH_ICON = { later: '<path d="M12 5v14M5 12h14"/>', inlist: ICONS.check, trailer: '<path d="M4 6h16v12H4zM10 9l5 3-5 3z"/>', seen: ICONS.eye, seenOn: ICONS.check, source: '<path d="M4 7h16M4 12h10M4 17h6"/>' };
        function phSet(key, sig, fn) { if (phSig[key] === sig) return false; phSig[key] = sig; fn(); return true; }
        function phBuild() {
            var o = { box: el('div', 'fp-detail fp-dp'), pan: {}, lazy: {}, idle: 0, pend: null, partsOnce: false, heroKey: '', heroOk: false, heroPort: false, heroCur: null, onPlay: null };
            o.box.id = 'fp-detail';
            o.hero = el('div', 'fp-dp-hero'); o.hero.setAttribute('aria-hidden', 'true');
            var block = el('section', 'fp-dp-block');
            o.head = el('div', 'fp-dp-head'); o.svc = el('div', 'fp-dp-svc'); o.title = el('h1', 'fp-d-title fp-dp-title'); o.tsk = el('div', 'fp-dp-sk fp-dp-sk-t');
            o.head.appendChild(o.svc); o.head.appendChild(o.title); o.head.appendChild(o.tsk);
            o.info = el('div', 'fp-dp-meta'); o.isk = el('div', 'fp-dp-sk fp-dp-sk-i');
            o.ep = el('div', 'fp-dp-episode');
            o.play = el('button', 'fp-d-play fp-dp-play'); o.play.type = 'button'; o.play.setAttribute('data-fp', 'play');
            o.play.addEventListener('click', function () { if (o.onPlay) o.onPlay(); });
            o.acts = el('div', 'fp-d-actions fp-dp-actions');
            o.tabs = el('div', 'fp-dp-tabs'); o.tabs.setAttribute('role', 'tablist'); o.tabs.setAttribute('aria-label', 'Secções');
            o.tabs.addEventListener('keydown', function (e) {
                if (e.key !== 'ArrowRight' && e.key !== 'ArrowLeft') return;
                var bs = [].slice.call(o.tabs.querySelectorAll('[role=tab]')), i = bs.indexOf(document.activeElement); if (i < 0) return;
                e.preventDefault(); var nb = bs[(i + (e.key === 'ArrowRight' ? 1 : bs.length - 1)) % bs.length]; nb.focus(); nb.click();
            });
            o.panels = el('div', 'fp-dp-panels');
            [o.head, o.info, o.isk, o.ep, o.play, o.acts, o.tabs, o.panels].forEach(function (n) { block.appendChild(n); });
            o.box.appendChild(o.hero); o.box.appendChild(block);
            return o;
        }
        // imagem de cima: retrato (cartaz) quando existe e o ecrã está de pé; senão a imagem larga, cortada ao centro. Reserva o espaço (altura fixa): nunca desloca nada
        function phHero(epView) {
            var base = meta || hint || {}, port = '', back = '';
            if (!meta && !(hint && (hint.poster || hint.background))) return;   // sem nada conhecido: espera pela ficha (não escolhe a imagem larga por engano)
            if (epView && epView.thumbnail) back = epView.thumbnail;
            else { port = FP.bigPoster(base.poster || (hint && hint.poster) || ''); back = base.background || (hint && hint.background) || FP.backdrop(id, 'medium'); }
            var key = port + '|' + back;
            if (ph.heroKey === key) return;
            if (ph.heroKey && ph.heroOk && !epView && (ph.heroPort || !port)) return;   // já há uma imagem boa: não troca
            ph.heroKey = key; ph.heroOk = false; ph.heroPort = !!port;
            var pic = document.createElement('picture'), im = el('img', 'fp-d-hero-img fp-dp-img'), old = ph.heroCur;
            im.alt = ''; im.decoding = 'async'; im.setAttribute('fetchpriority', 'high');
            if (port) { var so = document.createElement('source'); so.media = '(orientation: portrait)'; so.srcset = port; pic.appendChild(so); }
            var fb = false;
            im.onload = function () {
                if (ph && ph.heroCur === pic) ph.heroOk = true;
                im.classList.add('is-ready');
                if (old && old.parentNode) setTimeout(function () { if (old.parentNode) old.remove(); }, 450);
            };
            im.onerror = function () {
                if (!fb && back && port) { fb = true; var s = pic.querySelector('source'); if (s) s.remove(); im.src = back; return; }
                pic.remove(); if (ph && ph.heroCur === pic) { ph.heroCur = null; ph.heroKey = ''; }
            };
            pic.appendChild(im); ph.heroCur = pic; ph.hero.appendChild(pic);
            im.src = back || port;
        }
        function phTitleClass(n) { return 'fp-d-title fp-dp-title' + (n > 64 ? ' is-l3' : n > 44 ? ' is-l2' : n > 28 ? ' is-l1' : ''); }
        function phChips(vid) {
            var qb = qualityBadges(vid, true), out = [];
            if (qb.indexOf('4K') >= 0) out.push('4K');
            if (qb.indexOf('HDR') >= 0 || qb.indexOf('Dolby Vision') >= 0) out.push('HDR');
            if (qb.indexOf('Legendas PT') >= 0) out.push('PT');
            return out;
        }
        function phAge(m) {   // só se os dados trouxerem a classificação etária (nada inventado)
            var a = m.certification || m.rated || m.contentRating || m.ageRating || (m.app_extras && m.app_extras.certification) || '';
            a = String(a).trim(); return a && a.length <= 8 && !/^(n\/?a|not rated|unrated|none)$/i.test(a) ? a : '';
        }
        function phAction(kind, label, onClick, on, attr, aria) {
            var b = el('button', 'fp-dp-act' + (on ? ' is-on' : '')); b.type = 'button'; b.setAttribute('data-fp', attr);
            if (aria) { b.setAttribute('aria-pressed', on ? 'true' : 'false'); b.setAttribute('aria-label', aria); }
            var ic = el('span', 'fp-dp-ic'); ic.innerHTML = phSvg(PH_ICON[kind], 20);
            b.appendChild(ic); b.appendChild(el('span', 'fp-dp-lb', label)); b.addEventListener('click', onClick); return b;
        }
        function phInitials(n) { var w = String(n).trim().split(/\s+/).filter(Boolean), a = Array.from(w[0] || '?'); if (w.length > 1) return (a[0] + Array.from(w[w.length - 1])[0]).toUpperCase(); return a.slice(0, 2).join('').toUpperCase(); }
        // elenco e realização: nomes de sempre (links do Cinemeta) e, quando existem, as fotos de app_extras (o endereço da foto vem do próprio Cinemeta)
        function phPeople() {
            if (!meta) return [];
            var ex = meta.app_extras || {}, photo = {};
            (ex.cast || []).concat(ex.directors || []).forEach(function (p) { if (p && p.name && /^https:\/\//.test(p.photo || '')) photo[String(p.name).trim().toLowerCase()] = p.photo; });
            var out = [], idx = {};
            function add(name, role) {
                name = String(name || '').trim(); if (!name) return;
                var k = name.toLowerCase(); if (idx[k] != null) { if (role) out[idx[k]].role = role; return; }
                idx[k] = out.length; out.push({ name: name, photo: photo[k] || '', role: role || '' });
            }
            var cast = metaLinks('Cast'), dir = metaLinks('Directors');
            if (!cast.length) cast = (ex.cast || []).map(function (p) { return p && p.name; });
            if (!dir.length) dir = (ex.directors || []).map(function (p) { return p && p.name; });
            cast.slice(0, 8).forEach(function (n) { add(n, ''); }); dir.slice(0, 2).forEach(function (n) { add(n, 'Realizador'); });
            return out;
        }
        function phAbout(c) {
            var wrap = el('div', 'fp-dp-about'), d = c.desc;
            if (d) {
                var p = el('div', 'fp-dp-desc' + (expanded ? ' is-open' : '')), tx = el('span', null, d), more = el('button', 'fp-dp-more', '… mais'); more.type = 'button'; more.setAttribute('aria-expanded', expanded ? 'true' : 'false'); more.setAttribute('data-fp', 'more');
                p.appendChild(tx); p.appendChild(more);
                function toggle() { expanded = !expanded; p.classList.toggle('is-open', expanded); more.setAttribute('aria-expanded', expanded ? 'true' : 'false'); }
                more.addEventListener('click', function (e) { e.stopPropagation(); toggle(); });
                p.addEventListener('click', function () { if (expanded) toggle(); });
                wrap.appendChild(p);
            } else if (!ptdDone) { var sk = el('div', 'fp-dp-lines'); for (var i = 0; i < 4; i++) sk.appendChild(el('i', 'fp-dp-sk')); wrap.appendChild(sk); }
            var rows = [['Géneros', c.genres], ['Realização', c.dir], ['Onde', c.where]].filter(function (r) { return r[1]; });
            if (rows.length) { var dl = el('dl', 'fp-dp-dl'); rows.forEach(function (r) { dl.appendChild(el('dt', null, r[0])); dl.appendChild(el('dd', null, r[1])); }); wrap.appendChild(dl); }
            return wrap;
        }
        function phCast(list) {
            var g = el('div', 'fp-dp-people');
            list.forEach(function (p) {
                var it = el('div', 'fp-dp-person'), av = el('span', 'fp-dp-av', phInitials(p.name));
                if (p.photo) { var im = el('img'); im.alt = ''; im.loading = 'lazy'; im.decoding = 'async'; im.referrerPolicy = 'no-referrer'; im.onload = function () { im.classList.add('is-ready'); }; im.onerror = function () { im.remove(); }; im.src = p.photo; av.appendChild(im); }
                it.appendChild(av); it.appendChild(el('span', 'fp-dp-pn', p.name)); if (p.role) it.appendChild(el('span', 'fp-dp-pr', p.role)); g.appendChild(it);
            });
            return g;
        }
        function phSim(list) {
            var g = el('div', 'fp-dp-sim');
            if (!list) { for (var i = 0; i < 6; i++) { var s = el('div', 'fp-dp-sc'); s.appendChild(el('div', 'fp-dp-poster fp-dp-sk')); g.appendChild(s); } return g; }
            list.forEach(function (x) {
                var b = el('button', 'fp-dp-sc'); b.type = 'button'; b.setAttribute('data-fp', 'similar'); b.setAttribute('data-id', x.id); b.setAttribute('data-type', x.type); b.setAttribute('aria-label', x.name);
                var po = el('span', 'fp-dp-poster'); po.appendChild(FP.img(x.poster, false, FP.bigPoster(x.poster))); b.appendChild(po);
                b.appendChild(el('span', 'fp-dp-sn', x.name));
                var mm = [x.year, x.rating ? 'IMDb ' + x.rating : ''].filter(Boolean).join(' · '); if (mm) b.appendChild(el('span', 'fp-dp-sm', mm));
                b.addEventListener('click', function () { FP.openTitle(x); }); g.appendChild(b);
            });
            return g;
        }
        function phMeasure() {   // "… mais" só quando a sinopse passa das 4 linhas (uma leitura de layout, só ao mostrar/construir o painel)
            var cur = ph && ph.pan.about; if (!cur) return; var p = cur.el.querySelector('.fp-dp-desc'); if (!p) return;
            requestAnimationFrame(function () { if (dead || !p.isConnected || cur.el.hidden) return; p.classList.toggle('is-clamped', p.firstChild.getBoundingClientRect().height > p.clientHeight + 1); });
        }
        function phSelect(key) { if (!ph || phTab === key) return; phTab = key; phTabs(ph.avail); }
        // os botões só se refazem quando a lista muda; escolher um separador só troca atributos e mostra/esconde painéis (instantâneo, sem tocar no que está por cima)
        function phTabs(avail) {
            ph.avail = avail;
            if (avail.indexOf(phTab) < 0) phTab = avail[0] || '';
            phSet('tabs', avail.join(), function () {
                ph.tabs.replaceChildren();
                avail.forEach(function (k) {
                    var b = el('button', 'fp-dp-tab', PH_TABS[k]); b.type = 'button'; b.setAttribute('role', 'tab'); b.setAttribute('data-fp', 'tab-' + k); b.setAttribute('data-t', PH_TABS[k]);
                    b.addEventListener('click', function () { phSelect(k); });
                    ph.tabs.appendChild(b);
                });
            });
            [].forEach.call(ph.tabs.children, function (b) { var on = b.getAttribute('data-fp') === 'tab-' + phTab; if (b.getAttribute('aria-selected') !== String(on)) b.setAttribute('aria-selected', String(on)); b.tabIndex = on ? 0 : -1; });
            var shown = false;
            if (phTab && !ph.pan[phTab] && ph.lazy[phTab]) phPanel(phTab, ph.lazy[phTab].sig, ph.lazy[phTab].build, true);
            Object.keys(ph.pan).forEach(function (k) { var on = k === phTab; if (ph.pan[k].el.hidden === on) { ph.pan[k].el.hidden = !on; if (on && k === 'about') shown = true; } });
            if (shown) phMeasure();
        }
        // só o painel à vista se constrói na hora; os outros constroem-se em tempo livre (um por vez) ou, se o utilizador for mais rápido, ao escolher o separador
        function phPanel(key, sig, build, now) {
            var cur = ph.pan[key];
            if (cur && cur.sig === sig) return;
            if (!now && key !== phTab) { ph.lazy[key] = { sig: sig, build: build }; if (!cur) { phIdle(); return; } }
            delete ph.lazy[key];
            var n = el('div', 'fp-dp-panel'); n.setAttribute('role', 'tabpanel'); n.setAttribute('data-fp', 'panel-' + key); n.hidden = key !== phTab; n.appendChild(build());
            if (cur) cur.el.replaceWith(n); else ph.panels.appendChild(n);
            ph.pan[key] = { el: n, sig: sig };
            if (key === 'about' && phTab === 'about') phMeasure();
        }
        function phIdle() {
            if (ph.idle) return; var mine = ph;
            function run() { ph.idle = 0; if (dead || ph !== mine) return; var k = Object.keys(ph.lazy)[0]; if (!k) return; var l = ph.lazy[k]; phPanel(k, l.sig, l.build, true); if (Object.keys(ph.lazy).length) phIdle(); }
            ph.idle = w.requestIdleCallback ? w.requestIdleCallback(run, { timeout: 400 }) : setTimeout(run, 120);
        }
        function drawPhone() {
            var m = fullMeta(), isSeries = m.type === 'series' || (m.videos && m.videos.length > 1) || (!meta && type === 'series'), lib = FP.store.item(id);
            var epView = isSeries && meta && urlVideo ? (meta.videos || []).filter(function (v) { return v.id === urlVideo; })[0] || null : null;
            if (!meta && failed) {
                var msg = el('div', 'fp-d-msg'), mi = el('img'); mi.src = '../images/empty.png'; mi.alt = ''; msg.appendChild(mi); msg.appendChild(el('div', 'fp-d-msg-label', 'Não foram encontrados metadados!'));
                ph = null; holder.replaceChildren(msg); return;
            }
            if (!ph || ph.box.parentNode !== holder) { ph = phBuild(); phSig = {}; holder.replaceChildren(ph.box); }
            ph.box.classList.toggle('is-loading', !meta);
            ph.box.classList.toggle('is-ep', !!urlVideo && isSeries);
            phHero(epView);
            // título (do cartão de onde se veio, já em português, até a ficha chegar) e, por cima, o serviço
            var name = (hint && hint.name) || m.name || '';
            phSet('title', name, function () { ph.title.textContent = name; ph.title.className = phTitleClass(name.length); ph.title.hidden = !name; ph.tsk.hidden = !!name; });
            if (!meta) {
                phSet('skel', '1', function () {
                    ph.svc.replaceChildren(); ph.info.replaceChildren(); ph.isk.hidden = false; ph.info.hidden = true; ph.ep.hidden = true; ph.play.replaceChildren(); ph.play.disabled = true; ph.onPlay = null;
                    ph.acts.replaceChildren(); for (var i = 0; i < 4; i++) { var s = el('span', 'fp-dp-act'); s.appendChild(el('span', 'fp-dp-ic fp-dp-sk')); ph.acts.appendChild(s); }
                    ph.tabs.replaceChildren(); ph.panels.replaceChildren(); ph.pan = {}; phSig.tabs = null;
                });
                return;
            }
            phSig.skel = null;
            askSimilar();
            var svcSig = where && where.length ? where.slice(0, 2).map(function (s) { return s.name + s.color; }).join('|') : (whereDone ? 'cine' : '');
            phSet('svc', svcSig, function () {
                ph.svc.replaceChildren();
                if (where && where.length) where.slice(0, 2).forEach(function (sv, i) { if (i) ph.svc.appendChild(el('span', 'fp-d-dot', '·')); var n = el('span', null, sv.name); n.style.color = sv.color; ph.svc.appendChild(n); });
                else if (whereDone) { var cn = el('span', null, 'CineTime'); cn.style.color = '#E9C46A'; ph.svc.appendChild(cn); }
            });
            // ver / continuar (mesmo fluxo de sempre) -> videoId e o que a ação "Fonte" abre
            var st = lib && lib.state, label = 'Ver', rem = '', pct = -1, videoId = id, vobj = null, target = null, ws = null, plain = '';
            function resumable(vid) { return !!(st && st.timeOffset > 5000 && st.duration > 0 && (!isSeries || st.video_id === vid) && st.timeOffset < st.duration * 0.95); }
            if (!isSeries || epView) {
                videoId = epView ? epView.id : id; vobj = epView;
                ws = !FP.hasNative() && !epView ? loadStreams(id) : null;
                if (resumable(videoId)) { label = 'Continuar'; pct = Math.min(100, st.timeOffset / st.duration * 100); }
                if (ws && !ws.list.length) plain = ws.done ? 'Nenhuma fonte encontrada' : 'A procurar fontes…';
            } else {
                var eps = seriesEpisodes(meta), t = targetEpisode(eps, lib); target = t.v; videoId = t.v ? t.v.id : id; vobj = t.v;
                if (t.v) { var rs = resumable(t.v.id); label = rs ? 'Continuar' : 'Ver'; rem = '· ' + epLabel(t.v); if (rs) pct = Math.min(100, st.timeOffset / st.duration * 100); }
            }
            wideVid = videoId;   // as fontes deste vídeo, ao chegarem, voltam a desenhar (etiquetas)
            // linha de meta: ano · duração, IMDb, classificação etária, 4K/HDR e PT (só o que se sabe; nada de marcadores)
            var bits = [];
            if (meta.releaseInfo) bits.push(meta.releaseInfo);
            if (!isSeries && meta.runtime) bits.push(fmtRuntime(meta.runtime));
            if (isSeries && meta.videos) { var ss = {}; meta.videos.forEach(function (v) { if (v.season > 0) ss[v.season] = 1; }); var ns = Object.keys(ss).length; if (ns) bits.push(ns + (ns > 1 ? ' temporadas' : ' temporada')); }
            var chips = phChips(videoId), age = phAge(meta), imdb = meta.imdbRating ? String(meta.imdbRating) : '';
            phSet('meta', [bits.join(' · '), imdb, age, chips.join()].join('|'), function () {
                ph.info.replaceChildren();
                if (bits.length) ph.info.appendChild(el('span', 'fp-dp-bits', bits.join(' · ')));
                if (imdb) ph.info.appendChild(el('span', 'fp-dp-chip is-imdb', 'IMDb ' + imdb));
                if (age) ph.info.appendChild(el('span', 'fp-dp-chip', age));
                chips.forEach(function (c) { ph.info.appendChild(el('span', 'fp-dp-chip', c)); });
                ph.info.hidden = !ph.info.firstChild; ph.isk.hidden = true;
            });
            phSet('ep', epView ? epLabel(epView) + (epView.title ? ' · ' + epView.title : '') : '', function () {
                var tx = epView ? epLabel(epView) + (epView.title ? ' · ' + epView.title : '') : ''; ph.ep.textContent = tx; ph.ep.hidden = !tx && !urlVideo; ph.ep.classList.toggle('is-empty', !tx);
            });
            var inLib = FP.store.inLibrary(id);
            phSet('play', [label, rem, pct < 0 ? -1 : Math.round(pct), plain, videoId, ws ? ws.list.length : '', ws && ws.done, target ? target.id : '', isSeries ? 1 : 0, epView ? 1 : 0, FP.hasNative() ? 1 : 0, !vobj && isSeries ? 'x' : ''].join('|'), function () {
                ph.play.replaceChildren();
                if (plain) ph.play.appendChild(document.createTextNode(plain));
                else { ph.play.appendChild(playSvg()); ph.play.appendChild(document.createTextNode(label)); if (rem) ph.play.appendChild(el('span', 'fp-dp-rem', rem)); }
                if (pct >= 0 && !plain) { var pb = el('span', 'fp-dp-bar'); pb.setAttribute('aria-hidden', 'true'); pb.style.width = pct.toFixed(1) + '%'; ph.play.appendChild(pb); }
                ph.play.disabled = ws ? !ws.list.length : (isSeries && !epView && !target);
                ph.onPlay = function () {
                    if (ws) { if (ws.list.length) pick(S.ordered(ws.list)[0], id); }
                    if (FP.hasNative() || isSeries || epView) openSheet(videoId, vobj, !FP.hasNative());
                };
            });
            // quatro ações redondas: ligadas às funções de sempre
            var tr = (meta.trailerStreams || [])[0], yt = tr && (tr.ytId || tr.yt) || ((meta.trailers || [])[0] || {}).source;
            var canSeen = !isSeries || !!epView, seen = canSeen && watchedNow(meta, isSeries, epView), noSrc = isSeries && !epView && !target;
            phSet('acts', [inLib, yt || '', canSeen ? seen : 'x', videoId, noSrc].join('|'), function () {
                ph.acts.replaceChildren();
                ph.acts.appendChild(phAction(inLib ? 'inlist' : 'later', inLib ? 'Na lista' : 'Mais tarde', function () { FP.store.setInLibrary(fullMeta(), !FP.store.inLibrary(id)).catch(function () {}); }, inLib, 'later', inLib ? 'Na lista' : 'Mais tarde'));
                if (yt) ph.acts.appendChild(phAction('trailer', 'Trailer', function () { window.open('https://www.youtube.com/watch?v=' + encodeURIComponent(yt), '_blank'); }, false, 'trailer'));
                if (canSeen) ph.acts.appendChild(phAction(seen ? 'seenOn' : 'seen', 'Visto', function () { FP.store.setWatched(fullMeta(), epView ? epView.id : null, !seen, meta.videos).catch(function () {}); }, seen, 'seen', seen ? 'Visto' : 'Marcar como visto'));
                var fb = phAction('source', 'Fonte', function () { openSheet(videoId, vobj); }, false, 'choose'); fb.disabled = noSrc; ph.acts.appendChild(fb);
            });
            // separadores e painéis: na primeira vez numa tarefa à parte (a parte de cima aparece logo e nenhuma tarefa passa de ~50 ms)
            var parts = function () {
                var genres = metaLinks('Genres'), dir = metaLinks('Directors'), people = phPeople();
                var gtxt = genres.slice(0, 3).map(function (g) { return GENRES[g] || g; }).join(', '), dtxt = dir.slice(0, 2).join(', ');
                var wtxt = where && where.length ? where.map(function (s) { return s.name; }).join(', ') : '';
                var desc = (epView && epView.overview) || ptd || (ptdDone ? meta.description : '') || '';
                var hasAbout = !!(desc || gtxt || dtxt || wtxt || !ptdDone), hasSim = !!(sim ? sim.length : (genres.length && sim === null)), showEps = isSeries && !epView;
                var avail = []; if (showEps) avail.push('eps'); if (hasAbout) avail.push('about'); if (hasSim) avail.push('sim'); if (people.length) avail.push('cast');
                if (!phTab && avail.length) phTab = avail[0];
                if (showEps) phPanel('eps', [seasonPick[meta.id], target && target.id, lib && JSON.stringify(lib.state), (meta.videos || []).map(function (v) { return FP.store.episodeWatched(id, v.id, meta.videos) ? 1 : 0; }).join('')].join('|'), function () { return episodes(meta, target, lib); });
                else { delete ph.lazy.eps; if (ph.pan.eps) { ph.pan.eps.el.remove(); delete ph.pan.eps; } }
                if (hasAbout) phPanel('about', [desc, ptdDone, gtxt, dtxt, wtxt].join('|'), function () { return phAbout({ desc: desc, genres: gtxt, dir: dtxt, where: wtxt }); });
                else { delete ph.lazy.about; if (ph.pan.about) { ph.pan.about.el.remove(); delete ph.pan.about; } }
                if (hasSim) phPanel('sim', sim ? sim.map(function (x) { return x.id; }).join() : 'wait', function () { return phSim(sim); });
                else { delete ph.lazy.sim; if (ph.pan.sim) { ph.pan.sim.el.remove(); delete ph.pan.sim; } }
                if (people.length) phPanel('cast', people.map(function (p) { return p.name + p.photo + p.role; }).join('|'), function () { return phCast(people); });
                else { delete ph.lazy.cast; if (ph.pan.cast) { ph.pan.cast.el.remove(); delete ph.pan.cast; } }
                phTabs(avail);
            };
            if (!ph.partsOnce) { ph.partsOnce = true; var mine = ph; ph.pend = parts; setTimeout(function () { var f = mine.pend; mine.pend = null; if (f && !dead && ph === mine) f(); }, 0); }
            else { ph.pend = null; parts(); }
        }
        function metaLinks(cat) {
            var l = (meta.links || []).filter(function (x) { return x.category === cat; }).map(function (x) { return x.name; });
            if (l.length) return l;
            return cat === 'Cast' ? (meta.cast || []) : cat === 'Directors' ? [].concat(meta.director || []) : cat === 'Genres' ? (meta.genres || []) : [];
        }
        function episodes(m, target, lib, wm) {
            var wrap = el('div', 'fp-d-episodes'), by = {}, list = wm ? el('div', 'fp-dm-eps') : wrap;
            (m.videos || []).forEach(function (v) { var sn = v.season == null ? 1 : v.season; (by[sn] = by[sn] || []).push(v); });
            var seasons = Object.keys(by).map(Number).sort(function (a, b) { if (a === 0) return 1; if (b === 0) return -1; return a - b; });
            if (!seasons.length) { wrap.appendChild(el('p', 'fp-d-line', 'Nenhum episódio encontrado.')); return wrap; }
            var cur = seasonPick[m.id]; if (cur == null || !by[cur]) cur = target && by[target.season] ? target.season : seasons[0];
            if (seasons.length > 1) {
                var chips = el('div', 'fp-d-seasons');
                seasons.forEach(function (n) {
                    var c = el('button', 'fp-d-season' + (n === cur ? ' is-active' : ''), n === 0 ? 'Especiais' : 'Temporada ' + n); c.type = 'button'; c.setAttribute('data-fp', 'season');
                    c.addEventListener('click', function () { seasonPick[m.id] = n; draw(); }); chips.appendChild(c);
                });
                wrap.appendChild(chips);
                requestAnimationFrame(function () { var a = chips.querySelector('.is-active'); if (a) chips.scrollLeft = Math.max(0, a.getBoundingClientRect().left - chips.getBoundingClientRect().left + chips.scrollLeft - 16); });
            }
            var st = lib && lib.state;
            by[cur].slice().sort(function (a, b) { return (a.episode || 0) - (b.episode || 0); }).forEach(function (v, i) {
                var n = v.episode || i + 1, row = el('button', 'fp-d-ep' + (target && v.id === target.id ? ' is-next' : '')); row.type = 'button'; row.setAttribute('data-fp', 'episode'); row.setAttribute('data-vid', v.id);
                var th = el('span', 'fp-d-ep-thumb');
                if (v.thumbnail) { var im = el('img'); im.alt = ''; im.loading = 'lazy'; im.decoding = 'async'; im.onerror = function () { im.remove(); }; im.src = v.thumbnail; th.appendChild(im); }
                th.appendChild(el('span', 'fp-d-ep-play', '▶'));
                if (st && st.video_id === v.id && st.duration > 0 && st.timeOffset > 5000) { var pb = el('span', 'fp-d-ep-progress'), pf = el('span'); pf.style.width = Math.min(100, st.timeOffset / st.duration * 100).toFixed(1) + '%'; pb.appendChild(pf); th.appendChild(pb); }
                row.appendChild(th);
                var tx = el('span', 'fp-d-ep-text'); tx.appendChild(el('span', 'fp-d-ep-num', (cur === 0 ? 'Especial ' : 'Episódio ') + n));
                var nm = realName(v); if (nm) tx.appendChild(el('span', 'fp-d-ep-name', nm));
                var dt = v.released ? fmtDate(v.released) : ''; if (dt) tx.appendChild(el('span', 'fp-d-ep-date', dt));
                if (FP.store.episodeWatched(id, v.id, m.videos)) tx.appendChild(el('span', 'fp-d-ep-seen', '✓ Visto'));
                row.appendChild(tx); row.addEventListener('click', function () { openSheet(v.id, v); }); list.appendChild(row);
            });
            if (wm) wrap.appendChild(list);
            return wrap;
        }

        // ---------- ficha larga: "A3+ Central" (imagem em ecrã inteiro, bloco ao centro, fila a espreitar em baixo) ----------
        function fmtLeft(ms) { var n = Math.max(1, Math.round(ms / 60000)); return n >= 60 ? Math.floor(n / 60) + 'h' + (n % 60 ? ' ' + (n % 60) + 'min' : '') : n + ' min'; }
        function playSvg() { var ns = 'http://www.w3.org/2000/svg', sv = document.createElementNS(ns, 'svg'), pa = document.createElementNS(ns, 'path'); sv.setAttribute('viewBox', '0 0 24 24'); sv.setAttribute('width', '16'); sv.setAttribute('height', '16'); sv.setAttribute('aria-hidden', 'true'); pa.setAttribute('d', 'M7 4l13 8-13 8z'); pa.setAttribute('fill', 'currentColor'); sv.appendChild(pa); return sv; }
        // etiquetas de qualidade só a partir das fontes já carregadas do que vai ser visto (nada inventado)
        function qualityBadges(vid, all) {
            var e = streamsFor[vid], list = (e && e.list) || [], out = [];
            if (!list.length) return out;
            var best = 0, bestQ = '', hdr = false, dv = false, a51 = false, atmos = false, ptSub = false, ptAud = false;
            list.forEach(function (st) {
                var p = S.parse(st), txt = (String(st.name || '') + '\n' + String(st.description || st.title || '')).toLowerCase(), h = S.hdr(st);
                if (p.rank > best) { best = p.rank; bestQ = p.quality; }
                if (h) { if (/dolby vision|^dv\b/i.test(h)) dv = true; if (/hdr|hlg/i.test(h)) hdr = true; }
                if (/(^|[^a-z0-9])(5\.1|7\.1)([^a-z0-9]|$)/.test(txt)) a51 = true;
                if (/atmos/.test(txt)) atmos = true;
                if (/(legendas?|subs?|subtitles?)[^\n]{0,24}(pt|por|portugu)|(pt|por|portugu)[^\n]{0,24}(legendas?|subs?|subtitles?)/.test(txt)) ptSub = true;
                var lg = S.langs(st); if (lg.indexOf('🇧🇷') >= 0 || lg.indexOf('🇵🇹') >= 0) ptAud = true;
            });
            if (best >= 2) out.push(bestQ);
            if (hdr) out.push('HDR'); if (dv) out.push('Dolby Vision');
            if (atmos) out.push('Atmos'); else if (a51) out.push('5.1');
            if (ptAud) out.push('Áudio PT'); if (ptSub) out.push('Legendas PT');
            return all ? out : out.slice(0, 5);
        }
        // "Semelhantes": candidatos do catálogo "top" do Cinemeta de CADA género do título (pedidos ao mesmo tempo, em cache), ordenados por pontuação
        // (mesma regra da TV, ver Similar.java): géneros até 85 (55 x cobertura + 20 x Jaccard + 10 se tem todos), ano até 10 (10 x e^(-|dif|/8)),
        // realizador/elenco em comum até 12, nota IMDb até 6, posição no catálogo até 4. Fora: o próprio título, sem capa, de outro tipo.
        var SIM_CACHE = FP.__simCache || (FP.__simCache = {});
        function simFetch(url) { return SIM_CACHE[url] || (SIM_CACHE[url] = fetch(url).then(function (r) { if (!r.ok) throw new Error('HTTP ' + r.status); return r.json(); }).catch(function (e) { delete SIM_CACHE[url]; throw e; })); }
        function simYear(m) { var r = String(m.releaseInfo || m.year || ''); return /^\d{4}/.test(r) ? +r.slice(0, 4) : 0; }
        function simNames(m, k) { var v = m[k]; v = Array.isArray(v) ? v : (v ? [v] : []); var o = {}; v.forEach(function (x) { x = String(x).trim().toLowerCase(); if (x) o[x] = 1; }); return o; }
        function simOverlap(a, b) { var n = 0; for (var k in a) if (b[k]) n++; return n; }
        function similarScore(src, genres, m, hits, pos) {
            var cg = {}; (m.genres || []).forEach(function (g) { cg[String(g).trim()] = 1; });
            var ncg = Object.keys(cg).length, shared = 0; genres.forEach(function (g) { if (cg[g]) shared++; });
            if (!ncg) shared = Math.min(hits, genres.length);   // sem a lista de géneros: vale o número de catálogos em que apareceu
            var cover = genres.length ? shared / genres.length : 0, union = ncg ? genres.length + ncg - shared : genres.length, jac = union > 0 ? shared / union : 0;
            var s = 55 * cover + 20 * jac + (shared === genres.length ? 10 : 0), y0 = simYear(src), y1 = simYear(m);
            if (y0 && y1) s += 10 * Math.exp(-Math.abs(y0 - y1) / 8);
            if (simOverlap(simNames(src, 'director'), simNames(m, 'director')) > 0) s += 8;
            s += 4 * Math.min(3, simOverlap(simNames(src, 'cast'), simNames(m, 'cast'))) / 3;
            var r = parseFloat(m.imdbRating); if (r > 0) s += 6 * Math.min(10, r) / 10;
            return s + 4 * (1 - pos);
        }
        FP.similarRank = function (src, genres, catalogs, ty, max) {
            var by = {}, order = [];
            catalogs.forEach(function (arr) {
                (arr || []).forEach(function (m, i) {
                    if (!m || !m.id || !m.name || m.id === src.id || !m.poster || (m.type && m.type !== ty)) return;
                    var c = by[m.id]; if (!c) { c = by[m.id] = { m: m, hits: 0, pos: 1, n: order.length }; order.push(c); }
                    c.hits++; c.pos = Math.min(c.pos, i / Math.max(1, arr.length));
                });
            });
            order.forEach(function (c) { c.score = similarScore(src, genres, c.m, c.hits, c.pos); });
            order.sort(function (a, b) { return b.score - a.score || a.n - b.n; });
            return order.slice(0, max || 14).map(function (c) { var x = c.m; return { id: x.id, type: x.type || ty, name: x.name, poster: x.poster, background: x.background, year: simYear(x) || '', rating: parseFloat(x.imdbRating) > 0 ? String(x.imdbRating) : '', score: c.score }; });
        };
        function askSimilar() {
            if (simAsked || !meta) return;
            simAsked = true;
            var genres = []; metaLinks('Genres').forEach(function (g) { g = String(g).trim(); if (g && genres.indexOf(g) < 0 && genres.length < 5) genres.push(g); });
            if (!genres.length) return;
            var ty = meta.type === 'series' ? 'series' : 'movie', src = meta;
            Promise.all(genres.map(function (g) { return simFetch(FP.CINEMETA + '/catalog/' + ty + '/top/genre=' + encodeURIComponent(g) + '.json').then(function (d) { return (d && d.metas) || []; }, function () { return null; }); })).then(function (cats) {
                if (dead) return;
                if (!cats.some(function (c) { return c; })) { sim = []; if (!wide) redraw(); return; }
                sim = FP.similarRank(src, genres, cats, ty, 14);
                if (wide ? sim.length : true) redraw();
            });
        }
        function simRow(cls) {
            var rail = el('section', 'fp-dm-rail ' + cls); rail.setAttribute('aria-label', 'Semelhantes');
            rail.appendChild(el('h2', 'fp-dm-h', 'SEMELHANTES'));
            var row = el('div', 'fp-dm-row');
            sim.forEach(function (x) {
                var b = el('button', 'fp-dm-card'); b.type = 'button'; b.setAttribute('data-fp', 'similar'); b.setAttribute('data-id', x.id); b.setAttribute('data-type', x.type); b.setAttribute('aria-label', x.name);
                b.appendChild(FP.img(FP.backdrop(x.id, 'small') || x.background || x.poster, false, x.poster));
                b.appendChild(el('span', 'fp-dm-card-name', x.name));
                b.addEventListener('click', function () { FP.openTitle(x); });
                row.appendChild(b);
            });
            rail.appendChild(row); return rail;
        }
        function ensureBg(m) {
            if (!bgLayer) {
                bgLayer = el('div', 'fp-dm-bg'); bgLayer.setAttribute('aria-hidden', 'true');
                bgLayer.appendChild(el('i', 'fp-dm-shade')); bgLayer.appendChild(el('i', 'fp-dm-vig')); wGlow = el('i', 'fp-dm-glow'); bgLayer.appendChild(wGlow);
                page.insertBefore(bgLayer, holder);
            }
            bgLayer.hidden = false;
            var src = meta ? (m.background || FP.backdrop(id, 'medium')) : ((hint && hint.background) || '');
            if (src && (!wImg || wSrc !== src)) {   // a mesma imagem entre redesenhos: não pisca
                if (wImg) wImg.remove();
                wSrc = src; var im = wImg = el('img', 'fp-dm-img'); im.alt = ''; im.decoding = 'async'; im.setAttribute('fetchpriority', 'high');
                im.onload = function () { im.classList.add('is-ready'); }; im.onerror = function () { im.remove(); }; im.src = src;
                bgLayer.insertBefore(im, bgLayer.firstChild);
            }
        }
        function drawWide() {
            var m = fullMeta(), isSeries = m.type === 'series' || (m.videos && m.videos.length > 1), lib = FP.store.item(id);
            var epView = isSeries && meta && urlVideo ? (meta.videos || []).filter(function (v) { return v.id === urlVideo; })[0] || null : null;
            ensureBg(m);
            // de que serviço se veio (ou, sem isso, o primeiro onde o título está); sem serviço conhecido não há rótulo nem brilho
            var svc = (FP.origin && FP.origin.id === id ? FP.service(FP.origin.svc) : null) || (where && where[0]) || (meta && whereDone ? FP.service('cinemateca') : null);
            var gc = meta && svc && /^#[0-9a-f]{6}$/i.test(svc.color) ? svc.color : '';
            wGlow.style.background = gc ? 'radial-gradient(closest-side, ' + gc + '4D, ' + gc + '00)' : 'none';
            var first = meta && !shownOnce; if (meta) shownOnce = true;
            var box = el('div', 'fp-detail fp-dm' + (meta ? '' : ' is-loading') + (first ? ' is-in' : '')); box.id = 'fp-detail';
            var scene = el('section', 'fp-dm-scene'), c = el('div', 'fp-dm-center');
            if (!meta) {
                if (failed) { var msg = el('div', 'fp-d-msg'), mi = el('img'); mi.src = '../images/empty.png'; mi.alt = ''; msg.appendChild(mi); msg.appendChild(el('div', 'fp-d-msg-label', 'Não foram encontrados metadados!')); holder.replaceChildren(msg); return; }
                ['t', 'i', 'p'].forEach(function (k) { c.appendChild(el('div', 'fp-dm-sk fp-dm-sk-' + k)); });
                scene.appendChild(c); box.appendChild(scene); holder.replaceChildren(box);
                return;
            }
            askSimilar();
            if (svc) c.appendChild(el('span', 'fp-dm-presents', svc.name.toUpperCase() + ' APRESENTA'));
            var nm = m.name || '', tl = el('h1', 'fp-dm-title' + (nm.length > 36 ? ' is-l2' : nm.length > 22 ? ' is-l1' : ''), nm); c.appendChild(tl);
            var info = el('div', 'fp-dm-meta'), bits = [];
            if (meta.releaseInfo) bits.push(meta.releaseInfo);
            if (!isSeries && meta.runtime) bits.push(fmtRuntime(meta.runtime));
            if (isSeries && meta.videos) { var ss = {}; meta.videos.forEach(function (v) { if (v.season > 0) ss[v.season] = 1; }); var ns = Object.keys(ss).length; if (ns) bits.push(ns + (ns > 1 ? ' temporadas' : ' temporada')); }
            var genres = metaLinks('Genres'), cast = metaLinks('Cast'), dir = metaLinks('Directors');
            if (genres.length) bits.push(genres.slice(0, 3).map(function (g) { return GENRES[g] || g; }).join(', '));
            bits.forEach(function (b) { info.appendChild(el('span', null, b)); });
            if (meta.imdbRating) { var r = el('span', 'fp-d-imdb'); r.appendChild(el('b', null, 'IMDb')); r.appendChild(el('em', null, String(meta.imdbRating))); info.appendChild(r); }
            c.appendChild(info);
            if (epView) c.appendChild(el('div', 'fp-dm-episode', epLabel(epView) + (epView.title ? ' · ' + epView.title : '')));
            // botão principal: o mesmo fluxo da ficha de sempre (abre a janela de fontes; no navegador toca a melhor fonte)
            var play = el('button', 'fp-d-play fp-dm-play'); play.type = 'button'; play.setAttribute('data-fp', 'play');
            var st = lib && lib.state, videoId = id, vobj = null, target = null, label = 'Ver', rem = '', pct = -1, ws = null, plain = '';
            function resumable(vid) { return !!(st && st.timeOffset > 5000 && st.duration > 0 && (!isSeries || st.video_id === vid) && st.timeOffset < st.duration * 0.95); }
            if (!isSeries || epView) {
                videoId = epView ? epView.id : id; vobj = epView;
                ws = !FP.hasNative() && !epView ? loadStreams(id) : null;
                if (resumable(videoId)) { label = 'Continuar'; rem = '· faltam ' + fmtLeft(st.duration - st.timeOffset); pct = Math.min(100, st.timeOffset / st.duration * 100); }
                if (ws && !ws.list.length) plain = ws.done ? 'Nenhuma fonte encontrada' : 'A procurar fontes…';
                if (ws) { play.disabled = !ws.list.length; play.addEventListener('click', function () { if (ws.list.length) pick(S.ordered(ws.list)[0], id); }); }
            } else {
                var eps = seriesEpisodes(meta), t = targetEpisode(eps, lib); target = t.v; videoId = t.v ? t.v.id : id; vobj = t.v;
                if (t.v) { var rs = resumable(t.v.id); label = rs ? 'Continuar' : 'Ver'; rem = '· ' + epLabel(t.v) + (rs ? ' · faltam ' + fmtLeft(st.duration - st.timeOffset) : ''); if (rs) pct = Math.min(100, st.timeOffset / st.duration * 100); }
                play.disabled = !t.v;
            }
            wideVid = videoId;
            if (plain) play.appendChild(document.createTextNode(plain));
            else { play.appendChild(playSvg()); play.appendChild(document.createTextNode(label)); if (rem) play.appendChild(el('span', 'fp-dm-rem', rem)); }
            if (pct >= 0 && !plain) { var pb = el('span', 'fp-dm-bar'); pb.setAttribute('aria-hidden', 'true'); pb.style.width = pct.toFixed(1) + '%'; play.appendChild(pb); }
            if (FP.hasNative() || isSeries || epView) play.addEventListener('click', function () { openSheet(videoId, vobj, !FP.hasNative()); });
            var qb = qualityBadges(videoId);
            var se = streamsFor[videoId];
            if (qb.length) { var bd = el('div', 'fp-dm-badges'); qb.forEach(function (q) { bd.appendChild(el('span', null, q)); }); c.appendChild(bd); }
            else if (!se || !se.done) c.appendChild(el('div', 'fp-dm-badges is-empty'));   // as fontes ainda chegam: guarda o lugar das etiquetas
            var d = (epView && epView.overview) || ptd || meta.description;
            if (d) { var dp = el('p', 'fp-dm-desc' + (expanded ? ' is-open' : ''), d); dp.addEventListener('click', function () { expanded = !expanded; dp.classList.toggle('is-open', expanded); }); c.appendChild(dp); }
            if (cast.length || dir.length) {
                var cr = el('p', 'fp-dm-credits');
                if (cast.length) { cr.appendChild(document.createTextNode('Com ')); cr.appendChild(el('b', null, cast.slice(0, 3).join(', '))); }
                if (cast.length && dir.length) cr.appendChild(document.createTextNode(' · '));
                if (dir.length) { cr.appendChild(document.createTextNode('Realização ')); cr.appendChild(el('b', null, dir.slice(0, 2).join(', '))); }
                c.appendChild(cr);
            }
            c.appendChild(play);
            var acts = el('div', 'fp-d-actions fp-dm-actions'), inLib = FP.store.inLibrary(id);
            acts.appendChild(action(inLib ? 'check' : 'plus', inLib ? 'Na lista' : 'Mais Tarde', function () { FP.store.setInLibrary(fullMeta(), !FP.store.inLibrary(id)).catch(function () {}); }, inLib, 'later'));
            var tr = (meta.trailerStreams || [])[0], yt = tr && (tr.ytId || tr.yt) || ((meta.trailers || [])[0] || {}).source;
            if (yt) acts.appendChild(action('film', 'Trailer', function () { window.open('https://www.youtube.com/watch?v=' + encodeURIComponent(yt), '_blank'); }, false, 'trailer'));
            if (!isSeries || epView) {
                var seen = watchedNow(meta, isSeries, epView);
                acts.appendChild(action(seen ? 'check' : null, 'Visto', function () {
                    FP.store.setWatched(fullMeta(), epView ? epView.id : null, !seen, meta.videos).catch(function () {});
                }, seen, 'seen'));
            }
            if (!FP.hasNative()) {   // no navegador (sem player nativo) mantém-se "Escolher fonte", como na ficha de sempre
                var choose = action('list', isSeries && !epView ? (target ? 'Escolher fonte · ' + epLabel(target) : 'Escolher fonte') : 'Escolher fonte', function () { openSheet(videoId, vobj); }, false, 'choose');
                choose.classList.add('fp-d-choose'); choose.disabled = isSeries && !epView && !target; acts.appendChild(choose);
            }
            c.appendChild(acts);
            scene.appendChild(c);
            var showEps = isSeries && !epView;
            if (showEps) {
                var rail = el('section', 'fp-dm-rail is-eps'); rail.setAttribute('aria-label', 'Episódios');
                var ew = episodes(meta, target, lib, true);
                if (!ew.querySelector('.fp-d-seasons')) { rail.classList.add('no-chips'); rail.appendChild(el('h2', 'fp-dm-h', 'EPISÓDIOS')); }
                rail.appendChild(ew); scene.appendChild(rail);
            } else if (sim && sim.length) scene.appendChild(simRow('is-sim'));
            box.appendChild(scene);
            if (showEps && sim && sim.length) box.appendChild(simRow('is-more'));
            holder.replaceChildren(box);
        }

        // Esc e o botão Voltar da app fecham a janela de fontes (antes o Voltar saía da ficha com a janela aberta)
        function onKey(e) { if (e.key === 'Escape' && sheet && !e.defaultPrevented) { e.preventDefault(); closeSheet(); } }
        document.addEventListener('keydown', onKey);
        var closeFn = FP.closeSheet = function () { if (!sheet) return false; closeSheet(); return true; };
        draw();
        var offLib = FP.on('library', function () { if (!dead) redraw(); });
        var rzQ = 0;
        function onResize() { if (rzQ || dead) return; rzQ = w.requestAnimationFrame(function () { rzQ = 0; var nw = isWide(); if (!dead && nw !== wide) { wide = nw; draw(); } }); }
        w.addEventListener('resize', onResize);
        FP.addons.meta(type, id).then(function (m) {
            if (dead) return;
            meta = m; redraw();
            // as fontes do que vai ser visto começam a chegar já (a janela abre com elas prontas)
            if (m.type === 'movie' || !(m.videos && m.videos.length > 1)) loadStreams(id);
            else { var t = targetEpisode(seriesEpisodes(m), FP.store.item(id)).v; if (t) loadStreams(t.id); }
            if (urlVideo && m.videos) { var v = m.videos.filter(function (x) { return x.id === urlVideo; })[0]; if (v) openSheet(urlVideo, v); }
        }).catch(function () {
            if (dead) return;
            failed = true; redraw();   // como na app atual: o esqueleto fica e aparece a mensagem por baixo
        });
        FP.data.ptDesc(id).then(function (d) { ptdDone = true; if (dead) return; if (d) { ptd = d; redraw(); } else if (!wide) redraw(); });
        setTimeout(function () { if (!ptdDone && !dead) { ptdDone = true; if (!wide) redraw(); } }, 1200);   // sinopse em português: espera um instante antes de mostrar a original
        FP.data.where(id).then(function (l) { if (dead) return; where = l; whereDone = true; redraw(); }, function () {});
        return {
            el: page,
            destroy: function () { dead = true; offLib(); w.removeEventListener('resize', onResize); document.documentElement.removeAttribute('data-fp-dw'); document.removeEventListener('keydown', onKey); if (FP.closeSheet === closeFn) FP.closeSheet = null; Object.keys(streamsFor).forEach(function (k) { if (streamsFor[k].cancel) streamsFor[k].cancel(); }); var r = document.getElementById('fp-sheet'); if (r) r.remove(); }
        };
    });
})(window);
