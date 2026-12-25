// «Transferir» para ver sem internet (só app Android do telemóvel com a ponte 6 ou mais). A transferência é nativa (OfflineService.java): a página
// escolhe a fonte, manda o comando por FramePlayNative.dl e desenha o estado que a app entrega em window.gfDownloads. Sem rede a app abre com
// ?gfoff=1 (a cópia da UI que vai na APK) e mostra esta página.
(function (w) {
    'use strict';
    var FP = w.FP, el = FP.el;
    var GB = 1073741824, META = 'fp.dlm', NEXT = 'fp.dl.next';
    var state = null, rate = {}, groupOpen = '', editing = false, page = null;

    FP.offline = /[?&]gfoff=1/.test(location.search);

    function native() { var N = w.FramePlayNative || w.GabiFlixNative; return FP.app === 'android' && N && typeof N.dl === 'function' && typeof N.version === 'function' && N.version() >= 6
        && typeof N.transferencias === 'function' && N.transferencias() ? N : null; }   // transferencias() = interruptor do build
    function supported() { return !!native(); }
    function phone() { return supported() && Math.min(w.innerWidth, w.innerHeight) <= 600 * (FP.scale || 1); }
    function send(cmd) { var N = native(); if (N) try { N.dl(JSON.stringify(cmd)); } catch (e) {} }
    function profile() { return (FP.profiles && FP.profiles.id()) || ''; }
    // cada perfil vê só as suas
    function items() { var p = profile(); return ((state && state.items) || []).filter(function (i) { return i.profile === p; }); }
    function find(videoId) { return items().filter(function (i) { return i.videoId === videoId; })[0] || null; }

    function size(b) {
        if (!(b > 0)) return '';
        var g = b / GB;
        return g < 1 ? Math.max(1, Math.round(b / 1048576)) + ' MB' : FP.fmtNum(g, { maximumFractionDigits: g < 100 ? 1 : 0 }) + ' GB';
    }
    function epTag(i) { return i.episode >= 0 ? 'T' + i.season + ' E' + i.episode : ''; }
    function pct(i) { return i.total > 0 ? Math.min(100, Math.floor(i.done * 100 / i.total)) : 0; }

    // ---------- que fonte para cada qualidade ----------
    function audioPref() { return String((FP.profiles && FP.profiles.audioLang()) || (FP.settings && FP.settings.get('audioLang')) || '').toLowerCase(); }
    function hasLang(it, c) { return !!c && it.langs.some(function (l) { l = l.toLowerCase(); return l === c || l === 'multi' || (c === 'pt' && l === 'pt-br'); }); }
    function bytesOf(st, it) { var v = st.behaviorHints && +st.behaviorHints.videoSize; return v > 0 ? v : Math.round(it.sizeGb * GB); }
    // língua original: a app não a recebe (Cinemeta e TMDB só dão o país da ficha), por isso vem do país, e só quando todos os países listados falam a mesma língua
    var LANG_OF = { es: 'spain|mexico|argentina|colombia|chile|peru|uruguay|venezuela|cuba', en: 'united states|united states of america|usa|united kingdom|uk|australia|new zealand|ireland',
        fr: 'france', de: 'germany|austria', it: 'italy', pt: 'portugal|brazil', ja: 'japan', ko: 'south korea|korea', tr: 'turkey|türkiye', pl: 'poland', ru: 'russia', nl: 'netherlands' };
    function origLang(meta) {
        var found = String((meta && meta.country) || '').toLowerCase().split(/\s*,\s*/).filter(Boolean).map(function (c) {
            return Object.keys(LANG_OF).filter(function (l) { return LANG_OF[l].split('|').indexOf(c) >= 0; })[0] || '';
        });
        return found.length && found.every(function (l) { return l === found[0]; }) ? found[0] : '';
    }
    function minutesOf(meta, series) {
        var t = String((meta && meta.runtime) || ''), h = /(\d+)\s*h/i.exec(t), m = /(\d+)\s*m/i.exec(t), n = h || m ? (h ? +h[1] * 60 : 0) + (m ? +m[1] : 0) : parseInt(t, 10);
        return n >= 10 && n <= 300 ? n : series ? 45 : 120;
    }
    // o que não se transfere: filmagens de cinema, REMUX, 3D e HDR/Dolby Vision (só 1080p e 4K simples). Para CAM e 3D só conta o que vem depois do ano ou de SxxEyy
    // («Cam.2018.1080p» é o filme «Cam», «Step Up 3D 2010» não diz que o ficheiro é 3D)
    var CAM_3D = /(?:^|[^a-z0-9])(?:cam|camrip|hdcam|ts|hdts|tsrip|telesync|tc|hdtc|telecine|scr|screener|dvdscr|workprint|3d|sbs|hsbs|h-sbs|half-sbs|half-ou)(?![a-z0-9])/i;
    var MARK = /(?:^|[^a-z0-9])(?:(?:19|20)\d\d|s\d{1,2}e\d{1,3})(?![a-z0-9])/i;
    function textOf(st) { return [st.name, st.description || st.title, (st.behaviorHints || {}).filename].join('\n'); }
    function unwanted(st, it) {
        var t = textOf(st);
        return !!it.hdrFmt || !!FP.sources.hdr({ name: t }) || it.type === 'REMUX' || /remux/i.test(t)
            || t.split('\n').some(function (l) { var m = MARK.exec(l); return CAM_3D.test(m ? l.slice(m.index + m[0].length) : l); });
    }
    // áudio que come o tamanho sem se ouvir no telemóvel
    var HEAVY_AUDIO = /true[ ._-]?hd|dts[ ._:-]?(?:hd|x(?![a-z0-9]))|(?:^|[^a-z0-9])flac(?![a-z0-9])/i;
    // «Normal», por um filme de 2 h: até 2,5 GB, a apontar para 1,7 GB; abaixo de 0,9 GB (HEVC/AV1) ou 1,4 GB (o resto) a imagem 1080p já é fraca
    var NORMAL = { max: 2.5, aim: 1.7, minNew: 0.9, minOld: 1.4 };
    /** as opções que existem: [{q, stream, bytes, it}] com q = normal | alta | maxima. Só fontes prontas, 1080p ou 4K simples (nunca 720p, HDR, REMUX ou 3D); a língua manda (preferida e original, só preferida,
     *  só original, resto), depois TorBox antes de Real-Debrid. info = {orig, minutes}. A lista traz no1080 quando há fontes mas nenhuma 1080p simples */
    function options(list, series, pref, info) {
        var all = [], seenAny = false, orig = (info && info.orig) || '', scale = ((info && info.minutes) || (series ? 45 : 120)) / 120;
        (list || []).forEach(function (st) {
            if (!FP.fontes.usable(st)) return;
            var it = FP.fontes.parse(st), b = bytesOf(st, it);
            if (!it.cached || !(b > 0) || !(it.qRank >= 2)) return;
            seenAny = true;
            if (!unwanted(st, it)) all.push({ stream: st, it: it, bytes: b });
        });
        var full = all.filter(function (c) { return c.it.qEff === 3; });   // 3.5 = 4K ampliado: não é 1080p simples
        var top = series ? 6 : 16, max = NORMAL.max * scale * GB;
        function newCodec(c) { return /x265|AV1/.test(c.it.type) || /(?:^|[^a-z0-9])(?:x265|h[. ]?265|hevc|av1)(?![a-z0-9])/i.test(textOf(c.stream)); }
        // línguas que não interessam: «Multi» conta como muitas; sem indicação não conta contra o ficheiro
        function extras(c) { return c.it.langs.reduce(function (n, l) { l = l.toLowerCase(); if (l === 'multi') return n + 9; return n + (l === pref || l === orig || (l === 'pt-br' && (pref === 'pt' || orig === 'pt')) ? 0 : 1); }, 0); }
        function keep(cands, cost) { var min = Math.min.apply(null, cands.map(cost)); return cands.filter(function (c) { return cost(c) === min; }); }
        function score(c) { return (hasLang(c.it, pref) ? 2 : 0) + (hasLang(c.it, orig) ? 1 : 0); }
        function choose(q, cands, target, light) {
            if (!cands.length) return null;
            var lang = Math.max.apply(null, cands.map(score)); cands = cands.filter(function (c) { return score(c) === lang; });
            var tb = cands.filter(function (c) { return c.it.service === 'TB'; }); if (tb.length) cands = tb;
            if (light) {   // «Normal»: HEVC/AV1, depois áudio leve, depois menos línguas a mais
                cands = keep(cands, function (c) { return newCodec(c) ? 0 : 1; });
                cands = keep(cands, function (c) { return HEAVY_AUDIO.test(textOf(c.stream)) ? 1 : 0; });
                cands = keep(cands, extras);
            }
            var best = cands.slice().sort(function (a, b) { return Math.abs(a.bytes / GB - target) - Math.abs(b.bytes / GB - target); })[0];
            return { q: q, stream: best.stream, it: best.it, bytes: best.bytes };
        }
        var small = full.filter(function (c) { return c.bytes <= max && c.bytes >= (newCodec(c) ? NORMAL.minNew : NORMAL.minOld) * scale * GB; });
        var big = full.filter(function (c) { return c.bytes > max && c.bytes <= top * GB; });
        var uhd = all.filter(function (c) { return c.it.qEff === 4; }), uhdOk = uhd.filter(function (c) { return c.bytes <= (series ? 15 : 45) * GB; });
        if (!uhdOk.length && uhd.length) uhdOk = [uhd.slice().sort(function (a, b) { return a.bytes - b.bytes; })[0]];
        var out = [choose('normal', small, NORMAL.aim * scale, true), choose('alta', big, series ? 3 : 9), choose('maxima', uhdOk, series ? 8 : 20)].filter(Boolean);
        out.no1080 = !full.length && seenAny;
        return out;
    }
    function optionsFor(meta, list) { var series = meta.type === 'series'; return options(list, series, audioPref(), { orig: origLang(meta), minutes: minutesOf(meta, series) }); }

    // ---------- pedir ----------
    function slimMeta(meta) {
        var m = { id: meta.id, type: meta.type, name: meta.name, poster: meta.poster || '', country: meta.country || '', runtime: meta.runtime || '' };
        if (meta.videos && meta.type === 'series') m.videos = meta.videos.map(function (v) { return { id: v.id, season: v.season, episode: v.episode != null ? v.episode : v.number, released: v.released, title: v.title || v.name || '' }; });
        return m;
    }
    function savedMeta(id) { return FP.ls.getJSON(META, {})[id] || null; }
    function payload(meta, videoId, video, o) {
        var all = FP.ls.getJSON(META, {}); all[meta.id] = slimMeta(meta); FP.ls.setJSON(META, all);
        var x = FP.player.extras(meta, videoId, o.stream, FP.store.addons), h = o.stream.behaviorHints || {}, series = meta.type === 'series';
        var provider = o.it.service === 'RD' ? 'rd' : o.it.service === 'TB' ? 'tb' : '';
        return { op: 'add',
            item: { profile: profile(), type: meta.type, metaId: meta.id, videoId: videoId, name: String(meta.name || ''), season: series && video ? video.season : -1,
                episode: series && video ? (video.episode != null ? video.episode : video.number) : -1, posterUrl: meta.poster || '', quality: o.q, provider: provider, subLang: subLang(), traducao: FP.settings.get('traducaoAparelho') !== false,
                expected: h.videoSize > 0 ? h.videoSize : 0, total: 0, size: o.bytes, fileName: h.filename || '', audio: o.it.langs.join('/') },
            secret: { url: o.stream.url, bases: JSON.stringify(x.bases), subBases: JSON.stringify(x.subBases), srcAddon: (o.stream.addon && o.stream.addon.name) || '',
                srcName: String(o.stream.name || '').replace(/\n/g, ' '), srcTitle: String(o.stream.description || ''), srcFile: h.filename || String(o.stream.description || '').split('\n')[0].trim(),
                emUso: FP.emUso.identity() } };
    }
    // pergunta aos addons; onUpdate(opções, acabou). Devolve o cancelar
    function collect(meta, videoId, onUpdate) {
        var cancel = null, dead = false, last = [], timer = 0;
        function end() { if (dead) return; dead = true; clearTimeout(timer); if (cancel) cancel(); onUpdate(optionsFor(meta, last), true); }
        FP.store.addonsNow().then(function (addons) {
            if (dead) return;
            cancel = FP.addons.streams(addons, meta.type, videoId, function (list, done) { last = list; if (done) end(); else if (!dead) onUpdate(optionsFor(meta, list), false); });
            timer = setTimeout(end, 9000);
        }, end);
        return function () { dead = true; clearTimeout(timer); if (cancel) cancel(); };
    }

    // ---------- folhas ----------
    function sheet(id, title) {
        var old = document.getElementById('fp-dl-sheet'); if (old) old.remove();
        var root = el('div', 'fp-dl-modal'); root.id = 'fp-dl-sheet'; root.setAttribute('data-fp', id);
        var card = el('div', 'fp-dl-card'); card.setAttribute('role', 'dialog'); card.setAttribute('aria-modal', 'true'); card.setAttribute('aria-label', title);
        card.appendChild(el('div', 'fp-dl-grab')); card.appendChild(el('div', 'fp-dl-title', title));
        var closers = [];
        function close() { document.removeEventListener('keydown', key, true); w.removeEventListener('hashchange', close); root.remove(); closers.forEach(function (f) { f(); }); }
        function key(e) { if (e.key === 'Escape') { e.preventDefault(); e.stopPropagation(); close(); } }
        root.addEventListener('click', function (e) { if (e.target === root) close(); });
        document.addEventListener('keydown', key, true); w.addEventListener('hashchange', close);
        root.appendChild(card); document.body.appendChild(root);
        return { card: card, close: close, onClose: function (f) { closers.push(f); } };
    }
    function button(cls, text, attr, fn) { var b = el('button', cls, text); b.type = 'button'; if (attr) b.setAttribute('data-fp', attr); b.addEventListener('click', fn); return b; }
    var SUBS = { pt: 'Português', en: 'Inglês', de: 'Alemão', es: 'Espanhol', fr: 'Francês', it: 'Italiano' };
    // a língua das legendas a guardar: a do perfil; sem escolha (ou desligadas, e o leitor decide), português
    function subLang() { var p = FP.profiles && FP.profiles.current && FP.profiles.current(); var l = (p && p.subLang) || ''; return SUBS[l] ? l : 'pt'; }
    function subName(l) { var n = FP.t(SUBS[l] || SUBS.pt); return /^(pt|es|fr)$/.test(FP.lang()) ? n.toLowerCase() : n; }
    var Q = { normal: ['Normal', 'ocupa pouco'], alta: ['Alta', 'melhor imagem'], maxima: ['Máxima', ''] };

    function openSheet(meta, videoId, video) {
        var name = meta.name + (video && video.season != null ? ' · T' + video.season + ' E' + (video.episode != null ? video.episode : video.number) : '');
        var s = sheet('dl-sheet', FP.t('Transferir «{n}»', { n: name })), sel = 'normal', opts = [], done = false;
        var sub = el('div', 'fp-dl-sub', state ? FP.t('Livre no telemóvel: {n}', { n: size(state.free) || '0 MB' }) : ''), body = el('div');
        var go = button('fp-dl-go', FP.t('Transferir'), 'dl-go', function () {
            var o = opts.filter(function (x) { return x.q === sel; })[0]; if (!o) return;
            send(payload(meta, videoId, video, o)); s.close();
        });
        go.insertBefore(icon(), go.firstChild);
        s.card.appendChild(sub); s.card.appendChild(body); s.card.appendChild(go);
        function paint() {
            body.replaceChildren();
            if (!opts.some(function (x) { return x.q === sel; })) sel = opts[0] ? opts[0].q : 'normal';
            opts.forEach(function (o) {
                var b = button('fp-dl-opt' + (o.q === sel ? ' is-on' : ''), null, 'dl-q-' + o.q, function () { sel = o.q; paint(); }); b.setAttribute('aria-pressed', o.q === sel ? 'true' : 'false');
                var l = el('span'), res = o.it.qEff === 4 ? '4K' : '1080p';
                l.appendChild(el('span', 'fp-dl-opt-t', FP.t(Q[o.q][0]))); l.appendChild(el('span', 'fp-dl-opt-d', res + (Q[o.q][1] ? ' · ' + FP.t(Q[o.q][1]) : '')));
                b.appendChild(l); b.appendChild(el('b', null, size(o.bytes))); body.appendChild(b);
            });
            var cur = opts.filter(function (x) { return x.q === sel; })[0];
            if (cur) {
                [[FP.t('Legendas'), FP.t(SUBS[subLang()])], [FP.t('Áudio'), cur.it.langs.join(' / ')]].forEach(function (r) {
                    if (!r[1]) return;   // a fonte não diz a língua: não se inventa
                    var d = el('div', 'fp-dl-line'); d.appendChild(el('span', null, r[0])); d.appendChild(el('b', null, r[1])); body.appendChild(d);
                });
                if (cur.it.service === 'RD') body.appendChild(el('div', 'fp-dl-note', FP.t('Vai pelo Real-Debrid: enquanto transfere, não dá para o usar noutro aparelho.')));
            } else if (!done || !opts.no1080) body.appendChild(el('div', 'fp-dl-note', done ? FP.t('Não há nenhuma fonte para transferir.') : FP.t('A procurar fontes…')));
            if (done && opts.no1080) body.appendChild(el('div', 'fp-dl-note', FP.t('Não há 1080p para transferir.')));
            go.disabled = !cur || (state && state.free < cur.bytes + 500 * 1048576);
            if (cur && go.disabled) body.appendChild(el('div', 'fp-dl-note is-bad', FP.t('Sem espaço no telemóvel.')));
        }
        paint();
        s.onClose(collect(meta, videoId, function (list, end) { opts = list; done = end; paint(); }));
    }

    function confirmDelete(list, after) {
        FP.confirmBox(list.length > 1 ? FP.t('Apagar {n} transferências de «{t}»?', { n: list.length, t: list[0].name }) : FP.t('Apagar a transferência de «{t}»?', { t: list[0].name + (epTag(list[0]) ? ' · ' + epTag(list[0]) : '') }),
            FP.t('Apagar'), function () { list.forEach(function (i) { send({ op: 'remove', id: i.id }); }); if (after) after(); }, 'dl-confirm');
    }
    function actions(i) {
        var s = sheet('dl-actions', i.name + (epTag(i) ? ' · ' + epTag(i) : ''));
        function act(text, attr, fn, danger) { s.card.appendChild(button('fp-dl-opt' + (danger ? ' is-danger' : ''), text, attr, function () { s.close(); fn(); })); }
        if (i.state === 'concluido') act(FP.t('Ver'), 'dl-play', function () { play(i); });
        if (i.state === 'fila' || i.state === 'a_baixar') act(FP.t('Pausar'), 'dl-pause', function () { send({ op: 'pause', id: i.id }); });
        if (i.state === 'pausado') act(FP.t('Continuar'), 'dl-resume', function () { send({ op: 'resume', id: i.id }); });
        if (location.hash.indexOf('#/transferencias') !== 0) act(FP.t('Ver as transferências'), 'dl-open', function () { FP.router.go('#/transferencias'); });
        act(i.state === 'concluido' ? FP.t('Apagar') : FP.t('Cancelar a transferência'), 'dl-delete', function () { confirmDelete([i]); }, true);
    }

    // ---------- tocar ----------
    function play(i) {
        if (!i || i.state !== 'concluido' || !i.url) return false;
        var m = savedMeta(i.metaId) || { id: i.metaId, type: i.type, name: i.name, poster: '' };
        return FP.player.playLocal(m, i.videoId, i.url, i.subsLocais || []);
    }
    function playIfDownloaded(videoId) { var i = supported() && find(videoId); return !!(i && i.state === 'concluido' && play(i)); }

    // ---------- botão na ficha e nos episódios ----------
    function icon(kind) {
        var ns = 'http://www.w3.org/2000/svg', s = document.createElementNS(ns, 'svg'), p = document.createElementNS(ns, 'path');
        var D = { down: 'M12 4v11M7 11l5 5 5-5M5 20h14', done: 'M12 3a9 9 0 1 0 0 18 9 9 0 0 0 0-18zM8 12.5l2.7 2.7L16 9.8', pause: 'M9 6v12M15 6v12', play: 'M8 5.500l10 6.5-10 6.5z', wait: 'M12 3a9 9 0 1 0 0 18 9 9 0 0 0 0-18zM12 7v5l3 2', error: 'M12 3a9 9 0 1 0 0 18 9 9 0 0 0 0-18zM12 8v5M12 16v.1', trash: 'M4 7h16M9 7V4h6v3M6 7l1 13h10l1-13', go: 'M9 6l6 6-6 6' };
        s.setAttribute('viewBox', '0 0 24 24'); s.setAttribute('width', '22'); s.setAttribute('height', '22'); s.setAttribute('aria-hidden', 'true'); s.setAttribute('class', 'fp-dl-ic is-' + (kind || 'down'));
        p.setAttribute('d', D[kind || 'down']); s.appendChild(p); return s;
    }
    var holders = [];
    function paintButton(h) {
        var i = find(h.vid), k = !i ? 'none' : i.state, label = FP.t('Transferir'), ic = 'down', sig = k + (i ? pct(i) + i.reason : '');
        if (h.node.__sig === sig) return; h.node.__sig = sig;
        if (k === 'fila') { label = FP.t('Em fila'); ic = 'wait'; }
        else if (k === 'a_baixar') { label = FP.t('A transferir · {n} %', { n: pct(i) }); ic = 'pause'; }
        else if (k === 'pausado') { label = FP.t('Em pausa · {n} %', { n: pct(i) }); ic = 'pause'; }
        else if (k === 'concluido') { label = FP.t('Transferido'); ic = 'done'; }
        else if (k === 'erro') { label = FP.t('Falhou · Tentar de novo'); ic = 'error'; }
        h.node.setAttribute('data-state', k); h.node.setAttribute('aria-label', label); h.node.replaceChildren(icon(ic));
        if (!h.compact) h.node.appendChild(el('span', null, label));
        if (k === 'a_baixar' || k === 'pausado') { var bar = el('i', 'fp-dl-fill'); bar.style.width = pct(i) + '%'; h.node.appendChild(bar); }
    }
    function dlButton(meta, videoId, video, compact) {
        var b = button(compact ? 'fp-dl-epbtn' : 'fp-dl-btn', null, compact ? 'dl-ep' : 'dl-btn', function (e) {
            e.stopPropagation();
            var i = find(videoId);
            if (!i) openSheet(meta, videoId, video);
            else if (i.state === 'erro') { if (i.reason === 'fonte') openSheet(meta, videoId, video); else send({ op: 'resume', id: i.id }); }
            else actions(i);
        });
        var h = { node: b, vid: videoId, compact: compact };
        holders.push(h); paintButton(h);
        return b;
    }

    // ---------- a página ----------
    var WAIT = { sem_rede: 'à espera de rede', sem_wifi: 'à espera de Wi-Fi', rd_em_uso: 'à espera: o Real-Debrid está em uso', servidor: 'o servidor não responde, volta a tentar' };
    var BAD = { sem_espaco: 'Sem espaço no telemóvel', fonte: 'Esta fonte já não está disponível', servidor: 'O servidor não responde', incompleto: 'O ficheiro ficou incompleto' };
    function seen(i) {
        var it = FP.store.item(i.metaId), m = savedMeta(i.metaId);
        if (i.episode >= 0) return !!(m && m.videos && FP.store.episodeWatched(i.metaId, i.videoId, m.videos));
        return !!(it && it.state && it.state.flaggedWatched);
    }
    function describe(i) {
        var tag = epTag(i), p = tag ? [tag] : [], bar = -1;
        if (i.state === 'a_baixar') {
            p.push(i.total > 0 ? FP.t('{a} de {b}', { a: size(i.done) || '0 MB', b: size(i.total) }) : FP.t('A começar…'));
            var r = rate[i.id]; if (r && r.speed > 0 && i.total > 0) p.push(Math.max(1, Math.round((i.total - i.done) / r.speed / 60)) + ' min');
            bar = pct(i);
        } else if (i.state === 'fila') { p.push(FP.t(WAIT[i.reason] || 'em fila')); p.push(size(i.total || i.size)); if (i.done > 0) bar = pct(i); }
        else if (i.state === 'pausado') { p.push(FP.t('em pausa')); p.push(size(i.total || i.size)); bar = pct(i); }
        else if (i.state === 'erro') p.push(FP.t(BAD[i.reason] || 'Falhou'));
        else {
            var ms = FP.store.resumeFor(i.metaId, i.videoId);
            if (ms > 0) { p.push(FP.t('Continuar aos {n} min', { n: Math.max(1, Math.round(ms / 60000)) })); var st = FP.store.item(i.metaId).state; bar = st.duration > 0 ? Math.min(100, ms * 100 / st.duration) : -1; }
            else { p.push(size(i.total)); if (seen(i)) p.push(FP.t('visto')); }
        }
        // o vídeo pode trazer legendas dentro, que aqui não se veem: fala só das extra
        if (i.subsNone && i.state !== 'erro') p.push(FP.t(i.traduz ? 'sem legendas extra em {l}; dá para traduzir do inglês' : 'sem legendas extra em {l}', { l: subName(i.subLang) }));
        if (i.notice === 'recomecou' && i.state !== 'concluido') p.push(FP.t('a fonte mudou, recomeçou'));
        return { sub: p.filter(Boolean).join(' · '), bar: bar };
    }
    function row(title, sub, bar, poster, tail, onTap, id) {
        var r = el('div', 'fp-dl-row'); r.setAttribute('data-fp', 'dl-row'); if (id) r.setAttribute('data-id', id);
        var main = button('fp-dl-main', null, null, onTap), ph = el('span', 'fp-dl-poster');
        if (poster) { var im = el('img'); im.alt = ''; im.onerror = function () { im.remove(); }; im.src = poster; ph.appendChild(im); }
        var tx = el('span', 'fp-dl-text'); tx.appendChild(el('span', 'fp-dl-name', title)); tx.appendChild(el('span', 'fp-dl-meta', sub));
        if (bar >= 0) { var b = el('span', 'fp-dl-bar'), f = el('i'); f.style.width = bar + '%'; b.appendChild(f); tx.appendChild(b); }
        main.appendChild(ph); main.appendChild(tx); r.appendChild(main); if (tail) r.appendChild(tail);
        return r;
    }
    function tail(kind, label, attr, fn) { var b = button('fp-dl-tail', null, attr, fn); b.setAttribute('aria-label', label); b.appendChild(icon(kind)); return b; }
    function itemRow(i) {
        var d = describe(i), t;
        if (editing) t = tail('trash', FP.t('Apagar'), 'dl-trash', function () { confirmDelete([i]); });
        else if (i.state === 'concluido') t = tail(FP.offline ? 'play' : 'done', FP.offline ? FP.t('Ver') : FP.t('Transferido'), 'dl-tail', function () { if (FP.offline) play(i); else actions(i); });
        else if (i.state === 'a_baixar' || i.state === 'fila') t = tail(i.state === 'fila' ? 'down' : 'pause', FP.t('Pausar'), 'dl-tail', function () { send({ op: 'pause', id: i.id }); });
        else if (i.state === 'pausado') t = tail('play', FP.t('Continuar'), 'dl-tail', function () { send({ op: 'resume', id: i.id }); });
        else { t = button('fp-dl-retry', FP.t('Tentar de novo'), 'dl-retry', function () { send({ op: 'resume', id: i.id }); }); }
        var r = row(i.name, d.sub, d.bar, i.poster, t, function () { if (i.state === 'concluido') play(i); else actions(i); }, i.id);
        r.setAttribute('data-state', i.state);
        return r;
    }
    function toggle(label, on, attr, fn) {
        var b = button('fp-dl-line is-toggle', null, attr, fn); b.setAttribute('role', 'switch'); b.setAttribute('aria-checked', on ? 'true' : 'false');
        b.appendChild(el('span', null, label)); b.appendChild(el('b', on ? 'is-on' : '', on ? FP.t('Ligado') : FP.t('Desligado'))); return b;
    }
    function nextOn() { return FP.ls.get(NEXT) === '1'; }   // desligado de origem: gastaria dados móveis sem a pessoa pedir
    function draw() {
        if (!page) return;
        page.replaceChildren();
        // app compilada sem transferências: sem rede só há o aviso
        if (!supported()) { page.appendChild(el('div', 'fp-dl-offline', FP.t('Sem internet. A app volta ao normal quando houver rede.'))); return; }
        if (FP.offline) page.appendChild(el('div', 'fp-dl-offline', FP.t('Sem internet. Podes ver o que transferiste.')));
        var list = items();
        if (groupOpen) list = list.filter(function (i) { return i.metaId === groupOpen; });
        // o nome «Transferências» está no topo (js/shell.js): aqui só o nome da série aberta, ou o espaço usado, com «Editar» ao lado
        var used = items().reduce(function (n, i) { return n + (i.state === 'concluido' ? i.total : i.done); }, 0);
        var space = state ? el('div', 'fp-dl-sub', FP.t('{a} usados · {b} livres', { a: size(used) || '0 MB', b: size(state.free) || '0 MB' })) : el('p', 'fp-dl-sub', FP.t('A carregar…'));
        var head = el('div', 'fp-dl-head'); head.appendChild(groupOpen && list[0] ? el('h1', 'fp-dl-h', list[0].name) : space);
        if (list.length) head.appendChild(button('fp-dl-edit', editing ? FP.t('Feito') : FP.t('Editar'), 'dl-edit', function () { editing = !editing; draw(); }));
        page.appendChild(head);
        if (!state) return;
        if (groupOpen && list[0]) page.appendChild(space);
        var bar = el('span', 'fp-dl-bar is-space'), fill = el('i'); fill.style.width = (used ? Math.max(1, used * 100 / (used + state.free)) : 0) + '%'; bar.appendChild(fill); page.appendChild(bar);
        if (!list.length) page.appendChild(el('p', 'fp-dl-empty', FP.t('Ainda não transferiste nada. Abre um filme ou um episódio e toca em «Transferir».')));
        var groups = {}, order = [];
        list.slice().sort(function (a, b) { return a.season - b.season || a.episode - b.episode; }).forEach(function (i) { if (!groups[i.metaId]) { groups[i.metaId] = []; order.push(i.metaId); } groups[i.metaId].push(i); });
        order.sort(function (a, b) { return Math.min.apply(null, groups[a].map(function (i) { return i.created; })) - Math.min.apply(null, groups[b].map(function (i) { return i.created; })); });
        order.forEach(function (id) {
            var g = groups[id];
            if (groupOpen || g.length === 1) { g.forEach(function (i) { page.appendChild(itemRow(i)); }); return; }
            var seasons = g.map(function (i) { return i.season; }).filter(function (v, k, a) { return a.indexOf(v) === k; });
            var active = g.filter(function (i) { return i.state === 'a_baixar'; })[0];
            var sub = [seasons.length === 1 ? 'T' + seasons[0] : '', FP.t('{n} episódios', { n: g.length }), size(g.reduce(function (n, i) { return n + (i.total || i.size || 0); }, 0)),
                g.some(function (i) { return i.subsNone; }) ? FP.t('sem legendas extra em {l}', { l: subName(g.filter(function (i) { return i.subsNone; })[0].subLang) }) : ''].filter(Boolean).join(' · ');
            var t = editing ? tail('trash', FP.t('Apagar'), 'dl-trash', function () { confirmDelete(g); }) : tail('go', FP.t('Abrir'), 'dl-open-group', function () { FP.router.go('#/transferencias/' + encodeURIComponent(id)); });
            var r = row(g[0].name, sub, active ? pct(active) : -1, g[0].poster, t, function () { FP.router.go('#/transferencias/' + encodeURIComponent(id)); });
            r.setAttribute('data-state', 'grupo'); page.appendChild(r);
        });
        if (!groupOpen) {
            var box = el('div', 'fp-dl-settings');
            box.appendChild(toggle(FP.t('Só por Wi-Fi'), !!state.wifiOnly, 'dl-wifi', function () { send({ op: 'wifi', on: !state.wifiOnly }); state.wifiOnly = !state.wifiOnly; draw(); }));
            box.appendChild(toggle(FP.t('Transferir o próximo episódio'), nextOn(), 'dl-next', function () { FP.ls.set(NEXT, nextOn() ? '0' : '1'); draw(); }));
            page.appendChild(box);
        }
    }
    FP.router.add('transferencias', function (p) {
        groupOpen = p[0] || ''; editing = false;
        page = el('main', 'fp-dl-page'); page.setAttribute('data-fp', 'dl-page');
        var mine = page, off = [FP.on('library', draw), FP.on('profile', draw)];
        draw(); send({ op: 'sync' });
        return { el: page, route: 'transferencias', destroy: function () { off.forEach(function (f) { f(); }); if (page === mine) page = null; } };
    });

    var lastSig = '';
    w.gfDownloads = function (s) {
        if (!s || !s.items) return;
        var now = Date.now();
        s.items.forEach(function (i) {
            var r = rate[i.id];
            if (i.state !== 'a_baixar') { delete rate[i.id]; return; }
            if (!r) rate[i.id] = { done: i.done, t: now, speed: 0 };
            else if (now - r.t >= 3000) { var v = Math.max(0, i.done - r.done) / ((now - r.t) / 1000); r.speed = r.speed ? r.speed * 0.6 + v * 0.4 : v; r.done = i.done; r.t = now; }
        });
        state = s;
        // só sai quem já esteve na página e saiu: a ficha cria o botão antes de o pôr no ecrã
        holders = holders.filter(function (h) { if (h.node.isConnected) h.seen = true; return h.node.isConnected || !h.seen; }).slice(-300);
        holders.forEach(paintButton);
        var sig = JSON.stringify([s.items, s.wifiOnly, Math.round(s.free / 1e8)]);
        if (sig !== lastSig) { lastSig = sig; draw(); }
        FP.emit('downloads');
    };

    // acabou de ver um episódio transferido: transfere o seguinte, na mesma qualidade (só com rede; nada é apagado)
    function watched(meta, videoId, finished) {
        if (!finished || !supported() || FP.offline || !nextOn() || meta.type !== 'series') return;
        var cur = find(videoId); if (!cur) return;
        var m = savedMeta(meta.id) || meta, eps = (m.videos || []).filter(function (v) { return v.season > 0; }).sort(function (a, b) { return a.season - b.season || a.episode - b.episode; });
        var k = eps.map(function (v) { return v.id; }).indexOf(videoId), next = k >= 0 ? eps[k + 1] : null;
        if (!next || find(next.id) || (next.released && String(next.released).slice(0, 10) > FP.today())) return;
        collect(m, next.id, function (opts, end) {
            if (!end || find(next.id)) return;
            // a mesma qualidade ou uma mais leve: nunca gasta mais dados do que o pedido
            var rank = ['normal', 'alta', 'maxima'], o = opts.filter(function (x) { return rank.indexOf(x.q) <= rank.indexOf(cur.quality); }).pop();
            if (o) send(payload(m, next.id, next, o));
        });
    }

    FP.dl = { supported: supported, phone: phone, items: items, find: find, options: options, button: dlButton, openSheet: openSheet, play: play, playIfDownloaded: playIfDownloaded, watched: watched, icon: icon,
        emUsoTitle: function () { return (state && state.emUsoTitle) || ''; },
        // para as Definições: o «Só por Wi-Fi» (null enquanto a app não disse o estado) e quantas transferências há
        wifiOnly: function () { return state ? !!state.wifiOnly : null; },
        setWifiOnly: function (on) { send({ op: 'wifi', on: !!on }); if (state) state.wifiOnly = !!on; },
        used: function () { var n = items().length; return n ? String(n) : ''; } };
    if (supported()) send({ op: 'sync' });
    w.addEventListener('online', function () { if (FP.store && FP.store.flushPending) FP.store.flushPending(); });
})(window);
