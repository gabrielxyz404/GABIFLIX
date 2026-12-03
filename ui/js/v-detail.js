// Ficha do filme/série: imagem, informação, Ver/Continuar, Mais Tarde, episódios e a janela de fontes (abas por addon, ordem e filtros do app atual).
(function (w) {
    'use strict';
    var FP = w.FP, el = FP.el, S = FP.sources;
    var GENRES = { Action: 'Ação', Adventure: 'Aventura', Animation: 'Animação', Biography: 'Biografia', Comedy: 'Comédia', Crime: 'Crime', Documentary: 'Documentário', Drama: 'Drama', Family: 'Família', Fantasy: 'Fantasia', History: 'História', Horror: 'Terror', Music: 'Música', Musical: 'Musical', Mystery: 'Mistério', Romance: 'Romance', 'Sci-Fi': 'Ficção científica', Sport: 'Desporto', Thriller: 'Suspense', War: 'Guerra', Western: 'Western', 'Reality-TV': 'Reality show', 'Talk-Show': 'Talk show', News: 'Notícias', 'Game-Show': 'Game show', Short: 'Curta' };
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
        var failed = false, heroNode = null, heroSrc = '', streamsFor = {};   // episódio -> { list, done, cancel }
        var sheet = null;      // { videoId, label, tab }
        // a ficha, a sinopse e os serviços chegam quase juntos: um só desenho por tick em vez de um por resposta
        var drawQ = false;
        function redraw() { if (drawQ || dead) return; drawQ = true; Promise.resolve().then(function () { drawQ = false; if (!dead) draw(); }); }
        var page = el('main', 'fp-detail-page');
        var holder = el('div', 'fp-d'); page.appendChild(holder);

        // ---------- fontes ----------
        function loadStreams(videoId) {
            var e = streamsFor[videoId];
            if (e) return e;
            e = streamsFor[videoId] = { list: [], done: false, cancel: null };
            FP.store.addonsNow().then(function (addons) {
                if (dead) return;
                e.cancel = FP.addons.streams(addons, type, videoId, function (list, done) { e.list = list; e.done = done; if (sheet && sheet.videoId === videoId) renderSheet(); if (!FP.hasNative() && videoId === id && meta) redraw(); });
            }, function () { e.done = true; if (sheet && sheet.videoId === videoId) renderSheet(); if (!FP.hasNative() && videoId === id && meta) redraw(); });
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
        function renderSheet() {
            if (!sheet) return;
            var e = streamsFor[sheet.videoId] || { list: [], done: false };
            var names = S.tabs(e.list), loading = !e.done;
            if (sheet.autoplay && e.list.length && (!loading || Date.now() - sheet.since > 6000)) { sheet.autoplay = false; pick(S.ordered(e.list)[0]); return; }
            if (!sheet.tab || names.indexOf(sheet.tab) < 0) sheet.tab = names[0] || null;
            var root = document.getElementById('fp-sheet'), fresh = !root;
            if (!root) {
                root = el('div', 'fp-sheet'); root.id = 'fp-sheet';
                root.addEventListener('click', function (ev) { if (ev.target === root) closeSheet(); });
                document.body.appendChild(root);
            }
            var oldTabs = root.querySelector('.fp-src-tabs'), tx = oldTabs ? oldTabs.scrollLeft : 0;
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
            } else if (names.length) {
                var tabs = el('div', 'fp-src-tabs');
                names.forEach(function (n) {
                    var t = el('button', 'fp-src-tab' + (n === sheet.tab ? ' is-on' : ''), n); t.type = 'button'; t.setAttribute('aria-pressed', n === sheet.tab ? 'true' : 'false'); t.setAttribute('data-fp', 'tab');
                    t.addEventListener('click', function () { sheet.tab = n; renderSheet(); });
                    tabs.appendChild(t);
                });
                list.appendChild(tabs);
                S.rows(e.list, sheet.tab).forEach(function (row) {
                    var b = el('button', 'fp-src-row'); b.type = 'button'; b.setAttribute('data-fp', 'source'); b.setAttribute('data-url', row.st.url || '');
                    b.appendChild(el('span', 'fp-src-badge svc', S.serviceLabel(row.p.service)));
                    b.appendChild(el('span', 'fp-src-badge q', row.p.quality || '?'));
                    var hd = S.hdr(row.st); if (hd) b.appendChild(el('span', 'fp-src-badge hdr' + (hd === 'Dolby Vision' ? ' dv' : ''), hd));
                    var lg = S.langs(row.st); if (lg) b.appendChild(el('span', 'fp-src-badge lg', lg));
                    b.addEventListener('click', function () { pick(row.st); });
                    list.appendChild(b);
                });
            }
            if (sheet.notice) { var nt = el('div', 'fp-sheet-warn', sheet.notice); nt.setAttribute('role', 'status'); nt.style.padding = '.4rem .3rem'; list.appendChild(nt); }
            if (loading) { var ld = el('div', 'fp-sheet-loading'); ld.appendChild(el('span', 'fp-sheet-spin')); ld.appendChild(document.createTextNode(names.length ? 'Procurando mais fontes…' : 'A procurar fontes…')); list.appendChild(ld); }
            else if (!sheet.autoplay && !(FP.hasNative() ? names.length : e.list.length)) {
                var em = el('div', 'fp-sheet-empty'); em.appendChild(el('div', null, 'Nenhuma fonte encontrada.')); em.appendChild(el('div', 'fp-sheet-empty-sub', 'As fontes vêm dos seus addons.'));
                var go = el('button', 'fp-sheet-addons', 'Abrir Addons'); go.type = 'button'; go.addEventListener('click', function () { closeSheet(); FP.router.go('#/addons'); }); em.appendChild(go); list.appendChild(em);
            }
            card.appendChild(list); root.appendChild(card);
            var nt2 = root.querySelector('.fp-src-tabs'); if (nt2) { nt2.scrollLeft = tx; if (FP.tabsHint) FP.tabsHint(nt2); }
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
        function line(label, text) { var q = el('p', 'fp-d-line'); q.appendChild(el('span', null, label + ': ')); q.appendChild(document.createTextNode(text)); return q; }
        var ICONS = {
            plus: '<path d="M12 5v14M5 12h14"/>', check: '<path d="M5 12.5l4.5 4.5L19 7.5"/>',
            film: '<rect x="3.5" y="5" width="17" height="14" rx="2.5"/><path d="M10 9.2v5.6l4.8-2.8z" fill="currentColor" stroke="none"/>',
            eye: '<path d="M2.5 12s3.5-6.5 9.5-6.5S21.5 12 21.5 12 18 18.5 12 18.5 2.5 12 2.5 12z"/><circle cx="12" cy="12" r="3"/>',
            'eye-on': '<path d="M2.5 12s3.5-6.5 9.5-6.5S21.5 12 21.5 12 18 18.5 12 18.5 2.5 12 2.5 12z"/><circle cx="12" cy="12" r="3" fill="currentColor"/>'
        };
        function action(icon, label, onClick, on, attr) {
            var b = el('button', 'fp-d-action' + (on ? ' is-on' : '')); b.type = 'button'; if (attr) b.setAttribute('data-fp', attr);
            b.innerHTML = '<svg viewBox="0 0 24 24" width="26" height="26" fill="none" stroke="currentColor" stroke-width="2" stroke-linecap="round" stroke-linejoin="round" aria-hidden="true">' + ICONS[icon] + '</svg>';
            b.appendChild(el('span', null, label)); b.addEventListener('click', onClick); return b;
        }
        var expanded = false;
        function watchedNow(m, isSeries, epView) {
            var lib = FP.store.item(id), st = lib && lib.state;
            if (!isSeries) return !!(st && (st.flaggedWatched > 0 || st.timesWatched > 0));
            return !!(epView && FP.store.episodeWatched(id, epView.id, m.videos));
        }
        function draw() {
            var m = fullMeta(), isSeries = m.type === 'series' || (m.videos && m.videos.length > 1), lib = FP.store.item(id);
            var epView = isSeries && meta && urlVideo ? (meta.videos || []).filter(function (v) { return v.id === urlVideo; })[0] || null : null;
            var box = el('div', 'fp-detail' + (meta ? '' : ' is-loading')); box.id = 'fp-detail';
            var hero = el('div', 'fp-d-hero');
            var hsrc = (epView && epView.thumbnail) || m.background || ('https://images.metahub.space/background/medium/' + encodeURIComponent(id) + '/img');
            if (!heroNode || heroSrc !== hsrc) {   // a mesma imagem entre redesenhos: não pisca
                heroSrc = hsrc; heroNode = el('img', 'fp-d-hero-img'); heroNode.alt = ''; heroNode.decoding = 'async'; heroNode.setAttribute('fetchpriority', 'high');
                heroNode.onload = function () { heroNode.classList.add('is-ready'); }; heroNode.onerror = function () { heroNode.remove(); }; heroNode.src = hsrc;
            }
            // sem ficha ainda (esqueleto): como na app atual, só a caixa vazia; a imagem vai sendo descarregada em segundo plano
            if (meta) hero.appendChild(heroNode); else { try { var warm = new Image(); warm.src = hsrc; } catch (e) {} }
            box.appendChild(hero);
            var body = el('div', 'fp-d-body');
            if (!meta) { /* sem etiqueta de serviço */ } else if (where && where.length) {
                var tag = el('div', 'fp-d-service');
                where.slice(0, 2).forEach(function (sv, i) { if (i) tag.appendChild(el('span', 'fp-d-dot', '·')); var n = el('span', null, sv.name); n.style.color = sv.color; tag.appendChild(n); });
                body.appendChild(tag);
            } else if (whereDone) { var ct = el('div', 'fp-d-service'), cn = el('span', null, 'CineTime'); cn.style.color = '#e9c46a'; ct.appendChild(cn); body.appendChild(ct); }
            if (!meta) { ['t', 'i', 'p', 'c', 'd'].forEach(function (k) { body.appendChild(el('div', 'fp-d-sk fp-d-sk-' + k)); }); box.appendChild(body); holder.replaceChildren(box); if (failed) { var msg = el('div', 'fp-d-msg'), mi = el('img'); mi.src = '../images/empty.png'; mi.alt = ''; msg.appendChild(mi); msg.appendChild(el('div', 'fp-d-msg-label', 'Não foram encontrados metadados!')); holder.appendChild(msg); } return; }
            body.appendChild(el('h1', 'fp-d-title', m.name || ''));
            var info = el('div', 'fp-d-info'), bits = [];
            if (meta.releaseInfo) bits.push(meta.releaseInfo);
            if (!isSeries && meta.runtime) bits.push(fmtRuntime(meta.runtime));
            if (isSeries && meta.videos) { var ss = {}; meta.videos.forEach(function (v) { if (v.season > 0) ss[v.season] = 1; }); var ns = Object.keys(ss).length; if (ns) bits.push(ns + (ns > 1 ? ' temporadas' : ' temporada')); }
            bits.forEach(function (b) { info.appendChild(el('span', null, b)); });
            if (meta.imdbRating) { var r = el('span', 'fp-d-imdb'); r.appendChild(el('b', null, 'IMDb')); r.appendChild(document.createTextNode(' ' + meta.imdbRating)); info.appendChild(r); }
            body.appendChild(info);
            if (epView) body.appendChild(el('div', 'fp-d-episode', epLabel(epView) + (epView.title ? ' · ' + epView.title : '')));
            // botão principal: abre a janela de fontes (e a fonte escolhida toca)
            var play = el('button', 'fp-d-play'); play.type = 'button'; play.setAttribute('data-fp', 'play');
            var st = lib && lib.state, label = '▶  Ver', videoId = id, vobj = null, target = null;
            if (!isSeries || epView) {
                videoId = epView ? epView.id : id; vobj = epView;
                var resumable = st && st.timeOffset > 5000 && st.duration > 0 && (!isSeries || st.video_id === videoId) && st.timeOffset < st.duration * 0.95;
                var ws = !FP.hasNative() && !epView ? loadStreams(id) : null;   // no navegador a lista de fontes carrega logo, como na app atual
                if (resumable) {
                    label = '▶  Continuar'; if (ws && !ws.list.length) label = ws.done ? 'Nenhuma fonte encontrada' : 'A procurar fontes…'; var bar = el('div', 'fp-d-progress'), f = el('span'); f.style.width = Math.min(100, st.timeOffset / st.duration * 100).toFixed(1) + '%'; bar.appendChild(f);
                    play.appendChild(document.createTextNode(label)); body.appendChild(play); body.appendChild(bar);
                } else { if (ws && !ws.list.length) label = ws.done ? 'Nenhuma fonte encontrada' : 'A procurar fontes…'; play.textContent = label; body.appendChild(play); }
                if (ws) { play.disabled = !ws.list.length; play.addEventListener('click', function () { if (ws.list.length) pick(S.ordered(ws.list)[0], id); }); }
            } else {
                var eps = seriesEpisodes(meta), t = targetEpisode(eps, lib); target = t.v; videoId = t.v ? t.v.id : id; vobj = t.v;
                label = t.v ? (t.last ? '▶  Continuar ' : '▶  Ver ') + epLabel(t.v) : '▶  Ver';
                play.textContent = label; play.disabled = !t.v; body.appendChild(play);
            }
            if (FP.hasNative() || isSeries || epView) play.addEventListener('click', function () { openSheet(videoId, vobj, !FP.hasNative()); });
            if (!FP.hasNative()) {   // no navegador (sem player nativo) mantém-se o segundo botão, como na versão atual
                var choose = el('button', 'fp-d-choose'); choose.type = 'button';
                choose.textContent = isSeries && !epView ? (target ? 'Escolher fonte · ' + epLabel(target) : 'Escolher fonte') : 'Escolher fonte';
                choose.disabled = isSeries && !epView && !target; choose.addEventListener('click', function () { openSheet(videoId, vobj); }); body.appendChild(choose);
            }
            var d = (epView && epView.overview) || ptd || meta.description;
            if (d) { var dp = el('p', 'fp-d-desc' + (expanded ? ' is-open' : ''), d); dp.addEventListener('click', function () { expanded = !expanded; dp.classList.toggle('is-open', expanded); }); body.appendChild(dp); }
            var cast = metaLinks('Cast'), dir = metaLinks('Directors'), genres = metaLinks('Genres');
            if (genres.length) body.appendChild(line('Gêneros', genres.slice(0, 4).map(function (g) { return GENRES[g] || g; }).join(', ')));
            if (cast.length) body.appendChild(line('Elenco', cast.slice(0, 4).join(', ')));
            if (dir.length) body.appendChild(line('Direção', dir.slice(0, 2).join(', ')));
            var acts = el('div', 'fp-d-actions'), inLib = FP.store.inLibrary(id);
            acts.appendChild(action(inLib ? 'check' : 'plus', inLib ? 'Na lista' : 'Mais Tarde', function () { FP.store.setInLibrary(fullMeta(), !FP.store.inLibrary(id)).catch(function () {}); }, inLib, 'later'));
            var tr = (meta.trailerStreams || [])[0], yt = tr && (tr.ytId || tr.yt) || ((meta.trailers || [])[0] || {}).source;
            if (yt) acts.appendChild(action('film', 'Trailer', function () { window.open('https://www.youtube.com/watch?v=' + encodeURIComponent(yt), '_blank'); }, false, 'trailer'));
            if (!isSeries || epView) {
                var seen = watchedNow(meta, isSeries, epView);
                acts.appendChild(action(seen ? 'eye-on' : 'eye', seen ? 'Visto' : 'Marcar visto', function () {
                    FP.store.setWatched(fullMeta(), epView ? epView.id : null, !seen, meta.videos).catch(function () {});
                }, seen, 'seen'));
            }
            body.appendChild(acts);
            if (isSeries && !epView) {
                var sec = el('div', 'fp-d-section'); sec.appendChild(el('span', 'fp-d-section-tab', 'Episódios')); body.appendChild(sec);
                body.appendChild(episodes(meta, target, lib));
            }
            box.appendChild(body); holder.replaceChildren(box);
        }
        function metaLinks(cat) {
            var l = (meta.links || []).filter(function (x) { return x.category === cat; }).map(function (x) { return x.name; });
            if (l.length) return l;
            return cat === 'Cast' ? (meta.cast || []) : cat === 'Directors' ? [].concat(meta.director || []) : cat === 'Genres' ? (meta.genres || []) : [];
        }
        function episodes(m, target, lib) {
            var wrap = el('div', 'fp-d-episodes'), by = {};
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
                row.appendChild(tx); row.addEventListener('click', function () { openSheet(v.id, v); }); wrap.appendChild(row);
            });
            return wrap;
        }

        // Esc e o botão Voltar da app fecham a janela de fontes (antes o Voltar saía da ficha com a janela aberta)
        function onKey(e) { if (e.key === 'Escape' && sheet && !e.defaultPrevented) { e.preventDefault(); closeSheet(); } }
        document.addEventListener('keydown', onKey);
        var closeFn = FP.closeSheet = function () { if (!sheet) return false; closeSheet(); return true; };
        draw();
        var offLib = FP.on('library', function () { if (!dead) redraw(); });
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
        FP.data.ptDesc(id).then(function (d) { if (d && !dead) { ptd = d; redraw(); } });
        FP.data.where(id).then(function (l) { if (dead) return; where = l; whereDone = true; redraw(); }, function () {});
        return {
            el: page,
            destroy: function () { dead = true; offLib(); document.removeEventListener('keydown', onKey); if (FP.closeSheet === closeFn) FP.closeSheet = null; Object.keys(streamsFor).forEach(function (k) { if (streamsFor[k].cancel) streamsFor[k].cancel(); }); var r = document.getElementById('fp-sheet'); if (r) r.remove(); }
        };
    });
})(window);
